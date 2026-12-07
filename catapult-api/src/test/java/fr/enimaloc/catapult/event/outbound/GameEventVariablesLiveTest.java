package fr.enimaloc.catapult.event.outbound;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GameEventVariablesLiveTest {

    private static final OutboundData.GameRef CS2 = new OutboundData.GameRef("32399", "Counter-Strike", null, null);

    @Test
    void aLiveEventExposesItsSummaryGameAndEveryDetailEntry() {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("weapon", "AK-47");
        detail.put("headshot", true);
        detail.put("roundKills", 2);
        detail.put("missing", null);

        Map<String, String> variables = GameEventVariables.of(
                new OutboundData.LiveGameEvent(CS2, "gsi", "Kill à l'AK-47 (headshot)", detail));

        assertThat(variables).containsEntry("summary", "Kill à l'AK-47 (headshot)")
                .containsEntry("gameName", "Counter-Strike").containsEntry("provider", "gsi")
                .containsEntry("weapon", "AK-47").containsEntry("headshot", "true").containsEntry("roundKills", "2")
                .containsEntry("missing", "");
    }

    @Test
    void aDetailEntryNeverReplacesTheSummaryOrTheGame() {
        Map<String, String> variables = GameEventVariables.of(new OutboundData.LiveGameEvent(CS2, "gsi", "Kill",
                Map.of("summary", "x", "gameName", "y")));

        assertThat(variables).containsEntry("summary", "Kill").containsEntry("gameName", "Counter-Strike");
    }

    @Test
    void noGameNoDetail_isEmptyNotNull() {
        Map<String, String> variables = GameEventVariables.of(new OutboundData.LiveGameEvent(null, "gsi", null, null));

        assertThat(variables).containsEntry("summary", "").containsEntry("gameName", "");
    }
}
