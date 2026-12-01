package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.event.NoGameDetectedEvent;
import fr.enimaloc.catapult.site.SiteRoles;
import fr.enimaloc.catapult.simulation.SimulationGate;
import fr.enimaloc.catapult.simulation.SimulationGates;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.getter.DetectionTimeoutException;
import fr.enimaloc.catapult.domain.binding.GetterConfig;
import fr.enimaloc.catapult.getter.GameGetterChain;
import fr.enimaloc.catapult.getter.ProviderStoppedException;
import fr.enimaloc.catapult.getter.steam.SteamGameGetter;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.ActivityLogService;
import fr.enimaloc.catapult.service.premium.PremiumService;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.debug.DebugExchange.Direction;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.debug.DebugExchangeRecorder;
import fr.enimaloc.catapult.service.debug.DebugMemberRegistry;
import fr.enimaloc.catapult.service.debug.DetectionTrace;
import fr.enimaloc.catapult.service.debug.RawExchange;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.nio.charset.StandardCharsets;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import fr.enimaloc.catapult.event.GameDetectedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.scheduling.Trigger;
import org.springframework.scheduling.support.SimpleTriggerContext;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import java.util.concurrent.CompletableFuture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SchedulerServiceTest {

    @Mock UserAccountRepository userAccountRepository;
    @Mock GameGetterChain gameGetterChain;
    @Mock GameStateService gameStateService;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock BindingService bindingService;
    @Mock ActivityLogService activityLog;

    private SimpleMeterRegistry registry;
    private SchedulerService schedulerService;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        schedulerService = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(), PollCadences.always(), activityLog, null, null, null);
    }

    @Test
    void poll_recordsOneDurationSample_whenNoUsers() {
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE))
            .thenReturn(List.of());

        schedulerService.poll();

        assertThat(registry.get("catapult.scheduler.poll.duration").timer().count()).isEqualTo(1);
    }

    @Test
    void poll_countsEachProcessedUser() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        UserAccount u2 = new UserAccount(); u2.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE))
            .thenReturn(List.of(u1, u2));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.empty());

        schedulerService.poll();

        assertThat(registry.get("catapult.scheduler.users.polled").counter().count())
            .isEqualTo(2.0);
    }

    @Test
    void poll_countsUserEvenWhenProcessUserThrows() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE))
            .thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any())).thenThrow(new RuntimeException("simulated error"));

        schedulerService.poll();

        assertThat(registry.get("catapult.scheduler.users.polled").counter().count())
            .isEqualTo(1.0);
    }

    @Test
    void poll_keepsTheUsersState_whenAProviderTimesOut() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE))
            .thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any()))
            .thenThrow(new DetectionTimeoutException("Steam", new java.util.concurrent.TimeoutException()));

        schedulerService.poll();

        verify(gameStateService, never()).markObserved(any());
        verify(gameStateService, never()).clearState(any());
        verify(gameStateService, never()).updateState(any(), any());
        verifyNoInteractions(eventPublisher);
        assertThat(registry.get("catapult.scheduler.detection.timeouts").counter().count()).isEqualTo(1.0);
    }

    @Test
    void oneCycleWithoutTheGame_keepsItAndPublishesNothing() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.of(DOOM));

        schedulerService.poll();

        verify(gameStateService, never()).clearState(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void twoCyclesInARowWithoutTheGame_endIt() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.of(DOOM));

        schedulerService.poll();
        schedulerService.poll();

        verify(gameStateService).clearState(u1);
        verify(eventPublisher).publishEvent(any(NoGameDetectedEvent.class));
    }

    /** A service whose cadence grants {@code graceSeconds} before a missing game is ended. */
    private SchedulerService withGrace(long graceSeconds) {
        PollCadence cadence = PollCadences.always();
        when(cadence.gameEndGraceSeconds()).thenReturn(graceSeconds);
        return new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(), cadence,
            activityLog, null, null, null);
    }

    @Test
    void aGameMissingForLessThanTheGrace_isKept_evenOverManyCycles() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.of(DOOM));
        SchedulerService service = withGrace(300);
        Instant start = Instant.parse("2026-11-29T21:23:00Z");

        // the Deadlock gap of 2026-11-29: five polls 30 s apart without the game
        for (int i = 0; i < 5; i++) {
            service.poll(start.plusSeconds(30L * i));
        }

        verify(gameStateService, never()).clearState(any());
        verify(eventPublisher, never()).publishEvent(any(NoGameDetectedEvent.class));
    }

    @Test
    void aGameMissingForTheWholeGrace_isEnded() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.of(DOOM));
        SchedulerService service = withGrace(300);
        Instant start = Instant.parse("2026-11-29T21:23:00Z");

        service.poll(start);
        service.poll(start.plusSeconds(299));
        verify(gameStateService, never()).clearState(any());

        service.poll(start.plusSeconds(300));

        verify(gameStateService).clearState(u1);
        verify(eventPublisher).publishEvent(any(NoGameDetectedEvent.class));
    }

    @Test
    void theGameBackWithinTheGrace_restartsIt() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any()))
            .thenReturn(Optional.empty(), Optional.of(DOOM), Optional.empty(), Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.of(DOOM));
        when(gameStateService.hasChanged(u1, DOOM)).thenReturn(false);
        SchedulerService service = withGrace(300);
        Instant start = Instant.parse("2026-11-29T21:23:00Z");

        service.poll(start);                    // first miss
        service.poll(start.plusSeconds(200));   // back
        service.poll(start.plusSeconds(260));   // missing again: the grace counts from here
        service.poll(start.plusSeconds(400));   // 140 s later, still within it

        verify(gameStateService, never()).clearState(any());
    }

    @Test
    void aHeldDetection_appliesNothing_thenResumes() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.of(DOOM));
        when(gameStateService.hasChanged(u1, DOOM)).thenReturn(true);
        DetectionOscillationWatch watch = mock(DetectionOscillationWatch.class);
        when(watch.observe(eq(u1), any(), any())).thenReturn(true, true, false);
        SchedulerService service = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(),
            PollCadences.always(), activityLog, null, null, watch);

        service.poll();
        service.poll();
        verify(gameStateService, never()).updateState(any(), any());
        verifyNoInteractions(eventPublisher);
        verify(activityLog).addEntry(eq(u1.getId()), eq("WARN"), any());

        service.poll();
        verify(gameStateService).updateState(u1, DOOM);
        verify(eventPublisher).publishEvent(any(GameDetectedEvent.class));
        verify(activityLog).addEntry(eq(u1.getId()), eq("INFO"), any());
    }

    /** A service with a 300 s grace whose oscillation watch holds the given cycles. */
    private SchedulerService heldWithGrace(UserAccount user, Boolean first, Boolean... next) {
        PollCadence cadence = PollCadences.always();
        when(cadence.gameEndGraceSeconds()).thenReturn(300L);
        DetectionOscillationWatch watch = mock(DetectionOscillationWatch.class);
        when(watch.observe(eq(user), any(), any())).thenReturn(first, next);
        return new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(), cadence,
            activityLog, null, null, watch);
    }

    @Test
    void aGameGoneDuringTheHold_endsAsSoonAsItResumes() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.of(DOOM));
        SchedulerService service = heldWithGrace(u1, true, true, false);
        Instant quit = Instant.parse("2026-11-29T21:44:00Z");

        service.poll(quit);                   // held: the absence is dated
        service.poll(quit.plusSeconds(150));  // held
        service.poll(quit.plusSeconds(300));  // resumes 5 min later: the grace is already over

        verify(gameStateService).clearState(u1);
        verify(eventPublisher).publishEvent(any(NoGameDetectedEvent.class));
    }

    @Test
    void aGameSeenDuringTheHold_restartsTheGrace() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty(), Optional.of(DOOM), Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.of(DOOM));
        SchedulerService service = heldWithGrace(u1, true, true, false);
        Instant t = Instant.parse("2026-11-29T21:44:00Z");

        service.poll(t);                    // held, missing
        service.poll(t.plusSeconds(150));   // held, the game is back
        service.poll(t.plusSeconds(300));   // resumes, missing again: a first miss, not an end

        verify(gameStateService, never()).clearState(any());
        verify(eventPublisher, never()).publishEvent(any(NoGameDetectedEvent.class));
    }

    @Test
    void aManualCheck_isNeverHeld() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.of(DOOM));
        DetectionOscillationWatch watch = mock(DetectionOscillationWatch.class);
        SchedulerService service = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(),
            PollCadences.always(), activityLog, null, null, watch);

        service.triggerManualCheck(u1);

        verifyNoInteractions(watch);
        verify(eventPublisher).publishEvent(any(NoGameDetectedEvent.class));
    }

    @Test
    void aManualCheckWithoutTheGame_endsItAtOnce() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.of(DOOM));

        schedulerService.triggerManualCheck(u1);

        verify(gameStateService).clearState(u1);
        verify(eventPublisher).publishEvent(any(NoGameDetectedEvent.class));
    }

    @Test
    void theGameBackBetweenTwoEmptyCycles_startsTheCountAgain() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty(), Optional.of(DOOM), Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.of(DOOM));
        when(gameStateService.hasChanged(u1, DOOM)).thenReturn(false);

        schedulerService.poll();
        schedulerService.poll();
        schedulerService.poll();

        verify(gameStateService, never()).clearState(any());
        verify(eventPublisher, never()).publishEvent(any(NoGameDetectedEvent.class));
    }

    @Test
    void detect_providerStopped_keepsStateAndPublishesNothing() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE))
            .thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any())).thenThrow(new ProviderStoppedException(GetterConfig.Provider.XBOX));

        schedulerService.poll();
        schedulerService.poll();

        verify(gameStateService, never()).markObserved(any());
        verify(gameStateService, never()).clearState(any());
        verify(gameStateService, never()).updateState(any(), any());
        verifyNoInteractions(eventPublisher);
        // once per stop and chain, however many cycles it lasts
        verify(activityLog, org.mockito.Mockito.times(1)).addEntry(
            org.mockito.ArgumentMatchers.eq(u1.getId()), org.mockito.ArgumentMatchers.eq("WARN"), any());
        // a freeze is counted apart from the timeouts
        assertThat(registry.get("catapult.scheduler.detection.frozen").counter().count()).isEqualTo(2.0);
        assertThat(registry.find("catapult.scheduler.detection.timeouts").counter()).isNull();
    }

    @Test
    void detect_providerStopLifted_logsAgainOnNextStop() {
        UserAccount u1 = new UserAccount(); u1.setId(UUID.randomUUID());
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE))
            .thenReturn(List.of(u1));
        when(gameGetterChain.resolve(any()))
            .thenThrow(new ProviderStoppedException(GetterConfig.Provider.XBOX))
            .thenReturn(Optional.empty())
            .thenThrow(new ProviderStoppedException(GetterConfig.Provider.XBOX));
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.empty());

        schedulerService.poll();
        schedulerService.poll();
        schedulerService.poll();

        verify(activityLog, org.mockito.Mockito.times(2)).addEntry(
            org.mockito.ArgumentMatchers.eq(u1.getId()), org.mockito.ArgumentMatchers.eq("WARN"), any());
    }

    @Test
    void poll_withSteamGetter_callsPrefetchBatch() {
        SteamGameGetter steamGetter = mock(SteamGameGetter.class);
        when(steamGetter.prefetchBatch(any()))
            .thenReturn(CompletableFuture.completedFuture(null));
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE))
            .thenReturn(List.of());

        SchedulerService service = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.of(steamGetter), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(), PollCadences.always(), activityLog, null, null, null);

        service.poll();

        verify(steamGetter).prefetchBatch(any());
        verify(steamGetter).clearCycleCache();
    }

    @Test
    void triggerManualCheck_processesOnlyGivenUser() {
        UserAccount user = new UserAccount(); user.setId(UUID.randomUUID());
        when(gameGetterChain.resolve(user)).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());

        schedulerService.triggerManualCheck(user);

        assertThat(registry.get("catapult.scheduler.manual-checks").counter().count())
            .isEqualTo(1.0);
        verify(userAccountRepository, org.mockito.Mockito.never())
            .findByBotEnabledTrueAndStatus(any());
    }

    @Test
    void triggerManualCheck_withSteamGetter_prefetchesOnlyThatUser() {
        SteamGameGetter steamGetter = mock(SteamGameGetter.class);
        when(steamGetter.prefetchBatch(any()))
            .thenReturn(CompletableFuture.completedFuture(null));
        UserAccount user = new UserAccount(); user.setId(UUID.randomUUID());
        user.setSteamId("steam-1");

        SchedulerService service = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.of(steamGetter), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(), PollCadences.always(), activityLog, null, null, null);
        when(gameGetterChain.resolve(user)).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());

        service.triggerManualCheck(user);

        verify(steamGetter).prefetchBatch(List.of(user));
        verify(steamGetter).clearCycleCache();
    }

    @Test
    void poll_skipsAccountsNotDue() {
        MockEnvironment env = new MockEnvironment()
            .withProperty(PollCadence.PREMIUM_KEY, "30")
            .withProperty(PollCadence.FREE_KEY, "60");
        PollCadence cadence = new PollCadence(env, mock(PremiumService.class));
        UserAccount recent = new UserAccount(); recent.setId(UUID.randomUUID()); recent.setSteamId("steam-1");
        UserAccount stale = new UserAccount(); stale.setId(UUID.randomUUID()); stale.setSteamId("steam-2");
        cadence.markPolled(recent.getId(), Instant.now().minusSeconds(30));
        cadence.markPolled(stale.getId(), Instant.now().minusSeconds(60));
        SteamGameGetter steamGetter = mock(SteamGameGetter.class);
        when(steamGetter.prefetchBatch(any())).thenReturn(CompletableFuture.completedFuture(null));
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE))
            .thenReturn(List.of(recent, stale));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.empty());
        SchedulerService service = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.of(steamGetter), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(),
            cadence, activityLog, null, null, null);

        service.poll();

        verify(steamGetter).prefetchBatch(List.of(stale));
        verify(gameGetterChain).resolve(stale);
        verify(gameGetterChain, never()).resolve(recent);
        assertThat(cadence.isDue(stale, Instant.now())).isFalse();
    }

    @Test
    void triggerManualCheck_ignoresCadence() {
        PollCadence cadence = mock(PollCadence.class);
        UserAccount user = new UserAccount(); user.setId(UUID.randomUUID());
        when(gameGetterChain.resolve(user)).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());
        SchedulerService service = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(),
            cadence, activityLog, null, null, null);

        service.triggerManualCheck(user);

        verify(gameGetterChain).resolve(user);
        verifyNoInteractions(cadence);
    }

    @Test
    void pollTrigger_firstRunsNow_thenEveryTick() {
        PollCadence cadence = mock(PollCadence.class);
        when(cadence.tickSeconds()).thenReturn(30L, 20L);
        SchedulerService service = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(),
            cadence, activityLog, null, null, null);
        Instant t0 = Instant.parse("2026-11-04T12:00:00Z");
        SimpleTriggerContext context = new SimpleTriggerContext(Clock.fixed(t0, ZoneOffset.UTC));
        Trigger trigger = service.pollTrigger();

        assertThat(trigger.nextExecution(context)).isEqualTo(t0);
        context.update(t0, t0, t0.plusSeconds(2));
        assertThat(trigger.nextExecution(context)).isEqualTo(t0.plusSeconds(30));
        // Re-read on each run: an override applies from the next tick
        assertThat(trigger.nextExecution(context)).isEqualTo(t0.plusSeconds(20));
    }

    @Test
    void onStartup_callsRefreshIncompleteBindings() {
        schedulerService.onStartup();

        verify(bindingService).refreshIncompleteBindings();
    }

    @Test
    void retryIncompleteBindings_callsRefreshIncompleteBindings() {
        schedulerService.retryIncompleteBindings();

        verify(bindingService).refreshIncompleteBindings();
    }

    @Test
    void scheduler_skips_mock_accounts_without_simulation() {
        UserAccount real = new UserAccount(); real.setId(UUID.randomUUID()); real.setTwitchId("12345");
        UserAccount fictitious = new UserAccount(); fictitious.setId(UUID.randomUUID()); fictitious.setTwitchId("mock-1");
        SteamGameGetter steamGetter = mock(SteamGameGetter.class);
        when(steamGetter.prefetchBatch(any())).thenReturn(CompletableFuture.completedFuture(null));
        real.setSteamId("steam-1");
        fictitious.setSteamId("steam-2");
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE))
            .thenReturn(List.of(real, fictitious));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.empty());
        SchedulerService service = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.of(steamGetter), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(), PollCadences.always(), activityLog, null, null, null);

        service.poll();

        verify(gameGetterChain).resolve(real);
        verify(gameGetterChain, never()).resolve(fictitious);
        verify(steamGetter).prefetchBatch(List.of(real));
    }

    @Test
    void scheduler_polls_mock_accounts_under_simulation() {
        UserAccount fictitious = new UserAccount(); fictitious.setId(UUID.randomUUID()); fictitious.setTwitchId("mock-1");
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE))
            .thenReturn(List.of(fictitious));
        when(gameGetterChain.resolve(any())).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(any())).thenReturn(Optional.empty());
        SchedulerService service = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.of(mock(SimulationGate.class)), SiteRoles.active(), PollCadences.always(), activityLog, null, null, null);

        service.poll();

        verify(gameGetterChain).resolve(fictitious);
    }

    @Test
    void poll_doesNothingOnStandby() {
        SchedulerService standby = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.standby(), PollCadences.always(), activityLog, null, null, null);

        standby.poll();

        verifyNoInteractions(gameGetterChain, eventPublisher, userAccountRepository);
    }

    // --- Detection trace of a member in debug mode ---

    private static final DetectedGame DOOM = new DetectedGame("379720", GameBinding.SourceType.STEAM, "DOOM");
    private static final DetectedGame QUAKE = new DetectedGame("2310", GameBinding.SourceType.STEAM, "Quake");

    /** Runs a manual check of {@code user}, in debug mode, and returns the recorded trace. */
    private RawExchange tracedCycle(UserAccount user) {
        return tracedCycles(user, 1, true);
    }

    /**
     * Runs {@code cycles} manual checks, or scheduled polls, of {@code user} on one service, in debug mode, and returns
     * the last trace.
     */
    private RawExchange tracedCycles(UserAccount user, int cycles, boolean manual) {
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(user));
        DebugMemberRegistry debugMembers = mock(DebugMemberRegistry.class);
        DebugExchangeRecorder recorder = mock(DebugExchangeRecorder.class);
        when(debugMembers.modeOf(user.getId()))
            .thenReturn(Optional.of(new DebugMemberRegistry.DebugMode(user.getId(), false)));
        SchedulerService traced = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(),
            PollCadences.always(), activityLog, debugMembers, recorder, null);

        for (int i = 0; i < cycles; i++) {
            if (manual) {
                traced.triggerManualCheck(user);
            } else {
                traced.poll();
            }
        }

        assertThat(DetectionTrace.active()).isFalse();
        ArgumentCaptor<RawExchange> raw = ArgumentCaptor.forClass(RawExchange.class);
        verify(recorder, org.mockito.Mockito.times(cycles)).record(eq(user.getId()), eq(Direction.OUT), raw.capture(),
            eq("detection.cycle"), eq(false), eq("detection"));
        return raw.getValue();
    }

    private static JsonNode outcome(RawExchange raw) {
        return JsonMapper.builder().build()
            .readTree(new String(raw.requestBody(), StandardCharsets.UTF_8)).path("outcome");
    }

    private static UserAccount member() {
        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());
        return user;
    }

    @Test
    void detectRecordsTheOutcomeChanged() {
        UserAccount user = member();
        when(gameGetterChain.resolve(user)).thenReturn(Optional.of(QUAKE));
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.of(DOOM));
        when(gameStateService.hasChanged(user, QUAKE)).thenReturn(true);

        JsonNode outcome = outcome(tracedCycle(user));

        assertThat(outcome.path("outcome").asString()).isEqualTo("changed");
        assertThat(outcome.at("/from/sourceName").asString()).isEqualTo("DOOM");
        assertThat(outcome.at("/to/sourceName").asString()).isEqualTo("Quake");
        assertThat(outcome.at("/to/sourceId").asString()).isEqualTo("2310");
    }

    @Test
    void detectStillAppliesAChangeWhenTheTraceCannotReadThePreviousGame() {
        UserAccount user = member();
        when(gameGetterChain.resolve(user)).thenReturn(Optional.of(QUAKE));
        when(gameStateService.getLastKnownGame(user)).thenThrow(new IllegalStateException("db down"));
        when(gameStateService.hasChanged(user, QUAKE)).thenReturn(true);

        JsonNode outcome = outcome(tracedCycle(user));

        assertThat(outcome.path("outcome").asString()).isEqualTo("changed");
        assertThat(outcome.has("from")).isFalse();
        verify(gameStateService).updateState(user, QUAKE);
        verify(eventPublisher).publishEvent(any(GameDetectedEvent.class));
    }

    @Test
    void detectRecordsTheOutcomeUnchanged() {
        UserAccount user = member();
        when(gameGetterChain.resolve(user)).thenReturn(Optional.of(DOOM));
        when(gameStateService.hasChanged(user, DOOM)).thenReturn(false);

        JsonNode outcome = outcome(tracedCycle(user));

        assertThat(outcome.path("outcome").asString()).isEqualTo("unchanged");
        assertThat(outcome.at("/game/sourceName").asString()).isEqualTo("DOOM");
    }

    @Test
    void detectRecordsTheOutcomeUnconfirmed_forAFirstCycleWithoutTheGame() {
        UserAccount user = member();
        when(gameGetterChain.resolve(user)).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.of(DOOM));

        JsonNode outcome = outcome(tracedCycles(user, 1, false));

        assertThat(outcome.path("outcome").asString()).isEqualTo("unconfirmed");
        assertThat(outcome.at("/game/sourceName").asString()).isEqualTo("DOOM");
    }

    @Test
    void detectRecordsTheOutcomeCleared() {
        UserAccount user = member();
        when(gameGetterChain.resolve(user)).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.of(DOOM));

        JsonNode outcome = outcome(tracedCycles(user, 2, false));

        assertThat(outcome.path("outcome").asString()).isEqualTo("cleared");
        assertThat(outcome.at("/from/sourceName").asString()).isEqualTo("DOOM");
    }

    @Test
    void detectRecordsTheOutcomeNothing() {
        UserAccount user = member();
        when(gameGetterChain.resolve(user)).thenReturn(Optional.empty());
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());

        assertThat(outcome(tracedCycle(user)).path("outcome").asString()).isEqualTo("nothing");
    }

    @Test
    void detectRecordsTheOutcomeFrozen() {
        UserAccount user = member();
        when(gameGetterChain.resolve(user)).thenThrow(new ProviderStoppedException(GetterConfig.Provider.XBOX));

        RawExchange raw = tracedCycle(user);

        assertThat(outcome(raw).path("outcome").asString()).isEqualTo("frozen");
        assertThat(outcome(raw).path("provider").asString()).isEqualTo("XBOX");
        assertThat(raw.error()).isNull();
    }

    @Test
    void detectRecordsTheOutcomeTimeout() {
        UserAccount user = member();
        when(gameGetterChain.resolve(user))
            .thenThrow(new DetectionTimeoutException("Steam", new java.util.concurrent.TimeoutException()));

        RawExchange raw = tracedCycle(user);

        assertThat(outcome(raw).path("outcome").asString()).isEqualTo("timeout");
        assertThat(outcome(raw).path("message").asString()).isEqualTo("Steam did not answer in time");
        assertThat(raw.error()).isEqualTo("Steam did not answer in time");
    }

    @Test
    void detectRecordsTheCycleEvenWhenTheChainFails() {
        UserAccount user = member();
        when(gameGetterChain.resolve(user)).thenThrow(new IllegalStateException("db down"));

        DebugMemberRegistry debugMembers = mock(DebugMemberRegistry.class);
        DebugExchangeRecorder recorder = mock(DebugExchangeRecorder.class);
        when(debugMembers.modeOf(user.getId()))
            .thenReturn(Optional.of(new DebugMemberRegistry.DebugMode(user.getId(), false)));
        SchedulerService traced = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(),
            PollCadences.always(), activityLog, debugMembers, recorder, null);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> traced.triggerManualCheck(user))
            .hasMessage("db down");
        assertThat(DetectionTrace.active()).isFalse();
        verify(recorder).record(eq(user.getId()), eq(Direction.OUT), any(), eq("detection.cycle"), eq(false),
            eq("detection"));
    }

    @Test
    void detectOpensNoTraceOutsideDebug() {
        UserAccount user = member();
        DebugMemberRegistry debugMembers = mock(DebugMemberRegistry.class);
        DebugExchangeRecorder recorder = mock(DebugExchangeRecorder.class);
        when(debugMembers.modeOf(user.getId())).thenReturn(Optional.empty());
        when(gameGetterChain.resolve(user)).thenReturn(Optional.of(DOOM));
        when(gameStateService.hasChanged(user, DOOM)).thenReturn(true);
        SchedulerService plain = new SchedulerService(
            userAccountRepository, gameGetterChain, gameStateService, eventPublisher, registry,
            Optional.empty(), Optional.empty(), bindingService, SimulationGates.none(), SiteRoles.active(),
            PollCadences.always(), activityLog, debugMembers, recorder, null);

        plain.triggerManualCheck(user);

        verifyNoInteractions(recorder);
        // the previous game is only looked up for the trace
        verify(gameStateService, never()).getLastKnownGame(user);
    }

    @Test
    void manualCheckRunsFresh() {
        UserAccount user = new UserAccount(); user.setId(UUID.randomUUID());
        java.util.concurrent.atomic.AtomicBoolean fresh = new java.util.concurrent.atomic.AtomicBoolean();
        when(gameGetterChain.resolve(user)).thenAnswer(i -> {
            fresh.set(fr.enimaloc.catapult.getter.FreshDetection.required());
            return Optional.empty();
        });
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());

        schedulerService.triggerManualCheck(user);

        assertThat(fresh).isTrue();
    }

    @Test
    void scheduledPollIsNotFresh() {
        UserAccount user = new UserAccount(); user.setId(UUID.randomUUID());
        java.util.concurrent.atomic.AtomicBoolean fresh = new java.util.concurrent.atomic.AtomicBoolean(true);
        when(userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenReturn(List.of(user));
        when(gameGetterChain.resolve(user)).thenAnswer(i -> {
            fresh.set(fr.enimaloc.catapult.getter.FreshDetection.required());
            return Optional.empty();
        });
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());

        schedulerService.poll();

        assertThat(fresh).isFalse();
    }
}
