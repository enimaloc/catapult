package fr.enimaloc.catapult.api.error;

import fr.enimaloc.catapult.common.template.PathProblem;
import fr.enimaloc.catapult.common.template.TemplateProblem;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class TemplateInvalidExceptionTest {

    private static List<PathProblem> problems(int count) {
        return IntStream.range(0, count).mapToObj(i -> new PathProblem("$[" + i + "].message",
                new TemplateProblem(TemplateProblem.Code.UNKNOWN_VARIABLE, i, 2, "V" + i))).toList();
    }

    @Test
    void aBodyListsFiftyProblemsAtMost_andCountsTheRest() {
        TemplateInvalidException refused = new TemplateInvalidException(problems(62));

        List<?> listed = (List<?>) refused.getBody().getProperties().get(TemplateInvalidException.PROPERTY);
        assertThat(listed).hasSize(TemplateInvalidException.MAX_LISTED).first()
                .isEqualTo(new TemplateInvalidException.Problem("UNKNOWN_VARIABLE", 0, 2, "V0", "$[0].message"));
        assertThat(refused.getBody().getProperties()).containsEntry(TemplateInvalidException.MORE, 12);
        assertThat(refused.problems()).hasSize(62);
        assertThat(refused.getBody().getDetail()).isEqualTo("Invalid template: UNKNOWN_VARIABLE at 0 (and 61 more)");
    }

    @Test
    void aBodyWithFiftyProblemsOrFewer_countsNoRest() {
        TemplateInvalidException refused = new TemplateInvalidException(problems(50));

        assertThat((List<?>) refused.getBody().getProperties().get(TemplateInvalidException.PROPERTY)).hasSize(50);
        assertThat(refused.getBody().getProperties()).doesNotContainKey(TemplateInvalidException.MORE);
    }
}
