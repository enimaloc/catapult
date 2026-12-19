package fr.enimaloc.catapult.common.template;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** The save-time problems, the cases shared with the JavaScript implementation first. */
class TemplateValidationTest {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Case(String name, String text, String scope, List<String> experiments, List<TemplateProblem> problems) {
    }

    static Stream<Arguments> problemCases() throws IOException {
        try (InputStream in = TemplateValidationTest.class.getResourceAsStream("/template/cases.json")) {
            assertThat(in).as("template/cases.json").isNotNull();
            List<Case> cases = JsonMapper.builder().build().readValue(in, new TypeReference<List<Case>>() {
            });
            return cases.stream().filter(c -> c.problems() != null).map(c -> Arguments.of(c.name(), c)).toList()
                    .stream();
        }
    }

    /**
     * {@code title} or {@code event:<wire>}; experiments absent: every one open (the title with its conditions),
     * else only those listed.
     */
    static TemplateScope scope(String id, List<String> experiments) {
        if (id.equals("title")) {
            return experiments == null ? TemplateCatalog.TITLE : TemplateCatalog.title(Set.copyOf(experiments));
        }
        TemplateScope scope = TemplateCatalog.event(id.substring("event:".length()));
        return experiments == null ? scope : scope.forExperiments(Set.copyOf(experiments));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("problemCases")
    void checks(String name, Case c) {
        assertThat(Template.check(c.text(), scope(c.scope(), c.experiments()))).as(c.text())
                .containsExactlyElementsOf(c.problems());
    }

    @Test
    void everyCodeHasACase() throws IOException {
        Set<TemplateProblem.Code> covered = problemCases()
                .flatMap(a -> ((Case) a.get()[1]).problems().stream())
                .map(TemplateProblem::code).collect(Collectors.toSet());
        assertThat(covered).containsExactlyInAnyOrder(TemplateProblem.Code.values());
    }

    @Test
    void nullOrPlainText_hasNoProblem() {
        assertThat(Template.check(null, TemplateCatalog.TITLE)).isEmpty();
        assertThat(Template.check("Just a title [[x]] ]] {GAME}", TemplateCatalog.TITLE)).isEmpty();
    }

    @Test
    void tooManyTerms_isABadCondition() {
        String terms = String.join(" && ", java.util.Collections.nCopies(Template.MAX_TERMS + 1, "HAS_GAME"));
        String text = "{{" + terms + " ? [[a]] : [[b]]}}";

        assertThat(Template.check(text, TemplateCatalog.TITLE))
                .containsExactly(new TemplateProblem(TemplateProblem.Code.BAD_CONDITION, 0, text.length(), null));
    }

    @Test
    void tooDeep_isABadCondition() {
        String inner = "x";
        for (int i = 0; i <= Template.MAX_DEPTH; i++) {
            inner = "{{HAS_GAME ? [[" + inner + "]] : [[]]}}";
        }

        assertThat(Template.check(inner, TemplateCatalog.TITLE)).extracting(TemplateProblem::code)
                .containsExactly(TemplateProblem.Code.BAD_CONDITION);
    }

    @Test
    void union_acceptsAVariableOfAnyOfItsScopes() {
        TemplateScope union = TemplateScope.union(TemplateCatalog.event("match.ended"),
                TemplateCatalog.event("kill.scored"));

        assertThat(Template.check("{{KDA}} {{WEAPON}} {{THRESHOLD}}", union)).containsExactly(
                new TemplateProblem(TemplateProblem.Code.UNKNOWN_VARIABLE, 19, 13, "THRESHOLD"));
    }

    @Test
    void pathProblem_carriesWhereItIs() {
        TemplateProblem problem = new TemplateProblem(TemplateProblem.Code.UNCLOSED, 0, 2, null);

        assertThat(new PathProblem("$.message", problem).path()).isEqualTo("$.message");
        assertThat(new PathProblem(null, problem).problem()).isEqualTo(problem);
    }
}
