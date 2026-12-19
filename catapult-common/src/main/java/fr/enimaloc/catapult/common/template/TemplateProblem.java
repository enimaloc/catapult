package fr.enimaloc.catapult.common.template;

import java.util.Objects;

/**
 * What {@link Template#check} refuses in a text, at {@code [start, start + length)} (UTF-16 offsets in the text as
 * typed); {@code name} the name in question for {@link Code#UNKNOWN_VARIABLE}, {@link Code#UNKNOWN_CONDITION} and
 * {@link Code#TEXT_ORDERING} (its variable), null otherwise.
 */
public record TemplateProblem(Code code, int start, int length, String name) {

    public enum Code {
        /** {@code {{NAME}}}, or a comparison side, naming no variable of the scope. */
        UNKNOWN_VARIABLE,
        /** A condition term naming neither a named condition nor a variable of the scope. */
        UNKNOWN_CONDITION,
        /** Written as a condition ({@code {{… ? [[…}}}) but doesn't read through. */
        BAD_CONDITION,
        /** {@code <}, {@code >}, {@code <=} or {@code >=} with a text literal. */
        TEXT_ORDERING,
        /** A {@code {{} or a branch's {@code [[} never closed. */
        UNCLOSED,
        /** A condition where conditions aren't allowed (a title without its experiment). */
        CONDITIONS_DISABLED
    }

    public TemplateProblem {
        Objects.requireNonNull(code);
    }
}
