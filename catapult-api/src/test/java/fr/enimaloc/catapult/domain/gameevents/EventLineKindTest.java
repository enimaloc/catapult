package fr.enimaloc.catapult.domain.gameevents;

import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventLineKindTest {

    @Test
    void everyLiveTypeHasItsLine() {
        Arrays.stream(OutboundEventType.values()).filter(OutboundEventType::live).forEach(type -> {
            EventLineKind line = EventLineKind.of(type);
            assertThat(line.name()).isEqualTo(type.name());
            assertThat(line.live()).isTrue();
        });
    }

    @Test
    void aMatchEndKeepsItsExistingLine_andTheOtherTypesHaveNone() {
        assertThat(EventLineKind.of(OutboundEventType.MATCH_ENDED)).isEqualTo(EventLineKind.MATCH_ENDED);
        assertThat(EventLineKind.MATCH_ENDED.live()).isFalse();
        assertThatThrownBy(() -> EventLineKind.of(OutboundEventType.STATS_CHANGED))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
