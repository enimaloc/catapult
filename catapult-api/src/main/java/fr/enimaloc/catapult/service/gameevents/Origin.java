package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.gameevents.EventLineKind;

import java.util.UUID;

/** The card line a game event comes from: a fixed line, or a rule ({@code ruleId} then names it). */
public record Origin(EventLineKind line, UUID ruleId) {

    public static final Origin ACHIEVEMENTS = new Origin(EventLineKind.ACHIEVEMENTS, null);
    public static final Origin NOTABLE_STATS = new Origin(EventLineKind.NOTABLE_STATS, null);
    public static final Origin MATCH_ENDED = new Origin(EventLineKind.MATCH_ENDED, null);

    public static Origin rule(UUID ruleId) {
        return new Origin(EventLineKind.RULE, ruleId);
    }
}
