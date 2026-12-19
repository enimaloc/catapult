package fr.enimaloc.catapult.common.dto.gameevents;

import java.util.UUID;

/**
 * Ticks ({@code on}) or unticks one destination of one line. {@code scope}: BINDING on a card (may be left out
 * there), ALL_GAMES or INCOMPLETE on the defaults. {@code kind}: MATCH_ENDED, ACHIEVEMENTS, NOTABLE_STATS, or RULE
 * with its {@code ruleId} (a card only). {@code destination}: TWITCHAT, or WEBHOOK with its {@code webhookId}. The
 * first change of a line that follows its default copies the default's destinations onto it first.
 */
public record EventRouteRequest(String scope, String kind, UUID ruleId, String destination, UUID webhookId,
                                Boolean on) {
}
