package fr.enimaloc.catapult.common.dto.gameevents;

import java.math.BigDecimal;
import java.util.UUID;

/** A rule of a game card: a stat followed (every change) or, with a threshold, crossing it UP or DOWN. */
public record GameEventRuleDto(UUID id, String provider, String statKey, String statName, BigDecimal threshold,
                               String direction) {
}
