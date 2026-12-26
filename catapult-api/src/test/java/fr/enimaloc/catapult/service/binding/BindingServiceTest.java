package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.service.category.ExtensionLayoutApplier;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.binding.RaidRestoreHold;
import fr.enimaloc.catapult.service.category.CategoryApplier;
import fr.enimaloc.catapult.service.category.CategoryChain;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.igdb.IgdbGameDetails;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import fr.enimaloc.catapult.service.igdb.IgdbGameDetailsService;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import fr.enimaloc.catapult.service.tw.TwResolverService;
import fr.enimaloc.catapult.service.twitch.TwitchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BindingServiceTest {

    @Mock private GameBindingRepository gameBindingRepository;
    @Mock private IgdbService igdbService;
    @Mock private IgdbGameDetailsService igdbGameDetailsService;
    @Mock private TwitchService twitchService;
    @Mock private TwResolverService twResolverService;
    @Mock private GameStateService gameStateService;
    @Mock private GameMappingRepository gameMappingRepository;
    @Mock private SteamPrivateAdviceService steamPrivateAdvice;

    private BindingService bindingService;

    private UserAccount user;
    private GameBinding binding;
    private UUID bindingId;

    @BeforeEach
    void setup() {
        // Live: an edit of the played binding is pushed (offline it is stored pending, as a detection does)
        StreamStateService streamState = mock(StreamStateService.class);
        when(streamState.isLive(any())).thenReturn(true);
        bindingService = new BindingService(gameBindingRepository, igdbService, igdbGameDetailsService, twitchService, twResolverService, gameMappingRepository, new GameBindingLookup(gameBindingRepository),
                new CategoryChain(mock(CustomBindingActivations.class), streamState,
                        mock(UserSettingsRepository.class), new RaidRestoreHold(), gameStateService,
                        mock(UserAccountRepository.class), new CategoryApplier(twitchService, streamState, org.mockito.Mockito.mock(fr.enimaloc.catapult.service.template.StreamTemplateStates.class)), mock(RaidRestoreGateService.class), mock(GameBindingLookup.class), mock(ExtensionLayoutApplier.class)), mock(ExtensionLayoutApplier.class), org.mockito.Mockito.mock(org.springframework.context.ApplicationEventPublisher.class), steamPrivateAdvice);

        user = new UserAccount();
        bindingId = UUID.randomUUID();

        binding = new GameBinding();
        binding.setUser(user);
        binding.setStatus(GameBinding.Status.AUTO);
        binding.setTwitchGameId("old-game-id");
        binding.setTwitchGameName("Old Game");
        binding.setSourceId("steam-123");
        binding.setSourceType(GameBinding.SourceType.STEAM);
        binding.getCcls().add("ViolentGraphic");
        binding.getCcls().add("Gambling");

        when(gameBindingRepository.findById(bindingId)).thenReturn(Optional.of(binding));
        when(gameBindingRepository.findByIdAndUser(bindingId, user)).thenReturn(Optional.of(binding));
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        // binding is the user's currently active game by default; individual tests
        // override this to exercise the "editing a non-active binding" path.
        when(gameStateService.getLastKnownGame(user)).thenReturn(
            Optional.of(new DetectedGame("steam-123", GameBinding.SourceType.STEAM, "Old Game")));
    }

    @Test
    void updateBinding_replacesCclsInPlace() {
        Set<String> newCcls = Set.of("SexualThemes");

        bindingService.updateBinding(user, bindingId, "new-id", "New Game", newCcls, false);

        assertThat(binding.getCcls()).containsExactly("SexualThemes");
    }

    @Test
    void updateBinding_withEmptyCcls_clearsCcls() {
        bindingService.updateBinding(user, bindingId, "new-id", "New Game", Set.of(), false);

        assertThat(binding.getCcls()).isEmpty();
    }

    @Test
    void updateBinding_setsStatusToManualWhenGameIdProvided() {
        bindingService.updateBinding(user, bindingId, "new-id", "New Game", Set.of(), false);

        assertThat(binding.getStatus()).isEqualTo(GameBinding.Status.MANUAL);
    }

    @Test
    void updateBinding_callsTwitchUpdateChannel() {
        bindingService.updateBinding(user, bindingId, "new-id", "New Game", Set.of(), false);

        verify(twitchService).updateChannelReporting(user, binding);
    }

    @Test
    void updateBinding_bindingNotActive_doesNotCallTwitch() {
        when(gameStateService.getLastKnownGame(user)).thenReturn(
            Optional.of(new DetectedGame("other-game", GameBinding.SourceType.STEAM, "Other Game")));

        bindingService.updateBinding(user, bindingId, "new-id", "New Game", Set.of(), false);

        verifyNoInteractions(twitchService);
    }

    @Test
    void toggleIgnored_bindingNotActive_doesNotCallTwitch() {
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());

        bindingService.toggleIgnored(user, bindingId, true);

        assertThat(binding.isIgnored()).isTrue();
        verifyNoInteractions(twitchService);
    }

    @Test
    void updateBinding_unknownId_doesNothing() {
        when(gameBindingRepository.findByIdAndUser(bindingId, user)).thenReturn(Optional.empty());

        bindingService.updateBinding(user, bindingId, "new-id", "New Game", Set.of(), false);

        verifyNoInteractions(twitchService);
    }

    @Test
    void setTwitchGame_activeBinding_updatesFieldsAndReappliesToTwitch() {
        bindingService.setTwitchGame(user, bindingId, "999", "New Game");

        assertThat(binding.getTwitchGameId()).isEqualTo("999");
        assertThat(binding.getTwitchGameName()).isEqualTo("New Game");
        assertThat(binding.getStatus()).isEqualTo(GameBinding.Status.MANUAL);
        verify(gameBindingRepository).save(binding);
        verify(twitchService).updateChannelReporting(user, binding);
    }

    @Test
    void setTwitchGame_bindingNotActive_doesNotCallTwitch() {
        when(gameStateService.getLastKnownGame(user)).thenReturn(
            Optional.of(new DetectedGame("other-game", GameBinding.SourceType.STEAM, "Other Game")));

        bindingService.setTwitchGame(user, bindingId, "999", "New Game");

        assertThat(binding.getTwitchGameId()).isEqualTo("999");
        verify(gameBindingRepository).save(binding);
        verifyNoInteractions(twitchService);
    }

    @Test
    void setTwitchGame_unknownId_doesNothing() {
        when(gameBindingRepository.findByIdAndUser(bindingId, user)).thenReturn(Optional.empty());

        bindingService.setTwitchGame(user, bindingId, "999", "New Game");

        verifyNoInteractions(twitchService);
        verify(gameBindingRepository, never()).save(any());
    }

    @Test
    void toggleCclEnabled_updatesFieldAndCallsTwitch() {
        binding.setCclEnabled(true);

        bindingService.toggleCclEnabled(user, bindingId, false);

        assertThat(binding.isCclEnabled()).isFalse();
        verify(twitchService).updateChannelReporting(user, binding);
    }

    @Test
    void toggleIgnored_updatesField_andDoesNotSendTheBindingAsIs() {
        user.setId(UUID.randomUUID());
        binding.setIgnored(false);

        bindingService.toggleIgnored(user, bindingId, true);

        // The no-game fallback applies instead (none configured here)
        assertThat(binding.isIgnored()).isTrue();
        verify(twitchService, never()).updateChannelReporting(user, binding);
    }

    @Test
    void deleteBinding_deletesBinding() {
        bindingService.deleteBinding(user, bindingId);

        verify(gameBindingRepository).delete(binding);
    }

    @Test
    void resolveOrCreate_existingAutoBinding_returnsExisting() {
        DetectedGame game = new DetectedGame("steam-123", GameBinding.SourceType.STEAM, "Portal");
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, "steam-123", GameBinding.SourceType.STEAM))
            .thenReturn(Optional.of(binding));

        GameBinding result = bindingService.resolveOrCreate(user, game);

        assertThat(result).isSameAs(binding);
        verifyNoInteractions(igdbService);
    }

    @Test
    void resolveOrCreate_tellsTheAdviceServiceOfTheDetectedBinding() {
        DetectedGame game = new DetectedGame("steam-123", GameBinding.SourceType.STEAM, "Portal");
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, "steam-123", GameBinding.SourceType.STEAM))
            .thenReturn(Optional.of(binding));

        GameBinding existing = bindingService.resolveOrCreate(user, game);

        verify(steamPrivateAdvice).onDetected(existing);

        // A binding just created is told too
        DetectedGame other = new DetectedGame("steam-456", GameBinding.SourceType.STEAM, "Portal 2");
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, "steam-456", GameBinding.SourceType.STEAM))
            .thenReturn(Optional.empty());
        when(igdbService.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("steam-456"), any())).thenReturn(Optional.empty());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GameBinding created = bindingService.resolveOrCreate(user, other);

        verify(steamPrivateAdvice).onDetected(created);
    }

    @Test
    void resolveOrCreate_noExisting_igdbFound_createsAutoBinding() {
        DetectedGame game = new DetectedGame("steam-123", GameBinding.SourceType.STEAM, "Portal");
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, "steam-123", GameBinding.SourceType.STEAM))
            .thenReturn(Optional.empty());
        IgdbService.IgdbGame igdbGame = new IgdbService.IgdbGame("1234", "Portal");
        when(igdbService.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("steam-123"), any())).thenReturn(Optional.of(igdbGame));
        when(igdbService.findTwitchGameId("1234")).thenReturn(Optional.of("twitch-123"));
        when(igdbService.suggestCcls("1234")).thenReturn(Set.of());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GameBinding result = bindingService.resolveOrCreate(user, game);

        assertThat(result.getStatus()).isEqualTo(GameBinding.Status.AUTO);
        assertThat(result.getTwitchGameId()).isEqualTo("twitch-123");
    }

    @Test
    void resolveOrCreate_usesIgdbExternalGamesTwitchId_beforeNameMatching() {
        // Regression test: IGDB names "Red Dead Redemption 2" with an arabic numeral while
        // Twitch's category is "Red Dead Redemption II" (roman numeral), so name-based matching
        // fails. The Twitch category id should instead come from IGDB's external_games mapping,
        // which IgdbGameDetailsService already caches.
        DetectedGame game = new DetectedGame("steam-123", GameBinding.SourceType.STEAM, "Red Dead Redemption 2");
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, "steam-123", GameBinding.SourceType.STEAM))
            .thenReturn(Optional.empty());
        IgdbService.IgdbGame igdbGame = new IgdbService.IgdbGame("25076", "Red Dead Redemption 2");
        when(igdbService.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("steam-123"), any())).thenReturn(Optional.of(igdbGame));

        IgdbGameDetails details = new IgdbGameDetails();
        details.setIgdbId("25076");
        details.setWebsites(Map.of("twitch", "493959"));
        when(igdbGameDetailsService.getDetails("25076")).thenReturn(Optional.of(details));

        when(igdbService.suggestCcls("25076")).thenReturn(Set.of());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GameBinding result = bindingService.resolveOrCreate(user, game);

        assertThat(result.getStatus()).isEqualTo(GameBinding.Status.AUTO);
        assertThat(result.getTwitchGameId()).isEqualTo("493959");
        verifyNoInteractions(twitchService);
    }

    /*
     * A game without a Twitch external_game but with a Twitch website keeps that website's URL under "twitch"
     * (IgdbWebsiteKeys#links): sent as the game_id, Twitch refused every update ("The ID in game_id is not valid").
     */
    @Test
    void resolveOrCreate_ignoresATwitchWebsiteUrl_forTheCategoryId() {
        DetectedGame game = new DetectedGame("steam-123", GameBinding.SourceType.STEAM, "Portal");
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, "steam-123", GameBinding.SourceType.STEAM))
            .thenReturn(Optional.empty());
        IgdbService.IgdbGame igdbGame = new IgdbService.IgdbGame("1234", "Portal");
        when(igdbService.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("steam-123"), any())).thenReturn(Optional.of(igdbGame));

        IgdbGameDetails details = new IgdbGameDetails();
        details.setIgdbId("1234");
        details.setWebsites(Map.of("twitch", "https://www.twitch.tv/valve"));
        when(igdbGameDetailsService.getDetails("1234")).thenReturn(Optional.of(details));
        when(igdbService.findTwitchGameId("1234")).thenReturn(Optional.empty());
        when(twitchService.findCategoryIdByName(user, "Portal")).thenReturn(Optional.of("6187"));

        when(igdbService.suggestCcls("1234")).thenReturn(Set.of());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GameBinding result = bindingService.resolveOrCreate(user, game);

        assertThat(result.getStatus()).isEqualTo(GameBinding.Status.AUTO);
        assertThat(result.getTwitchGameId()).isEqualTo("6187");
    }

    @Test
    void resolveOrCreate_noExisting_igdbNotFound_createsIncompleteBinding() {
        DetectedGame game = new DetectedGame(null, GameBinding.SourceType.MANUAL, "Unknown Game");
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, null, GameBinding.SourceType.MANUAL))
            .thenReturn(Optional.empty());
        when(igdbService.resolveDetected(any(), any(), eq("Unknown Game"))).thenReturn(Optional.empty());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GameBinding result = bindingService.resolveOrCreate(user, game);

        assertThat(result.getStatus()).isEqualTo(GameBinding.Status.INCOMPLETE);
    }

    @Test
    void resolveOrCreate_battleNetWithoutMapping_createsIncompleteBinding_withoutAnyNameSearch() {
        DetectedGame game = new DetectedGame("Pro", GameBinding.SourceType.BATTLENET, "Overwatch");
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, "Pro", GameBinding.SourceType.BATTLENET))
            .thenReturn(Optional.empty());
        when(gameMappingRepository.findBySourceTypeAndSourceId(GameBinding.SourceType.BATTLENET, "Pro"))
            .thenReturn(Optional.empty());
        when(igdbService.resolveDetected(GameBinding.SourceType.BATTLENET, "Pro", "Overwatch")).thenReturn(Optional.empty());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GameBinding result = bindingService.resolveOrCreate(user, game);

        assertThat(result.getStatus()).isEqualTo(GameBinding.Status.INCOMPLETE);
        verify(igdbService).resolveDetected(GameBinding.SourceType.BATTLENET, "Pro", "Overwatch");
        verify(igdbService, never()).findByName(any());
        verify(igdbService, never()).findByExternalAppId(any(), any());
        verify(igdbService, never()).suggestCcls(any());
    }

    @Test
    void resolveOrCreate_noExisting_igdbFoundButNoTwitchId_createsIncompleteBinding() {
        DetectedGame game = new DetectedGame("steam-123", GameBinding.SourceType.STEAM, "Portal");
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, "steam-123", GameBinding.SourceType.STEAM))
            .thenReturn(Optional.empty());
        IgdbService.IgdbGame igdbGame = new IgdbService.IgdbGame("1234", "Portal");
        when(igdbService.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("steam-123"), any())).thenReturn(Optional.of(igdbGame));
        when(igdbService.findTwitchGameId("1234")).thenReturn(Optional.empty());
        when(twitchService.findCategoryIdByName(user, "Portal")).thenReturn(Optional.empty());
        when(igdbService.suggestCcls("1234")).thenReturn(Set.of());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GameBinding result = bindingService.resolveOrCreate(user, game);

        assertThat(result.getStatus()).isEqualTo(GameBinding.Status.INCOMPLETE);
        assertThat(result.getTwitchGameId()).isNull();
    }

    @Test
    void resolveOrCreate_existingIncomplete_igdbFound_updatesBinding() {
        DetectedGame game = new DetectedGame("steam-123", GameBinding.SourceType.STEAM, "Portal");
        GameBinding incompleteBinding = new GameBinding();
        incompleteBinding.setUser(user);
        incompleteBinding.setStatus(GameBinding.Status.INCOMPLETE);
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, "steam-123", GameBinding.SourceType.STEAM))
            .thenReturn(Optional.of(incompleteBinding));
        IgdbService.IgdbGame igdbGame = new IgdbService.IgdbGame("1234", "Portal");
        when(igdbService.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("steam-123"), any())).thenReturn(Optional.of(igdbGame));
        when(igdbService.findTwitchGameId("1234")).thenReturn(Optional.empty());
        when(twitchService.findCategoryIdByName(user, "Portal")).thenReturn(Optional.of("twitch-456"));
        when(igdbService.suggestCcls("1234")).thenReturn(Set.of());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GameBinding result = bindingService.resolveOrCreate(user, game);

        assertThat(result.getStatus()).isEqualTo(GameBinding.Status.AUTO);
        assertThat(result.getTwitchGameId()).isEqualTo("twitch-456");
    }

    @Test
    void refreshIncompleteBindings_noIncomplete_doesNothing() {
        when(gameBindingRepository.findAllByStatusAndIgnoredFalse(GameBinding.Status.INCOMPLETE))
            .thenReturn(List.of());

        bindingService.refreshIncompleteBindings();

        verify(gameBindingRepository, never()).save(any());
        verifyNoInteractions(igdbService);
    }

    @Test
    void refreshIncompleteBindings_incompleteResolved_savesAsAuto() {
        GameBinding incomplete = new GameBinding();
        incomplete.setUser(user);
        incomplete.setSourceId("steam-999");
        incomplete.setSourceType(GameBinding.SourceType.STEAM);
        incomplete.setSourceName("Half-Life 3");
        incomplete.setStatus(GameBinding.Status.INCOMPLETE);

        when(gameBindingRepository.findAllByStatusAndIgnoredFalse(GameBinding.Status.INCOMPLETE))
            .thenReturn(List.of(incomplete));
        IgdbService.IgdbGame igdbGame = new IgdbService.IgdbGame("42", "Half-Life 3");
        when(igdbService.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("steam-999"), any())).thenReturn(Optional.of(igdbGame));
        when(igdbService.findTwitchGameId("42")).thenReturn(Optional.of("twitch-42"));
        when(igdbService.suggestCcls("42")).thenReturn(Set.of());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        bindingService.refreshIncompleteBindings();

        assertThat(incomplete.getStatus()).isEqualTo(GameBinding.Status.AUTO);
        assertThat(incomplete.getTwitchGameId()).isEqualTo("twitch-42");
        verify(gameBindingRepository).save(incomplete);
    }

    @Test
    void refreshIncompleteBindings_ignoredBinding_isSkipped() {
        GameBinding ignored = new GameBinding();
        ignored.setUser(user);
        ignored.setSourceId("steam-111");
        ignored.setSourceType(GameBinding.SourceType.STEAM);
        ignored.setSourceName("Ignored Game");
        ignored.setStatus(GameBinding.Status.INCOMPLETE);
        ignored.setIgnored(true);

        // findAllByStatusAndIgnoredFalse should NOT return ignored bindings
        when(gameBindingRepository.findAllByStatusAndIgnoredFalse(GameBinding.Status.INCOMPLETE))
            .thenReturn(List.of());

        bindingService.refreshIncompleteBindings();

        verifyNoInteractions(igdbService);
    }

    @Test
    void refreshIncompleteBindings_stillUnresolvable_remainsIncomplete() {
        GameBinding incomplete = new GameBinding();
        incomplete.setUser(user);
        incomplete.setSourceId(null);
        incomplete.setSourceType(GameBinding.SourceType.MANUAL);
        incomplete.setSourceName("Unknown Indie Game");
        incomplete.setStatus(GameBinding.Status.INCOMPLETE);

        when(gameBindingRepository.findAllByStatusAndIgnoredFalse(GameBinding.Status.INCOMPLETE))
            .thenReturn(List.of(incomplete));
        when(igdbService.resolveDetected(any(), any(), eq("Unknown Indie Game"))).thenReturn(Optional.empty());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        bindingService.refreshIncompleteBindings();

        assertThat(incomplete.getStatus()).isEqualTo(GameBinding.Status.INCOMPLETE);
    }

    @Test
    void updateBindingFromIgdb_setsTwsFromResolver_whenNotOverridden() {
        DetectedGame game = new DetectedGame("steam-123", GameBinding.SourceType.STEAM, "Portal");
        when(gameBindingRepository.findByUserAndSourceIdAndSourceType(user, "steam-123", GameBinding.SourceType.STEAM))
            .thenReturn(Optional.empty());
        IgdbService.IgdbGame igdbGame = new IgdbService.IgdbGame("1234", "Portal");
        when(igdbService.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("steam-123"), any())).thenReturn(Optional.of(igdbGame));
        when(igdbService.findTwitchGameId("1234")).thenReturn(Optional.of("twitch-123"));
        when(igdbService.suggestCcls("1234")).thenReturn(Set.of());
        when(igdbService.fetchDescriptorIds("1234")).thenReturn(Set.of(10L, 11L));
        when(twResolverService.suggest(any(TwResolverService.SuggestInput.class)))
            .thenReturn(Set.of("violence_graphic"));

        GameBinding result = bindingService.resolveOrCreate(user, game);

        assertThat(result.getTws()).containsExactly("violence_graphic");
        assertThat(result.isTwOverride()).isFalse();
    }

    @Test
    void updateBindingFromIgdb_skipsTwResolver_whenTwOverrideTrue() {
        GameBinding overridden = new GameBinding();
        overridden.setUser(user);
        overridden.setSourceId("steam-555");
        overridden.setSourceType(GameBinding.SourceType.STEAM);
        overridden.setSourceName("Half-Life");
        overridden.setStatus(GameBinding.Status.INCOMPLETE);
        overridden.getTws().add("x");
        overridden.setTwOverride(true);

        when(gameBindingRepository.findAllByStatusAndIgnoredFalse(GameBinding.Status.INCOMPLETE))
            .thenReturn(List.of(overridden));
        IgdbService.IgdbGame igdbGame = new IgdbService.IgdbGame("777", "Half-Life");
        when(igdbService.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("steam-555"), any())).thenReturn(Optional.of(igdbGame));
        when(igdbService.findTwitchGameId("777")).thenReturn(Optional.of("twitch-777"));
        when(igdbService.suggestCcls("777")).thenReturn(Set.of());
        when(gameBindingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        bindingService.refreshIncompleteBindings();

        assertThat(overridden.getTws()).containsExactly("x");
        assertThat(overridden.isTwOverride()).isTrue();
        verify(twResolverService, never()).suggest(any());
    }

    @Test
    void updateBinding_newOverload_setsTwOverrideTrueAndPersists() {
        Set<String> newCcls = Set.of("SexualThemes");
        Set<String> newTws = Set.of("violence_graphic");

        bindingService.updateBinding(user, bindingId, "new-id", "New Game", newCcls, newTws, false);

        assertThat(binding.getTws()).containsExactly("violence_graphic");
        assertThat(binding.isTwOverride()).isTrue();
        verify(gameBindingRepository).save(binding);
        verify(twitchService).updateChannelReporting(user, binding);
    }
}
