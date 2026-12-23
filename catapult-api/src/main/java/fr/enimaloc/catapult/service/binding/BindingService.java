package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.service.debug.DebugContext;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.ExtensionSlotSetting;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GameMapping;
import fr.enimaloc.catapult.domain.igdb.IgdbGameDetails;
import fr.enimaloc.catapult.event.TwsMissedSteamEvent;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import fr.enimaloc.catapult.service.category.CategoryChain;
import fr.enimaloc.catapult.service.category.CategoryTrigger.BindingEdited;
import fr.enimaloc.catapult.service.category.ExtensionLayoutApplier;
import fr.enimaloc.catapult.service.igdb.IgdbGameDetailsService;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import fr.enimaloc.catapult.service.tw.TwResolverService;
import fr.enimaloc.catapult.service.twitch.TwitchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

@Slf4j
@Service
@RequiredArgsConstructor
public class BindingService {

    private final GameBindingRepository gameBindingRepository;
    private final IgdbService igdbService;
    private final IgdbGameDetailsService igdbGameDetailsService;
    private final TwitchService twitchService;
    private final TwResolverService twResolverService;
    private final GameMappingRepository gameMappingRepository;
    private final GameBindingLookup gameBindingLookup;
    private final CategoryChain categoryChain;
    private final ExtensionLayoutApplier extensionLayoutApplier;
    /** Tells a binding whose Steam signals were missed (the store rate limited). */
    private final ApplicationEventPublisher events;
    /** Tells the streamer of a detected game an admin advises making private on Steam. */
    private final SteamPrivateAdviceService steamPrivateAdvice;

    /**
     * Applies {@code change} to the user's binding (if it exists), saves it, and applies it when it is the game
     * currently being played, as a detection would (sent when live, kept pending offline, the ignored / incomplete
     * fallback) — unless a custom binding is active: then it is only saved, and applies when that binding is
     * deactivated.
     */
    private void editBinding(UserAccount user, UUID bindingId, Consumer<GameBinding> change) {
        gameBindingRepository.findByIdAndUser(bindingId, user).ifPresent(binding -> {
            change.accept(binding);
            gameBindingRepository.save(binding);
            // Recorded in the channel's debug log, whoever edits it (a moderator, an admin, a Twitchat action)
            DebugContext.runAs(user.getId(), () -> categoryChain.apply(user, new BindingEdited(binding)).orThrow());
        });
    }

    /** The TWs suggested for a game from its IGDB descriptors, Steam signals (Steam games only) and name. */
    private Set<String> suggestTws(String igdbId, DetectedGame game) {
        return twResolverService.suggest(twInput(igdbId, game));
    }

    private TwResolverService.SuggestInput twInput(String igdbId, DetectedGame game) {
        Set<Long> descriptorIds = igdbService.fetchDescriptorIds(igdbId);
        String steamAppId = game.getSourceType() == GameBinding.SourceType.STEAM ? game.getSourceId() : null;
        return new TwResolverService.SuggestInput(igdbId, descriptorIds, steamAppId, game.getSourceName());
    }

    private static DetectedGame detectedOf(GameBinding binding) {
        return new DetectedGame(binding.getSourceId(), binding.getSourceType(), binding.getSourceName());
    }

    @Transactional
    public GameBinding resolveOrCreate(UserAccount user, DetectedGame detectedGame) {
        Optional<GameBinding> existing = gameBindingRepository.findByUserAndSourceIdAndSourceType(
                user, detectedGame.getSourceId(), detectedGame.getSourceType()
        );

        if (existing.isPresent() && existing.get().getStatus() == GameBinding.Status.INCOMPLETE) {
            existing = existing.map(binding -> updateWithIgdbResolution(user, detectedGame, binding));
        }

        GameBinding binding = existing.orElseGet(() -> createWithIgdbResolution(user, detectedGame));
        steamPrivateAdvice.onDetected(binding);
        return binding;
    }

