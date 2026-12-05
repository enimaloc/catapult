package fr.enimaloc.catapult.event.outbound;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The {{variables}} of an achievement or stat event, the same names for Twitchat and Discord webhooks. */
public final class GameEventVariables {

    /** The detail fields of a match a message can use, flat (a provider fills the ones it knows, the rest is empty). */
    public static final List<String> MATCH_DETAIL_VARIABLES = List.of("champion", "kda", "lpDelta", "map", "score",
            "eloDelta", "pp", "accuracy", "rank", "opponent", "ratingDelta");

    private GameEventVariables() {
    }

    /** Empty for any data that is not an achievement or stat event. */
    public static Map<String, String> of(OutboundData data) {
        Map<String, String> variables = new LinkedHashMap<>();
        switch (data) {
            case OutboundData.AchievementUnlocked unlocked -> {
                OutboundData.AchievementInfo info = unlocked.achievement();
                variables.put("gameName", name(unlocked.game()));
                variables.put("provider", text(unlocked.provider()));
                variables.put("achievementName", text(info.name()));
                variables.put("achievementDescription", text(info.description()));
                variables.put("rarity", info.rarityText());
                variables.put("points", info.points() == null ? "" : info.points().toString());
            }
            case OutboundData.StatChanged changed -> stat(variables, changed.game(), changed.provider(), changed.stat());
            case OutboundData.ThresholdCrossed crossed -> {
                stat(variables, crossed.game(), crossed.provider(), crossed.stat());
                variables.put("threshold", crossed.threshold().toPlainString());
            }
            case OutboundData.MatchEnded ended -> {
                variables.put("gameName", name(ended.game()));
                variables.put("provider", text(ended.provider()));
                variables.put("result", text(ended.result()));
                variables.put("summary", text(ended.summary()));
                for (String key : MATCH_DETAIL_VARIABLES) {
                    Object value = ended.detail() == null ? null : ended.detail().get(key);
                    variables.put(key, value == null ? "" : value.toString());
                }
            }
            default -> {
                // not a game event
            }
        }
        return variables;
    }

    private static void stat(Map<String, String> variables, OutboundData.GameRef game, String provider,
                             OutboundData.StatDelta stat) {
        variables.put("gameName", name(game));
        variables.put("provider", text(provider));
        variables.put("statName", text(stat.name()));
        variables.put("oldValue", text(stat.oldValue()));
        variables.put("newValue", text(stat.newValue()));
    }

    private static String name(OutboundData.GameRef game) {
        return game == null ? "" : text(game.name());
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
