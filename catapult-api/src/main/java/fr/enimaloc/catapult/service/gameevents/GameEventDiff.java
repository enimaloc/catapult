package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Compares two readings of a provider into the events to send. */
public final class GameEventDiff {

    /** {@code burst}: more achievements than the limit appeared at once, so nothing is sent (a new reference). */
    public record DiffResult(List<GameEvent> events, boolean burst) {
    }

    private static final DiffResult NOTHING = new DiffResult(List.of(), false);

    private GameEventDiff() {
    }

    /**
     * The events from {@code before} to {@code after}: the achievements newly unlocked (in unlock order), a
     * {@code StatChanged} for each changed stat that is {@code notable} or followed by a rule without threshold, and
     * a {@code ThresholdCrossed} per threshold rule crossed. No {@code before} (a first reading) sends nothing.
     */
    public static DiffResult diff(ProviderKey provider, Snapshot before, Snapshot after, Set<String> notable,
                                  List<RuleSpec> rules, int burstLimit) {
        if (before == null || after == null) {
            return NOTHING;
        }
        List<Achievement> fresh = after.unlocked().values().stream()
                .filter(achievement -> !before.unlocked().containsKey(achievement.id()))
                .sorted(Comparator.comparing(Achievement::unlockedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        if (fresh.size() > burstLimit) {
            return new DiffResult(List.of(), true);
        }
        List<GameEvent> events = new ArrayList<>();
        fresh.forEach(achievement -> events.add(new GameEvent.AchievementUnlocked(provider, achievement)));

        List<RuleSpec> mine = rules.stream().filter(rule -> rule.provider() == provider).toList();
        Set<String> followed = new LinkedHashSet<>(notable);
        mine.stream().filter(rule -> !rule.hasThreshold()).forEach(rule -> followed.add(rule.statKey()));
        for (String key : followed) {
            StatValue old = before.stats().get(key);
            StatValue now = after.stats().get(key);
            if (old != null && now != null && changed(old, now)) {
                events.add(new GameEvent.StatChanged(provider, key, old, now));
            }
        }
        for (RuleSpec rule : mine) {
            if (!rule.hasThreshold()) {
                continue;
            }
            StatValue old = before.stats().get(rule.statKey());
            StatValue now = after.stats().get(rule.statKey());
            if (old != null && now != null && old.number() != null && now.number() != null
                    && crossed(old.number(), now.number(), rule)) {
                events.add(new GameEvent.ThresholdCrossed(provider, rule.statKey(), old, now, rule.threshold(),
                        rule.direction()));
            }
        }
        return new DiffResult(List.copyOf(events), false);
    }

    private static boolean changed(StatValue old, StatValue now) {
        if (old.number() != null && now.number() != null) {
            return old.number().compareTo(now.number()) != 0;
        }
        return !Objects.equals(old.display(), now.display());
    }

    /** Up: from under the threshold to it or over; down: from over it to it or under. */
    private static boolean crossed(BigDecimal old, BigDecimal now, RuleSpec rule) {
        return switch (rule.direction()) {
            case UP -> old.compareTo(rule.threshold()) < 0 && now.compareTo(rule.threshold()) >= 0;
            case DOWN -> old.compareTo(rule.threshold()) > 0 && now.compareTo(rule.threshold()) <= 0;
        };
    }
}
