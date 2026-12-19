package fr.enimaloc.catapult.apidocs;

import fr.enimaloc.catapult.relay.ApiRelayController;
import org.junit.jupiter.api.Test;
import org.springframework.util.AntPathMatcher;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * "Try it out" on /docs/api calls the documented paths on the site itself (servers rewritten to "/"): each must
 * be one ApiRelayController relays to catapult-api. Read from catapult-api's frozen snapshot of its spec.
 */
class RelayCoversTheDocumentedPathsTest {
    static final Path FROZEN_SPEC = Path.of("../catapult-api/src/test/resources/frozen-routes/api-docs.json");
    static final AntPathMatcher MATCHER = new AntPathMatcher();
    static final Pattern VARIABLE = Pattern.compile("\\{([^/}]+)}");

    static JsonNode documentedPathItems() throws IOException {
        JsonMapper json = JsonMapper.builder().build();
        JsonNode snapshot = json.readTree(Files.readString(FROZEN_SPEC));
        return json.readTree(snapshot.get("body").asString()).get("paths");
    }

    static List<String> documentedPaths() throws IOException {
        List<String> paths = new ArrayList<>();
        documentedPathItems().propertyNames().forEach(paths::add);
        return paths;
    }

    /**
     * {@code path} with each variable replaced by its documented example, else by "x1": a variable that takes a few
     * values only ({@code /api/me/{game}}, cs2 or dota2) is relayed by those values only.
     */
    static String concrete(String path, JsonNode item) {
        Matcher variable = VARIABLE.matcher(path);
        StringBuilder concrete = new StringBuilder();
        while (variable.find()) {
            String name = variable.group(1);
            String example = item.valueStream()
                    .flatMap(operation -> operation.path("parameters").valueStream())
                    .filter(parameter -> name.equals(parameter.path("name").asString())
                            && "path".equals(parameter.path("in").asString()) && parameter.has("example"))
                    .map(parameter -> parameter.get("example").asString())
                    .findFirst().orElse("x1");
            variable.appendReplacement(concrete, Matcher.quoteReplacement(example));
        }
        variable.appendTail(concrete);
        return concrete.toString();
    }

    @Test
    void everyDocumentedPathIsRelayed() throws IOException {
        JsonNode items = documentedPathItems();
        List<String> paths = documentedPaths();

        assertThat(paths).isNotEmpty().allSatisfy(path -> {
            String concrete = concrete(path, items.get(path));
            assertThat(Arrays.stream(ApiRelayController.PATHS).anyMatch(pattern -> MATCHER.match(pattern, concrete)))
                    .as("%s (%s) is relayed to catapult-api", path, concrete).isTrue();
        });
    }

    @Test
    void noDocumentedPathIsTheSitesOwnHealth() throws IOException {
        assertThat(documentedPaths()).doesNotContain("/api/health");
    }
}
