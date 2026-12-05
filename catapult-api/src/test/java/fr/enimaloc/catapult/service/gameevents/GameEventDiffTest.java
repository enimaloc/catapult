package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.gameevents.GameEventDiff.DiffResult;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GameEventDiffTest {

    private static final ProviderKey P = ProviderKey.XBOX;

    private static Achievement unlocked(String id, String at) {
        return new Achievement(id, "n" + id, null, null, true, at == null ? null : Instant.parse(at), null, 10, false);
    }

    private static Snapshot snapshot(List<Achievement> achievements, Map<String, StatValue> stats) {
        Map<String, Achievement> byId = new HashMap<>();
        achievements.forEach(a -> byId.put(a.id(), a));
        return new Snapshot(byId, stats);
    }

    private static Map<String, StatValue> stat(String key, String value) {
        return Map.of(key, StatValue.of(key, new BigDecimal(value)));
    }

    private static DiffResult diff(Snapshot before, Snapshot after, Set<String> notable, List<RuleSpec> rules) {
        return GameEventDiff.diff(P, before, after, notable, rules, 10, 5, SESSION_START);
    }

    private static final Instant SESSION_START = Instant.parse("2026-12-03T20:00:00Z");

    private static Match match(String id, String endedAt) {
        return new Match(id, null, Instant.parse(endedAt), "win", 1800, "summary " + id, Map.of());
    }

    private static Snapshot matches(Match... matches) {
        return new Snapshot(Map.of(), Map.of(), List.of(matches));
    }

    private static List<String> matchIds(DiffResult result) {
        return result.events().stream().map(e -> ((GameEvent.MatchEnded) e).match().id()).toList();
    }

    private static RuleSpec threshold(String key, String value, RuleSpec.Direction direction) {
        return new RuleSpec(UUID.randomUUID(), P, key, new BigDecimal(value), direction);
    }

    @Test
    void firstReadingEmitsNothing() {
        DiffResult result = diff(null, snapshot(List.of(unlocked("1", null)), stat("gamerscore", "10")),
                Set.of("gamerscore"), List.of());

        assertThat(result.events()).isEmpty();
        assertThat(result.burst()).isFalse();
    }

    @Test
    void newAchievementsInUnlockOrder() {
        Snapshot before = snapshot(List.of(unlocked("1", null)), Map.of());
        Snapshot after = snapshot(List.of(unlocked("1", null), unlocked("3", null),
                unlocked("2", "2026-12-03T20:01:00Z"), unlocked("4", "2026-12-03T20:00:00Z")), Map.of());

        List<GameEvent> events = diff(before, after, Set.of(), List.of()).events();

        assertThat(events).extracting(e -> ((GameEvent.AchievementUnlocked) e).achievement().id())
                .containsExactly("4", "2", "3");
    }

    @Test
    void burstOverLimitEmitsNothing() {
        List<Achievement> many = new java.util.ArrayList<>();
        for (int i = 0; i < 11; i++) {
            many.add(unlocked("a" + i, null));
        }
        DiffResult result = diff(snapshot(List.of(), stat("gamerscore", "0")), snapshot(many, stat("gamerscore", "110")),
                Set.of("gamerscore"), List.of(threshold("gamerscore", "100", RuleSpec.Direction.UP)));

        assertThat(result.events()).isEmpty();
        assertThat(result.burst()).isTrue();
    }

    @Test
    void exactlyTenStillEmits() {
        List<Achievement> ten = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ten.add(unlocked("a" + i, null));
        }
        DiffResult result = diff(snapshot(List.of(), Map.of()), snapshot(ten, Map.of()), Set.of(), List.of());

        assertThat(result.events()).hasSize(10);
        assertThat(result.burst()).isFalse();
    }

    @Test
    void notableChangeEmitsOnce() {
        List<GameEvent> events = diff(snapshot(List.of(), stat("gamerscore", "10")),
                snapshot(List.of(), stat("gamerscore", "20")), Set.of("gamerscore"), List.of()).events();

        assertThat(events).singleElement().isInstanceOfSatisfying(GameEvent.StatChanged.class, change -> {
            assertThat(change.key()).isEqualTo("gamerscore");
            assertThat(change.before().display()).isEqualTo("10");
            assertThat(change.after().display()).isEqualTo("20");
        });
    }

    @Test
    void unchangedStatEmitsNothing() {
        assertThat(diff(snapshot(List.of(), stat("elo", "10")), snapshot(List.of(), stat("elo", "10.0")),
                Set.of("elo"), List.of()).events()).isEmpty();
    }

    @Test
    void ruleWithoutThresholdEmitsStatChange() {
        List<GameEvent> events = diff(snapshot(List.of(), stat("total_kills", "1")),
                snapshot(List.of(), stat("total_kills", "2")), Set.of(),
                List.of(new RuleSpec(UUID.randomUUID(), P, "total_kills", null, null))).events();

        assertThat(events).singleElement().isInstanceOf(GameEvent.StatChanged.class);
    }

    @Test
    void notableAndRuleNoDuplicate() {
        List<GameEvent> events = diff(snapshot(List.of(), stat("gamerscore", "1")),
                snapshot(List.of(), stat("gamerscore", "2")), Set.of("gamerscore"),
                List.of(new RuleSpec(UUID.randomUUID(), P, "gamerscore", null, null))).events();

        assertThat(events).hasSize(1);
    }

    @Test
    void untrackedStatEmitsNothing() {
        assertThat(diff(snapshot(List.of(), stat("x", "1")), snapshot(List.of(), stat("x", "2")), Set.of(),
                List.of()).events()).isEmpty();
    }

    @Test
    void thresholdUpCrossed() {
        List<GameEvent> events = diff(snapshot(List.of(), stat("elo", "990")), snapshot(List.of(), stat("elo", "1010")),
                Set.of(), List.of(threshold("elo", "1000", RuleSpec.Direction.UP))).events();

        assertThat(events).singleElement().isInstanceOfSatisfying(GameEvent.ThresholdCrossed.class, crossed -> {
            assertThat(crossed.threshold()).isEqualByComparingTo("1000");
            assertThat(crossed.direction()).isEqualTo(RuleSpec.Direction.UP);
        });
    }

    @Test
    void thresholdEqualCountsAndReArmsOnlyAfterGoingBack() {
        List<RuleSpec> rule = List.of(threshold("elo", "1000", RuleSpec.Direction.UP));
        assertThat(diff(snapshot(List.of(), stat("elo", "990")), snapshot(List.of(), stat("elo", "1000")), Set.of(),
                rule).events()).hasSize(1);
        assertThat(diff(snapshot(List.of(), stat("elo", "1000")), snapshot(List.of(), stat("elo", "1005")), Set.of(),
                rule).events()).isEmpty();
        assertThat(diff(snapshot(List.of(), stat("elo", "1005")), snapshot(List.of(), stat("elo", "995")), Set.of(),
                rule).events()).isEmpty();
        assertThat(diff(snapshot(List.of(), stat("elo", "995")), snapshot(List.of(), stat("elo", "1001")), Set.of(),
                rule).events()).hasSize(1);
    }

    @Test
    void thresholdDown() {
        List<RuleSpec> rule = List.of(threshold("globalRank", "1000", RuleSpec.Direction.DOWN));
        assertThat(diff(snapshot(List.of(), stat("globalRank", "1200")), snapshot(List.of(), stat("globalRank", "999")),
                Set.of(), rule).events()).singleElement().isInstanceOf(GameEvent.ThresholdCrossed.class);
        assertThat(diff(snapshot(List.of(), stat("globalRank", "999")), snapshot(List.of(), stat("globalRank", "1200")),
                Set.of(), rule).events()).isEmpty();
    }

    @Test
    void nonNumericNeverThresholds() {
        Map<String, StatValue> before = Map.of("solo", new StatValue("Solo", null, "GOLD II"));
        Map<String, StatValue> after = Map.of("solo", new StatValue("Solo", null, "GOLD I"));

        List<GameEvent> events = diff(snapshot(List.of(), before), snapshot(List.of(), after), Set.of("solo"),
                List.of(threshold("solo", "1", RuleSpec.Direction.UP))).events();

        assertThat(events).singleElement().isInstanceOf(GameEvent.StatChanged.class);
    }

    @Test
    void statMissingAfterIsIgnored() {
        assertThat(diff(snapshot(List.of(), stat("elo", "10")), snapshot(List.of(), Map.of()), Set.of("elo"),
                List.of(threshold("elo", "5", RuleSpec.Direction.DOWN))).events()).isEmpty();
    }

    @Test
    void rulesOfAnotherProviderAreIgnored() {
        assertThat(diff(snapshot(List.of(), stat("elo", "1")), snapshot(List.of(), stat("elo", "2")), Set.of(),
                List.of(new RuleSpec(UUID.randomUUID(), ProviderKey.FACEIT, "elo", null, null))).events()).isEmpty();
    }

    @Test
    void anAchievementComesFromTheAchievementsLine() {
        List<GameEvent> events = diff(snapshot(List.of(), Map.of()), snapshot(List.of(unlocked("1", null)), Map.of()),
                Set.of(), List.of()).events();

        assertThat(events).singleElement().extracting(GameEvent::origins)
                .isEqualTo(Set.of(Origin.ACHIEVEMENTS));
    }

    @Test
    void aNotableStatComesFromTheNotableStatsLine() {
        List<GameEvent> events = diff(snapshot(List.of(), stat("elo", "1")), snapshot(List.of(), stat("elo", "2")),
                Set.of("elo"), List.of()).events();

        assertThat(events).singleElement().extracting(GameEvent::origins)
                .isEqualTo(Set.of(Origin.NOTABLE_STATS));
    }

    @Test
    void notableStatAlsoFollowedByARuleIsOneEventWithTwoOrigins() {
        UUID ruleId = UUID.randomUUID();
        List<GameEvent> events = diff(snapshot(List.of(), stat("gamerscore", "1")),
                snapshot(List.of(), stat("gamerscore", "2")), Set.of("gamerscore"),
                List.of(new RuleSpec(ruleId, P, "gamerscore", null, null))).events();

        assertThat(events).singleElement().isInstanceOfSatisfying(GameEvent.StatChanged.class, changed ->
                assertThat(changed.origins()).containsExactlyInAnyOrder(Origin.NOTABLE_STATS,
                        new Origin(EventLineKind.RULE, ruleId)));
    }

    @Test
    void aThresholdComesFromItsRule() {
        UUID ruleId = UUID.randomUUID();
        List<GameEvent> events = diff(snapshot(List.of(), stat("elo", "990")), snapshot(List.of(), stat("elo", "1010")),
                Set.of(), List.of(new RuleSpec(ruleId, P, "elo", new BigDecimal("1000"), RuleSpec.Direction.UP)))
                .events();

        assertThat(events).singleElement().extracting(GameEvent::origins)
                .isEqualTo(Set.of(new Origin(EventLineKind.RULE, ruleId)));
    }

    @Test
    void theSameThresholdOnAVariantAndItsParentIsOneEventWithBothRules() {
        UUID variant = UUID.randomUUID();
        UUID parent = UUID.randomUUID();
        List<GameEvent> events = diff(snapshot(List.of(), stat("elo", "990")), snapshot(List.of(), stat("elo", "1010")),
                Set.of(), List.of(new RuleSpec(variant, P, "elo", new BigDecimal("1000"), RuleSpec.Direction.UP),
                        new RuleSpec(parent, P, "elo", new BigDecimal("1000.0000"), RuleSpec.Direction.UP)))
                .events();

        assertThat(events).singleElement().extracting(GameEvent::origins).isEqualTo(Set.of(
                new Origin(EventLineKind.RULE, variant), new Origin(EventLineKind.RULE, parent)));
    }

    @Test
    void newMatchAfterSessionStartIsOneEvent() {
        Match fresh = match("m2", "2026-12-03T20:30:00Z");
        DiffResult result = diff(matches(match("m1", "2026-12-03T20:10:00Z")),
                matches(fresh, match("m1", "2026-12-03T20:10:00Z")), Set.of(), List.of());

        assertThat(result.events()).containsExactly(new GameEvent.MatchEnded(P, fresh, Set.of(Origin.MATCH_ENDED)));
        assertThat(result.events().getFirst().origins()).containsExactly(Origin.MATCH_ENDED);
    }

    @Test
    void matchesAreEmittedOldestFirst() {
        DiffResult result = diff(matches(), matches(match("c", "2026-12-03T20:50:00Z"),
                match("a", "2026-12-03T20:10:00Z"), match("b", "2026-12-03T20:30:00Z")), Set.of(), List.of());

        assertThat(matchIds(result)).containsExactly("a", "b", "c");
    }

    @Test
    void matchEndedBeforeTheSessionStartIsIgnored() {
        DiffResult result = diff(matches(), matches(match("late", "2026-12-03T20:05:00Z"),
                match("old", "2026-12-03T19:55:00Z")), Set.of(), List.of());

        assertThat(matchIds(result)).containsExactly("late");
    }

    @Test
    void moreThanFiveNewMatchesIsABurst() {
        Match[] six = new Match[6];
        for (int i = 0; i < six.length; i++) {
            six[i] = match("m" + i, "2026-12-03T20:0" + i + ":30Z");
        }
        DiffResult burst = diff(matches(), matches(six), Set.of(), List.of());
        DiffResult five = diff(matches(), matches(java.util.Arrays.copyOf(six, 5)), Set.of(), List.of());

        assertThat(burst.events()).isEmpty();
        assertThat(burst.matchBurst()).isTrue();
        assertThat(burst.burst()).isFalse();
        assertThat(matchIds(five)).hasSize(5);
        assertThat(five.matchBurst()).isFalse();
    }

    @Test
    void aMatchBurstKeepsTheOtherEvents() {
        Match[] six = new Match[6];
        for (int i = 0; i < six.length; i++) {
            six[i] = match("m" + i, "2026-12-03T20:0" + i + ":30Z");
        }
        DiffResult result = diff(new Snapshot(Map.of(), stat("gamerscore", "1"), List.of()),
                new Snapshot(Map.of(), stat("gamerscore", "2"), List.of(six)), Set.of("gamerscore"), List.of());

        assertThat(result.matchBurst()).isTrue();
        assertThat(result.events()).singleElement().isInstanceOf(GameEvent.StatChanged.class);
    }

    @Test
    void firstReadingEmitsNoMatch() {
        DiffResult result = diff(null, matches(match("m1", "2026-12-03T20:30:00Z")), Set.of(), List.of());

        assertThat(result.events()).isEmpty();
        assertThat(result.matchBurst()).isFalse();
    }

    @Test
    void aSnapshotKeepsTheTenMostRecentMatchesFirst() {
        List<Match> twelve = new java.util.ArrayList<>();
        for (int i = 10; i < 22; i++) {
            twelve.add(match("m" + i, "2026-12-03T20:" + i + ":00Z"));
        }

        Snapshot snapshot = new Snapshot(Map.of(), Map.of(), twelve);

        assertThat(snapshot.matches()).extracting(Match::id)
                .containsExactly("m21", "m20", "m19", "m18", "m17", "m16", "m15", "m14", "m13", "m12");
        assertThat(new Snapshot(Map.of(), Map.of()).matches()).isEmpty();
    }
}
