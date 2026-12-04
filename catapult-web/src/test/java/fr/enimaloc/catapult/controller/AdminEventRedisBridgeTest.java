package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.event.DebugExchangeRecordedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AdminEventRedisBridgeTest {

    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

    @Test
    void relaysAStoredDebugExchange() {
        UUID member = UUID.randomUUID();
        UUID id = UUID.randomUUID();

        AdminEventRedisBridge.forward(events, "{\"name\":\"debug.exchange.recorded\",\"data\":{\"memberId\":\"" + member
                + "\",\"id\":\"" + id + "\"},\"ts\":1}");

        verify(events).publishEvent(new DebugExchangeRecordedEvent(member, id));
    }

    @Test
    void leavesOutOtherEvents_andMalformedOnes() {
        AdminEventRedisBridge.forward(events, "{\"name\":\"group.created\",\"data\":{\"group\":{}}}");
        AdminEventRedisBridge.forward(events, "{\"name\":\"debug.exchange.recorded\",\"data\":{\"memberId\":\"nope\"}}");
        AdminEventRedisBridge.forward(events, "not json");

        verify(events, never()).publishEvent(any(Object.class));
    }
}