    @Transactional
    public void refreshIncompleteBindings() {
        List<GameBinding> incomplete = gameBindingRepository.findAllByStatusAndIgnoredFalse(GameBinding.Status.INCOMPLETE);
        if (incomplete.isEmpty()) {
            log.info("No INCOMPLETE bindings to refresh");
            return;
        }
        log.info("Refreshing {} INCOMPLETE binding(s)", incomplete.size());
        int resolved = 0;
        for (GameBinding binding : incomplete) {
            GameBinding updated = DebugContext.callAs(binding.getUser().getId(), () -> {
                CategoryKey before = CategoryKey.of(binding);
                GameBinding refreshed = updateWithIgdbResolution(binding.getUser(), detectedOf(binding), binding);
                if (!before.equals(CategoryKey.of(refreshed))) {
                    // One channel's failure (deciding or on Twitch) must not stop the refresh of the others
                    RuntimeException failure;
                    try {
                        failure = categoryChain.apply(refreshed.getUser(), new BindingEdited(refreshed)).error();
                    } catch (RuntimeException e) {
                        failure = e;
                    }
                    if (failure != null) {
                        log.warn("Refreshed binding {} could not be applied for user {}: {}", refreshed.getId(),
                                refreshed.getUser().getId(), failure.getMessage());
                    }
                }
                return refreshed;
            });
            if (updated.getStatus() != GameBinding.Status.INCOMPLETE) resolved++;
        }
        log.info("INCOMPLETE binding refresh complete: {}/{} resolved", resolved, incomplete.size());
    }

    private GameBinding createWithIgdbResolution(UserAccount user, DetectedGame detectedGame) {
        GameBinding binding = new GameBinding();
        binding.setUser(user);
        binding.setSourceId(detectedGame.getSourceId());
        binding.setSourceType(detectedGame.getSourceType());
        binding.setSourceName(detectedGame.getSourceName());

        // A game an admin mapping ignores by default comes in ignored
        binding.setIgnored(mappingOf(detectedGame).map(GameMapping::isIgnoredByDefault).orElse(false));

        log.info("Creating binding for user {}  — game '{}'", user.getId(), detectedGame.getSourceName());
        return updateWithIgdbResolution(user, detectedGame, binding);
    }

    /** The admin game mapping of a detected game, if any (none without a source ID). */
    private Optional<GameMapping> mappingOf(DetectedGame detectedGame) {
        return detectedGame.getSourceId() != null
                ? gameMappingRepository.findBySourceTypeAndSourceId(
                        detectedGame.getSourceType(), detectedGame.getSourceId())
                : Optional.empty();
    }

    /**
     * Resolves the binding's category and saves it: from the admin game mapping of its game when it sets one
     * (MAPPED), else from IGDB (AUTO, or INCOMPLETE when IGDB finds no Twitch category).
     */
    private GameBinding updateWithIgdbResolution(UserAccount user, DetectedGame detectedGame, GameBinding binding) {
        Optional<GameMapping> mapping = mappingOf(detectedGame).filter(GameMapping::hasCategory);
        if (mapping.isPresent()) {
            applyMapping(binding, mapping.get());
            log.info("Binding updated as MAPPED for user {} — game '{}' mapped by an admin to '{}' (twitchId={})",
                    user.getId(), detectedGame.getSourceName(), binding.getTwitchGameName(), binding.getTwitchGameId());
            return missedSteam(gameBindingRepository.save(binding), mapping.get().isTwsOverridden());
        }
        return missedSteam(updateWithoutMapping(user, detectedGame, binding), false);
    }

    /**
     * A Steam game's binding just resolved while the Steam store is rate limited: its TWs (when the detection chose
     * them: not the streamer's, nor an admin's) miss Steam's signals, and are resolved again once it may be called.
     */
    private GameBinding missedSteam(GameBinding saved, boolean adminTws) {
        if (adminTws || saved.isTwOverride()
                || saved.getSourceType() != GameBinding.SourceType.STEAM || saved.getId() == null) {
            return saved;
        }
        twResolverService.steamRateLimitedUntil()
                .ifPresent(until -> events.publishEvent(new TwsMissedSteamEvent(saved.getId(), until)));
        return saved;
    }

