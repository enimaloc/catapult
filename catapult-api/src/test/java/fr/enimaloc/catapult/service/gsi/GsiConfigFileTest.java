package fr.enimaloc.catapult.service.gsi;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GsiConfigFileTest {

    private static final Pattern SECTION = Pattern.compile("^ {8}\"([a-z0-9_]+)\" \"1\"$", Pattern.MULTILINE);

    private static List<String> sections(String file) {
        Matcher matcher = SECTION.matcher(file);
        java.util.ArrayList<String> found = new java.util.ArrayList<>();
        while (matcher.find()) found.add(matcher.group(1));
        return found;
    }

    @Test
    void cs2FileHasTheOwnersSections() {
        String file = GsiConfigFile.render(GsiGame.CS2, "cat_tok", "https://catapult.example");

        assertThat(sections(file)).containsExactly("provider", "tournamentdraft", "map", "map_round_wins", "round",
                "player_id", "player_state", "player_weapons", "player_match_stats", "player_position",
                "phase_countdowns", "allplayers_id", "allplayers_state", "allplayers_match_stats",
                "allplayers_weapons", "allplayers_position", "allgrenades", "bomb");
        assertThat(file).contains("\"uri\" \"https://catapult.example/api/gsi\"", "\"timeout\" \"5.0\"",
                "\"buffer\" \"0.1\"", "\"throttle\" \"0.5\"", "\"heartbeat\" \"30.0\"",
                "\"auth\"\n    {\n        \"token\" \"cat_tok\"\n    }");
    }

    @Test
    void dota2FileHasAllSections() {
        String file = GsiConfigFile.render(GsiGame.DOTA2, "cat_tok", "https://catapult.example");

        assertThat(sections(file)).containsExactly("provider", "map", "player", "hero", "abilities", "items",
                "events", "buildings", "league", "draft", "wearables", "minimap", "roshan", "couriers",
                "neutralitems");
        assertThat(file).contains("\"throttle\" \"0.5\"", "\"heartbeat\" \"30.0\"", "\"token\" \"cat_tok\"");
    }

    @Test
    void aTrailingSlashDoesNotDoubleUp() {
        assertThat(GsiConfigFile.render(GsiGame.CS2, "t", "https://catapult.example/"))
                .contains("\"uri\" \"https://catapult.example/api/gsi\"");
    }

    @Test
    void blankBaseUrlFails() {
        assertThatThrownBy(() -> GsiConfigFile.render(GsiGame.CS2, "t", " "))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("app.base-url");
        assertThatThrownBy(() -> GsiConfigFile.render(GsiGame.CS2, "t", null))
                .isInstanceOf(IllegalStateException.class);
    }
}
