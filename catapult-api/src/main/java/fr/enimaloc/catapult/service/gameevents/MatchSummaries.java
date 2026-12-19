package fr.enimaloc.catapult.service.gameevents;

import java.util.Locale;
import java.util.Map;

/**
 * The one line, in French, that tells a finished match ({@code Victoire — Ahri 8/2/11 (+21 LP)}), built from its
 * result and its detail. The readers build it, and the poller builds it again once a rating change was merged into
 * the detail ({@link #withSummary}), so that a provider's summary depends on nothing else.
 */
public final class MatchSummaries {

    /** The minus sign of a negative change, as the summaries print it. */
    private static final String MINUS = "−";

    private MatchSummaries() {
    }

    /** The summary of a match of {@code provider}; null when the provider builds none from its detail. */
    public static String summary(ProviderKey provider, String result, Map<String, Object> detail) {
        return switch (provider) {
            case RIOT -> riot(result, detail);
            case FACEIT -> faceit(result, detail);
            case OSU -> osu(detail);
            case CHESS -> chess(result, detail);
            default -> null;
        };
    }

    /** {@code match} with its summary built again from its current detail; unchanged when the provider has none. */
    public static Match withSummary(ProviderKey provider, Match match) {
        String summary = summary(provider, match.result(), match.detail());
        if (summary == null || summary.equals(match.summary())) {
            return match;
        }
        return new Match(match.id(), match.startedAt(), match.endedAt(), match.result(), match.durationSeconds(),
                summary, match.detail());
    }

    /** League of Legends: result, champion and K/D/A; Teamfight Tactics: the placement. Then the LP change. */
    private static String riot(String result, Map<String, Object> detail) {
        StringBuilder line = new StringBuilder();
        if (detail.get("placement") instanceof Number placement) {
            int place = placement.intValue();
            line.append(place <= 4 ? "Top " + place : place + "e").append(" — TFT");
        } else {
            line.append(outcome(result));
            String champion = detail.get("champion") instanceof String name && !name.isBlank() ? name : null;
            String kda = detail.get("kda") instanceof String value && !value.isBlank() ? value : null;
            if (champion != null || kda != null) {
                line.append(" —");
                if (champion != null) {
                    line.append(' ').append(champion);
                }
                if (kda != null) {
                    line.append(' ').append(kda);
                }
            }
        }
        change(line, detail.get("lpDelta"), "LP");
        return line.toString();
    }

    /** Counter-Strike 2 on FACEIT: result, score and map, then the Elo change. */
    private static String faceit(String result, Map<String, Object> detail) {
        StringBuilder line = new StringBuilder(outcome(result));
        if (detail.get("score") instanceof String score && !score.isBlank()) {
            line.append(' ').append(score);
        }
        if (detail.get("map") instanceof String map && !map.isBlank()) {
            line.append(" sur ").append(map);
        }
        change(line, detail.get("eloDelta"), "Elo");
        return line.toString();
    }

    /** An osu! play: its grade (or the failure) on the beatmap and difficulty, then pp and accuracy. */
    private static String osu(Map<String, Object> detail) {
        boolean failed = Boolean.FALSE.equals(detail.get("passed"));
        String rank = detail.get("rank") instanceof String value && !value.isBlank() ? value : null;
        StringBuilder line = new StringBuilder(failed ? "Échec" : rank != null ? rank : "Partie terminée");
        if (detail.get("title") instanceof String title && !title.isBlank()) {
            line.append(" sur ").append(title);
            if (detail.get("version") instanceof String version && !version.isBlank()) {
                line.append(" [").append(version).append(']');
            }
        }
        StringBuilder numbers = new StringBuilder();
        if (!failed && detail.get("pp") instanceof Number pp) {
            numbers.append(Math.round(pp.doubleValue())).append(" pp");
        }
        if (detail.get("accuracy") instanceof Number accuracy) {
            if (!numbers.isEmpty()) {
                numbers.append(", ");
            }
            numbers.append(String.format(Locale.FRANCE, "%.1f", accuracy.doubleValue())).append(" %");
        }
        if (!numbers.isEmpty()) {
            line.append(" — ").append(numbers);
        }
        return line.toString();
    }

    /** A chess game: its result against the opponent and their rating, then the rating change. */
    private static String chess(String result, Map<String, Object> detail) {
        StringBuilder line = new StringBuilder(outcome(result));
        if (detail.get("opponent") instanceof String opponent && !opponent.isBlank()) {
            line.append(" contre ").append(opponent);
            if (detail.get("opponentRating") instanceof Number rating) {
                line.append(" (").append(thousands(rating.intValue())).append(')');
            }
        }
        change(line, detail.get("ratingDelta"), null);
        return line.toString();
    }

    /** {@code 1820} as {@code 1 820}: the thousands apart by a plain space. */
    private static String thousands(int value) {
        String digits = Integer.toString(Math.abs(value));
        StringBuilder grouped = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) {
                grouped.append(' ');
            }
            grouped.append(digits.charAt(i));
        }
        return (value < 0 ? MINUS : "") + grouped;
    }

    private static String outcome(String result) {
        return switch (result == null ? "" : result) {
            case "win" -> "Victoire";
            case "loss" -> "Défaite";
            case "draw" -> "Nulle";
            default -> "Partie terminée";
        };
    }

    /** Appends a non-zero rating change: {@code (+21 LP)}, {@code (−18 Elo)}; {@code (+7)} without a unit. */
    private static void change(StringBuilder line, Object delta, String unit) {
        if (delta instanceof Number number && number.intValue() != 0) {
            int value = number.intValue();
            line.append(" (").append(value > 0 ? "+" + value : MINUS + (-value));
            if (unit != null) {
                line.append(' ').append(unit);
            }
            line.append(')');
        }
    }
}
