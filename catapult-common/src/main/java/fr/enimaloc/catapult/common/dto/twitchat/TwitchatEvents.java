package fr.enimaloc.catapult.common.dto.twitchat;

import java.util.List;
import java.util.Map;

/** The Catapult events Twitchat payloads hang off, as the web shows them, and what each can use. */
public final class TwitchatEvents {

    public static final List<String> ALL = List.of("CATEGORY_CHANGED_BY_CATAPULT", "CATEGORY_CHANGED_MANUALLY",
            "STREAM_STARTED", "BOT_ENABLED", "BOT_DISABLED", "NO_GAME_DETECTED", "NOTIFICATION",
            "RAIDED_BY_MEMBER", "ACHIEVEMENT_UNLOCKED", "STAT_CHANGED", "STAT_THRESHOLD_CROSSED", "MATCH_ENDED");

    /** The Catapult actions a button can trigger on each event (when they apply at that moment). */
    public static final Map<String, List<TwitchatActionType>> ACTIONS = Map.ofEntries(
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
            Map.entry("MATCH_ENDED", List.of()));

    /** The {{variables}} each event fills, besides baseUrl and channel. */
    public static final Map<String, List<String>> VARIABLES = Map.ofEntries(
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
                    "lpDelta", "map", "score", "eloDelta", "pp", "accuracy", "rank", "opponent", "ratingDelta")));

    private TwitchatEvents() {
    }
}
