package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * What a provider showed of the game at one reading: the achievements unlocked by id, the stats by key and its
 * latest finished matches (the {@value #MAX_MATCHES} most recent, most recent first).
 */
public record Snapshot(Map<String, Achievement> unlocked, Map<String, StatValue> stats, List<Match> matches) {

    /** The matches a reading keeps: enough to recognise the ones already seen. */
    public static final int MAX_MATCHES = 10;

    public Snapshot {
        unlocked = Map.copyOf(unlocked);
        stats = Map.copyOf(stats);
        matches = matches.stream()
                .sorted(Comparator.comparing(Match::endedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(MAX_MATCHES)
                .toList();
    }

    /** A reading of a provider without matches. */
    public Snapshot(Map<String, Achievement> unlocked, Map<String, StatValue> stats) {
        this(unlocked, stats, List.of());
    }
}
