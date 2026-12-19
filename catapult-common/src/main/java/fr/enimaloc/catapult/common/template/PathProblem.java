package fr.enimaloc.catapult.common.template;

import java.util.Objects;

/** A {@link TemplateProblem} in one string of a document: {@code path} its JSON path, null for a single text. */
public record PathProblem(String path, TemplateProblem problem) {

    public PathProblem {
        Objects.requireNonNull(problem);
    }
}
