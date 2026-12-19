package fr.enimaloc.catapult.service.title;

import fr.enimaloc.catapult.api.error.TemplateInvalidException;
import fr.enimaloc.catapult.common.template.Template;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateProblem;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.binding.CustomBinding;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.title.StreamTitleState;
import fr.enimaloc.catapult.repository.title.StreamTitleStateRepository;
import fr.enimaloc.catapult.service.category.CategoryChain;
import fr.enimaloc.catapult.service.drops.DropCampaign;
import fr.enimaloc.catapult.service.drops.DropsCatalog;
import fr.enimaloc.catapult.service.drops.DropsGate;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import fr.enimaloc.catapult.service.gueststar.GuestStarConsent;
import fr.enimaloc.catapult.service.gueststar.GuestStarRoster;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The stream title sent with a category, behind experiment {@value #EXPERIMENT_KEY}: the binding's own title (a
 * game's, a custom binding's, a fallback's), else the channel-wide template. A template is written in the shared
 * template language ({@link Template}) with the title's names ({@link TemplateCatalog#TITLE}): {@code {{GAME}}}
 * (or {@code {{GAME_NAME}}}) the game detected (a custom binding's name, nothing without a game), {@code {{CATEGORY}}}
 * the Twitch category's name, {@code {{TITLE}}} the title the stream has just before the change,
 * {@code {{ORIGINAL_TITLE}}} the one the streamer set themselves, before Catapult changed it, {@code {{GUEST_STARS}}}
 * the Guest Star guests on air (experiment {@value #GUEST_STARS_KEY}). A text is checked when it is saved, against
 * what the member's experiments offer ({@link #titleScope}); a text saved before is rendered as it is, a name it
 * doesn't know staying as typed. Nothing while the streamer hasn't turned it on, so their title is left alone.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StreamTitleService {

    public static final String EXPERIMENT_KEY = "stream.title";
    /** Conditions ({@code {{COND ? [[…]] : [[…]]}}}) in the titles, within {@value #EXPERIMENT_KEY}. */
    public static final String CONDITIONS_KEY = "stream.title.conditions";
    /** The title's preview under its fields, within {@value #EXPERIMENT_KEY}. */
    public static final String PREVIEW_KEY = "stream.title.preview";
    /** The Guest Star guests ({@code {{GUEST_STARS}}}, {@code HAS_GUEST_STARS}) in the titles, within {@value #EXPERIMENT_KEY}. */
    public static final String GUEST_STARS_KEY = "stream.title.guest_stars";
    /** Twitch refuses a longer title. */
    public static final int MAX_LENGTH = TitleTemplate.MAX_LENGTH;


    private static final java.time.format.DateTimeFormatter DROP_END =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM").withZone(java.time.ZoneId.of("Europe/Paris"));

    private final ExperimentService experimentService;
    private final StreamTitleStateRepository stateRepository;
    private final DropsGate dropsGate;
    private final DropsCatalog dropsCatalog;
    private final GuestStarRoster guestStarRoster;
    private final GuestStarConsent guestStarConsent;

    /**
     * A title to send, with the one the stream had before ({@code before}, empty when it couldn't be read), what
     * {@link #sent} remembers once Twitch took it.
     */
    public record PlannedTitle(String title, Optional<String> before) {}

    /**
     * A title as rendered: what it was rendered from, frozen ({@code {{TITLE}}} included), so that the guests can be
     * swapped in it alone. In memory: a restart forgets it, the next title sent remembers it again.
     */
    private record LastRender(String title, String template, TitleContext context, boolean conditions) {}

    /** The title each channel is about to send, until {@link #sent} tells Twitch took it. */
    private final Map<UUID, LastRender> plannedRenders = new ConcurrentHashMap<>();
    /** The last title each channel sent normally (a category change), what {@link #guestStarsRefresh} re-renders. */
    private final Map<UUID, LastRender> lastRenders = new ConcurrentHashMap<>();

    /** User-facing paths (settings page and save): may assign the channel to the experiment. */
    public boolean isAvailableFor(UserAccount user) {
        return experimentService.evaluateGate(user, EXPERIMENT_KEY);
    }

    /** Background paths (the channel update): read-only, never assigns. */
    public boolean isAvailableReadOnly(UserAccount user) {
        return experimentService.isRolledOut(user, EXPERIMENT_KEY);
    }

    /** Whether the titles sent for {@code user} read their conditions; read-only, never assigns. */
    public boolean conditionsAvailableReadOnly(UserAccount user) {
        return experimentService.isRolledOut(user, CONDITIONS_KEY);
    }

    /** Whether the titles {@code user} writes read their conditions, asked by the settings page: may assign the channel. */
    public boolean conditionsAvailableFor(UserAccount user) {
        return experimentService.evaluateGate(user, CONDITIONS_KEY);
    }

    /** Whether the titles sent for {@code user} show their Guest Star guests; read-only, never assigns. */
    public boolean guestStarsAvailableReadOnly(UserAccount user) {
        return experimentService.isRolledOut(user, GUEST_STARS_KEY);
    }

    /**
     * Whether the titles sent for {@code user} show their guests now: in {@value #GUEST_STARS_KEY} and the consent
     * still in the token (a token from before the Twitch login asked it has none, the subscriptions not made).
     */
    private boolean followsGuestStars(UserAccount user) {
        return guestStarsAvailableReadOnly(user) && guestStarConsent.hasScope(user);
    }

    /** Whether the settings page offers {@code user} the Guest Star guests in the titles: may assign the channel. */
    public boolean guestStarsAvailableFor(UserAccount user) {
        return experimentService.evaluateGate(user, GUEST_STARS_KEY);
    }

    /** Whether the settings page offers {@code user} the title's preview: may assign the channel. */
    public boolean previewAvailableFor(UserAccount user) {
        return experimentService.evaluateGate(user, PREVIEW_KEY);
    }

    /**
     * The title to send with {@code binding}'s category, empty when none is to be sent. {@code labelSent}: a content
     * label goes out with it ({@code IS_MATURE}). {@code currentTitle} (the stream's title on Twitch) is read once
     * whenever a title is to be sent: it tells a title changed by hand.
     */
    public Optional<PlannedTitle> titleFor(UserAccount user, UserSettings settings, GameBinding binding,
                                           boolean labelSent, Supplier<Optional<String>> currentTitle) {
        if (!sendsTitles(user, settings)) return Optional.empty();
        String template = hasText(binding.getTitle()) ? binding.getTitle() : settings.getTitleTemplate();
        return plan(user, template, before -> context(user, settings, binding, false, labelSent, before), currentTitle);
    }

    /** The title to send with the "no game" category (its own, else the channel-wide one), no game being played. */
    public Optional<PlannedTitle> titleForNoGame(UserAccount user, UserSettings settings, boolean labelSent,
                                                 Supplier<Optional<String>> currentTitle) {
        if (!sendsTitles(user, settings)) return Optional.empty();
        String template = hasText(settings.getNoGameTitle()) ? settings.getNoGameTitle() : settings.getTitleTemplate();
        return plan(user, template, before -> context(user, settings, null, true, labelSent, before), currentTitle);
    }

    /**
     * What a title is rendered with for {@code binding} ({@code noGame}: the "no game" reset, without a binding):
     * its game and category, the title {@code before} it and the streamer's own, and its conditions — the drops ones
     * only while the channel is in both {@value DropsGate#EXPERIMENT_KEY} and {@value #CONDITIONS_KEY}, its Guest Star
     * guests only in {@value #GUEST_STARS_KEY}.
     */
    TitleContext context(UserAccount user, UserSettings settings, GameBinding binding, boolean noGame,
                         boolean labelSent, Optional<String> before) {
        String source = binding == null ? null : binding.getSourceName();
        boolean isNoGame = noGame || CategoryChain.NO_GAME_FALLBACK_SOURCE.equals(source);
        String game = binding == null ? "" : binding.getGameName() != null ? binding.getGameName() : source;
        String category = binding == null ? settings.getNoGameTwitchGameName() : binding.getTwitchGameName();
        String categoryId = binding == null ? settings.getNoGameTwitchGameId() : binding.getTwitchGameId();

        Map<String, Boolean> conditions = new HashMap<>();
        conditions.put("IS_NO_GAME", isNoGame);
        conditions.put("HAS_GAME", !isNoGame && hasText(game));
        conditions.put("IS_CUSTOM", source != null && source.startsWith(CustomBinding.SOURCE_NAME_PREFIX));
        conditions.put("IS_INCOMPLETE", CategoryChain.INCOMPLETE_FALLBACK_SOURCE.equals(source));
        conditions.put("HAS_TW", binding != null && settings.isTwFeatureEnabled() && binding.isTwEnabled()
                && !binding.getTws().isEmpty());
        conditions.put("IS_MATURE", labelSent);

        DropCampaign drop = null;
        if (conditionsAvailableReadOnly(user) && dropsGate.isAvailableReadOnly(user)) {
            drop = dropsCatalog.runningFor(user.getTwitchId(), categoryId).stream().findFirst().orElse(null);
        }
        conditions.put("DROP_ENABLED", drop != null);

        Optional<String> original = before.map(current -> stateRepository.findById(user.getId())
                // Still the title Catapult sent last: the streamer's own is the one remembered
                .filter(state -> current.equals(state.getLastSentTitle()) && state.getOriginalTitle() != null)
                .map(StreamTitleState::getOriginalTitle)
                .orElse(current));
        boolean guests = followsGuestStars(user);
        String guestStars = guests ? guestStarRoster.names(user.getId()).orElse(null) : null;
        String mentions = guests ? guestStarRoster.mentions(user.getId()).orElse(null) : null;
        return new TitleContext(game, category, () -> before, () -> original, conditions,
                drop == null ? null : drop.name(), drop == null ? null : DROP_END.format(drop.endAt()))
                .withGuestStars(guestStars, mentions);
    }

    /**
     * Twitch took {@code planned}: it is the last title Catapult sent, and the one found before it, when it isn't the
     * last one Catapult sent, the streamer's own. A failure here is only logged: the title is on Twitch already.
     */
    public void sent(UserAccount user, PlannedTitle planned) {
        LastRender render = plannedRenders.remove(user.getId());
        if (render != null && render.title().equals(planned.title())) {
            lastRenders.put(user.getId(), render);
        }
        try {
            StreamTitleState state = stateRepository.findById(user.getId())
                    .orElseGet(() -> new StreamTitleState(user.getId()));
            planned.before()
                    .filter(before -> !before.equals(state.getLastSentTitle()))
                    .ifPresent(state::setOriginalTitle);
            state.setLastSentTitle(planned.title());
            stateRepository.save(state);
        } catch (RuntimeException e) {
            log.warn("Could not remember the title sent for user {}: {}", user.getId(), e.getMessage());
        }
    }

    private Optional<PlannedTitle> plan(UserAccount user, String template,
                                        java.util.function.Function<Optional<String>, TitleContext> context,
                                        Supplier<Optional<String>> currentTitle) {
        if (!hasText(template)) return Optional.empty();
        Optional<String> before = currentTitle.get();
        TitleContext rendered = context.apply(before);
        boolean conditions = conditionsAvailableReadOnly(user);
        Optional<String> title = TitleTemplate.render(template, rendered, conditions);
        title.ifPresentOrElse(
                t -> plannedRenders.put(user.getId(), new LastRender(t, template, rendered, conditions)),
                () -> plannedRenders.remove(user.getId()));
        return title.map(t -> new PlannedTitle(t, before));
    }

    /**
     * The last title sent normally rendered again with the guests on air now, nothing else changed (its
     * {@code {{TITLE}}}, drops and category as they were); empty without such a title (never sent since the start) or
     * outside {@value #GUEST_STARS_KEY}.
     */
    public Optional<String> guestStarsRefresh(UserAccount user) {
        LastRender last = lastRenders.get(user.getId());
        if (last == null || !isAvailableReadOnly(user) || !followsGuestStars(user)) return Optional.empty();
        String guests = guestStarRoster.names(user.getId()).orElse(null);
        String mentions = guestStarRoster.mentions(user.getId()).orElse(null);
        return TitleTemplate.render(last.template(), last.context().withGuestStars(guests, mentions),
                last.conditions());
    }

    /** The last title Catapult sent the channel, as remembered. */
    public Optional<String> lastSentTitle(UserAccount user) {
        return stateRepository.findById(user.getId()).map(StreamTitleState::getLastSentTitle);
    }

    /**
     * Twitch took {@code title}, the guests' refresh: it is the last title Catapult sent; the streamer's own is left as
     * it was. A failure here is only logged: the title is on Twitch already.
     */
    public void sentRefresh(UserAccount user, String title) {
        try {
            StreamTitleState state = stateRepository.findById(user.getId())
                    .orElseGet(() -> new StreamTitleState(user.getId()));
            state.setLastSentTitle(title);
            stateRepository.save(state);
        } catch (RuntimeException e) {
            log.warn("Could not remember the title sent for user {}: {}", user.getId(), e.getMessage());
        }
    }

    /**
     * {@code template} with its variables replaced, trimmed and cut to Twitch's limit; empty when blank, or when it
     * uses a title that couldn't be read (better left alone than half-rewritten).
     */
    public static Optional<String> render(String template, String gameName, String categoryName,
                                          Optional<String> title, Optional<String> originalTitle) {
        return TitleTemplate.render(template, new TitleContext(gameName, categoryName, () -> title,
                () -> originalTitle, java.util.Map.of(), null, null), false);
    }

    /**
     * What a title {@code user} writes may use: the title's variables and conditions their experiments open, the
     * conditions themselves only with {@value #CONDITIONS_KEY} ({@link #conditionsAvailableFor}), the drops only with
     * the conditions, as the titles have always read them. Asked by the saves: may assign the channel.
     */
    public TemplateScope titleScope(UserAccount user) {
        return titleScope(conditionsAvailableFor(user), () -> dropsGate.isAvailableFor(user),
                guestStarsAvailableFor(user));
    }

    /** {@link #titleScope} read-only, never assigning: for a read-only path (the preview). */
    public TemplateScope titleScopeReadOnly(UserAccount user) {
        return titleScope(conditionsAvailableReadOnly(user), () -> dropsGate.isAvailableReadOnly(user),
                guestStarsAvailableReadOnly(user));
    }

    private static TemplateScope titleScope(boolean conditions, BooleanSupplier drops,
                                            boolean guestStars) {
        Set<String> open = new HashSet<>();
        if (conditions) {
            open.add(TemplateCatalog.TITLE_CONDITIONS_EXPERIMENT);
            if (drops.getAsBoolean()) open.add(TemplateCatalog.DROPS_EXPERIMENT);
        }
        if (guestStars) open.add(TemplateCatalog.GUEST_STARS_EXPERIMENT);
        return TemplateCatalog.title(open);
    }

    /**
     * A title or template as typed: trimmed, null when blank; a {@link TemplateInvalidException} when its language
     * is refused in {@code scope}, a 400 when it is too long ({@link #problem}).
     */
    public static String cleaned(String typed, TemplateScope scope) {
        if (!hasText(typed)) return null;
        String problem = problem(typed, scope);
        if (problem != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, problem);
        return typed.strip();
    }

    /**
     * Why a title or template as typed can't be kept for its length, or null: more than
     * {@value TitleTemplate#MAX_TEMPLATE_LENGTH} characters as typed (trimmed), or more than {@value #MAX_LENGTH} of
     * its own ({@link TitleTemplate#literalLength}). Between the two, its language is checked in {@code scope}: a
     * {@link TemplateInvalidException} for what it refuses, placed in {@code typed} as it is (untrimmed).
     */
    public static String problem(String typed, TemplateScope scope) {
        String title = typed.strip();
        if (title.codePointCount(0, title.length()) > TitleTemplate.MAX_TEMPLATE_LENGTH) {
            return "A title is at most " + TitleTemplate.MAX_TEMPLATE_LENGTH + " characters as typed";
        }
        List<TemplateProblem> problems = Template.check(typed, scope);
        if (!problems.isEmpty()) throw TemplateInvalidException.of(problems);
        if (TitleTemplate.literalLength(title) > MAX_LENGTH) {
            return "A title is at most " + MAX_LENGTH + " characters, its variables left out";
        }
        return null;
    }

    private boolean sendsTitles(UserAccount user, UserSettings settings) {
        return settings != null && settings.isTitleFeatureEnabled() && isAvailableReadOnly(user);
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
