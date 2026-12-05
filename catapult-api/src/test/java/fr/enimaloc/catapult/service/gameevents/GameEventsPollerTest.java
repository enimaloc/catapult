package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GameMapping;
import fr.enimaloc.catapult.domain.binding.GetterConfig;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEventPublisher;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookRepository;
import fr.enimaloc.catapult.service.ActivityLogService;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.emergency.EmergencyStopService;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.Resolved;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import fr.enimaloc.catapult.service.notification.TwitchatEventActionService;
import fr.enimaloc.catapult.service.notification.TwitchatWidgetSettingsService;
import fr.enimaloc.catapult.service.premium.PremiumService;
import fr.enimaloc.catapult.site.SiteRole;
import fr.enimaloc.catapult.domain.twitchat.TwitchatEventAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GameEventsPollerTest {

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-03T20:00:00Z"));
    private final Clock clock = new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };

    private final GameStateService gameState = mock(GameStateService.class);
    private final StreamStateService streams = mock(StreamStateService.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final PremiumService premium = mock(PremiumService.class);
    private final SiteRole siteRole = mock(SiteRole.class);
    private final GameEventsGate gate = mock(GameEventsGate.class);
    private final GameBindingRepository bindings = mock(GameBindingRepository.class);
    private final EmergencyStopService emergency = mock(EmergencyStopService.class);
    private final WebhookRepository webhooks = mock(WebhookRepository.class);
    private final TwitchatWidgetSettingsService widget = mock(TwitchatWidgetSettingsService.class);
    private final TwitchatEventActionService twitchatActions = mock(TwitchatEventActionService.class);
    private final IgdbService igdb = mock(IgdbService.class);
    private final GameMappingRepository mappings = mock(GameMappingRepository.class);
    private final GameEventRuleService rules = mock(GameEventRuleService.class);
    private final OutboundEventPublisher publisher = mock(OutboundEventPublisher.class);
    private final ActivityLogService activityLog = mock(ActivityLogService.class);
    private final StatsReader steam = mock(StatsReader.class);

    private final Map<UUID, DetectedGame> games = new HashMap<>();
    private final List<ReadResult> readings = new ArrayList<>();
    private GameEventsPoller poller;
    private UserAccount user;
    private GameBinding binding;
    private final DetectedGame cs2 = new DetectedGame("730", GameBinding.SourceType.STEAM, "Counter-Strike 2");

    @BeforeEach
    void setUp() {
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        games.put(user.getId(), cs2);
        binding = new GameBinding();
        binding.setUser(user);
        binding.setSourceType(GameBinding.SourceType.STEAM);
        binding.setSourceId("730");
        binding.setTwitchGameId("32399");
        binding.setTwitchGameName("Counter-Strike");

        when(siteRole.isActive()).thenReturn(true);
        when(gameState.lastKnownGames()).thenAnswer(inv -> Map.copyOf(games));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        when(streams.isLive(user)).thenReturn(true);
        when(gate.rolledOut(user)).thenReturn(true);
        Webhook hook = new Webhook();
        hook.setEvents("*");
        when(webhooks.findByUserAndEnabledTrue(user)).thenReturn(List.of(hook));
        when(bindings.findByUserAndSourceIdAndSourceType(eq(user), anyString(), any())).thenReturn(Optional.of(binding));
        when(igdb.resolveDetected(any(), any(), any())).thenReturn(Optional.empty());
        when(rules.rulesFor(eq(user), any())).thenReturn(List.of());
        when(steam.provider()).thenReturn(ProviderKey.STEAM);
        when(steam.covers(any(), any())).thenReturn(true);
        when(steam.resolve(eq(user), any(), any())).thenReturn(Optional.of(new Resolved(ProviderKey.STEAM, "730")));
        when(steam.read(eq(user), any(), any())).thenAnswer(inv -> readings.isEmpty()
                ? new ReadResult.Skipped("none") : readings.removeFirst());

        poller = new GameEventsPoller(gameState, streams, users, premium, siteRole, gate, bindings, emergency, webhooks,
                widget, twitchatActions, new GameEventSources(List.of(steam), igdb, mappings), rules, publisher,
                activityLog, new GameEventsProperties(),
                List.of(steam), Runnable::run, clock);
    }

    private static Achievement achievement(String id) {
        return new Achievement(id, "n" + id, "d" + id, "icon", true, null, null, null, false);
    }

    private static ReadResult reading(String... achievements) {
        Map<String, Achievement> unlocked = new HashMap<>();
        for (String id : achievements) {
            unlocked.put(id, achievement(id));
        }
        return new ReadResult.Ok(new Snapshot(unlocked, Map.of()));
    }

    private void tick(Duration later) {
        now.set(now.get().plus(later));
        poller.tick();
    }

    @Test
    void aSourceThatDoesNotCoverTheGameIsNeitherResolvedNorRead() {
        when(igdb.resolveDetected(any(), any(), any())).thenReturn(Optional.of(new IgdbService.IgdbGame("1905",
                "Counter-Strike 2")));
        when(steam.covers(cs2, "1905")).thenReturn(false);

        poller.tick();

        verify(steam, never()).resolve(any(), any(), any());
        verify(steam, never()).read(any(), any(), any());
    }

    @Test
    void anAdminsChoiceOfSourcesWinsOverTheCoverage() {
        when(steam.covers(any(), any())).thenReturn(false);
        GameMapping mapping = new GameMapping();
        mapping.setEventProvidersOverridden(true);
        mapping.getEventProviders().add("steam");
        when(mappings.findBySourceTypeAndSourceId(GameBinding.SourceType.STEAM, "730")).thenReturn(Optional.of(mapping));

        poller.tick();

        verify(steam).resolve(eq(user), eq(cs2), any());
    }

    @Test
    void notLiveNoRead() {
        when(streams.isLive(user)).thenReturn(false);
        poller.tick();
        verify(steam, never()).read(any(), any(), any());
    }

    @Test
    void botOffNoRead() {
        user.setBotEnabled(false);
        poller.tick();
        verify(steam, never()).read(any(), any(), any());
    }

    @Test
    void ignoredBindingNoRead() {
        binding.setIgnored(true);
        poller.tick();
        verify(steam, never()).read(any(), any(), any());
    }

    @Test
    void standbyNoRead() {
        when(siteRole.isActive()).thenReturn(false);
        poller.tick();
        verifyNoInteractions(steam);
    }

    @Test
    void closedExperimentNoRead() {
        when(gate.rolledOut(user)).thenReturn(false);
        poller.tick();
        verify(steam, never()).read(any(), any(), any());
    }

    @Test
    void noDestinationNoRead() {
        Webhook other = new Webhook();
        other.setEvents("stream.started");
        when(webhooks.findByUserAndEnabledTrue(user)).thenReturn(List.of(other));

        poller.tick();

        verify(steam, never()).resolve(any(), any(), any());
        verify(steam, never()).read(any(), any(), any());
    }

    @Test
    void aTwitchatActionIsADestination() {
        when(webhooks.findByUserAndEnabledTrue(user)).thenReturn(List.of());
        when(widget.isEnabled(user)).thenReturn(true);
        when(twitchatActions.enabledActions(user, TwitchatNotificationEventType.STAT_CHANGED))
                .thenReturn(List.of(new TwitchatEventAction()));

        poller.tick();

        verify(steam).read(eq(user), any(), any());
    }

    @Test
    void premiumEvery30sFreeEvery120s() {
        when(premium.isPremium(user)).thenReturn(true);
        poller.tick();
        tick(Duration.ofSeconds(20));
        tick(Duration.ofSeconds(15));
        verify(steam, times(2)).read(eq(user), any(), any());

        when(premium.isPremium(user)).thenReturn(false);
        tick(Duration.ofSeconds(60));
        verify(steam, times(2)).read(eq(user), any(), any());
        tick(Duration.ofSeconds(65));
        verify(steam, times(3)).read(eq(user), any(), any());
    }

    @Test
    void firstPollIsBaselineThenEmits() {
        readings.add(reading("A"));
        readings.add(reading("A", "B"));

        poller.tick();
        verify(publisher, never()).achievementUnlocked(any(), any(), any(), any(), any(), any());
        tick(Duration.ofSeconds(120));

        verify(publisher, times(1)).achievementUnlocked(eq(user), eq("32399"), eq("Counter-Strike"), eq("steam"),
                eq(new OutboundData.AchievementInfo("B", "nB", "dB", "icon", null, null, null)), any());
    }

    @Test
    void gameChangeDropsStateAndRebaselines() {
        readings.add(reading("A"));
        readings.add(reading("A", "B"));
        poller.tick();

        games.put(user.getId(), new DetectedGame("440", GameBinding.SourceType.STEAM, "TF2"));
        tick(Duration.ofSeconds(120));

        verify(publisher, never()).achievementUnlocked(any(), any(), any(), any(), any(), any());
        verify(steam, times(2)).resolve(eq(user), any(), any());
    }

    @Test
    void endOfLiveDropsState() {
        readings.add(reading("A"));
        readings.add(reading("A", "B"));
        poller.tick();
        when(streams.isLive(user)).thenReturn(false);
        tick(Duration.ofSeconds(120));
        when(streams.isLive(user)).thenReturn(true);
        tick(Duration.ofSeconds(120));

        verify(publisher, never()).achievementUnlocked(any(), any(), any(), any(), any(), any());
    }

    @Test
    void failedReadKeepsBaseline() {
        readings.add(reading("A"));
        readings.add(new ReadResult.Skipped("outage"));
        readings.add(reading("A", "B"));

        poller.tick();
        tick(Duration.ofSeconds(120));
        tick(Duration.ofSeconds(120));

        verify(publisher, times(1)).achievementUnlocked(any(), any(), any(), eq("steam"), any(), any());
    }

    @Test
    void emergencyStoppedProviderSkipped() {
        when(emergency.isStopped(user, GetterConfig.Provider.STEAM)).thenReturn(true);
        poller.tick();
        verify(steam, never()).read(any(), any(), any());
    }

    @Test
    void burstLogsAndEmitsNothing() {
        readings.add(reading());
        String[] many = new String[11];
        for (int i = 0; i < many.length; i++) {
            many[i] = "a" + i;
        }
        readings.add(reading(many));
        readings.add(reading(java.util.stream.Stream.concat(java.util.Arrays.stream(many), java.util.stream.Stream.of("z"))
                .toArray(String[]::new)));

        poller.tick();
        tick(Duration.ofSeconds(120));
        verify(publisher, never()).achievementUnlocked(any(), any(), any(), any(), any(), any());
        verify(activityLog).addEntry(eq(user.getId()), eq("INFO"), anyString());

        tick(Duration.ofSeconds(120));
        verify(publisher, times(1)).achievementUnlocked(any(), any(), any(), any(), any(), any());
    }

    @Test
    void steamRuleStatsAreAskedAndThresholdsPublished() {
        when(rules.rulesFor(eq(user), any())).thenReturn(List.of(new RuleSpec(ProviderKey.STEAM, "total_kills",
                new BigDecimal("100"), RuleSpec.Direction.UP)));
        readings.add(new ReadResult.Ok(new Snapshot(Map.of(), Map.of("total_kills",
                StatValue.of("Kills", 95)))));
        readings.add(new ReadResult.Ok(new Snapshot(Map.of(), Map.of("total_kills",
                StatValue.of("Kills", 101)))));

        poller.tick();
        tick(Duration.ofSeconds(120));

        verify(steam, times(2)).read(eq(user), any(), eq(java.util.Set.of("total_kills")));
        verify(publisher).thresholdCrossed(eq(user), eq("32399"), eq("Counter-Strike"), eq("steam"),
                eq(new OutboundData.StatDelta("total_kills", "Kills", "95", "101", new BigDecimal("95"),
                        new BigDecimal("101"))), eq(new BigDecimal("100")), eq(true), any());
    }

    @Test
    void aMemberNotDueCostsNoQuery() {
        poller.tick();
        tick(Duration.ofSeconds(5));
        tick(Duration.ofSeconds(5));

        verify(users, times(1)).findById(user.getId());
    }

    @Test
    void anIneligibleMemberIsCheckedAgainAMinuteLater() {
        when(streams.isLive(user)).thenReturn(false);
        poller.tick();
        tick(Duration.ofSeconds(30));
        verify(users, times(1)).findById(user.getId());
        tick(Duration.ofSeconds(31));
        verify(users, times(2)).findById(user.getId());
    }

    @Test
    void aGameChangeIsReadWithoutWaitingForTheCadence() {
        poller.tick();
        games.put(user.getId(), new DetectedGame("440", GameBinding.SourceType.STEAM, "TF2"));
        tick(Duration.ofSeconds(5));

        verify(steam, times(2)).read(eq(user), any(), any());
    }

    @Test
    void aProviderNotFoundAtFirstIsLookedUpAgainLater() {
        when(steam.resolve(eq(user), any(), any())).thenReturn(Optional.empty())
                .thenReturn(Optional.of(new Resolved(ProviderKey.STEAM, "730")));

        poller.tick();
        tick(Duration.ofSeconds(120));
        verify(steam, never()).read(any(), any(), any());
        tick(Duration.ofSeconds(200));
        verify(steam, times(1)).read(eq(user), any(), any());
    }

    @Test
    void anEmergencyStopForgetsTheProvidersReference() {
        readings.add(reading("A"));
        readings.add(reading("A", "B"));
        readings.add(reading("A", "B", "C"));
        poller.tick();
        when(emergency.isStopped(user, GetterConfig.Provider.STEAM)).thenReturn(true);
        tick(Duration.ofSeconds(120));
        when(emergency.isStopped(user, GetterConfig.Provider.STEAM)).thenReturn(false);
        tick(Duration.ofSeconds(120));
        tick(Duration.ofSeconds(120));

        verify(publisher, times(1)).achievementUnlocked(any(), any(), any(), any(),
                eq(new OutboundData.AchievementInfo("C", "nC", "dC", "icon", null, null, null)), any());
        verify(publisher, times(1)).achievementUnlocked(any(), any(), any(), any(), any(), any());
    }
}
