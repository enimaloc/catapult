package fr.enimaloc.catapult.event.outbound;

import fr.enimaloc.catapult.domain.account.UserAccount;

import java.time.Instant;

/**
 * An event of {@code user} for the outside: every outbound channel (Twitchat, webhooks) listens to this one
 * event rather than being called at each place it happens. {@code targets} is null for a channel event (it follows
 * the webhooks' global subscription); a game event carries the destinations its rules resolved.
 */
public record OutboundEvent(UserAccount user, OutboundEventType type, Instant occurredAt, OutboundData data,
                            Targets targets) {

    public OutboundEvent(UserAccount user, OutboundEventType type, Instant occurredAt, OutboundData data) {
        this(user, type, occurredAt, data, null);
    }
}
