package fr.enimaloc.catapult.event;

import fr.enimaloc.catapult.domain.account.UserAccount;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

import java.time.Instant;

/**
 * Another channel raided the streamer ({@code channel.raid} with them as {@code to_broadcaster}).
 * {@code user} is the raided member; {@code fromBroadcasterId}, {@code fromBroadcasterLogin} and
 * {@code fromBroadcasterName} identify the raider as the raid carries them; {@code occurredAt} is when the raid
 * arrived (the EventSub message time, else its reception).
 */
@Getter
public class ChannelRaidedInEvent extends ApplicationEvent {

    private final transient UserAccount user;
    private final String fromBroadcasterId;
    private final String fromBroadcasterLogin;
    private final String fromBroadcasterName;
    private final Instant occurredAt;

    public ChannelRaidedInEvent(Object source, UserAccount user, String fromBroadcasterId,
                                String fromBroadcasterLogin, String fromBroadcasterName, Instant occurredAt) {
        super(source);
        this.user = user;
        this.fromBroadcasterId = fromBroadcasterId;
        this.fromBroadcasterLogin = fromBroadcasterLogin;
        this.fromBroadcasterName = fromBroadcasterName;
        this.occurredAt = occurredAt == null ? Instant.now() : occurredAt;
    }
}
