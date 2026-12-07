package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GameMapping;
import fr.enimaloc.catapult.domain.binding.GetterConfig;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEventPublisher;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.service.ActivityLogService;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.emergency.EmergencyStopService;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.Resolved;
import fr.enimaloc.catapult.service.gsi.RecentMatchEnds;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import fr.enimaloc.catapult.service.premium.PremiumService;
import fr.enimaloc.catapult.site.SiteRole;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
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
    private final GameEventRouteService routes = mock(GameEventRouteService.class);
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
    private static final UUID DISCORD = UUID.randomUUID();
    private static final UUID SLACK = UUID.randomUUID();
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
        when(routes.hasAnyRoute(user)).thenReturn(true);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), any())).thenReturn(new Targets(Set.of(DISCORD), false));
        when(routes.resolveRule(any())).thenReturn(Targets.NONE);
        when(bindings.findByUserAndSourceIdAndSourceType(eq(user), anyString(), any())).thenReturn(Optional.of(binding));
        when(igdb.resolveDetected(any(), any(), any())).thenReturn(Optional.empty());
        when(rules.rulesFor(eq(user), any())).thenReturn(List.of());
        when(steam.provider()).thenReturn(ProviderKey.STEAM);
        when(steam.producesAchievements()).thenReturn(true);
        when(steam.covers(any(), any())).thenReturn(true);
        when(steam.resolve(eq(user), any(), any())).thenReturn(Optional.of(new Resolved(ProviderKey.STEAM, "730")));
        when(steam.read(eq(user), any(), any(), anyBoolean())).thenAnswer(inv -> readings.isEmpty()
                ? new ReadResult.Skipped("none") : readings.removeFirst());
        // a grace's reading of the matches alone, counted here as a reading with the matches
        when(steam.readMatches(eq(user), any())).thenCallRealMethod();

        poller = new GameEventsPoller(gameState, streams, users, premium, siteRole, gate, bindings, emergency, routes,
                new GameEventSources(List.of(steam), igdb, mappings), rules, publisher, activityLog,
                new GameEventsProperties(),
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
        verify(steam, never()).read(any(), any(), any(), anyBoolean());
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
        verify(steam, never()).read(any(), any(), any(), anyBoolean());
    }

    @Test
    void botOffNoRead() {
        user.setBotEnabled(false);
        poller.tick();
        verify(steam, never()).read(any(), any(), any(), anyBoolean());
    }

    @Test
    void ignoredBindingNoRead() {
        binding.setIgnored(true);
        poller.tick();
        verify(steam, never()).read(any(), any(), any(), anyBoolean());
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
        verify(steam, never()).read(any(), any(), any(), anyBoolean());
    }

    @Test
    void memberWithoutAnyRouteIsNotRead() {
        when(routes.hasAnyRoute(user)).thenReturn(false);

        poller.tick();

        verify(steam, never()).resolve(any(), any(), any());
        verify(steam, never()).read(any(), any(), any(), anyBoolean());
    }

    @Test
    void providerWhoseLinesAllResolveEmptyIsNotRead() {
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), any())).thenReturn(Targets.NONE);
        UUID ruleId = UUID.randomUUID();
        when(rules.rulesFor(eq(user), any())).thenReturn(List.of(new RuleSpec(ruleId, ProviderKey.STEAM,
                "total_kills", null, null)));

        poller.tick();

        verify(steam, never()).read(any(), any(), any(), anyBoolean());
    }

    @Test
    void aRuleWithADestinationIsEnoughToReadItsProvider() {
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), any())).thenReturn(Targets.NONE);
        UUID ruleId = UUID.randomUUID();
        when(rules.rulesFor(eq(user), any())).thenReturn(List.of(new RuleSpec(ruleId, ProviderKey.STEAM,
                "total_kills", null, null)));
        when(routes.resolveRule(ruleId)).thenReturn(new Targets(Set.of(), true));

        poller.tick();

        verify(steam).read(eq(user), any(), any(), anyBoolean());
    }

    @Test
    void eachEventIsPublishedWithTheTargetsOfItsLine() {
        Targets achievements = new Targets(Set.of(DISCORD), false);
        Targets notable = new Targets(Set.of(), true);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.ACHIEVEMENTS)))
                .thenReturn(achievements);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.NOTABLE_STATS)))
                .thenReturn(notable);
        readings.add(new ReadResult.Ok(new Snapshot(Map.of(), Map.of("achievements", StatValue.of("Achievements", 1)))));
        readings.add(new ReadResult.Ok(new Snapshot(Map.of("B", achievement("B")),
                Map.of("achievements", StatValue.of("Achievements", 2)))));

        poller.tick();
        tick(Duration.ofSeconds(120));

        verify(publisher).achievementUnlocked(eq(user), any(), any(), eq("steam"), any(), eq(achievements));
        verify(publisher).statChanged(eq(user), any(), any(), eq("steam"), any(), eq(notable));
    }

    @Test
    void aLineWithoutDestinationSendsNothing() {
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.NOTABLE_STATS)))
                .thenReturn(Targets.NONE);
        readings.add(new ReadResult.Ok(new Snapshot(Map.of(), Map.of("achievements", StatValue.of("Achievements", 1)))));
        readings.add(new ReadResult.Ok(new Snapshot(Map.of("B", achievement("B")),
                Map.of("achievements", StatValue.of("Achievements", 2)))));

        poller.tick();
        tick(Duration.ofSeconds(120));

        verify(publisher).achievementUnlocked(eq(user), any(), any(), eq("steam"), any(), any());
        verify(publisher, never()).statChanged(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aStatWithTwoOriginsGoesToTheUnionOfTheirDestinations() {
        UUID ruleId = UUID.randomUUID();
        when(rules.rulesFor(eq(user), any())).thenReturn(List.of(new RuleSpec(ruleId, ProviderKey.STEAM,
                "achievements", null, null)));
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.NOTABLE_STATS)))
                .thenReturn(new Targets(Set.of(DISCORD), false));
        when(routes.resolveRule(ruleId)).thenReturn(new Targets(Set.of(DISCORD, SLACK), true));
        readings.add(new ReadResult.Ok(new Snapshot(Map.of(), Map.of("achievements", StatValue.of("Achievements", 1)))));
        readings.add(new ReadResult.Ok(new Snapshot(Map.of(), Map.of("achievements", StatValue.of("Achievements", 2)))));

        poller.tick();
        tick(Duration.ofSeconds(120));

        verify(publisher, times(1)).statChanged(eq(user), any(), any(), eq("steam"), any(),
                eq(new Targets(Set.of(DISCORD, SLACK), true)));
    }

    @Test
    void incompleteBindingResolvesWithTheIncompleteFlag() {
        binding.setStatus(GameBinding.Status.INCOMPLETE);

        poller.tick();

        verify(routes).resolve(user, binding, null, true, EventLineKind.ACHIEVEMENTS);
    }

    @Test
    void aVariantResolvesWithItsParentCard() {
        GameBinding variant = new GameBinding();
        variant.setUser(user);
        variant.setSourceType(GameBinding.SourceType.BATTLENET);
        variant.setSourceId("WoW:Forever");
        GameBinding parent = new GameBinding();
        parent.setSourceType(GameBinding.SourceType.BATTLENET);
        parent.setSourceId("WoW");
        when(bindings.findByUserAndSourceIdAndSourceType(user, "WoW:Forever", GameBinding.SourceType.BATTLENET))
                .thenReturn(Optional.of(variant));
        when(bindings.findByUserAndSourceIdAndSourceType(user, "WoW", GameBinding.SourceType.BATTLENET))
                .thenReturn(Optional.of(parent));
        games.put(user.getId(), new DetectedGame("WoW:Forever", GameBinding.SourceType.BATTLENET, "WoW"));

        poller.tick();

        verify(routes).resolve(user, variant, parent, false, EventLineKind.ACHIEVEMENTS);
    }

    @Test
    void targetsAreResolvedOncePerReading() {
        poller.tick();

        verify(routes, times(1)).resolve(user, binding, null, false, EventLineKind.ACHIEVEMENTS);
        verify(routes, times(1)).resolve(user, binding, null, false, EventLineKind.NOTABLE_STATS);
    }

    @Test
    void aProviderNotReadForLackOfDestinationStartsOverFromANewReference() {
        readings.add(reading("A"));
        readings.add(reading("A", "B", "C"));
        readings.add(reading("A", "B", "C", "D"));
        poller.tick();
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), any())).thenReturn(Targets.NONE);
        tick(Duration.ofSeconds(120));
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), any())).thenReturn(new Targets(Set.of(DISCORD), false));
        tick(Duration.ofSeconds(120));
        tick(Duration.ofSeconds(120));

        verify(publisher, times(1)).achievementUnlocked(any(), any(), any(), any(), any(), any());
        verify(publisher).achievementUnlocked(any(), any(), any(), any(),
                eq(new OutboundData.AchievementInfo("D", "nD", "dD", "icon", null, null, null)), any());
    }

    @Test
    void premiumEvery30sFreeEvery120s() {
        when(premium.isPremium(user)).thenReturn(true);
        poller.tick();
        tick(Duration.ofSeconds(20));
        tick(Duration.ofSeconds(15));
        verify(steam, times(2)).read(eq(user), any(), any(), anyBoolean());

        when(premium.isPremium(user)).thenReturn(false);
        tick(Duration.ofSeconds(60));
        verify(steam, times(2)).read(eq(user), any(), any(), anyBoolean());
        tick(Duration.ofSeconds(65));
        verify(steam, times(3)).read(eq(user), any(), any(), anyBoolean());
    }

    @Test
    void aLocalRefusalIsReadAgainAtTheNextTick_notACadenceLater() {
        // another member's reading held the site's slot: nothing was sent for this one
        readings.add(new ReadResult.Skipped("NotSent", true));
        readings.add(reading("A"));
        readings.add(reading("A", "B"));

        poller.tick();
        tick(Duration.ofSeconds(5));
        verify(steam, times(2)).read(eq(user), any(), any(), anyBoolean());

        // the retry was not a poll of its own: the cadence still runs from the first one
        tick(Duration.ofSeconds(5));
        verify(steam, times(2)).read(eq(user), any(), any(), anyBoolean());
        tick(Duration.ofSeconds(110));
        verify(steam, times(3)).read(eq(user), any(), any(), anyBoolean());
        verify(publisher, times(1)).achievementUnlocked(eq(user), any(), any(), eq("steam"), any(), any());
    }

    @Test
    void localRefusalsAreRetriedTwiceAtMostPerCadence() {
        for (int i = 0; i < 10; i++) {
            readings.add(new ReadResult.Skipped("NotSent", true));
        }

        poller.tick();
        for (int i = 0; i < 5; i++) {
            tick(Duration.ofSeconds(5));
        }
        // the poll, then two retries; the rest waits for the cadence
        verify(steam, times(3)).read(eq(user), any(), any(), anyBoolean());

        tick(Duration.ofSeconds(95));
        verify(steam, times(4)).read(eq(user), any(), any(), anyBoolean());
        tick(Duration.ofSeconds(5));
        tick(Duration.ofSeconds(5));
        tick(Duration.ofSeconds(5));
        verify(steam, times(6)).read(eq(user), any(), any(), anyBoolean());
    }

    @Test
    void anOtherSkipWaitsForTheCadence() {
        readings.add(new ReadResult.Skipped("ChessUnavailableException"));

        poller.tick();
        tick(Duration.ofSeconds(5));
        tick(Duration.ofSeconds(5));

        verify(steam, times(1)).read(eq(user), any(), any(), anyBoolean());
    }

    @Test
    void aRetryReadsOnlyTheProviderRefusedLocally() {
        StatsReader xbox = mock(StatsReader.class);
        when(xbox.provider()).thenReturn(ProviderKey.XBOX);
        when(xbox.producesAchievements()).thenReturn(true);
        when(xbox.covers(any(), any())).thenReturn(true);
        when(xbox.resolve(eq(user), any(), any())).thenReturn(Optional.of(new Resolved(ProviderKey.XBOX, "x")));
        List<ReadResult> xboxReadings = new ArrayList<>(List.of(new ReadResult.Skipped("NotSent", true),
                new ReadResult.Skipped("NotSent", true), reading("A")));
        when(xbox.read(eq(user), any(), any(), anyBoolean())).thenAnswer(inv -> xboxReadings.isEmpty()
                ? new ReadResult.Skipped("none") : xboxReadings.removeFirst());
        readings.add(reading("A"));
        poller = new GameEventsPoller(gameState, streams, users, premium, siteRole, gate, bindings, emergency, routes,
                new GameEventSources(List.of(steam, xbox), igdb, mappings), rules, publisher, activityLog,
                new GameEventsProperties(), List.of(steam, xbox), Runnable::run, clock);

        poller.tick();
        tick(Duration.ofSeconds(5));
        tick(Duration.ofSeconds(5));
        tick(Duration.ofSeconds(5));

        verify(steam, times(1)).read(eq(user), any(), any(), anyBoolean());
        // refused twice, read on the third tick, then left alone until the cadence
        verify(xbox, times(3)).read(eq(user), any(), any(), anyBoolean());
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
        verify(steam, never()).read(any(), any(), any(), anyBoolean());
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
        UUID ruleId = UUID.randomUUID();
        when(rules.rulesFor(eq(user), any())).thenReturn(List.of(new RuleSpec(ruleId, ProviderKey.STEAM, "total_kills",
                new BigDecimal("100"), RuleSpec.Direction.UP)));
        when(routes.resolveRule(ruleId)).thenReturn(new Targets(Set.of(SLACK), false));
        readings.add(new ReadResult.Ok(new Snapshot(Map.of(), Map.of("total_kills",
                StatValue.of("Kills", 95)))));
        readings.add(new ReadResult.Ok(new Snapshot(Map.of(), Map.of("total_kills",
                StatValue.of("Kills", 101)))));

        poller.tick();
        tick(Duration.ofSeconds(120));

        verify(steam, times(2)).read(eq(user), any(), eq(java.util.Set.of("total_kills")), anyBoolean());
        verify(publisher).thresholdCrossed(eq(user), eq("32399"), eq("Counter-Strike"), eq("steam"),
                eq(new OutboundData.StatDelta("total_kills", "Kills", "95", "101", new BigDecimal("95"),
                        new BigDecimal("101"))), eq(new BigDecimal("100")), eq(true), eq(new Targets(Set.of(SLACK), false)));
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

        verify(steam, times(2)).read(eq(user), any(), any(), anyBoolean());
    }

    @Test
    void aProviderNotFoundAtFirstIsLookedUpAgainLater() {
        when(steam.resolve(eq(user), any(), any())).thenReturn(Optional.empty())
                .thenReturn(Optional.of(new Resolved(ProviderKey.STEAM, "730")));

        poller.tick();
        tick(Duration.ofSeconds(120));
        verify(steam, never()).read(any(), any(), any(), anyBoolean());
        tick(Duration.ofSeconds(200));
        verify(steam, times(1)).read(eq(user), any(), any(), anyBoolean());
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

    private static Match match(String id, String endedAt, Map<String, Object> detail) {
        return new Match(id, null, Instant.parse(endedAt), "win", 1800, "summary " + id, detail);
    }

    private static ReadResult matchReading(Match... matches) {
        return new ReadResult.Ok(new Snapshot(Map.of(), Map.of(), List.of(matches)));
    }

    @Test
    void ratingDeltaIsMergedIntoTheMatchDetailBeforePublishing() {
        when(steam.producesMatches()).thenReturn(true);
        Targets matchTargets = new Targets(Set.of(SLACK), false);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.MATCH_ENDED)))
                .thenReturn(matchTargets);
        Match fresh = match("m2", "2026-12-03T20:01:00Z", Map.of("champion", "Ahri"));
        when(steam.ratingDelta(eq(user), any(), eq(fresh))).thenReturn(Optional.of(Map.of("lpDelta", 18)));
        readings.add(matchReading(match("m1", "2026-12-03T19:40:00Z", Map.of())));
        readings.add(matchReading(fresh, match("m1", "2026-12-03T19:40:00Z", Map.of())));

        poller.tick();
        tick(Duration.ofSeconds(120));

        verify(steam, times(1)).ratingDelta(any(), any(), any());
        verify(publisher).matchEnded(eq(user), eq("32399"), eq("Counter-Strike"), eq("steam"),
                eq(new OutboundData.MatchInfo("m2", "win", Instant.parse("2026-12-03T20:01:00Z"), 1800,
                        "summary m2", Map.of("champion", "Ahri", "lpDelta", 18))), eq(matchTargets));
    }

    private void faceitEnd(Map<String, Object> detail, RecentMatchEnds recent) {
        when(steam.provider()).thenReturn(ProviderKey.FACEIT);
        when(steam.resolve(eq(user), any(), any())).thenReturn(Optional.of(new Resolved(ProviderKey.FACEIT, "cs2")));
        when(steam.producesMatches()).thenReturn(true);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.MATCH_ENDED)))
                .thenReturn(new Targets(Set.of(SLACK), false));
        poller = new GameEventsPoller(gameState, streams, users, premium, siteRole, gate, bindings, emergency, routes,
                new GameEventSources(List.of(steam), igdb, mappings), rules, publisher, activityLog,
                new GameEventsProperties(), List.of(steam), Runnable::run, clock, recent);
        readings.add(matchReading());
        readings.add(matchReading(match("f1", "2026-12-03T20:01:00Z", detail)));
        poller.tick();
        tick(Duration.ofSeconds(120));
    }

    @Test
    void faceitEndAfterGsiEndIsNotPublished() {
        RecentMatchEnds recent = new RecentMatchEnds();
        recent.claim(RecentMatchEnds.Source.GSI, user.getId(), 13, 9, clock.instant());

        ch.qos.logback.classic.Logger logger =
                (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(GameEventsPoller.class);
        ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> logs =
                new ch.qos.logback.core.read.ListAppender<>();
        ch.qos.logback.classic.Level level = logger.getLevel();
        logs.start();
        logger.addAppender(logs);
        logger.setLevel(ch.qos.logback.classic.Level.DEBUG);
        try {
            faceitEnd(Map.of("score", "13-9"), recent);
        } finally {
            logger.detachAppender(logs);
            logger.setLevel(level);
        }

        verify(publisher, never()).matchEnded(any(), any(), any(), any(), any(), any());
        // dropped, but not silently
        assertThat(logs.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(ch.qos.logback.classic.Level.DEBUG);
            assertThat(event.getFormattedMessage()).contains("FACEIT match end").contains(user.getId().toString());
        });
    }

    @Test
    void faceitEndWithAnotherScoreIsPublished() {
        RecentMatchEnds recent = new RecentMatchEnds();
        recent.claim(RecentMatchEnds.Source.GSI, user.getId(), 13, 9, clock.instant());

        faceitEnd(Map.of("score", "13-11"), recent);

        verify(publisher).matchEnded(eq(user), any(), any(), eq("faceit"), any(), any());
    }

    @Test
    void faceitEndWithoutAScoreIsPublishedAsBefore() {
        RecentMatchEnds recent = new RecentMatchEnds();
        recent.claim(RecentMatchEnds.Source.GSI, user.getId(), 13, 9, clock.instant());

        faceitEnd(Map.of(), recent);

        verify(publisher).matchEnded(eq(user), any(), any(), eq("faceit"), any(), any());
    }

    @Test
    void aRatingDeltaRebuildsTheRiotSummary() {
        when(steam.provider()).thenReturn(ProviderKey.RIOT);
        when(steam.resolve(eq(user), any(), any())).thenReturn(Optional.of(new Resolved(ProviderKey.RIOT, "115")));
        when(steam.producesMatches()).thenReturn(true);
        Map<String, Object> detail = Map.of("queue", "solo", "champion", "Ahri", "kills", 8, "deaths", 2,
                "assists", 11, "kda", "8/2/11", "cs", 202);
        Match fresh = new Match("EUW1_2", null, Instant.parse("2026-12-03T20:01:00Z"), "win", 1834,
                "Victoire — Ahri 8/2/11", detail);
        when(steam.ratingDelta(eq(user), any(), eq(fresh))).thenReturn(Optional.of(Map.of("lpDelta", 21)));
        readings.add(matchReading());
        readings.add(matchReading(fresh));

        poller.tick();
        tick(Duration.ofSeconds(120));

        verify(publisher).matchEnded(eq(user), eq("32399"), eq("Counter-Strike"), eq("riot"),
                org.mockito.ArgumentMatchers.argThat(info -> info.summary()
                        .equals("Victoire — Ahri 8/2/11 (+21 LP)")), any());
    }

    @Test
    void aStatsOnlyMemberIsReadWithoutMatches() {
        when(steam.producesMatches()).thenReturn(true);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.MATCH_ENDED)))
                .thenReturn(Targets.NONE);

        poller.tick();

        verify(steam).read(eq(user), any(), any(), eq(false));
    }

    @Test
    void matchesAreWantedOnlyWhenTheMatchLineIsRoutedAndTheReaderHasSome() {
        when(steam.producesMatches()).thenReturn(true);
        poller.tick();
        verify(steam).read(eq(user), any(), any(), eq(true));

        when(steam.producesMatches()).thenReturn(false);
        tick(Duration.ofSeconds(120));
        verify(steam).read(eq(user), any(), any(), eq(false));
    }

    @Test
    void matchesFirstWantedMidSessionAreOnlyAReference() {
        when(steam.producesMatches()).thenReturn(true);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.MATCH_ENDED)))
                .thenReturn(Targets.NONE);
        readings.add(matchReading());
        poller.tick();

        // the match line gets a destination: what was played meanwhile is not news
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.MATCH_ENDED)))
                .thenReturn(new Targets(Set.of(SLACK), false));
        readings.add(matchReading(match("m1", "2026-12-03T20:01:00Z", Map.of())));
        tick(Duration.ofSeconds(120));
        verify(publisher, never()).matchEnded(any(), any(), any(), any(), any(), any());

        readings.add(matchReading(match("m2", "2026-12-03T20:05:00Z", Map.of()),
                match("m1", "2026-12-03T20:01:00Z", Map.of())));
        tick(Duration.ofSeconds(120));
        verify(publisher).matchEnded(eq(user), any(), any(), any(),
                org.mockito.ArgumentMatchers.argThat(info -> info.matchId().equals("m2")), any());
    }

    @Test
    void twoNewMatchesInOneReadingCarryNoRatingDelta() {
        when(steam.producesMatches()).thenReturn(true);
        readings.add(matchReading());
        readings.add(matchReading(match("m2", "2026-12-03T20:02:00Z", Map.of()),
                match("m1", "2026-12-03T20:01:00Z", Map.of())));

        poller.tick();
        tick(Duration.ofSeconds(120));

        verify(steam, never()).ratingDelta(any(), any(), any());
        verify(publisher, times(2)).matchEnded(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aMatchBeforeTheSessionStartIsNotPublished() {
        when(steam.producesMatches()).thenReturn(true);
        readings.add(matchReading());
        readings.add(matchReading(match("old", "2026-12-03T19:59:00Z", Map.of())));

        poller.tick();
        tick(Duration.ofSeconds(120));

        verify(publisher, never()).matchEnded(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aProviderWithoutAchievementsIsNotReadForTheAchievementsLineAlone() {
        when(steam.producesAchievements()).thenReturn(false);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), any())).thenReturn(Targets.NONE);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.ACHIEVEMENTS)))
                .thenReturn(new Targets(Set.of(DISCORD), false));

        poller.tick();

        verify(steam, never()).read(any(), any(), any(), anyBoolean());
    }

    @Test
    void theMatchLineAloneReadsOnlyAProviderWithMatches() {
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), any())).thenReturn(Targets.NONE);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.MATCH_ENDED)))
                .thenReturn(new Targets(Set.of(DISCORD), false));

        poller.tick();
        verify(steam, never()).read(any(), any(), any(), anyBoolean());

        when(steam.producesMatches()).thenReturn(true);
        tick(Duration.ofSeconds(120));
        verify(steam, times(1)).read(eq(user), any(), any(), anyBoolean());
    }

    private static Match played(String id, String startedAt, String endedAt) {
        return new Match(id, startedAt == null ? null : Instant.parse(startedAt), Instant.parse(endedAt), "win", 1800,
                "summary " + id, Map.of());
    }

    private void verifyMatchSent(String id, int times) {
        verify(publisher, times(times)).matchEnded(eq(user), any(), any(), any(),
                org.mockito.ArgumentMatchers.argThat(info -> info.matchId().equals(id)), any());
    }

    @Test
    void matchFinishedJustAfterTheLiveEndsIsStillSent() {
        when(steam.producesMatches()).thenReturn(true);
        Targets matchTargets = new Targets(Set.of(SLACK), false);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.MATCH_ENDED)))
                .thenReturn(matchTargets);
        readings.add(matchReading());
        readings.add(matchReading());
        readings.add(matchReading(played("m1", "2026-12-03T20:01:00Z", "2026-12-03T20:02:30Z")));
        poller.tick();

        // the live ends while m1 is being played (seen at 20:02): the grace keeps reading the matches
        when(streams.isLive(user)).thenReturn(false);
        tick(Duration.ofSeconds(120));
        tick(Duration.ofSeconds(120));

        verify(steam, times(3)).read(eq(user), any(), any(), eq(true));
        verify(publisher, times(1)).matchEnded(eq(user), eq("32399"), eq("Counter-Strike"), eq("steam"),
                org.mockito.ArgumentMatchers.argThat(info -> info.matchId().equals("m1")), eq(matchTargets));
    }

    @Test
    void matchStartedAfterTheSessionEndedIsNotSentByTheGrace() {
        when(steam.producesMatches()).thenReturn(true);
        readings.add(matchReading());
        readings.add(matchReading());
        // the session ends at 20:02: m2 started after it; m3 has no start, its duration (30 min) dates it
        readings.add(matchReading(played("m2", "2026-12-03T20:02:30Z", "2026-12-03T20:03:30Z"),
                played("m3", null, "2026-12-03T20:03:00Z")));
        poller.tick();
        when(streams.isLive(user)).thenReturn(false);
        tick(Duration.ofSeconds(120));
        tick(Duration.ofSeconds(120));

        verifyMatchSent("m2", 0);
        verifyMatchSent("m3", 1);
    }

    @Test
    void graceOnlyReadsMatchProviders() {
        StatsReader riot = mock(StatsReader.class);
        when(riot.provider()).thenReturn(ProviderKey.RIOT);
        when(riot.producesMatches()).thenReturn(true);
        when(riot.covers(any(), any())).thenReturn(true);
        when(riot.resolve(eq(user), any(), any())).thenReturn(Optional.of(new Resolved(ProviderKey.RIOT, "puuid")));
        List<ReadResult> riotReadings = new ArrayList<>(List.of(reading("A"), reading("A"),
                new ReadResult.Ok(new Snapshot(Map.of("A", achievement("A"), "B", achievement("B")), Map.of(),
                        List.of(played("m1", "2026-12-03T20:01:00Z", "2026-12-03T20:03:00Z"))))));
        when(riot.read(eq(user), any(), any(), anyBoolean())).thenAnswer(inv -> riotReadings.isEmpty()
                ? new ReadResult.Skipped("none") : riotReadings.removeFirst());
        when(riot.readMatches(eq(user), any())).thenCallRealMethod();
        poller = new GameEventsPoller(gameState, streams, users, premium, siteRole, gate, bindings, emergency, routes,
                new GameEventSources(List.of(steam, riot), igdb, mappings), rules, publisher, activityLog,
                new GameEventsProperties(), List.of(steam, riot), Runnable::run, clock);

        poller.tick();
        when(streams.isLive(user)).thenReturn(false);
        tick(Duration.ofSeconds(120));
        tick(Duration.ofSeconds(120));

        verify(steam, times(1)).read(eq(user), any(), any(), anyBoolean());
        verify(riot, times(3)).read(eq(user), any(), any(), anyBoolean());
        verify(riot, times(3)).read(eq(user), any(), eq(Set.of()), eq(true));
        // only the matches: an achievement read by the grace is not sent
        verify(publisher, never()).achievementUnlocked(any(), any(), any(), any(), any(), any());
        verifyMatchSent("m1", 1);
    }

    @Test
    void graceEndsAfterFiveMinutes() {
        when(steam.producesMatches()).thenReturn(true);
        for (int i = 0; i < 4; i++) {
            readings.add(matchReading());
        }
        readings.add(matchReading(played("late", "2026-12-03T20:01:00Z", "2026-12-03T20:07:30Z")));
        poller.tick();
        when(streams.isLive(user)).thenReturn(false);
        // the session ends at 20:02: grace readings at 20:02, 20:04 and 20:06, none at 20:08
        for (int i = 0; i < 4; i++) {
            tick(Duration.ofSeconds(120));
        }

        verify(steam, times(4)).read(eq(user), any(), any(), anyBoolean());
        verify(publisher, never()).matchEnded(any(), any(), any(), any(), any(), any());
    }

    private static final Targets CS2_ROUTES = new Targets(Set.of(DISCORD), false);
    private static final Targets TF2_ROUTES = new Targets(Set.of(SLACK), false);

    /** A second card (TF2, "440") routed to SLACK, and readings by game: the first card stays routed to DISCORD. */
    private Map<String, List<ReadResult>> twoCards() {
        when(steam.producesMatches()).thenReturn(true);
        GameBinding tf2 = new GameBinding();
        tf2.setUser(user);
        tf2.setSourceType(GameBinding.SourceType.STEAM);
        tf2.setSourceId("440");
        when(bindings.findByUserAndSourceIdAndSourceType(user, "440", GameBinding.SourceType.STEAM))
                .thenReturn(Optional.of(tf2));
        when(routes.resolve(eq(user), org.mockito.ArgumentMatchers.same(tf2), any(), anyBoolean(), any()))
                .thenReturn(TF2_ROUTES);
        when(steam.resolve(eq(user), any(), any())).thenAnswer(inv -> Optional.of(new Resolved(ProviderKey.STEAM,
                inv.<DetectedGame>getArgument(1).getSourceId())));
        Map<String, List<ReadResult>> byGame = new HashMap<>();
        when(steam.read(eq(user), any(), any(), anyBoolean())).thenAnswer(inv -> {
            List<ReadResult> queue = byGame.get(inv.<Resolved>getArgument(1).targetId());
            return queue == null || queue.isEmpty() ? new ReadResult.Skipped("none") : queue.removeFirst();
        });
        return byGame;
    }

    private void verifyMatchSent(String id, Targets targets) {
        verify(publisher, times(1)).matchEnded(eq(user), any(), any(), any(),
                org.mockito.ArgumentMatchers.argThat(info -> info.matchId().equals(id)), eq(targets));
    }

    @Test
    void newSessionAndPreviousGraceCoexist() {
        Map<String, List<ReadResult>> byGame = twoCards();
        // the same account's matches, read by the grace of the first game and the session of the second
        Match m1 = played("m1", "2026-12-03T19:50:00Z", "2026-12-03T20:00:50Z");
        Match m2 = played("m2", "2026-12-03T20:01:30Z", "2026-12-03T20:02:50Z");
        byGame.put("730", new ArrayList<>(List.of(matchReading(), matchReading(m1), matchReading(m2, m1))));
        byGame.put("440", new ArrayList<>(List.of(matchReading(m1), matchReading(m2, m1), matchReading(m2, m1))));

        poller.tick();
        games.put(user.getId(), new DetectedGame("440", GameBinding.SourceType.STEAM, "TF2"));
        tick(Duration.ofSeconds(60));
        tick(Duration.ofSeconds(60));
        tick(Duration.ofSeconds(60));
        tick(Duration.ofSeconds(60));

        // m1 started during the first game: its grace sends it to the first card's routes; m2 after: the new
        // session sends it to the second card's routes; once each
        verifyMatchSent("m1", 1);
        verifyMatchSent("m2", 1);
        verifyMatchSent("m1", CS2_ROUTES);
        verifyMatchSent("m2", TF2_ROUTES);
    }

    @Test
    void aSecondSessionEndingDoesNotCutTheFirstGraceShort() {
        Map<String, List<ReadResult>> byGame = twoCards();
        Match a1 = played("a1", "2026-12-03T20:00:30Z", "2026-12-03T20:03:50Z");
        // CS2: session 20:00, grace 20:02 and 20:04 (a1 surfaces); TF2: session 20:01, its grace from 20:03
        byGame.put("730", new ArrayList<>(List.of(matchReading(), matchReading(), matchReading(a1))));
        byGame.put("440", new ArrayList<>(List.of(matchReading(), matchReading(), matchReading())));

        poller.tick();
        games.put(user.getId(), new DetectedGame("440", GameBinding.SourceType.STEAM, "TF2"));
        tick(Duration.ofSeconds(60));
        tick(Duration.ofSeconds(60));
        when(streams.isLive(user)).thenReturn(false);
        tick(Duration.ofSeconds(60));
        tick(Duration.ofSeconds(60));

        verifyMatchSent("a1", CS2_ROUTES);
    }

    @Test
    void aGraceReadingWithTwoNewMatchesCarriesNoRatingDelta() {
        when(steam.producesMatches()).thenReturn(true);
        readings.add(matchReading());
        readings.add(matchReading());
        // two new matches in the reading: the rating change read now belongs to neither, even if one is not sent
        readings.add(matchReading(played("before", "2026-12-03T20:01:00Z", "2026-12-03T20:02:30Z"),
                played("after", "2026-12-03T20:02:30Z", "2026-12-03T20:03:30Z")));
        poller.tick();
        when(streams.isLive(user)).thenReturn(false);
        tick(Duration.ofSeconds(120));
        tick(Duration.ofSeconds(120));

        verifyMatchSent("before", 1);
        verify(steam, never()).ratingDelta(any(), any(), any());
    }

    @Test
    void aCardIgnoredDuringTheGraceStopsIt() {
        when(steam.producesMatches()).thenReturn(true);
        readings.add(matchReading());
        readings.add(matchReading());
        readings.add(matchReading(played("m1", "2026-12-03T20:01:00Z", "2026-12-03T20:03:00Z")));
        poller.tick();
        when(streams.isLive(user)).thenReturn(false);
        tick(Duration.ofSeconds(120));
        binding.setIgnored(true);
        tick(Duration.ofSeconds(120));
        binding.setIgnored(false);
        tick(Duration.ofSeconds(60));

        verify(steam, times(2)).read(eq(user), any(), any(), anyBoolean());
        verify(publisher, never()).matchEnded(any(), any(), any(), any(), any(), any());
    }

    @Test
    void emergencyStopDropsTheGrace() {
        when(steam.producesMatches()).thenReturn(true);
        readings.add(matchReading());
        readings.add(matchReading(played("m1", "2026-12-03T20:01:00Z", "2026-12-03T20:03:00Z")));
        poller.tick();
        when(streams.isLive(user)).thenReturn(false);
        when(emergency.isStopped(user, GetterConfig.Provider.STEAM)).thenReturn(true);
        tick(Duration.ofSeconds(120));
        when(emergency.isStopped(user, GetterConfig.Provider.STEAM)).thenReturn(false);
        tick(Duration.ofSeconds(120));

        verify(steam, times(1)).read(eq(user), any(), any(), anyBoolean());
        verify(publisher, never()).matchEnded(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aClosedExperimentDropsTheGrace() {
        when(steam.producesMatches()).thenReturn(true);
        readings.add(matchReading());
        readings.add(matchReading());
        readings.add(matchReading(played("m1", "2026-12-03T20:01:00Z", "2026-12-03T20:03:00Z")));
        poller.tick();
        when(streams.isLive(user)).thenReturn(false);
        tick(Duration.ofSeconds(120));
        when(gate.rolledOut(user)).thenReturn(false);
        tick(Duration.ofSeconds(120));

        verify(steam, times(2)).read(eq(user), any(), any(), anyBoolean());
        verify(publisher, never()).matchEnded(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aGameNoLongerDetectedStillGetsItsGrace() {
        when(steam.producesMatches()).thenReturn(true);
        readings.add(matchReading());
        readings.add(matchReading(played("m1", "2026-12-03T20:00:30Z", "2026-12-03T20:01:30Z")));
        poller.tick();
        games.remove(user.getId());
        tick(Duration.ofSeconds(120));

        verifyMatchSent("m1", 1);
    }

    @Test
    void aMatchPlayedAcrossALiveRestartIsSentOnce() {
        when(steam.producesMatches()).thenReturn(true);
        Match x = played("x", "2026-12-03T20:01:00Z", "2026-12-03T20:03:30Z");
        // session, grace, new session (x still being played), grace, new session
        readings.addAll(List.of(matchReading(), matchReading(), matchReading(), matchReading(x), matchReading(x)));
        poller.tick();
        when(streams.isLive(user)).thenReturn(false);
        tick(Duration.ofSeconds(120));
        when(streams.isLive(user)).thenReturn(true);
        tick(Duration.ofSeconds(60));
        tick(Duration.ofSeconds(60));
        tick(Duration.ofSeconds(60));

        verify(steam, times(5)).read(eq(user), any(), any(), anyBoolean());
        verifyMatchSent("x", 1);
    }

    @Test
    void aGraceHandsItsProviderOverToTheLiveSessionAfterOneMoreReading() {
        when(steam.producesMatches()).thenReturn(true);
        for (int i = 0; i < 7; i++) {
            readings.add(matchReading());
        }
        // session 20:00, grace 20:02, new session of the same game 20:03, grace 20:04 (its last), session 20:05
        poller.tick();
        when(streams.isLive(user)).thenReturn(false);
        tick(Duration.ofSeconds(120));
        when(streams.isLive(user)).thenReturn(true);
        for (int i = 0; i < 5; i++) {
            tick(Duration.ofSeconds(60));
        }

        // session 20:07, no grace reading at 20:06: the live session reads the same matches
        verify(steam, times(6)).read(eq(user), any(), any(), anyBoolean());
    }

    @Test
    void aSessionOfTheSameGameEndingAgainReplacesItsGrace() {
        when(steam.producesMatches()).thenReturn(true);
        for (int i = 0; i < 5; i++) {
            readings.add(matchReading());
        }
        // session 20:00, ended 20:01 (grace due 20:02); again 20:01:30, ended 20:01:45 (grace due 20:03:30)
        poller.tick();
        games.remove(user.getId());
        tick(Duration.ofSeconds(60));
        games.put(user.getId(), cs2);
        tick(Duration.ofSeconds(30));
        games.remove(user.getId());
        tick(Duration.ofSeconds(15));
        tick(Duration.ofSeconds(15));
        verify(steam, times(2)).read(eq(user), any(), any(), anyBoolean());

        tick(Duration.ofSeconds(90));
        verify(steam, times(3)).read(eq(user), any(), any(), anyBoolean());
    }

    @Test
    void aGraceReadsTheMatchesAloneNeverTheStats() {
        when(steam.producesMatches()).thenReturn(true);
        readings.add(matchReading());
        readings.add(matchReading());
        List<ReadResult> matchesAlone = new ArrayList<>(List.of(
                matchReading(played("m1", "2026-12-03T20:01:00Z", "2026-12-03T20:03:00Z"))));
        when(steam.readMatches(eq(user), any())).thenAnswer(inv -> matchesAlone.isEmpty()
                ? new ReadResult.Skipped("none") : matchesAlone.removeFirst());
        poller.tick();
        tick(Duration.ofSeconds(120));
        when(streams.isLive(user)).thenReturn(false);
        // the stats would fail now: the grace does not read them, its match is sent all the same
        readings.add(new ReadResult.Skipped("stats down"));
        tick(Duration.ofSeconds(120));

        verify(steam, times(2)).read(eq(user), any(), any(), anyBoolean());
        verify(steam, times(1)).readMatches(eq(user), any());
        verifyMatchSent("m1", 1);
    }
}
