package fr.enimaloc.catapult.service.gsi;

import tools.jackson.databind.JsonNode;

import java.time.Instant;

/** A payload a game sent, as it sent it, with the moment Catapult received it. */
public record GsiState(GsiGame game, JsonNode raw, Instant receivedAt) {
}
