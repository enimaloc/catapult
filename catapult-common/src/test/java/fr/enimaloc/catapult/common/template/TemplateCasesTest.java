package fr.enimaloc.catapult.common.template;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** The render cases shared with the JavaScript implementation; {@link TemplateValidationTest} plays the others. */
class TemplateCasesTest {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Case(String name, String text, Boolean conditions, Map<String, String> values,
                Map<String, Boolean> flags, String render) {
    }

    static List<Case> cases() throws IOException {
        try (InputStream in = TemplateCasesTest.class.getResourceAsStream("/template/cases.json")) {
            assertThat(in).as("template/cases.json").isNotNull();
            return JsonMapper.builder().build().readValue(in, new TypeReference<List<Case>>() {
            });
        }
    }

    static Stream<Arguments> renderCases() throws IOException {
        return cases().stream().filter(c -> c.render() != null).map(c -> Arguments.of(c.name(), c));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("renderCases")
    void renders(String name, Case c) {
        TemplateValues values = new TemplateValues() {
            @Override
            public String value(String variable) {
                return c.values() == null ? null : c.values().get(variable);
            }

            @Override
            public Boolean condition(String condition) {
                return c.flags() == null ? null : c.flags().get(condition);
            }
        };

        assertThat(Template.parse(c.text(), Boolean.TRUE.equals(c.conditions())).render(values)).as(c.text())
                .isEqualTo(c.render());
    }
}
