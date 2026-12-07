package fr.enimaloc.catapult.common.dto.twitchat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** The Catapult events Twitchat payloads hang off, as the web shows them, and what each can use. */
public final class TwitchatEvents {

    /** The live game events (Game State Integration), in the order they are shown. */
    public static final List<String> LIVE = List.of("KILL_SCORED", "PLAYER_DIED", "ASSIST_MADE", "MULTIKILL_SCORED",
            "KILLSTREAK_REACHED", "ROUND_WON", "ROUND_LOST", "MVP_EARNED", "BOMB_PLANTED", "BOMB_DEFUSED",
            "BOMB_EXPLODED", "CLUTCH_WON", "OPENING_KILL", "TEAMMATE_ACE", "MATCH_STARTED", "HERO_LEVEL_UP",
            "ITEM_PURCHASED", "ROSHAN_KILLED", "AEGIS_PICKED_UP", "TIP_RECEIVED", "BUILDING_LOST", "BUYBACK_USED");

    /**
     * The {{variables}} every live game event fills; each type adds its own detail fields, all of them flat
     * (documented per type).
     */
    public static final List<String> LIVE_VARIABLES = List.of("gameName", "provider", "summary");

    /** The detail fields each live game event adds to {@link #LIVE_VARIABLES} (none for the others). */
    public static final Map<String, List<String>> LIVE_DETAIL_VARIABLES = Map.ofEntries(
            Map.entry("KILL_SCORED", List.of("weapon", "headshot", "roundKill", "streak")),
            Map.entry("PLAYER_DIED", List.of("score", "round")),
            Map.entry("MULTIKILL_SCORED", List.of("kills", "label")),
            Map.entry("ROUND_WON", List.of("score", "reason", "round")),
            Map.entry("ROUND_LOST", List.of("score", "reason", "round")),
            Map.entry("BOMB_PLANTED", List.of("byMember", "by", "side")),
            Map.entry("BOMB_DEFUSED", List.of("byMember", "by", "side")),
            Map.entry("BOMB_EXPLODED", List.of("byMember", "by", "side")),
            Map.entry("CLUTCH_WON", List.of("against")),
            Map.entry("OPENING_KILL", List.of("weapon")),
            Map.entry("TEAMMATE_ACE", List.of("teammate")),
            Map.entry("MATCH_STARTED", List.of("map", "mode", "hero")),
            Map.entry("KILLSTREAK_REACHED", List.of("streak", "label")),
            Map.entry("HERO_LEVEL_UP", List.of("level", "ultimate")),
            Map.entry("ITEM_PURCHASED", List.of("item")),
            Map.entry("ROSHAN_KILLED", List.of("team")),
            Map.entry("AEGIS_PICKED_UP", List.of("snatched")),
            Map.entry("TIP_RECEIVED", List.of("from", "amount")),
            Map.entry("BUILDING_LOST", List.of("building")));

    public static final List<String> ALL = Stream.concat(Stream.of("CATEGORY_CHANGED_BY_CATAPULT",
            "CATEGORY_CHANGED_MANUALLY", "STREAM_STARTED", "BOT_ENABLED", "BOT_DISABLED", "NO_GAME_DETECTED",
            "NOTIFICATION", "RAIDED_BY_MEMBER", "ACHIEVEMENT_UNLOCKED", "STAT_CHANGED", "STAT_THRESHOLD_CROSSED",
            "MATCH_ENDED"), LIVE.stream()).toList();

    /** The Catapult actions a button can trigger on each event (when they apply at that moment). */
    public static final Map<String, List<TwitchatActionType>> ACTIONS = withLive(Map.ofEntries(
            Map.entry("CATEGORY_CHANGED_BY_CATAPULT",
                    List.of(TwitchatActionType.REVERT_CATEGORY, TwitchatActionType.DISABLE_BOT)),
            Map.entry("CATEGORY_CHANGED_MANUALLY",
                    List.of(TwitchatActionType.BIND_GAME_CATEGORY, TwitchatActionType.REVERT_TO_APP_CATEGORY)),
            Map.entry("STREAM_STARTED", List.of(TwitchatActionType.DISABLE_BOT)),
            Map.entry("BOT_ENABLED", List.of(TwitchatActionType.DISABLE_BOT)),
            Map.entry("BOT_DISABLED", List.of(TwitchatActionType.ENABLE_BOT)),
            Map.entry("NO_GAME_DETECTED", List.of()),
            Map.entry("NOTIFICATION", List.of()),
            Map.entry("RAIDED_BY_MEMBER", List.of()),
            Map.entry("ACHIEVEMENT_UNLOCKED", List.of()),
            Map.entry("STAT_CHANGED", List.of()),
            Map.entry("STAT_THRESHOLD_CROSSED", List.of()),
            Map.entry("MATCH_ENDED", List.of())), List.of());

    /** The {{variables}} each event fills, besides baseUrl and channel. */
    public static final Map<String, List<String>> VARIABLES = variablesWithLive(Map.ofEntries(
            Map.entry("CATEGORY_CHANGED_BY_CATAPULT", List.of("gameName", "previousGameName")),
            Map.entry("CATEGORY_CHANGED_MANUALLY", List.of("gameName", "previousGameName")),
            Map.entry("STREAM_STARTED", List.of()),
            Map.entry("BOT_ENABLED", List.of()),
            Map.entry("BOT_DISABLED", List.of()),
            Map.entry("NO_GAME_DETECTED", List.of()),
            Map.entry("NOTIFICATION", List.of("title", "body", "ctaUrl", "ctaLabel")),
            Map.entry("RAIDED_BY_MEMBER", List.of("raider", "games", "sessionDuration")),
            Map.entry("ACHIEVEMENT_UNLOCKED", List.of("gameName", "provider", "achievementName",
                    "achievementDescription", "rarity", "points")),
            Map.entry("STAT_CHANGED", List.of("gameName", "provider", "statName", "oldValue", "newValue")),
            Map.entry("STAT_THRESHOLD_CROSSED",
                    List.of("gameName", "provider", "statName", "oldValue", "newValue", "threshold")),
            Map.entry("MATCH_ENDED", List.of("gameName", "provider", "result", "summary", "champion", "kda",
                    "lpDelta", "map", "score", "eloDelta", "pp", "accuracy", "rank", "opponent", "ratingDelta", "kills",
                    "deaths", "assists", "mvps", "mode", "hero"))),
            LIVE_VARIABLES);

    private static <T> Map<String, T> withLive(Map<String, T> fixed, T live) {
        Map<String, T> all = new HashMap<>(fixed);
        LIVE.forEach(event -> all.put(event, live));
        return Map.copyOf(all);
    }

    private static Map<String, List<String>> variablesWithLive(Map<String, List<String>> fixed, List<String> live) {
        Map<String, List<String>> all = new HashMap<>(fixed);
        LIVE.forEach(event -> all.put(event, Stream.concat(live.stream(),
                LIVE_DETAIL_VARIABLES.getOrDefault(event, List.of()).stream()).toList()));
        return Map.copyOf(all);
    }

    private TwitchatEvents() {
    }
}