    /**
     * Resolves again the TWs of a binding whose Steam signals were missed (the store rate limited), when the detection
     * still chooses them; saved when they changed. Still limited, it is told again for later.
     *
     * @return the binding when its TWs changed, to push to its dashboard
     */
    @Transactional
    public Optional<GameBinding> retryTwsAfterSteamLimit(UUID bindingId) {
        Optional<GameBinding> found = gameBindingRepository.findById(bindingId);
        if (found.isEmpty()) return Optional.empty();
        GameBinding binding = found.get();
        boolean adminTws = binding.getStatus() == GameBinding.Status.MAPPED && binding.getSourceId() != null
                && gameMappingRepository.findBySourceTypeAndSourceId(binding.getSourceType(), binding.getSourceId())
                        .map(GameMapping::isTwsOverridden).orElse(false);
        if (binding.isTwOverride() || adminTws || binding.getStatus() == GameBinding.Status.MANUAL) {
            return Optional.empty();
        }
        Optional<String> igdbId = igdbService.resolveIgdbIdForBinding(binding);
        if (igdbId.isEmpty()) return Optional.empty();
        TwResolverService.Suggestion suggestion = twResolverService.suggestReporting(twInput(igdbId.get(), detectedOf(binding)));
        if (suggestion.steamLimitedUntil().isPresent()) {
            events.publishEvent(new TwsMissedSteamEvent(bindingId, suggestion.steamLimitedUntil().get()));
            return Optional.empty();
        }
        if (binding.getTws().equals(suggestion.tws())) return Optional.empty();
        binding.getTws().clear();
        binding.getTws().addAll(suggestion.tws());
        log.info("[TW] binding {} resolved again after the Steam store's rate limit: {}", bindingId, suggestion.tws());
        return Optional.of(gameBindingRepository.save(binding));
    }

    /**
     * Applies an admin game mapping to a binding of its game, without saving it: MAPPED, the mapping's category,
     * the admin's CCLs/TWs when the mapping replaces them (else IGDB's), the streamer's TWs when pinned
     * ({@code twOverride}). The streamer's toggles (ignored, cclEnabled, twEnabled) stay as they are.
     *
     * @return whether the binding changed; always false for a MANUAL binding, which is never touched.
     */
    public boolean applyMapping(GameBinding binding, GameMapping mapping) {
        if (binding.getStatus() == GameBinding.Status.MANUAL) return false;
        boolean keepsTws = binding.isTwOverride() || mapping.isTwsOverridden();
        return applyMapping(binding, mapping,
                igdbSuggestions(detectedOf(binding), !mapping.isCclsOverridden(), !keepsTws));
    }

    /** IGDB's CCLs and TWs for a game, resolved once for all its bindings (empty when IGDB does not know it). */
    public record MappingSuggestions(Set<String> ccls, Set<String> tws) {
        public static final MappingSuggestions NONE = new MappingSuggestions(Set.of(), Set.of());
    }

    /**
     * IGDB's CCL and/or TW suggestions for a detected game (by its app ID, else its name when given), for
     * {@link #applyMapping(GameBinding, GameMapping, MappingSuggestions)}: resolved before the transaction that
     * applies a mapping to all the game's bindings, so their rows are not locked during IGDB calls. Looks IGDB up
     * only when one of them is wanted; the unwanted one is empty.
     */
    public MappingSuggestions igdbSuggestions(DetectedGame game, boolean ccls, boolean tws) {
        if (!ccls && !tws) return MappingSuggestions.NONE;
        return igdbSuggestions(resolveViaIgdb(game).map(IgdbService.IgdbGame::id), game, ccls, tws);
    }

    /**
     * {@link #igdbSuggestions(DetectedGame, boolean, boolean)} with the game's stored mapping left aside
     * ({@link IgdbService#resolveUnmapped}): for a write whose mapping names no IGDB game while its stored row, not
     * updated yet, may still name the old one. None for Battle.net.
     */
    public MappingSuggestions igdbSuggestionsUnmapped(DetectedGame game, boolean ccls, boolean tws) {
        if (!ccls && !tws) return MappingSuggestions.NONE;
        return igdbSuggestions(resolveUnmappedViaIgdb(game).map(IgdbService.IgdbGame::id), game, ccls, tws);
    }

