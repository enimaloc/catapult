package fr.enimaloc.catapult.common.dto.gameevents;

import java.math.BigDecimal;

/** A rule to add to a game card; {@code threshold} and {@code direction} (UP, DOWN) come together or not at all. */
public record GameEventRuleRequest(String provider, String statKey, BigDecimal threshold, String direction) {
}
