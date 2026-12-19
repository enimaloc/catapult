package fr.enimaloc.catapult.api.error;

import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.common.template.PathProblem;
import fr.enimaloc.catapult.common.template.TemplateProblem;

import java.util.List;
import java.util.Map;

/**
 * A text refused for its template language ({@link fr.enimaloc.catapult.common.template.Template#check}): a 400
 * {@link ErrorCode#TEMPLATE_INVALID} whose {@value #PROPERTY} extension lists the problems as
 * {@code {code, start, length, name, path}} ({@code path} the JSON path of the string, null for a single text): the
 * first {@value #MAX_LISTED}, the count of the rest in {@value #MORE} when there are more.
 */
public class TemplateInvalidException extends ApiProblem {

    /** The problem body's extension listing the problems. */
    public static final String PROPERTY = "problems";
    /** The problem body's extension counting the problems past the listed ones; absent when all are listed. */
    public static final String MORE = "moreProblems";
    /** The most problems a body lists. */
    public static final int MAX_LISTED = 50;

    private final List<PathProblem> problems;

    public TemplateInvalidException(List<PathProblem> problems) {
        super(ErrorCode.TEMPLATE_INVALID, detail(problems), properties(problems));
        this.problems = List.copyOf(problems);
    }

    private static Map<String, Object> properties(List<PathProblem> problems) {
        List<Problem> listed = problems.stream().limit(MAX_LISTED).map(Problem::of).toList();
        return problems.size() > MAX_LISTED
                ? Map.of(PROPERTY, listed, MORE, problems.size() - MAX_LISTED)
                : Map.of(PROPERTY, listed);
    }

    /** Problems found in a single text, without a path. */
    public static TemplateInvalidException of(List<TemplateProblem> problems) {
        return new TemplateInvalidException(problems.stream().map(problem -> new PathProblem(null, problem)).toList());
    }

    public List<PathProblem> problems() {
        return problems;
    }

    private static String detail(List<PathProblem> problems) {
        if (problems.isEmpty()) throw new IllegalArgumentException("A refused template has at least one problem");
        TemplateProblem first = problems.getFirst().problem();
        return "Invalid template: " + first.code() + " at " + first.start()
                + (problems.size() > 1 ? " (and " + (problems.size() - 1) + " more)" : "");
    }

    /** One problem as the body lists it. */
    public record Problem(String code, int start, int length, String name, String path) {

        static Problem of(PathProblem problem) {
            TemplateProblem p = problem.problem();
            return new Problem(p.code().name(), p.start(), p.length(), p.name(), problem.path());
        }
    }
}