    /**
     * {@link #igdbSuggestions(DetectedGame, boolean, boolean)} for the IGDB game the mapping itself names, not the
     * one already saved (a write resolves its suggestions before the mapping is stored).
     */
    public MappingSuggestions igdbSuggestions(String igdbGameId, DetectedGame game, boolean ccls, boolean tws) {
        if (!ccls && !tws) return MappingSuggestions.NONE;
        return igdbSuggestions(Optional.of(igdbGameId), game, ccls, tws);
    }

    private MappingSuggestions igdbSuggestions(Optional<String> igdbId, DetectedGame game, boolean ccls, boolean tws) {
        return new MappingSuggestions(
                ccls ? igdbId.map(igdbService::suggestCcls).orElse(Set.of()) : Set.of(),
                tws ? igdbId.map(id -> suggestTws(id, game)).orElse(Set.of()) : Set.of());
    }

    /**
     * {@link #applyMapping(GameBinding, GameMapping)} with IGDB's suggestions already resolved: they serve the CCLs
     * and TWs the mapping does not replace (and the TWs the streamer did not pin). Does not save.
     *
     * @return whether the binding changed; always false for a MANUAL binding, which is never touched.
     */
    public boolean applyMapping(GameBinding binding, GameMapping mapping, MappingSuggestions suggestions) {
        if (binding.getStatus() == GameBinding.Status.MANUAL || !mapping.hasCategory()) return false;

        Set<String> ccls = mapping.isCclsOverridden() ? Set.copyOf(mapping.getCcls()) : suggestions.ccls();
        Set<String> tws = binding.isTwOverride() ? Set.copyOf(binding.getTws())
                : mapping.isTwsOverridden() ? Set.copyOf(mapping.getTws())
                : suggestions.tws();

        boolean changed = binding.getStatus() != GameBinding.Status.MAPPED
                || !Objects.equals(binding.getTwitchGameId(), mapping.getTwitchGameId())
                || !Objects.equals(binding.getTwitchGameName(), mapping.getTwitchGameName())
                || !binding.getCcls().equals(ccls)
                || !binding.getTws().equals(tws);

        binding.setStatus(GameBinding.Status.MAPPED);
        binding.setTwitchGameId(mapping.getTwitchGameId());
        binding.setTwitchGameName(mapping.getTwitchGameName());
        binding.getCcls().clear();
        binding.getCcls().addAll(ccls);
        binding.getTws().clear();
        binding.getTws().addAll(tws);
        return changed;
    }

    /**
     * Sets whether the binding is ignored as an admin mapping says, without saving it — unless it is MANUAL or its
     * streamer chose ({@code ignoredOverride}).
     *
     * @return whether the binding changed
     */
    public boolean applyMappingIgnore(GameBinding binding, boolean ignored) {
        if (binding.getStatus() == GameBinding.Status.MANUAL || binding.isIgnoredOverride()
                || binding.isIgnored() == ignored) return false;
        binding.setIgnored(ignored);
        return true;
    }

    /** Resolves and saves the binding from IGDB alone, its game's mapping ignored — for a deleted mapping. */
    @Transactional
    public GameBinding resolveWithoutMapping(GameBinding binding) {
        return updateWithoutMapping(binding.getUser(), detectedOf(binding), binding);
    }

    /**
     * {@link #resolveWithoutMapping} without the IGDB game of the stored mapping either
     * ({@link IgdbService#resolveUnmapped}): for the bindings of a game its mapping is no longer about.
     */
    @Transactional
    public GameBinding resolveUnmapped(GameBinding binding) {
        DetectedGame detectedGame = detectedOf(binding);
        return updateFromIgdb(binding.getUser(), detectedGame, binding, resolveUnmappedViaIgdb(detectedGame));
    }

