package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.template.PathProblem;
import fr.enimaloc.catapult.common.template.TemplateProblem;
import fr.enimaloc.catapult.service.http.ApiError;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class MockTemplatesTest {

    private static List<PathProblem> problems(int count) {
        return IntStream.range(0, count).mapToObj(i -> new PathProblem(null,
                new TemplateProblem(TemplateProblem.Code.UNKNOWN_VARIABLE, i, 2, "V" + i))).toList();
    }

    @Test
    void aRefusal_listsFiftyProblemsAtMost_andCountsTheRest_asCatapultApi() {
        ApiError refused = MockTemplates.refusal(problems(53));

        assertThat(refused.problem().get("problems").size()).isEqualTo(50);
        assertThat(refused.problem().get("moreProblems").asInt()).isEqualTo(3);
        assertThat(MockTemplates.refusal(problems(50)).problem().get("moreProblems")).isNull();
        assertThat(MockTemplates.refusal(List.of())).isNull();
    }
}
