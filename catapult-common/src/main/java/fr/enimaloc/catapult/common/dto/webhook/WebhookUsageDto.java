package fr.enimaloc.catapult.common.dto.webhook;

import java.util.UUID;

/**
 * Where a webhook is routed: a game event line. {@code scope} is BINDING, ALL_GAMES or INCOMPLETE; {@code line} is
 * MATCH_ENDED, ACHIEVEMENTS, NOTABLE_STATS or RULE. {@code bindingId} and {@code gameName} are null outside a card;
 * {@code ruleLabel} is set for a RULE line only.
 */
public record WebhookUsageDto(String scope, UUID bindingId, String gameName, String line, String ruleLabel) {
}
