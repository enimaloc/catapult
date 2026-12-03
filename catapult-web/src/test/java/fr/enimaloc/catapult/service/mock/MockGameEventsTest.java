package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest;
import fr.enimaloc.catapult.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MockGameEventsTest {

    private final MockGameEvents events = new MockGameEvents();
    private final UUID binding = UUID.randomUUID();

    @Test
    void addsListsAndDeletesRules() {
        var added = events.add(binding, new GameEventRuleRequest("faceit", "elo", new BigDecimal("2000"), "UP"));

        assertThat(added.status()).isEqualTo(201);
        assertThat(added.body().statName()).isEqualTo("Elo");
        assertThat(events.state(binding).body().rules()).hasSize(1);
        assertThat(events.state(binding).body().options()).isNotEmpty();
        assertThat(events.delete(binding, added.body().id())).isEqualTo(204);
        assertThat(events.state(binding).body().rules()).isEmpty();
        assertThat(events.delete(binding, UUID.randomUUID())).isEqualTo(404);
    }

    @Test
    void refusesAnUnknownStatAHalfThresholdAndAnEleventhRule() {
        assertThat(events.add(binding, new GameEventRuleRequest("faceit", "nope", null, null)).code())
                .isEqualTo(ErrorCode.INVALID);
        assertThat(events.add(binding, new GameEventRuleRequest("faceit", "elo", BigDecimal.ONE, null)).code())
                .isEqualTo(ErrorCode.INVALID);
        assertThat(events.add(binding, new GameEventRuleRequest("riot", "solo", BigDecimal.ONE, "UP")).code())
                .isEqualTo(ErrorCode.INVALID);
        for (int i = 0; i < 10; i++) {
            events.add(binding, new GameEventRuleRequest("faceit", "elo", BigDecimal.valueOf(i), "UP"));
        }
        assertThat(events.add(binding, new GameEventRuleRequest("faceit", "elo", null, null)).code())
                .isEqualTo(ErrorCode.LIMIT_REACHED);
    }
}