    private GameBinding updateWithoutMapping(UserAccount user, DetectedGame detectedGame, GameBinding binding) {
        return updateFromIgdb(user, detectedGame, binding, resolveViaIgdb(detectedGame));
    }

    private GameBinding updateFromIgdb(UserAccount user, DetectedGame detectedGame, GameBinding binding,
                                       Optional<IgdbService.IgdbGame> igdbGame) {

        if (igdbGame.isPresent()) {
            String igdbId = igdbGame.get().id();
            // Null when the game comes from a mapping whose IGDB name is not known yet (IGDB unreachable)
            String gameName = igdbGame.get().name();
            String twitchId = twitchCategoryFor(igdbId, gameName, user).map(TwitchCategoryRef::id).orElse(null);
            binding.setTwitchGameId(twitchId);
            binding.setTwitchGameName(gameName);
            binding.setStatus(GameBinding.Status.AUTO);

            Set<String> ccls = igdbService.suggestCcls(igdbId);
            binding.getCcls().clear();
            binding.getCcls().addAll(ccls);

            if (!binding.isTwOverride()) {
                Set<String> tws = suggestTws(igdbId, detectedGame);
                log.debug("[TW] mapping for user {} game '{}' (igdb={}): {}",
                        user.getId(), detectedGame.getSourceName(), igdbId, tws);
                binding.getTws().clear();
                binding.getTws().addAll(tws);
            }

            if (twitchId == null) {
                binding.setStatus(GameBinding.Status.INCOMPLETE);
                log.info("Binding updated as INCOMPLETE for user {} — game '{}' found on IGDB, but no twitch id found",
                        user.getId(), detectedGame.getSourceName());
            } else log.info("Binding updated for user {} — game '{}' resolved to IGDB '{}' (twitchId={})",
                    user.getId(), detectedGame.getSourceName(), igdbGame.get().name(), twitchId);
        } else {
            binding.setStatus(GameBinding.Status.INCOMPLETE);
            log.info("Binding created as INCOMPLETE for user {} — game '{}' not found in IGDB",
                    user.getId(), detectedGame.getSourceName());
        }

        return gameBindingRepository.save(binding);
    }

    /** A Twitch category: its id and the name it is kept under (the IGDB game's). */
    public record TwitchCategoryRef(String id, String name) {}

    /**
     * The Twitch category of an IGDB game: the Twitch id of its details' website (numeric ones only), else its
     * external Twitch game, else a Twitch category search by {@code gameName} (skipped when null). The name is the
     * IGDB game's, as the bindings keep it.
     */
    public Optional<TwitchCategoryRef> twitchCategoryFor(String igdbId, String gameName, UserAccount actingUser) {
        return igdbGameDetailsService.getDetails(igdbId)
                .map(IgdbGameDetails::getWebsites)
                .map(websites -> websites.get("twitch"))
                // A category id (external_games' uid), not a Twitch website's URL kept under the same key
                .filter(BindingService::isTwitchCategoryId)
                .or(() -> igdbService.findTwitchGameId(igdbId))
                .or(() -> gameName == null ? Optional.empty() : twitchService.findCategoryIdByName(actingUser, gameName))
                .map(id -> new TwitchCategoryRef(id, gameName));
    }

    /** Twitch's category ids are numeric; anything else (a website URL) is refused as the PATCH's game_id. */
    static boolean isTwitchCategoryId(String id) {
        return !id.isEmpty() && id.chars().allMatch(c -> c >= '0' && c <= '9');
    }

    /** The detected game's IGDB game ({@link IgdbService#resolveDetected}); none without a platform id. */
    private Optional<IgdbService.IgdbGame> resolveViaIgdb(DetectedGame detectedGame) {
        return detectedGame.getSourceId() != null
                ? igdbService.resolveDetected(detectedGame.getSourceType(), detectedGame.getSourceId(),
                        detectedGame.getSourceName())
                : Optional.empty();
    }

