package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.common.template.VariableDef;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The scopes as the pages hand them to the browser ({@link TemplateScopes}), kept in
 * {@code src/test/resources/template-scopes.json} for the JavaScript tests ({@code template-language.test.js}), which
 * check the shared cases against them.
 *
 * <p>When the catalogue changes, this test fails until the file is written anew: run
 * {@code CATAPULT_WRITE_TEMPLATE_SCOPES=true ./gradlew :catapult-web:test --tests '*ScopeSnapshotTest' --rerun}
 * and commit the file it writes.
 */
class ScopeSnapshotTest {

    private static final Path SNAPSHOT = Path.of("src/test/resources/template-scopes.json");
    private static final JsonMapper JSON = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    /** The title (every experiment open, conditions allowed), then every event, then the ones only Twitchat gets. */
    static List<TemplateScope> catalogue() {
        List<TemplateScope> scopes = new ArrayList<>();
        scopes.add(TemplateCatalog.TITLE);
        scopes.addAll(TemplateCatalog.allEvents());
        TemplateCatalog.allTwitchatEvents().stream().filter(scope -> !scopes.contains(scope)).forEach(scopes::add);
        return scopes;
    }

    static String snapshot() {
        return JSON.writeValueAsString(catalogue().stream().map(TemplateScopes::model).toList()) + "\n";
    }

    @Test
    void snapshot_matchesTheCatalogue() throws IOException {
        String expected = snapshot();
        if (Boolean.parseBoolean(System.getenv("CATAPULT_WRITE_TEMPLATE_SCOPES"))) {
            Files.writeString(SNAPSHOT, expected, StandardCharsets.UTF_8);
        }

        assertThat(SNAPSHOT).as("template-scopes.json is missing: run this test with "
                + "CATAPULT_WRITE_TEMPLATE_SCOPES=true").exists();
        assertThat(Files.readString(SNAPSHOT, StandardCharsets.UTF_8))
                .as("template-scopes.json is stale: run this test with CATAPULT_WRITE_TEMPLATE_SCOPES=true")
                .isEqualTo(expected);
    }

    @Test
    void model_hasTheScopeShape() {
        TemplateScope scope = new TemplateScope("event:x",
                List.of(new VariableDef("KILLS", "template.var.KILLS", "21", null),
                        new VariableDef("DROP_NAME", "template.var.DROP_NAME", "Cape", "drops")),
                List.of(new VariableDef("HAS_GAME", "template.cond.HAS_GAME", null, null)), false);

        Map<String, Object> model = TemplateScopes.model(scope);

        assertThat(model).containsOnlyKeys("id", "variables", "conditions", "conditionsAllowed");
        assertThat(model.get("id")).isEqualTo("event:x");
        assertThat(model.get("conditionsAllowed")).isEqualTo(false);
        JsonNode json = JSON.readTree(TemplateScopes.json(scope));
        assertThat(json.get("variables").get(0).get("name").asString()).isEqualTo("KILLS");
        assertThat(json.get("variables").get(0).get("experiment").isNull()).isTrue();
        assertThat(json.get("variables").get(1).get("experiment").asString()).isEqualTo("drops");
        assertThat(json.get("conditions").get(0).get("name").asString()).isEqualTo("HAS_GAME");
        assertThat(json.get("conditionsAllowed").asBoolean()).isFalse();
    }

    @Test
    void json_ofAMembersTitle_leavesOutWhatItsExperimentsClose() {
        String json = TemplateScopes.json(TemplateCatalog.title(Set.of()));

        assertThat(json).contains("\"GAME_NAME\"").doesNotContain("DROP_NAME").doesNotContain("CHANNEL")
                .contains("\"conditionsAllowed\":false");
    }
}
