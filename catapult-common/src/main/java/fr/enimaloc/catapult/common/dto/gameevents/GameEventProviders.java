package fr.enimaloc.catapult.common.dto.gameevents;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SequencedMap;

/**
 * The sources a game's achievements and stats are read from, by their wire name (a public contract, never renamed),
 * with their own names (proper names, not translated), in the order they are offered.
 */
public final class GameEventProviders {

    public static final SequencedMap<String, String> NAMES;

    static {
        LinkedHashMap<String, String> names = new LinkedHashMap<>();
        names.put("steam", "Steam");
        names.put("xbox", "Xbox");
        names.put("retroachievements", "RetroAchievements");
        names.put("blizzard", "Blizzard");
        names.put("bungie", "Bungie");
        names.put("riot", "Riot");
        names.put("faceit", "FACEIT");
        names.put("chess", "Chess.com / Lichess");
        names.put("osu", "osu!");
        names.put("hypixel", "Hypixel");
        names.put("supercell", "Supercell");
        NAMES = Collections.unmodifiableSequencedMap(names);
    }

    private GameEventProviders() {
    }

    public static boolean known(String wire) {
        return wire != null && NAMES.containsKey(wire);
    }

    /** The names, as a plain map for the templates. */
    public static Map<String, String> names() {
        return NAMES;
    }
}
