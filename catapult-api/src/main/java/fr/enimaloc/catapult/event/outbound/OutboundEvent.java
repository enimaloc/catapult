package fr.enimaloc.catapult.event.outbound;

import fr.enimaloc.catapult.domain.account.UserAccount;

import java.time.Instant;

/**
 * A channel event of {@code user} for the outside: every outbound channel (Twitchat, webhooks) listens to this one
 * event rather than being called at each place it happens.
 */
public record OutboundEvent(UserAccount user, OutboundEventType type, Instant occurredAt, OutboundData data) {
}
