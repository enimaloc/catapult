package fr.enimaloc.catapult.service.gsi;

import java.util.UUID;

/**
 * The member's Game State Integration token was created or replaced: what the games sent with the previous one no
 * longer tells whether they are set up.
 */
public record GsiTokenChangedEvent(UUID userId) {
}
