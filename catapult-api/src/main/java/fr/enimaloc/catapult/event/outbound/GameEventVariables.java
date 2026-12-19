package fr.enimaloc.catapult.event.outbound;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The {{VARIABLES}} of a game event (achievement, stat, match, live), the same names for Twitchat and Discord
 * webhooks: UPPER_SNAKE, a detail field of a match or a live event named after its camelCase key
 * ({@code lpDelta} → {@code LP_DELTA}).
 */
public final class GameEventVariables {

    /**
     * The detail fields of a match a message can use, by their key in the match's detail (camelCase), flat: a
     * provider fills the ones it knows, the rest is empty.
     */
    public static final List<String> MATCH_DETAIL_VARIABLES = List.of("champion", "kda", "lpDelta", "map", "score",
            "eloDelta", "pp", "accuracy", "rank", "opponent", "ratingDelta", "kills", "deaths", "assists", "mvps",
            "mode", "hero");

    private GameEventVariables() {
    }

    /** Empty for any data that is not an achievement or stat event. */
    public static Map<String, String> of(OutboundData data) {
        Map<String, String> variables = new LinkedHashMap<>();
        switch (data) {
            case OutboundData.AchievementUnlocked unlocked -> {
                OutboundData.AchievementInfo info = unlocked.achievement();
                variables.put("GAME_NAME", name(unlocked.game()));
                variables.put("PROVIDER", text(unlocked.provider()));
                variables.put("ACHIEVEMENT_NAME", text(info.name()));
                variables.put("ACHIEVEMENT_DESCRIPTION", text(info.description()));
                variables.put("RARITY", info.rarityText());
                variables.put("POINTS", info.points() == null ? "" : info.points().toString());
            }
            case OutboundData.StatChanged changed -> stat(variables, changed.game(), changed.provider(), changed.stat());
            case OutboundData.ThresholdCrossed crossed -> {
                stat(variables, crossed.game(), crossed.provider(), crossed.stat());
                variables.put("THRESHOLD", crossed.threshold().toPlainString());
            }
            case OutboundData.MatchEnded ended -> {
                variables.put("GAME_NAME", name(ended.game()));
                variables.put("PROVIDER", text(ended.provider()));
                variables.put("RESULT", text(ended.result()));
                variables.put("SUMMARY", text(ended.summary()));
                for (String key : MATCH_DETAIL_VARIABLES) {
                    Object value = ended.detail() == null ? null : ended.detail().get(key);
                    variables.put(variableName(key), value == null ? "" : value.toString());
                }
            }
            case OutboundData.LiveGameEvent live -> {
                // the detail first: a detail key never replaces the fixed variables
                if (live.detail() != null) {
                    live.detail().forEach((key, value) ->
                            variables.put(variableName(key), value == null ? "" : value.toString()));
                }
                variables.put("GAME_NAME", name(live.game()));
                variables.put("PROVIDER", text(live.provider()));
                variables.put("SUMMARY", text(live.summary()));
            }
            default -> {
                // not a game event
            }
        }
        return variables;
    }

    private static void stat(Map<String, String> variables, OutboundData.GameRef game, String provider,
                             OutboundData.StatDelta stat) {
        variables.put("GAME_NAME", name(game));
        variables.put("PROVIDER", text(provider));
        variables.put("STAT_NAME", text(stat.name()));
        variables.put("OLD_VALUE", text(stat.oldValue()));
        variables.put("NEW_VALUE", text(stat.newValue()));
    }

    /** The variable named after a detail key: {@code lpDelta} → {@code LP_DELTA}. */
    public static String variableName(String detailKey) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < detailKey.length(); i++) {
            char ch = detailKey.charAt(i);
            if (Character.isUpperCase(ch) && i > 0) out.append('_');
            out.append(Character.toUpperCase(ch));
        }
        return out.toString();
    }

    private static String name(OutboundData.GameRef game) {
        return game == null ? "" : text(game.name());
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
