package fr.enimaloc.catapult.event.outbound;

import fr.enimaloc.catapult.service.webhook.WebhookService;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OutboundEventTypeTest {

    /** The live game event types, with their public names: a contract, never renamed. */
    static final List<String> LIVE_WIRES = List.of("kill.scored", "player.died", "assist.made", "multikill.scored",
            "killstreak.reached", "round.won", "round.lost", "mvp.earned", "bomb.planted", "bomb.defused",
            "bomb.exploded", "clutch.won", "opening.kill", "teammate.ace", "match.started", "hero.level_up",
            "item.purchased", "roshan.killed", "aegis.picked_up", "tip.received", "building.lost", "buyback.used");

    @Test
    void liveTypesAreGameEventsAndNotSubscribable() {
        List<OutboundEventType> live = Arrays.stream(OutboundEventType.values()).filter(OutboundEventType::live).toList();

        assertThat(live).extracting(OutboundEventType::wireName).containsExactlyElementsOf(LIVE_WIRES);
        assertThat(live).allMatch(OutboundEventType::gameEvent);
        assertThat(WebhookService.subscribableEventTypes()).doesNotContainAnyElementsOf(LIVE_WIRES);
        assertThat(LIVE_WIRES).allMatch(OutboundEventType::isGameEventWire);
    }

    @Test
    void theEarlierTypesAreNotLive() {
        assertThat(OutboundEventType.MATCH_ENDED.live()).isFalse();
        assertThat(OutboundEventType.STREAM_STARTED.live()).isFalse();
        assertThat(OutboundEventType.ACHIEVEMENT_UNLOCKED.live()).isFalse();
    }
}
