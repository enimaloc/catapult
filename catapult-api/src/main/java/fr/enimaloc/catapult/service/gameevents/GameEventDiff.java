package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Compares two readings of a provider into the events to send. */
public final class GameEventDiff {

    /**
     * {@code burst}: more achievements than the limit appeared at once, so nothing is sent (a new reference);
     * {@code matchBurst}: more new matches than their limit, so no match is sent, the other events still are.
     */
    public record DiffResult(List<GameEvent> events, boolean burst, boolean matchBurst) {
    }

    private static final DiffResult NOTHING = new DiffResult(List.of(), false, false);

    private GameEventDiff() {
    }

    /**
     * The events from {@code before} to {@code after}: the achievements newly unlocked (in unlock order), a
     * {@code StatChanged} for each changed stat that is {@code notable} or followed by a rule without threshold, and
     * a {@code ThresholdCrossed} per threshold crossed, each with the lines it comes from, then a
     * {@code MatchEnded} per match not in {@code before} that ended after {@code sessionStart} (oldest first). No
     * {@code before} (a first reading) sends nothing.
     */
    public static DiffResult diff(ProviderKey provider, Snapshot before, Snapshot after, Set<String> notable,
                                  List<RuleSpec> rules, int burstLimit, int matchBurstLimit,
                                  Instant sessionStart) {
        if (before == null || after == null) {
            return NOTHING;
        }
        List<Achievement> fresh = after.unlocked().values().stream()
                .filter(achievement -> !before.unlocked().containsKey(achievement.id()))
                .sorted(Comparator.comparing(Achievement::unlockedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        if (fresh.size() > burstLimit) {
            return new DiffResult(List.of(), true, false);
        }
        List<GameEvent> events = new ArrayList<>();
        fresh.forEach(achievement -> events.add(new GameEvent.AchievementUnlocked(provider, achievement)));

        List<RuleSpec> mine = rules.stream().filter(rule -> rule.provider() == provider).toList();
        Map<String, Set<Origin>> followed = new LinkedHashMap<>();
        notable.forEach(key -> followed.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(Origin.NOTABLE_STATS));
        mine.stream().filter(rule -> !rule.hasThreshold()).forEach(rule -> followed
                .computeIfAbsent(rule.statKey(), k -> new LinkedHashSet<>()).add(Origin.rule(rule.id())));
        followed.forEach((key, origins) -> {
            StatValue old = before.stats().get(key);
            StatValue now = after.stats().get(key);
            if (old != null && now != null && changed(old, now)) {
                events.add(new GameEvent.StatChanged(provider, key, old, now, origins));
            }
        });
        // the same threshold on two cards (a variant and its parent) is crossed once, for both rules
        Map<Threshold, Set<Origin>> thresholds = new LinkedHashMap<>();
        mine.stream().filter(RuleSpec::hasThreshold).forEach(rule -> thresholds
                .computeIfAbsent(new Threshold(rule.statKey(), plain(rule.threshold()),
                        rule.direction()), k -> new LinkedHashSet<>())
                .add(Origin.rule(rule.id())));
        thresholds.forEach((threshold, origins) -> {
            StatValue old = before.stats().get(threshold.statKey());
            StatValue now = after.stats().get(threshold.statKey());
            if (old != null && now != null && old.number() != null && now.number() != null
                    && crossed(old.number(), now.number(), threshold)) {
                events.add(new GameEvent.ThresholdCrossed(provider, threshold.statKey(), old, now,
                        threshold.value(), threshold.direction(), origins));
            }
        });
        Set<String> known = before.matches().stream().map(Match::id).collect(Collectors.toSet());
        List<Match> ended = after.matches().stream()
                .filter(match -> !known.contains(match.id()))
                .filter(match -> match.endedAt() != null && match.endedAt().isAfter(sessionStart))
                .sorted(Comparator.comparing(Match::endedAt))
                .toList();
        if (ended.size() > matchBurstLimit) {
            return new DiffResult(List.copyOf(events), false, true);
        }
        ended.forEach(match -> events.add(new GameEvent.MatchEnded(provider, match)));
        return new DiffResult(List.copyOf(events), false, false);
    }

    private static boolean changed(StatValue old, StatValue now) {
        if (old.number() != null && now.number() != null) {
            return old.number().compareTo(now.number()) != 0;
        }
        return !Objects.equals(old.display(), now.display());
    }

    /** Up: from under the threshold to it or over; down: from over it to it or under. */
    private static boolean crossed(BigDecimal old, BigDecimal now, Threshold threshold) {
        return switch (threshold.direction()) {
            case UP -> old.compareTo(threshold.value()) < 0 && now.compareTo(threshold.value()) >= 0;
            case DOWN -> old.compareTo(threshold.value()) > 0 && now.compareTo(threshold.value()) <= 0;
        };
    }

    /** Without trailing zeros nor exponent: 1000.0000 and 1000 are the same threshold, sent as 1000. */
    private static BigDecimal plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    /** One threshold of a stat, whatever the rules that set it. */
    private record Threshold(String statKey, BigDecimal value, RuleSpec.Direction direction) {
    }
}