    /** {@link #resolveViaIgdb} with the stored mapping left aside ({@link IgdbService#resolveUnmapped}). */
    private Optional<IgdbService.IgdbGame> resolveUnmappedViaIgdb(DetectedGame detectedGame) {
        return detectedGame.getSourceId() != null
                ? igdbService.resolveUnmapped(detectedGame.getSourceType(), detectedGame.getSourceId(),
                        detectedGame.getSourceName())
                : Optional.empty();
    }

    @Transactional
    public void updateBinding(UserAccount user, UUID bindingId, String twitchGameId,
                              String twitchGameName, Set<String> ccls, boolean ignored) {
        gameBindingRepository.findByIdAndUser(bindingId, user).ifPresent(binding ->
                updateBinding(user, bindingId, twitchGameId, twitchGameName, ccls, binding.getTws(), ignored)
        );
    }

    @Transactional
    public void updateBinding(UserAccount user, UUID bindingId, String twitchGameId,
                              String twitchGameName, Set<String> ccls, Set<String> tws, boolean ignored) {
        editBinding(user, bindingId, binding -> {
            binding.setTwitchGameId(twitchGameId);
            binding.setTwitchGameName(twitchGameName);
            binding.getCcls().clear();
            binding.getCcls().addAll(ccls);
            binding.getTws().clear();
            binding.getTws().addAll(tws);
            binding.setTwOverride(true);
            if (binding.isIgnored() != ignored) binding.setIgnoredOverride(true);
            binding.setIgnored(ignored);
            if (twitchGameId != null && !twitchGameId.isBlank()) {
                binding.setStatus(GameBinding.Status.MANUAL);
            }
        });
    }

    @Transactional
    public void setTwitchGame(UserAccount user, UUID bindingId, String twitchGameId, String twitchGameName) {
        editBinding(user, bindingId, binding -> {
            binding.setTwitchGameId(twitchGameId);
            binding.setTwitchGameName(twitchGameName);
            binding.setStatus(GameBinding.Status.MANUAL);
        });
    }

    @Transactional
    public void toggleCclEnabled(UserAccount user, UUID bindingId, boolean enabled) {
        editBinding(user, bindingId, binding -> binding.setCclEnabled(enabled));
    }

    /**
     * Replaces the binding's whole extension layout and, when it is the configuration in place, pushes it to Twitch.
     * @throws ResponseStatusException 404 when the binding isn't the user's
     */
    @Transactional
    public void updateExtensionSlots(UserAccount user, UUID bindingId, Set<ExtensionSlotSetting> slots) {
        GameBinding binding = gameBindingRepository.findByIdAndUser(bindingId, user)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown binding"));
        binding.getExtensionSlots().clear();
        binding.getExtensionSlots().addAll(slots);
        gameBindingRepository.save(binding);
        extensionLayoutApplier.applyIfCurrent(user, ExtensionLayoutApplier.keyOf(binding), slots);
    }

    @Transactional
    public void toggleTwEnabled(UserAccount user, UUID bindingId, boolean enabled) {
        editBinding(user, bindingId, binding -> binding.setTwEnabled(enabled));
    }

    @Transactional
    public void resetTws(UserAccount user, UUID bindingId) {
        gameBindingRepository.findByIdAndUser(bindingId, user).ifPresent(binding -> resolveAnew(user, binding));
    }

    /**
     * Puts the binding back as first detected: resolved anew (category, CCLs, TWs), its toggles on, ignored only when
     * its game's admin mapping ignores it by default, its extension layout emptied (pushed to Twitch when it is the
     * configuration in place).
     * @throws ResponseStatusException 404 when the binding isn't the user's
     */
    @Transactional
    public void resetToDefaults(UserAccount user, UUID bindingId) {
        GameBinding binding = gameBindingRepository.findByIdAndUser(bindingId, user)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown binding"));
        binding.setIgnoredOverride(false);
        binding.setIgnored(mappingOf(detectedOf(binding)).map(GameMapping::isIgnoredByDefault).orElse(false));
        binding.setCclEnabled(true);
        binding.setTwEnabled(true);
        binding.setTitle(null);
        binding.getExtensionSlots().clear();
        GameBinding resolved = resolveAnew(user, binding);
        extensionLayoutApplier.applyIfCurrent(user, ExtensionLayoutApplier.keyOf(resolved), Set.of());
    }

