package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;

import java.util.Map;

/** What a provider showed of the game at one reading: the achievements unlocked by id, the stats by key. */
public record Snapshot(Map<String, Achievement> unlocked, Map<String, StatValue> stats) {

    public Snapshot {
        unlocked = Map.copyOf(unlocked);
        stats = Map.copyOf(stats);
    }
}
