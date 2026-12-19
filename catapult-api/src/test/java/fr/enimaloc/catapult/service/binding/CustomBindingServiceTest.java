package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.api.error.TemplateInvalidException;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest;
import fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateProblem;
import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.binding.CustomBinding;
import fr.enimaloc.catapult.event.CustomBindingSchedulesChangedEvent;
import fr.enimaloc.catapult.domain.binding.CustomBindingActivation;
import fr.enimaloc.catapult.domain.binding.ExtensionSlotSetting;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.event.listener.GameEventListener;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
import fr.enimaloc.catapult.repository.binding.CustomBindingRepository;
import fr.enimaloc.catapult.service.binding.CustomBindingService.ActivationResult;
import fr.enimaloc.catapult.service.category.CategoryApplier;
import fr.enimaloc.catapult.service.category.CategoryChain;
import fr.enimaloc.catapult.service.category.CategoryOutcome;
import fr.enimaloc.catapult.service.category.CategoryRule;
import fr.enimaloc.catapult.service.category.ExtensionLayoutApplier;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import fr.enimaloc.catapult.service.premium.PremiumService;
import fr.enimaloc.catapult.service.title.StreamTitleService;
import fr.enimaloc.catapult.service.notification.ChannelEventPublisher;
import fr.enimaloc.catapult.service.twitch.ChannelUpdateOutcome;
import fr.enimaloc.catapult.service.twitch.TwitchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomBindingServiceTest {

    @Mock private CustomBindingRepository bindings;
    @Mock private CustomBindingActivations activations;
    @Mock private TwitchService twitchService;
    @Mock private ExperimentService experimentService;
    @Mock private GameStateService gameStateService;
    @Mock private StreamStateService streamStateService;
    @Mock private UserSettingsRepository userSettingsRepository;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private OAuthTokenRepository oAuthTokenRepository;
    @Mock private GameEventListener gameEventListener;
    @Mock private ChannelEventPublisher channelEventPublisher;
    @Mock private ExtensionLayoutApplier layouts;
    @Mock private PremiumService premiumService;
    @Mock private org.springframework.context.ApplicationEventPublisher eventPublisher;
    @Mock private StreamTitleService streamTitle;

    private CustomBindingService service;

    private UserAccount user;

    private final CustomBindingUserLocks locks = new CustomBindingUserLocks();

    @BeforeEach
    void setUp() {
        // The real chain and applier: the Twitch stubs below are what the category decision ends up calling
        CategoryChain chain = new CategoryChain(activations, streamStateService, userSettingsRepository,
                new RaidRestoreHold(), gameStateService, userAccountRepository,
                new CategoryApplier(twitchService, streamStateService, org.mockito.Mockito.mock(fr.enimaloc.catapult.service.template.StreamTemplateStates.class)), mock(RaidRestoreGateService.class), mock(GameBindingLookup.class), mock(ExtensionLayoutApplier.class));
        service = new CustomBindingService(bindings, activations, experimentService, gameStateService,
                streamStateService, userAccountRepository, oAuthTokenRepository, gameEventListener,
                channelEventPublisher, chain, layouts, premiumService, eventPublisher, locks, streamTitle);
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setBotEnabled(true);
        user.setStatus(UserAccount.Status.ACTIVE);
        lenient().when(premiumService.customBindingLimit(user)).thenReturn(OptionalInt.of(5));
        lenient().when(streamTitle.titleScope(user)).thenReturn(TemplateCatalog.TITLE);
        lenient().when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(user));
        lenient().when(experimentService.evaluateGate(user, CustomBindingService.EXPERIMENT_KEY)).thenReturn(true);
        // The detection path answers its outcome, which the deactivation only checks for an exception
        lenient().when(gameEventListener.applyDetectedGame(any(), any()))
                .thenReturn(CategoryOutcome.applied(CategoryRule.GAME_BINDING));
        lenient().when(bindings.save(any(CustomBinding.class))).thenAnswer(inv -> {
            CustomBinding b = inv.getArgument(0);
            if (b.getId() == null) b.setId(UUID.randomUUID());
            return b;
        });
    }

    private static CustomBindingRequest request(String name) {
        return new CustomBindingRequest(name, "509660", "Art", Set.of("ProfanityVulgarity"), Set.of("chill"), false);
    }

    private CustomBinding binding(String name) {
        CustomBinding b = new CustomBinding();
        b.setId(UUID.randomUUID());
        b.setUser(user);
        b.setName(name);
        b.setTwitchGameId("509660");
        b.setTwitchGameName("Art");
        b.getCcls().add("ProfanityVulgarity");
        b.getTws().add("chill");
        return b;
    }

    private static void assertStatus(Executable call, HttpStatus status) {
        assertThatThrownBy(call::execute)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }

    private static void assertCode(Executable call, String code) {
        assertThatThrownBy(call::execute).isInstanceOfSatisfying(ApiProblem.class,
                e -> assertThat(e.code().code()).isEqualTo(code));
    }

    @Test
    void aRefusedSave_carriesItsCode() {
        assertCode(() -> service.create(user, request("   ")), "invalid");
        assertCode(() -> service.create(user, new CustomBindingRequest("Art", " ", "Art", null, null, false)), "invalid");
    }

    // ── CRUD ─────────────────────────────────────────────────────────────────

    @Test
    void create_trimsName_andRejectsDuplicateIgnoringCase() {
        when(bindings.findByUserAndNameIgnoreCase(user, "Art")).thenReturn(Optional.empty());

        CustomBinding created = service.create(user, request("  Art  "));

        assertThat(created.getName()).isEqualTo("Art");
        assertThat(created.getUser()).isSameAs(user);
        assertThat(created.getTwitchGameId()).isEqualTo("509660");
        assertThat(created.getTwitchGameName()).isEqualTo("Art");
        assertThat(created.getCcls()).containsExactly("ProfanityVulgarity");
        assertThat(created.getTws()).containsExactly("chill");
        assertThat(created.isUninterruptible()).isFalse();
        verify(channelEventPublisher).customBindingsUpdated(user.getId(), List.of(), null);

        CustomBinding existing = binding("Art");
        when(bindings.findByUserAndNameIgnoreCase(user, "ART")).thenReturn(Optional.of(existing));
        assertStatus(() -> service.create(user, request(" ART ")), HttpStatus.CONFLICT);
        verify(bindings, times(1)).save(any(CustomBinding.class));
    }

    @Test
    void create_rejectsABlankOrTooLongName_andAMissingCategory() {
        assertStatus(() -> service.create(user, request("   ")), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.create(user, request(null)), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.create(user, request("x".repeat(41))), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.create(user,
                new CustomBindingRequest("Art", " ", "Art", null, null, false)), HttpStatus.BAD_REQUEST);
        assertStatus(() -> service.create(user,
                new CustomBindingRequest("Art", "509660", null, null, null, false)), HttpStatus.BAD_REQUEST);
        verify(bindings, never()).save(any());
    }

    @Test
    void create_withoutCclsOrTws_keepsThemEmpty_and40CharactersIsAllowed() {
        String name = "x".repeat(40);
        when(bindings.findByUserAndNameIgnoreCase(user, name)).thenReturn(Optional.empty());

        CustomBinding created = service.create(user, new CustomBindingRequest(name, "509660", "Art", null, null, true));

        assertThat(created.getCcls()).isEmpty();
        assertThat(created.getTws()).isEmpty();
        assertThat(created.isUninterruptible()).isTrue();
    }

    @Test
    void create_freeAccountAt5_limitReached() {
        when(bindings.countByUser(user)).thenReturn(5L);

        assertCode(() -> service.create(user, request("Art")), ErrorCode.LIMIT_REACHED.code());
        assertThatThrownBy(() -> service.create(user, request("Art")))
                .hasMessageContaining("At most 5 custom bindings on a free account");
        verify(bindings, never()).save(any());
    }

    @Test
    void create_premiumAccountAt25_succeeds() {
        when(premiumService.customBindingLimit(user)).thenReturn(OptionalInt.empty());
        lenient().when(bindings.countByUser(user)).thenReturn(25L);

        assertThat(service.create(user, request("Art")).getName()).isEqualTo("Art");
    }

    @Test
    void freeAccountWith12_updateActivateDelete_stillWork() {
        lenient().when(bindings.countByUser(user)).thenReturn(12L);
        CustomBinding art = binding("Art");
        when(bindings.findByIdAndUser(art.getId(), user)).thenReturn(Optional.of(art));

        assertThat(service.update(user, art.getId(), request("Art")).binding()).isSameAs(art);
        service.delete(user, art.getId());
        verify(bindings).delete(art);
        assertCode(() -> service.create(user, request("Dev")), ErrorCode.LIMIT_REACHED.code());
    }

    @Test
    void limit_isFiveForAFreeAccount_andNullForPremium() {
        assertThat(service.limit(user)).hasValue(5);

        when(premiumService.customBindingLimit(user)).thenReturn(OptionalInt.empty());
        assertThat(service.limit(user)).isEmpty();
    }

    @Test
    void update_rejectsAnotherOnesName_butKeepsItsOwn() {
        CustomBinding art = binding("Art");
        CustomBinding dev = binding("Dev");
        when(bindings.findByIdAndUser(art.getId(), user)).thenReturn(Optional.of(art));
        when(bindings.findByUserAndNameIgnoreCase(user, "dev")).thenReturn(Optional.of(dev));
        assertStatus(() -> service.update(user, art.getId(), request("dev")), HttpStatus.CONFLICT);

        when(bindings.findByUserAndNameIgnoreCase(user, "ART")).thenReturn(Optional.of(art));
        CustomBindingService.UpdateResult result = service.update(user, art.getId(),
                new CustomBindingRequest("ART", "1469308723", "Software and Game Development", Set.of(), Set.of(), true));
        CustomBinding updated = result.binding();

        assertThat(updated.getName()).isEqualTo("ART");
        assertThat(updated.getTwitchGameId()).isEqualTo("1469308723");
        assertThat(updated.getCcls()).isEmpty();
        assertThat(updated.isUninterruptible()).isTrue();
        verify(channelEventPublisher).customBindingsUpdated(user.getId(), List.of(), null);
        // Not the active one: saved only
        assertThat(result.reapplied()).isNull();
        verifyNoInteractions(twitchService);
    }

    @Test
    void updateActive_isSaved_thenReappliedToTwitch_andStaysActiveWhateverTwitchSays() {
        CustomBinding art = binding("Art");
        when(bindings.findByIdAndUser(art.getId(), user)).thenReturn(Optional.of(art));
        when(bindings.findByUserAndNameIgnoreCase(user, "Art")).thenReturn(Optional.of(art));
        givenActive(art);
        when(twitchService.updateChannelReporting(eq(user), any()))
                .thenReturn(ChannelUpdateOutcome.APPLIED, ChannelUpdateOutcome.FAILED);
        when(oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.TWITCH))
                .thenReturn(Optional.of(new OAuthToken()));
        CustomBindingRequest dev = new CustomBindingRequest("Art", "1469308723", "Software and Game Development",
                Set.of(), Set.of(), false);

        assertThat(service.update(user, art.getId(), dev).reapplied()).isEqualTo(ActivationResult.APPLIED);
        assertThat(service.update(user, art.getId(), dev).reapplied()).isEqualTo(ActivationResult.FAILED);

        ArgumentCaptor<GameBinding> applied = ArgumentCaptor.forClass(GameBinding.class);
        InOrder order = inOrder(bindings, twitchService);
        order.verify(bindings).save(art);
        order.verify(twitchService).updateChannelReporting(eq(user), applied.capture());
        assertThat(applied.getValue().getTwitchGameId()).isEqualTo("1469308723");
        verify(bindings, times(2)).save(art);
        // Kept active either way: neither re-recorded nor cleared
        verify(activations, never()).record(any(), any());
        verify(activations, never()).clear(any());
    }

    @Test
    void save_onlyTheUniqueNameViolation_isANameConflict() {
        when(bindings.findByUserAndNameIgnoreCase(user, "Art")).thenReturn(Optional.empty());
        doThrow(new DataIntegrityViolationException("dup", new org.hibernate.exception.ConstraintViolationException(
                        "duplicate key", new java.sql.SQLException("duplicate key"), "uq_custom_binding_user_name")))
                .doThrow(new DataIntegrityViolationException("fk", new org.hibernate.exception.ConstraintViolationException(
                        "fk", new java.sql.SQLException("fk"), "custom_binding_user_id_fkey")))
                .when(bindings).save(any(CustomBinding.class));

        assertStatus(() -> service.create(user, request("Art")), HttpStatus.CONFLICT);
        assertThatThrownBy(() -> service.create(user, request("Art"))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void title_isSavedTrimmed_keptWhenNull_clearedWhenBlank_andAppliedWithTheBinding() {
        when(bindings.findByUserAndNameIgnoreCase(user, "Art")).thenReturn(Optional.empty());
        CustomBinding art = service.create(user,
                new CustomBindingRequest("Art", "509660", "Art", null, null, false, "  {{GAME}} doodles  "));
        assertThat(art.getTitle()).isEqualTo("{{GAME}} doodles");
        assertThat(art.toGameBinding(user).getTitle()).isEqualTo("{{GAME}} doodles");

        when(bindings.findByIdAndUser(art.getId(), user)).thenReturn(Optional.of(art));
        when(bindings.findByUserAndNameIgnoreCase(user, "Art")).thenReturn(Optional.of(art));
        service.update(user, art.getId(), new CustomBindingRequest("Art", "509660", "Art", null, null, false, null));
        assertThat(art.getTitle()).isEqualTo("{{GAME}} doodles");

        service.update(user, art.getId(), new CustomBindingRequest("Art", "509660", "Art", null, null, false, "  "));
        assertThat(art.getTitle()).isNull();
    }

    @Test
    void title_longerThanATitle_isRefused() {
        when(bindings.findByUserAndNameIgnoreCase(user, "Art")).thenReturn(Optional.empty());

        assertCode(() -> service.create(user,
                new CustomBindingRequest("Art", "509660", "Art", null, null, false, "x".repeat(141))), "invalid");
    }

    @Test
    void title_withAnUnknownVariable_isATemplateProblem_atItsPlaceAsTyped() {
        when(bindings.findByUserAndNameIgnoreCase(user, "Art")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(user,
                new CustomBindingRequest("Art", "509660", "Art", null, null, false, "  {{NOPE}}")))
                .isInstanceOfSatisfying(TemplateInvalidException.class, e -> assertThat(e.problems())
                        .singleElement().satisfies(p -> {
                            assertThat(p.problem().code()).isEqualTo(TemplateProblem.Code.UNKNOWN_VARIABLE);
                            assertThat(p.problem().start()).isEqualTo(2);
                        }));
        verify(bindings, never()).save(any(CustomBinding.class));
    }

    @Test
    void title_isCheckedAgainstTheMembersScope() {
        when(bindings.findByUserAndNameIgnoreCase(user, "Art")).thenReturn(Optional.empty());
        when(streamTitle.titleScope(user)).thenReturn(TemplateCatalog.title(Set.of()));

        assertThatThrownBy(() -> service.create(user,
                new CustomBindingRequest("Art", "509660", "Art", null, null, false, "{{HAS_GAME ? [[a]] : [[b]]}}")))
                .isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void update_unknown_isNotFound() {
        UUID id = UUID.randomUUID();
        when(bindings.findByIdAndUser(id, user)).thenReturn(Optional.empty());

        assertStatus(() -> service.update(user, id, request("Art")), HttpStatus.NOT_FOUND);
    }

    @Test
    void resolve_byIdOrByNameIgnoringCase() {
        CustomBinding art = binding("Art");
        when(bindings.findByIdAndUser(art.getId(), user)).thenReturn(Optional.of(art));
        when(bindings.findByUserAndNameIgnoreCase(user, "art")).thenReturn(Optional.of(art));
        when(bindings.findByUserAndNameIgnoreCase(user, "nope")).thenReturn(Optional.empty());

        assertThat(service.resolve(user, art.getId().toString())).contains(art);
        assertThat(service.resolve(user, " art ")).contains(art);
        assertThat(service.resolve(user, "nope")).isEmpty();
    }

    @Test
    void list_returnsTheStreamersBindings() {
        CustomBinding art = binding("Art");
        when(bindings.findByUserOrderByCreatedAtAsc(user)).thenReturn(List.of(art));

        assertThat(service.list(user)).containsExactly(art);
    }

    // ── Activation ───────────────────────────────────────────────────────────

    @Test
    void activate_inDryRun_isApplied() {
        CustomBinding art = binding("Art");
        lenient().when(streamStateService.isLive(user)).thenReturn(false);
        when(twitchService.updateChannelReporting(eq(user), any())).thenReturn(ChannelUpdateOutcome.DRY_RUN);

        assertThat(service.activate(user, art)).isEqualTo(ActivationResult.APPLIED);
    }

    @Test
    void activate_appliesCategoryEvenOffline_andRecordsActivation() {
        CustomBinding art = binding("Art");
        lenient().when(streamStateService.isLive(user)).thenReturn(false);
        when(twitchService.updateChannelReporting(eq(user), any())).thenReturn(ChannelUpdateOutcome.APPLIED);

        assertThat(service.activate(user, art)).isEqualTo(ActivationResult.APPLIED);

        ArgumentCaptor<GameBinding> applied = ArgumentCaptor.forClass(GameBinding.class);
        verify(twitchService).updateChannelReporting(eq(user), applied.capture());
        GameBinding transientBinding = applied.getValue();
        assertThat(transientBinding.getId()).isNull();
        assertThat(transientBinding.getUser()).isSameAs(user);
        assertThat(transientBinding.getSourceType()).isEqualTo(GameBinding.SourceType.MANUAL);
        assertThat(transientBinding.getStatus()).isEqualTo(GameBinding.Status.MANUAL);
        assertThat(transientBinding.getSourceName()).isEqualTo("custom:Art");
        assertThat(transientBinding.getTwitchGameId()).isEqualTo("509660");
        assertThat(transientBinding.getTwitchGameName()).isEqualTo("Art");
        assertThat(transientBinding.getCcls()).containsExactly("ProfanityVulgarity");
        assertThat(transientBinding.getTws()).containsExactly("chill");

        verify(activations).record(user, art);
        verify(streamStateService, never()).storePending(any(), any());
    }

    /** A scheduler evaluation of the streamer under way would record its binding over this one: it is waited for. */
    @Test
    void activate_waitsForAnEvaluationOfTheStreamerUnderWay() throws Exception {
        CustomBinding art = binding("Art");
        lenient().when(streamStateService.isLive(user)).thenReturn(false);
        when(twitchService.updateChannelReporting(eq(user), any())).thenReturn(ChannelUpdateOutcome.APPLIED);
        var held = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        Thread evaluation = new Thread(() -> locks.run(user.getId(), () -> {
            held.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        evaluation.start();
        held.await();

        var manual = java.util.concurrent.CompletableFuture.supplyAsync(() -> service.activate(user, art));
        Thread.sleep(200);
        assertThat(manual).isNotDone();
        verify(twitchService, never()).updateChannelReporting(any(), any());

        release.countDown();
        assertThat(manual.get(5, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(ActivationResult.APPLIED);
        evaluation.join();
    }

    @Test
    void activate_another_replacesTheActiveOne() {
        CustomBinding art = binding("Art");
        CustomBinding dev = binding("Dev");
        when(twitchService.updateChannelReporting(eq(user), any())).thenReturn(ChannelUpdateOutcome.APPLIED);

        service.activate(user, art);
        service.activate(user, dev);

        InOrder order = inOrder(activations);
        order.verify(activations).record(user, art);
        order.verify(activations).record(user, dev);
        verify(activations, never()).clear(any());
        // Replacing is not a deactivation: the open game does not get a turn in between
        verifyNoInteractions(gameEventListener);
    }

    @Test
    void reactivate_sameOne_reappliesWithoutError() {
        CustomBinding art = binding("Art");
        lenient().when(activations.active(user))
                .thenReturn(Optional.of(new CustomBindingActivation(user.getId(), art, java.time.Instant.EPOCH)));
        when(twitchService.updateChannelReporting(eq(user), any())).thenReturn(ChannelUpdateOutcome.APPLIED);

        assertThat(service.activate(user, art)).isEqualTo(ActivationResult.APPLIED);

        verify(twitchService).updateChannelReporting(eq(user), any());
        verify(activations).record(user, art);
    }

    @Test
    void activate_aThrowPropagates_andRecordsNothing() {
        CustomBinding art = binding("Art");
        when(twitchService.updateChannelReporting(eq(user), any())).thenThrow(new IllegalStateException("twitch"));

        assertThatThrownBy(() -> service.activate(user, art)).isInstanceOf(IllegalStateException.class)
                .hasMessage("twitch");

        verify(activations, never()).record(any(), any());
    }

    @Test
    void activate_aDecisionThatThrowsPropagates() {
        CustomBinding art = binding("Art");
        when(userAccountRepository.findById(user.getId())).thenThrow(new IllegalStateException("db"));

        assertThatThrownBy(() -> service.activate(user, art)).isInstanceOf(IllegalStateException.class)
                .hasMessage("db");

        verifyNoInteractions(twitchService);
        verify(activations, never()).record(any(), any());
    }

    @Test
    void twitchFailure_recordsNothing() {
        CustomBinding art = binding("Art");
        OAuthToken token = new OAuthToken();
        lenient().when(oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.TWITCH))
                .thenReturn(Optional.of(token));

        // Twitch refused or failed the update, the token still being there and the bot still on
        when(twitchService.updateChannelReporting(eq(user), any())).thenReturn(ChannelUpdateOutcome.FAILED);
        assertThat(service.activate(user, art)).isEqualTo(ActivationResult.FAILED);

        // No Twitch token at all
        when(oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.TWITCH)).thenReturn(Optional.empty());
        assertThat(service.activate(user, art)).isEqualTo(ActivationResult.TWITCH_UNAVAILABLE);

        // The token was refused during the call: TwitchServiceImpl paused the bot while failing
        UserAccount paused = new UserAccount();
        paused.setId(user.getId());
        paused.setBotEnabled(false);
        when(oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.TWITCH)).thenReturn(Optional.of(token));
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(user), Optional.of(paused));
        assertThat(service.activate(user, art)).isEqualTo(ActivationResult.TWITCH_UNAVAILABLE);

        verify(activations, never()).record(any(), any());
    }

    @Test
    void activate_botPaused_isBotDisabled_withoutCallingTwitch() {
        UserAccount paused = new UserAccount();
        paused.setId(user.getId());
        paused.setBotEnabled(false);
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(paused));

        assertThat(service.activate(user, binding("Art"))).isEqualTo(ActivationResult.BOT_DISABLED);

        verifyNoInteractions(twitchService, oAuthTokenRepository);
        verify(activations, never()).record(any(), any());
    }

    @Test
    void activate_accountNotActive_isBotDisabled_withoutCallingTwitch() {
        UserAccount leaving = new UserAccount();
        leaving.setId(user.getId());
        leaving.setBotEnabled(true);
        leaving.setStatus(UserAccount.Status.PENDING_DELETION);
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(leaving));

        assertThat(service.activate(user, binding("Art"))).isEqualTo(ActivationResult.BOT_DISABLED);

        verifyNoInteractions(twitchService);
        verify(activations, never()).record(any(), any());
    }

    @Test
    void activate_botPausedBetweenTheCheckAndTheCall_isBotDisabled() {
        when(twitchService.updateChannelReporting(eq(user), any())).thenReturn(ChannelUpdateOutcome.SKIPPED);

        assertThat(service.activate(user, binding("Art"))).isEqualTo(ActivationResult.BOT_DISABLED);
        verify(activations, never()).record(any(), any());
    }

    @Test
    void activate_someoneElsesBinding_isNotFound() {
        UserAccount other = new UserAccount();
        other.setId(UUID.randomUUID());
        CustomBinding theirs = binding("Art");
        theirs.setUser(other);

        assertStatus(() -> service.activate(user, theirs), HttpStatus.NOT_FOUND);
        verifyNoInteractions(twitchService);
    }

    @Test
    void active_returnsTheRecordedActivation() {
        CustomBindingActivation activation = new CustomBindingActivation(user.getId(), binding("Art"), java.time.Instant.EPOCH);
        when(activations.active(user)).thenReturn(Optional.of(activation));

        assertThat(service.active(user)).contains(activation);
    }

    // ── Deactivation ─────────────────────────────────────────────────────────

    private void givenActive(CustomBinding binding) {
        lenient().when(activations.active(user))
                .thenReturn(Optional.of(new CustomBindingActivation(user.getId(), binding, java.time.Instant.EPOCH)));
    }

    private void givenNoGameFallback() {
        UserSettings settings = new UserSettings();
        settings.setApplyDefaultOnNoGame(true);
        settings.setNoGameTwitchGameId("509658");
        settings.setNoGameTwitchGameName("Just Chatting");
        when(userSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
    }

    @Test
    void deactivate_live_appliesTheOpenGame() {
        givenActive(binding("Art"));
        DetectedGame game = new DetectedGame("570", GameBinding.SourceType.STEAM, "Dota 2");
        when(streamStateService.isLive(user)).thenReturn(true);
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.of(game));

        service.deactivate(user);

        InOrder order = inOrder(activations, gameEventListener);
        order.verify(activations).clear(user);
        order.verify(gameEventListener).applyDetectedGame(user, game);
        verify(twitchService, never()).updateChannelReporting(any(), any());
        verify(twitchService, never()).resetToDefault(any());
    }

    @Test
    void deactivate_live_noGame_appliesNoGameFallback() {
        givenActive(binding("Art"));
        when(streamStateService.isLive(user)).thenReturn(true);
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());
        givenNoGameFallback();
        when(twitchService.updateChannelReporting(eq(user), any())).thenReturn(ChannelUpdateOutcome.APPLIED);

        service.deactivate(user);

        verify(activations).clear(user);
        verify(twitchService).updateChannelReporting(eq(user), argThat(sent ->
                "no-game-fallback".equals(sent.getSourceName()) && "509658".equals(sent.getTwitchGameId())));
        verify(gameEventListener, never()).applyDetectedGame(any(), any());
        verify(twitchService, never()).resetToDefault(any());
    }

    @Test
    void deactivate_offline_storesOpenGamePending_andAppliesStreamEndChoice() {
        givenActive(binding("Art"));
        DetectedGame game = new DetectedGame("570", GameBinding.SourceType.STEAM, "Dota 2");
        when(streamStateService.isLive(user)).thenReturn(false);
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.of(game));
        UserSettings settings = new UserSettings();
        settings.setApplyDefaultOnStreamEnd(true);
        when(userSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));

        service.deactivate(user);

        // Offline, a detection stores the game's binding pending (GameEventListener#applyDetectedGame)
        InOrder order = inOrder(activations, gameEventListener, twitchService);
        order.verify(activations).clear(user);
        order.verify(gameEventListener).applyDetectedGame(user, game);
        order.verify(twitchService).resetToDefault(user);
    }

    @Test
    void deactivate_offline_withoutStreamEndDefault_leavesTheChannelAlone() {
        givenActive(binding("Art"));
        when(streamStateService.isLive(user)).thenReturn(false);
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());
        UserSettings settings = new UserSettings();
        settings.setApplyDefaultOnStreamEnd(false);
        when(userSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));

        service.deactivate(user);

        verify(activations).clear(user);
        verify(twitchService, never()).resetToDefault(any());
        verify(twitchService, never()).updateChannelReporting(any(), any());
        verify(gameEventListener, never()).applyDetectedGame(any(), any());
    }

    @Test
    void deactivate_nothingActive_doesNothing() {
        when(activations.active(user)).thenReturn(Optional.empty());

        service.deactivate(user);

        verify(activations, never()).clear(any());
        verifyNoInteractions(gameEventListener, twitchService, channelEventPublisher);
    }

    @Test
    void endScheduledLeavesAManualActivationAlone() {
        givenActive(binding("Art"));

        service.endScheduled(user);

        verify(activations, never()).clear(any());
        verify(activations, never()).clearWithoutRefusal(any());
        verifyNoInteractions(gameEventListener, twitchService);
    }

    @Test
    void endScheduledClearsAScheduledActivationWithoutRefusing() {
        CustomBinding art = binding("Art");
        CustomBindingActivation activation = new CustomBindingActivation(user.getId(), art, Instant.EPOCH);
        activation.setOrigin(CustomBindingActivation.Origin.SCHEDULED);
        when(activations.active(user)).thenReturn(Optional.of(activation));
        when(streamStateService.isLive(user)).thenReturn(true);
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());
        givenNoGameFallback();
        when(twitchService.updateChannelReporting(eq(user), any())).thenReturn(ChannelUpdateOutcome.APPLIED);

        service.endScheduled(user);

        verify(activations).clearWithoutRefusal(user);
        verify(activations, never()).clear(any());
    }

    @Test
    void updatePublishesSchedulesChanged() {
        CustomBinding art = binding("Art");
        when(bindings.findByIdAndUser(art.getId(), user)).thenReturn(Optional.of(art));
        when(bindings.findByUserAndNameIgnoreCase(user, "Art")).thenReturn(Optional.of(art));
        when(activations.active(user)).thenReturn(Optional.empty());

        service.update(user, art.getId(), new CustomBindingRequest("Art", "1469308723",
                "Software and Game Development", Set.of(), Set.of(), false));

        verify(eventPublisher).publishEvent(new CustomBindingSchedulesChangedEvent(user.getId()));
    }

    // ── Deletion ─────────────────────────────────────────────────────────────

    @Test
    void deleteActive_deactivatesFirst() {
        CustomBinding art = binding("Art");
        when(bindings.findByIdAndUser(art.getId(), user)).thenReturn(Optional.of(art));
        givenActive(art);
        when(streamStateService.isLive(user)).thenReturn(true);
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());
        givenNoGameFallback();
        when(twitchService.updateChannelReporting(eq(user), any())).thenReturn(ChannelUpdateOutcome.APPLIED);

        service.delete(user, art.getId());

        InOrder order = inOrder(activations, twitchService, bindings, channelEventPublisher);
        order.verify(activations).clear(user);
        order.verify(twitchService).updateChannelReporting(eq(user), argThat(sent ->
                "no-game-fallback".equals(sent.getSourceName())));
        order.verify(bindings).delete(art);
        order.verify(channelEventPublisher).customBindingsUpdated(eq(user.getId()), eq(List.of()), any());
    }

    @Test
    void deleteInactive_leavesTheActiveOneAlone() {
        CustomBinding art = binding("Art");
        CustomBinding dev = binding("Dev");
        when(bindings.findByIdAndUser(art.getId(), user)).thenReturn(Optional.of(art));
        givenActive(dev);
        // A read that still sees the deleted one: it is left out all the same
        when(bindings.findByUserOrderByCreatedAtAsc(user)).thenReturn(List.of(art, dev));

        service.delete(user, art.getId());

        verify(bindings).delete(art);
        verify(activations, never()).clear(any());
        verifyNoInteractions(gameEventListener, twitchService);
        // The bindings left, and the active one
        verify(channelEventPublisher).customBindingsUpdated(user.getId(), List.of(dev), dev.getId());
    }

    @Test
    void delete_unknown_isNotFound() {
        UUID id = UUID.randomUUID();
        when(bindings.findByIdAndUser(id, user)).thenReturn(Optional.empty());

        assertStatus(() -> service.delete(user, id), HttpStatus.NOT_FOUND);
    }

    // ── Gate ─────────────────────────────────────────────────────────────────

    @Test
    void gateClosed_everyOperationIsForbidden() {
        when(experimentService.evaluateGate(user, CustomBindingService.EXPERIMENT_KEY)).thenReturn(false);
        CustomBinding art = binding("Art");

        assertThat(service.enabled(user)).isFalse();
        assertStatus(() -> service.list(user), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.create(user, request("Art")), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.update(user, art.getId(), request("Art")), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.delete(user, art.getId()), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.resolve(user, "Art"), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.activate(user, art), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.deactivate(user), HttpStatus.FORBIDDEN);
        verifyNoInteractions(twitchService, gameEventListener);
        verify(bindings, never()).save(any());
        verify(bindings, never()).delete(any());
        verify(activations, never()).record(any(), any());
        verify(activations, never()).clear(any());
    }

    @Test
    void gateOpen_isEnabled() {
        assertThat(service.enabled(user)).isTrue();
    }

    @Test
    void startup_ensuresTheExperiment() {
        service.ensureExperiment();

        verify(experimentService).ensureExists("custom.bindings", "enabled");
    }

    @Test
    void updateExtensionSlots_replacesTheLayout_andReappliesItWhenCurrent() {
        CustomBinding b = binding("Art");
        b.getExtensionSlots().add(new ExtensionSlotSetting(TwitchExtensionsDto.Type.OVERLAY, 1, "old", "Old"));
        when(bindings.findByIdAndUser(b.getId(), user)).thenReturn(Optional.of(b));
        Set<ExtensionSlotSetting> layout =
                Set.of(new ExtensionSlotSetting(TwitchExtensionsDto.Type.PANEL, 1, "p1", "Panel"));

        service.updateExtensionSlots(user, b.getId(), layout);

        assertThat(b.getExtensionSlots()).isEqualTo(layout);
        verify(bindings).save(b);
        verify(layouts).applyIfCurrent(user, ExtensionLayoutApplier.keyOf(b.toGameBinding(user)), layout);
    }

    @Test
    void updateExtensionSlots_answers404_forAnotherChannelsBinding() {
        when(bindings.findByIdAndUser(any(), any())).thenReturn(Optional.empty());

        assertStatus(() -> service.updateExtensionSlots(user, UUID.randomUUID(), Set.of()), HttpStatus.NOT_FOUND);
        verifyNoInteractions(layouts);
    }
}