    private GameBinding resolveAnew(UserAccount user, GameBinding binding) {
        binding.setTwOverride(false);
        // Resetting the TWs hands a MANUAL binding back to the automatic resolution: its game's admin mapping
        // when there is one, else IGDB (which sets the status itself).
        if (binding.getStatus() == GameBinding.Status.MANUAL) binding.setStatus(GameBinding.Status.AUTO);
        CategoryKey before = CategoryKey.of(binding);
        GameBinding resolved = updateWithIgdbResolution(user, detectedOf(binding), binding);
        // A new category is pushed like an edit (the played binding only)
        if (!before.equals(CategoryKey.of(resolved))) {
            DebugContext.runAs(user.getId(),
                    () -> categoryChain.apply(user, new BindingEdited(resolved)).orThrow());
        }
        return resolved;
    }

    /**
     * What a binding makes of the channel's category: its Twitch category, or the incomplete fallback when it is
     * INCOMPLETE. A re-resolution that changes it is pushed like an edit.
     */
    private record CategoryKey(String twitchGameId, boolean incomplete) {
        static CategoryKey of(GameBinding binding) {
            return new CategoryKey(binding.getTwitchGameId(), binding.getStatus() == GameBinding.Status.INCOMPLETE);
        }
    }

    @Transactional
    public void setTwsForBinding(UserAccount user, UUID bindingId, Set<String> tws) {
        editBinding(user, bindingId, binding -> {
            binding.getTws().clear();
            binding.getTws().addAll(tws);
            binding.setTwOverride(true);
        });
    }

    /** A binding and why each TW is suggested for its game now (nothing when IGDB doesn't know the game). */
    public record TwExplanation(GameBinding binding, TwResolverService.Explanation explanation) {}

    /** As {@link #previewTws}, with the binding and each suggestion's sources; empty when it isn't the user's. */
    public Optional<TwExplanation> explainTws(UserAccount user, UUID bindingId) {
        return gameBindingRepository.findByIdAndUser(bindingId, user).map(binding -> new TwExplanation(binding,
                igdbService.resolveIgdbIdForBinding(binding)
                        .map(igdbId -> twResolverService.explain(twInput(igdbId, detectedOf(binding))))
                        .orElseGet(() -> new TwResolverService.Explanation(List.of()))));
    }

    public Set<String> previewTws(UserAccount user, UUID bindingId) {
        return gameBindingRepository.findByIdAndUser(bindingId, user)
                .flatMap(binding -> igdbService.resolveIgdbIdForBinding(binding)
                        .map(igdbId -> suggestTws(igdbId, detectedOf(binding))))
                .orElse(Set.of());
    }

    /** The game's own stream title (null: the channel-wide one), sent at once when it's the game in place. */
    @Transactional
    public void setTitle(UserAccount user, UUID bindingId, String title) {
        editBinding(user, bindingId, binding -> binding.setTitle(title));
    }

    @Transactional
    public void toggleIgnored(UserAccount user, UUID bindingId, boolean ignored) {
        editBinding(user, bindingId, binding -> {
            binding.setIgnored(ignored);
            // The streamer's choice: an admin mapping no longer changes it
            binding.setIgnoredOverride(true);
        });
    }

    @Transactional
    public void deleteBinding(UserAccount user, UUID bindingId) {
        gameBindingRepository.findByIdAndUser(bindingId, user)
                .ifPresent(gameBindingRepository::delete);
    }

    public Optional<GameBinding> findBinding(UserAccount user, UUID bindingId) {
        return gameBindingRepository.findByIdAndUser(bindingId, user);
    }

    /** Delegates to {@link GameBindingLookup#findByDetectedGame}: read-only, creates nothing. */
    public Optional<GameBinding> findBinding(UserAccount user, DetectedGame detectedGame) {
        return gameBindingLookup.findByDetectedGame(user, detectedGame);
    }
}
