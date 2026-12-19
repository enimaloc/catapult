package fr.enimaloc.catapult.common.template;

import java.util.Objects;

/**
 * The condition of a {@link TemplateNode.Conditional}: {@code or := and ("||" and)*}, {@code and := not ("&&" not)*},
 * {@code not := "!" not | "(" or ")" | term}, a term a bare name, {@code HAS_<VAR>} or a comparison.
 */
public sealed interface Condition {

    /**
     * A bare name: a named condition when the values know one by that name, else a variable, true when not blank,
     * {@code false} or {@code 0}.
     */
    record Named(String name) implements Condition {
    }

    /**
     * {@code HAS_<variable>}: the named condition {@code HAS_<variable>} when the values know one (it wins), else
     * whether the variable is not blank.
     */
    record Has(String variable) implements Condition {
    }

    /** {@code variable op operand}. */
    record Compare(String variable, Operator operator, Operand operand) implements Condition {
    }

    record Not(Condition condition) implements Condition {
    }

    record And(Condition left, Condition right) implements Condition {
    }

    record Or(Condition left, Condition right) implements Condition {
    }

    enum Operator {
        EQ("=="), NE("!="), GE(">="), LE("<="), GT(">"), LT("<");

        private final String symbol;

        Operator(String symbol) {
            this.symbol = symbol;
        }

        public String symbol() {
            return symbol;
        }

        /** Whether it orders its sides, refused with a text literal. */
        public boolean ordering() {
            return this != EQ && this != NE;
        }
    }

    /** The right side of a comparison: a number literal ({@code .} decimal point), a quoted text or a variable. */
    record Operand(Kind kind, String value) {

        public enum Kind { NUMBER, TEXT, VARIABLE }

        public Operand {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(value);
        }

        public static Operand number(String literal) {
            return new Operand(Kind.NUMBER, literal);
        }

        /** {@code text} unescaped. */
        public static Operand text(String text) {
            return new Operand(Kind.TEXT, text);
        }

        public static Operand variable(String name) {
            return new Operand(Kind.VARIABLE, name);
        }
    }
}
