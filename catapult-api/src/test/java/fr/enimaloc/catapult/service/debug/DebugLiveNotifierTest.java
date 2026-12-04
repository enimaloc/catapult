package fr.enimaloc.catapult.service.debug;

import fr.enimaloc.catapult.domain.debug.DebugExchange;
import fr.enimaloc.catapult.service.notification.RedisEventPublisher;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DebugLiveNotifierTest {

    @Test
    void tellsTheAdminsWhoseExchangeWasStored_withTheIdsOnly() {
        RedisEventPublisher publisher = mock(RedisEventPublisher.class);
        UUID member = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        DebugExchange exchange = new DebugExchange();
        exchange.setId(id);
        exchange.setResponseBody("secret body");

        new DebugLiveNotifier(publisher).onRecorded(member, exchange);

        verify(publisher).publishAdmin("debug.exchange.recorded",
                Map.of("memberId", member.toString(), "id", id.toString()));
    }
}
