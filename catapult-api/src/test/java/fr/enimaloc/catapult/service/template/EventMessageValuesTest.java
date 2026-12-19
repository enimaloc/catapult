package fr.enimaloc.catapult.service.template;

import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateValues;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EventMessageValuesTest {

    private static final TemplateValues STREAM = TemplateValues.of(
            Map.of("GAME_NAME", "Factorio", "CHANNEL", "streamer"), Map.of("HAS_GAME", true));

    @Test
    void theStreamsValuesFirst_thenTheEvents_thenEmptyForTheScope() {
        EventMessageValues values = new EventMessageValues(STREAM,
                Map.of("CHANNEL", "spoofed", "WEAPON", "ak47", "EXTRA", "x"), TemplateCatalog.event("kill.scored"));

        assertThat(values.value("CHANNEL")).isEqualTo("streamer");
        assertThat(values.value("WEAPON")).isEqualTo("ak47");
        assertThat(values.value("EXTRA")).isEqualTo("x");
        assertThat(values.value("STREAK")).isEmpty();
        assertThat(values.value("ACHIEVEMENT_NAME")).isNull();
        assertThat(values.condition("HAS_GAME")).isTrue();
        assertThat(values.condition("NOPE")).isNull();
    }

    @Test
    void game_isTheEventsWhenItNamesOne() {
        assertThat(EventMessageValues.game(Map.of("GAME_NAME", "Hades"))).isEqualTo("Hades");
        assertThat(EventMessageValues.game(Map.of("GAME_NAME", " "))).isNull();
        assertThat(EventMessageValues.game(Map.of())).isNull();
    }
}
