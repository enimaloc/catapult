package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.CustomBinding;
import fr.enimaloc.catapult.domain.binding.CustomBindingActivation;
import fr.enimaloc.catapult.domain.binding.ExtensionSlotSetting;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.event.CustomBindingSchedulesChangedEvent;
import fr.enimaloc.catapult.event.listener.GameEventListener;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.CustomBindingRepository;
import fr.enimaloc.catapult.service.binding.schedule.ScheduleOccurrences.Occurrence;
import fr.enimaloc.catapult.service.category.CategoryChain;
import fr.enimaloc.catapult.service.category.CategoryOutcome;
import fr.enimaloc.catapult.service.category.CategoryTrigger.CustomBindingTriggered;
import fr.enimaloc.catapult.service.category.CategoryTrigger.NoGameAfterCustomBinding;
import fr.enimaloc.catapult.service.category.CategoryTrigger.StreamEnded;
import fr.enimaloc.catapult.service.category.ExtensionLayoutApplier;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import fr.enimaloc.catapult.service.notification.ChannelEventPublisher;
import fr.enimaloc.catapult.service.premium.PremiumService;
import fr.enimaloc.catapult.service.title.StreamTitleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The bindings a streamer creates and triggers by hand, tied to no game ("Art", "Software and Game Development"…), behind the
 * {@value #EXPERIMENT_KEY} experiment: outside it every operation is a 403 and an activation left over counts as none.
 *
 * <p>Triggering one applies its category straight to Twitch, live or not, through a transient {@link GameBinding}
 * like {@link GameEventListener}'s fallbacks; only a change Twitch accepted is recorded as the active one (at most
 * one per streamer, triggering another replaces it). Deactivating behaves like a detection of the game open at that
 * moment: live, it takes over (or the usual "no game" category); offline, it goes pending and the channel gets the
 * streamer's end-of-stream choice.</p>
 *
 * <p>Twitch is never called inside a transaction: each repository call commits on its own.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomBindingService {

    public static final String EXPERIMENT_KEY = "custom.bindings";
    public static final int MAX_NAME_LENGTH = 40;
    static final int MAX_TW_LENGTH = 40;
    /** {@link GameBinding#getSourceName()} prefix of the transient binding a custom binding is applied through. */
    public static final String SOURCE_NAME_PREFIX = CustomBinding.SOURCE_NAME_PREFIX;

    public enum ActivationResult {
        /** Twitch accepted the category: the binding is now the active one. */
        APPLIED,
        /** The bot is off or the account not active: Catapult does not touch the channel, nothing was sent. */
        BOT_DISABLED,
        /** The Twitch link is unusable: no Twitch token, or Twitch refused it (which pauses the bot). */
        TWITCH_UNAVAILABLE,
        /** Twitch failed or refused the update. */
        FAILED
    }

    /** {@link #update}'s outcome: {@code reapplied} is how re-applying went when the binding is active, else null. */
    public record UpdateResult(CustomBinding binding, ActivationResult reapplied) {}

    private static final String UNIQUE_NAME_CONSTRAINT = "uq_custom_binding_user_name";

    private final CustomBindingRepository bindings;
    private final CustomBindingActivations activations;
    private final ExperimentService experimentService;
    private final GameStateService gameStateService;
    private final StreamStateService streamStateService;
    private final UserAccountRepository userAccountRepository;
    private final OAuthTokenRepository oAuthTokenRepository;
    private final GameEventListener gameEventListener;
    private final ChannelEventPublisher channelEventPublisher;
    private final CategoryChain categoryChain;
    private final ExtensionLayoutApplier extensionLayoutApplier;
    private final PremiumService premiumService;
    private final ApplicationEventPublisher eventPublisher;
    private final CustomBindingUserLocks locks;
    private final StreamTitleService streamTitle;

    /** Created DRAFT, so closed to everyone until the admin opens it. */
    @EventListener(ApplicationReadyEvent.class)
    public void ensureExperiment() {
        experimentService.ensureExists(EXPERIMENT_KEY, "enabled");
    }

    public boolean enabled(UserAccount user) {
        return experimentService.evaluateGate(user, EXPERIMENT_KEY);
    }

    public List<CustomBinding> list(UserAccount user) {
        requireEnabled(user);
        return bindings.findByUserOrderByCreatedAtAsc(user);
    }

    /** How many bindings {@code user} may have; empty when unlimited. Only creating is capped, never keeping. */
    public OptionalInt limit(UserAccount user) {
        return premiumService.customBindingLimit(user);
    }

    public CustomBinding create(UserAccount user, CustomBindingRequest request) {
        requireEnabled(user);
        String name = validName(request);
        validCategory(request);
        OptionalInt limit = limit(user);
        if (limit.isPresent() && bindings.countByUser(user) >= limit.getAsInt()) {
            throw new ApiProblem(ErrorCode.LIMIT_REACHED,
                    "At most " + limit.getAsInt() + " custom bindings on a free account");
        }
        if (bindings.findByUserAndNameIgnoreCase(user, name).isPresent()) {
            throw nameTaken();
        }
        CustomBinding binding = new CustomBinding();
        binding.setUser(user);
        CustomBinding saved = save(fill(binding, name, request, () -> streamTitle.titleScope(user)));
        publishList(user);
        return saved;
    }

    /**
     * Always saved; when it is the active one it is re-applied to Twitch at once, and stays active whatever Twitch
     * answers ({@link UpdateResult#reapplied()} tells how it went).
     */
    public UpdateResult update(UserAccount user, UUID id, CustomBindingRequest request) {
        requireEnabled(user);
        CustomBinding binding = existing(user, id);
        String name = validName(request);
        validCategory(request);
        bindings.findByUserAndNameIgnoreCase(user, name)
                .filter(other -> !other.getId().equals(binding.getId()))
                .ifPresent(other -> {
                    throw nameTaken();
                });
        CustomBinding saved = save(fill(binding, name, request, () -> streamTitle.titleScope(user)));
        publishList(user);
        // A category change can suspend or free the binding's slots
        eventPublisher.publishEvent(new CustomBindingSchedulesChangedEvent(user.getId()));
        boolean active = activations.active(user)
                .filter(activation -> activation.getCustomBinding().getId().equals(saved.getId()))
                .isPresent();
        return new UpdateResult(saved, active ? applyToTwitch(user, saved) : null);
    }

    /**
     * Replaces the binding's whole extension layout and, when it is the one in place, pushes it to Twitch.
     * @throws ResponseStatusException 404 when the binding isn't the user's
     */
    public void updateExtensionSlots(UserAccount user, UUID id, Set<ExtensionSlotSetting> slots) {
        requireEnabled(user);
        CustomBinding binding = existing(user, id);
        binding.getExtensionSlots().clear();
        binding.getExtensionSlots().addAll(slots);
        CustomBinding saved = save(binding);
        publishList(user);
        extensionLayoutApplier.applyIfCurrent(user, ExtensionLayoutApplier.keyOf(saved.toGameBinding(user)), slots);
    }

    /** Deleting the active one deactivates it first, with the same effect as a deactivation. */
    public void delete(UserAccount user, UUID id) {
        requireEnabled(user);
        CustomBinding binding = existing(user, id);
        locks.run(user.getId(), () -> {
            activations.active(user)
                    .filter(activation -> activation.getCustomBinding().getId().equals(binding.getId()))
                    .ifPresent(activation -> doDeactivate(user, true));
            bindings.delete(binding);
        });
        publishList(user, binding.getId());
    }

    private void publishList(UserAccount user) {
        publishList(user, null);
    }

    /**
     * Tells the dashboards the streamer's bindings as they are now, and the active one; never {@code deleted}, which
     * a read made before its deletion is visible would still list.
     */
    private void publishList(UserAccount user, UUID deleted) {
        UUID activeId = activations.active(user).map(activation -> activation.getCustomBinding().getId()).orElse(null);
        List<CustomBinding> listed = bindings.findByUserOrderByCreatedAtAsc(user).stream()
                .filter(listedBinding -> !listedBinding.getId().equals(deleted)).toList();
        channelEventPublisher.customBindingsUpdated(user.getId(), listed,
                Objects.equals(deleted, activeId) ? null : activeId);
    }

    /** The streamer's binding with that id, or else that name whatever its case. */
    public Optional<CustomBinding> resolve(UserAccount user, String idOrName) {
        requireEnabled(user);
        if (idOrName == null || idOrName.isBlank()) return Optional.empty();
        String key = idOrName.trim();
        Optional<CustomBinding> byId = parseUuid(key).flatMap(id -> bindings.findByIdAndUser(id, user));
        return byId.isPresent() ? byId : bindings.findByUserAndNameIgnoreCase(user, key);
    }

    /**
     * Applies {@code binding} to the channel now, live or not, and records it as the active one once Twitch has
     * accepted it; re-triggering the active one applies it again. A failure records nothing. Waits for a scheduler
     * evaluation of the streamer under way, which would otherwise record its binding over this one.
     */
    public ActivationResult activate(UserAccount user, CustomBinding binding) {
        return locks.call(user.getId(), () -> activate(user, binding, () -> activations.record(user, binding)));
    }

    /** {@link #activate} for the scheduler: recorded as coming from {@code occurrence} of the slot. */
    public ActivationResult activateScheduled(UserAccount user, CustomBinding binding, UUID scheduleId,
                                              Occurrence occurrence) {
        return locks.call(user.getId(), () -> activate(user, binding,
                () -> activations.recordScheduled(user, binding, scheduleId, occurrence)));
    }

    private ActivationResult activate(UserAccount user, CustomBinding binding, Runnable record) {
        requireEnabled(user);
        if (binding.getUser() == null || !user.getId().equals(binding.getUser().getId())) {
            throw notFound();
        }
        ActivationResult result = applyToTwitch(user, binding);
        if (result != ActivationResult.APPLIED) {
            log.info("Custom binding {} not activated for user {}: {}", binding.getId(), user.getId(), result);
            return result;
        }
        record.run();
        log.debug("Custom binding {} activated for user {}", binding.getId(), user.getId());
        return result;
    }

    /**
     * {@link #activate(UserAccount, CustomBinding)} on the streamer's binding with that id or name (see
     * {@link #resolve}), or empty when there is none.
     */
    public Optional<ActivationResult> activateByIdOrName(UserAccount user, String idOrName) {
        return resolve(user, idOrName).map(binding -> activate(user, binding));
    }

    /** Ends the active binding, if any, as if the game open now had just been detected. */
    public void deactivate(UserAccount user) {
        requireEnabled(user);
        locks.run(user.getId(), () -> {
            if (activations.active(user).isPresent()) {
                doDeactivate(user, true);
            }
        });
    }

    /**
     * Ends the active binding when the schedule put it there, without refusing its occurrence; a manual activation
     * is left alone.
     */
    public void endScheduled(UserAccount user) {
        requireEnabled(user);
        locks.run(user.getId(), () -> {
            if (activations.active(user)
                    .filter(activation -> activation.getOrigin() == CustomBindingActivation.Origin.SCHEDULED)
                    .isPresent()) {
                doDeactivate(user, false);
            }
        });
    }

    /** The active custom binding; none while the streamer is outside the experiment. */
    public Optional<CustomBindingActivation> active(UserAccount user) {
        return activations.active(user);
    }

    private void doDeactivate(UserAccount user, boolean refuse) {
        if (refuse) {
            activations.clear(user);
        } else {
            activations.clearWithoutRefusal(user);
        }
        Optional<DetectedGame> open = gameStateService.getLastKnownGame(user);
        if (streamStateService.isLive(user)) {
            if (open.isPresent()) {
                gameEventListener.applyDetectedGame(user, open.get()).orThrow();
            } else {
                categoryChain.apply(user, new NoGameAfterCustomBinding()).orThrow();
            }
            return;
        }
        // Offline, a detection only stores the game pending; the channel gets the end-of-stream choice
        open.ifPresent(game -> gameEventListener.applyDetectedGame(user, game).orThrow());
        categoryChain.apply(user, new StreamEnded()).orThrow();
    }

    /** {@code binding} sent to Twitch through the category chain, which checks the bot's state first. */
    private ActivationResult applyToTwitch(UserAccount user, CustomBinding binding) {
        CategoryOutcome outcome = categoryChain.apply(user, new CustomBindingTriggered(binding)).orThrow();
        return switch (outcome.status()) {
            // a dry run counts as applied: the rest of Catapult goes on as if Twitch had taken it
            case APPLIED, DRY_RUN -> ActivationResult.APPLIED;
            // Only the bot's state skips a custom binding's update (the chain's BOT_INACTIVE, or it changed since)
            case SKIPPED -> ActivationResult.BOT_DISABLED;
            case FAILED -> twitchUnusable(user) ? ActivationResult.TWITCH_UNAVAILABLE : ActivationResult.FAILED;
        };
    }

    /** After a failed update: whether the cause is the Twitch link (no token, or one refused, which pauses the bot). */
    private boolean twitchUnusable(UserAccount user) {
        return oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.TWITCH).isEmpty()
                || userAccountRepository.findById(user.getId()).map(account -> !account.isBotEnabled()).orElse(true);
    }

    private void requireEnabled(UserAccount user) {
        if (!enabled(user)) {
            throw new ApiProblem(ErrorCode.FEATURE_DISABLED, "Feature not enabled");
        }
    }

    private CustomBinding existing(UserAccount user, UUID id) {
        return bindings.findByIdAndUser(id, user).orElseThrow(CustomBindingService::notFound);
    }

    private CustomBinding save(CustomBinding binding) {
        try {
            return bindings.save(binding);
        } catch (DataIntegrityViolationException e) {
            // Two saves of the same name at once: the (user_id, lower(name)) index rejects the second
            if (isUniqueNameViolation(e)) throw nameTaken();
            throw e;
        }
    }

    static boolean isUniqueNameViolation(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && violation.getConstraintName() != null
                    && violation.getConstraintName().toLowerCase(Locale.ROOT).contains(UNIQUE_NAME_CONSTRAINT)) {
                return true;
            }
            if (cause.getMessage() != null
                    && cause.getMessage().toLowerCase(Locale.ROOT).contains(UNIQUE_NAME_CONSTRAINT)) {
                return true;
            }
        }
        return false;
    }

    private static CustomBinding fill(CustomBinding binding, String name, CustomBindingRequest request,
                                      Supplier<TemplateScope> titleScope) {
        binding.setName(name);
        binding.setTwitchGameId(request.twitchGameId().trim());
        binding.setTwitchGameName(request.twitchGameName().trim());
        binding.setUninterruptible(request.uninterruptible());
        if (request.title() != null) binding.setTitle(validTitle(request.title(), titleScope.get()));
        binding.getCcls().clear();
        binding.getCcls().addAll(cleaned(request.ccls()));
        Set<String> tws = cleaned(request.tws());
        if (tws.stream().anyMatch(tw -> tw.length() > MAX_TW_LENGTH)) {
            throw new ApiProblem(ErrorCode.INVALID,
                    "Tags are at most " + MAX_TW_LENGTH + " characters");
        }
        binding.getTws().clear();
        binding.getTws().addAll(tws);
        return binding;
    }

    private static String validName(CustomBindingRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new ApiProblem(ErrorCode.INVALID,
                    "Name must be 1 to " + MAX_NAME_LENGTH + " characters");
        }
        return name;
    }

    /**
     * Trimmed, null when blank (the channel-wide title); too long a title ({@link StreamTitleService#problem}) is
     * refused, and one {@code titleScope} refuses (a {@link fr.enimaloc.catapult.api.error.TemplateInvalidException}).
     */
    private static String validTitle(String title, TemplateScope titleScope) {
        String problem = StreamTitleService.problem(title, titleScope);
        if (problem != null) throw new ApiProblem(ErrorCode.INVALID, problem);
        String trimmed = title.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static void validCategory(CustomBindingRequest request) {
        if (request.twitchGameId() == null || request.twitchGameId().isBlank()
                || request.twitchGameName() == null || request.twitchGameName().isBlank()) {
            throw new ApiProblem(ErrorCode.INVALID, "A Twitch category is required");
        }
    }

    private static Set<String> cleaned(Set<String> values) {
        Set<String> out = new LinkedHashSet<>();
        if (values == null) return out;
        for (String value : values) {
            if (value != null && !value.isBlank()) out.add(value.trim());
        }
        return out;
    }

    private static Optional<UUID> parseUuid(String value) {
        try {
            return Optional.of(UUID.fromString(value));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static ApiProblem nameTaken() {
        return new ApiProblem(ErrorCode.NAME_TAKEN, "A custom binding already has that name");
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown custom binding");
    }
}
