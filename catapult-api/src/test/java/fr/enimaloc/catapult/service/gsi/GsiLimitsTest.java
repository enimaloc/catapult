package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.gameevents.GameEvent;
import fr.enimaloc.catapult.service.gameevents.Match;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GsiLimitsTest {

    private static GameEvent died() {
        return new GameEvent.LiveEvent(ProviderKey.GSI, OutboundEventType.PLAYER_DIED, "Mort", Map.of());
    }

    @Test
    void eventsUnderTheLimitAreKept() {
        List<GameEvent> events = List.of(died(), died());

        assertThat(GsiLimits.capped(events)).isEqualTo(events);
    }

    @Test
    void theEventsOverTheLimitAreDropped() {
        List<GameEvent> events = new ArrayList<>();
        for (int i = 0; i < GsiLimits.MAX_EVENTS + 5; i++) {
            events.add(died());
        }

        assertThat(GsiLimits.capped(events)).hasSize(GsiLimits.MAX_EVENTS);
    }

    @Test
    void theMatchEndIsNeverDropped() {
        List<GameEvent> events = new ArrayList<>();
        for (int i = 0; i < GsiLimits.MAX_EVENTS + 5; i++) {
            events.add(died());
        }
        GameEvent end = new GameEvent.MatchEnded(ProviderKey.GSI,
                new Match("m1", null, Instant.parse("2026-12-07T10:00:00Z"), "win", null, "Victoire", Map.of()));
        events.add(end);

        List<GameEvent> capped = GsiLimits.capped(events);

        assertThat(capped).hasSize(GsiLimits.MAX_EVENTS);
        assertThat(capped.getLast()).isSameAs(end);
    }
}
