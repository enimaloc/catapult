package fr.enimaloc.catapult.service.debug;

import fr.enimaloc.catapult.domain.debug.DebugExchange;
import fr.enimaloc.catapult.service.notification.RedisEventPublisher;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Tells the admins' pages that an exchange was stored for a member in debug mode, on the admin channel as
 * {@value #EVENT} ({@code {memberId, id}}): a member's debug page open in a browser reloads its list then. Only
 * the ids go out, never what was exchanged: the page reads it through its own, admin-only, request.
 */
@Component
public class DebugLiveNotifier implements DebugExchangeListener {

    public static final String EVENT = "debug.exchange.recorded";

    private final RedisEventPublisher publisher;

    public DebugLiveNotifier(RedisEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void onRecorded(UUID userId, DebugExchange exchange) {
        publisher.publishAdmin(EVENT, Map.of("memberId", userId.toString(), "id", String.valueOf(exchange.getId())));
    }
}
