package fr.enimaloc.catapult.common.dto.gameevents;

/**
 * Puts a fixed line back on its default (its own destinations are dropped). {@code scope}: BINDING on a card (may be
 * left out there), ALL_GAMES or INCOMPLETE on the defaults; {@code kind}: MATCH_ENDED, ACHIEVEMENTS or NOTABLE_STATS.
 */
public record EventLineResetRequest(String scope, String kind) {
}
