package fr.enimaloc.catapult.service.gameevents;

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
            line.append(switch (result == null ? "" : result) {
                case "win" -> "Victoire";
                case "loss" -> "Défaite";
                default -> "Partie terminée";
            });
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
        if (detail.get("lpDelta") instanceof Number delta && delta.intValue() != 0) {
            int lp = delta.intValue();
            line.append(" (").append(lp > 0 ? "+" + lp : MINUS + (-lp)).append(" LP)");
        }
        return line.toString();
    }
}
