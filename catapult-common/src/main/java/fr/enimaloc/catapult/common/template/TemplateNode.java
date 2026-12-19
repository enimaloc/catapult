package fr.enimaloc.catapult.common.template;

import java.util.List;

/** A piece of a parsed {@link Template}, placed by its start and length in the text as typed. */
public sealed interface TemplateNode {

    /** Where it starts in the text as typed. */
    int start();

    /** How many characters of the text as typed it spans. */
    int length();

    /**
     * Literal text: {@code text} is what it renders, which differs from what was typed for an escape ({@code \{{}
     * writes {@code {{}). A malformed variable or condition is a text of its own, rendered as typed.
     */
    record Text(String text, int start, int length) implements TemplateNode {
    }

    /** {@code {{NAME}}}, spaces inside the braces tolerated; {@code name} as typed, aliases not resolved. */
    record Variable(String name, int start, int length) implements TemplateNode {
    }

    /** {@code {{CONDITION ? [[whenTrue]] : [[whenFalse]]}}}, each branch parsed in turn. */
    record Conditional(Condition condition, List<TemplateNode> whenTrue, List<TemplateNode> whenFalse, int start,
                       int length) implements TemplateNode {

        public Conditional {
            whenTrue = List.copyOf(whenTrue);
            whenFalse = List.copyOf(whenFalse);
        }
    }
}
