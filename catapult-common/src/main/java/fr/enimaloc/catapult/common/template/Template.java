package fr.enimaloc.catapult.common.template;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A text with variables ({@code {{GAME_NAME}}}, spaces tolerated inside the braces) and, when parsed with conditions,
 * {@code {{COND ? [[if true]] : [[if false]]}}} — {@code !}, {@code &&} before {@code ||}, parentheses, comparisons
 * and conditions nested in a branch. {@code \{{} writes {@code {{} as typed, {@code \\{{} a {@code \} then what
 * follows; any other {@code \} is a {@code \}.
 *
 * <p>Parsing is lenient and doesn't know the names in use: anything that doesn't read through is text, a condition
 * that doesn't read through is kept raw up to its matching {@code }}}. At render, an unknown variable stays as typed,
 * and so does a condition that names an unknown name.
 */
public final class Template {

    /** Older names still accepted, and what they stand for. */
    public static final Map<String, String> ALIASES = Map.of("GAME", "GAME_NAME");

    private static final Pattern NAME = Pattern.compile("[A-Z][A-Z0-9_]*|@GUEST_STARS");
    private static final Pattern NUMBER = Pattern.compile("-?[0-9]+(\\.[0-9]+)?");
    /** The most conditions nested in a branch, and the most {@code !}/parentheses nested in a condition. */
    public static final int MAX_DEPTH = 32;
    /** The most terms in one condition. */
    public static final int MAX_TERMS = 64;

    private final String text;
    private final List<TemplateNode> nodes;

    private Template(String text, List<TemplateNode> nodes) {
        this.text = text;
        this.nodes = nodes;
    }

    /** {@code text} parsed, its conditions read only when {@code conditions}; never throws, null read as empty. */
    public static Template parse(String text, boolean conditions) {
        String source = text == null ? "" : text;
        return new Template(source, List.copyOf(new Parser(source, conditions).parse(0, source.length(), 0)));
    }

    /** The name {@code name} stands for, itself when it isn't an alias. */
    public static String canonical(String name) {
        return ALIASES.getOrDefault(name, name);
    }

    /** The text as typed. */
    public String text() {
        return text;
    }

    public List<TemplateNode> nodes() {
        return nodes;
    }

    /**
     * The text rendered with {@code values}.
     *
     * @throws ValueUnavailableException when a value it uses can't be read
     */
    public String render(TemplateValues values) {
        StringBuilder out = new StringBuilder();
        render(nodes, values, out);
        return out.toString();
    }

    /**
     * The characters the text writes by itself: variables count 0, a condition counts its longer branch (its
     * comparisons count 0), what stays as typed counts as typed. In code points.
     */
    public int literalLength() {
        return literalLength(nodes);
    }

    private void render(List<TemplateNode> nodes, TemplateValues values, StringBuilder out) {
        for (TemplateNode node : nodes) {
            switch (node) {
                case TemplateNode.Text t -> out.append(t.text());
                case TemplateNode.Variable v -> {
                    String value = values.value(canonical(v.name()));
                    out.append(value == null ? raw(v) : value);
                }
                case TemplateNode.Conditional c -> {
                    Boolean chosen = evaluate(c.condition(), values);
                    if (chosen == null) out.append(raw(c));
                    else render(chosen ? c.whenTrue() : c.whenFalse(), values, out);
                }
            }
        }
    }

    private String raw(TemplateNode node) {
        return text.substring(node.start(), node.start() + node.length());
    }

    private static int literalLength(List<TemplateNode> nodes) {
        int length = 0;
        for (TemplateNode node : nodes) {
            length += switch (node) {
                case TemplateNode.Text t -> t.text().codePointCount(0, t.text().length());
                case TemplateNode.Variable v -> 0;
                case TemplateNode.Conditional c -> Math.max(literalLength(c.whenTrue()), literalLength(c.whenFalse()));
            };
        }
        return length;
    }

    /**
     * The value of {@code condition}; null when it names an unknown name anywhere (every term is read, so an unknown
     * name is never hidden by the other side of a {@code &&} or {@code ||}).
     */
    private static Boolean evaluate(Condition condition, TemplateValues values) {
        return switch (condition) {
            case Condition.Named n -> {
                Boolean named = values.condition(n.name());
                if (named != null) yield named;
                String value = values.value(canonical(n.name()));
                yield value == null ? null : truthy(value);
            }
            case Condition.Has h -> {
                Boolean named = values.condition("HAS_" + h.variable());
                if (named != null) yield named;
                String value = values.value(canonical(h.variable()));
                yield value == null ? null : !value.isBlank();
            }
            case Condition.Compare c -> compare(c, values);
            case Condition.Not n -> {
                Boolean value = evaluate(n.condition(), values);
                yield value == null ? null : !value;
            }
            case Condition.And a -> {
                Boolean left = evaluate(a.left(), values);
                Boolean right = evaluate(a.right(), values);
                yield left == null || right == null ? null : left && right;
            }
            case Condition.Or o -> {
                Boolean left = evaluate(o.left(), values);
                Boolean right = evaluate(o.right(), values);
                yield left == null || right == null ? null : left || right;
            }
        };
    }

    /** A bare variable: true when not blank, {@code false} (any case) or {@code 0}. */
    private static boolean truthy(String value) {
        String v = value.strip();
        return !v.isEmpty() && !v.equalsIgnoreCase("false") && !v.equals("0");
    }

    private static Boolean compare(Condition.Compare c, TemplateValues values) {
        String left = values.value(canonical(c.variable()));
        if (left == null) return null;
        Condition.Operand operand = c.operand();
        String right;
        BigDecimal rightNumber;
        switch (operand.kind()) {
            case NUMBER -> {
                right = operand.value();
                rightNumber = new BigDecimal(right);
            }
            case TEXT -> {
                right = operand.value();
                rightNumber = null;
            }
            default -> {
                right = values.value(canonical(operand.value()));
                if (right == null) return null;
                rightNumber = number(right);
            }
        }
        BigDecimal leftNumber = number(left);
        // A number literal only compares numbers: anything else, empty included, is false whatever the operator
        if (operand.kind() == Condition.Operand.Kind.NUMBER && leftNumber == null) return false;
        if (leftNumber != null && rightNumber != null) {
            int order = leftNumber.compareTo(rightNumber);
            return switch (c.operator()) {
                case EQ -> order == 0;
                case NE -> order != 0;
                case GT -> order > 0;
                case GE -> order >= 0;
                case LT -> order < 0;
                case LE -> order <= 0;
            };
        }
        boolean same = left.toLowerCase(Locale.ROOT).equals(right.toLowerCase(Locale.ROOT));
        return switch (c.operator()) {
            case EQ -> same;
            case NE -> !same;
            // Text isn't ordered
            default -> false;
        };
    }

    /** A value read as a number: spaces left out, a {@code ,} read as the decimal point; null when it isn't one. */
    private static BigDecimal number(String value) {
        StringBuilder digits = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (Character.isWhitespace(ch) || Character.isSpaceChar(ch)) continue;
            digits.append(ch == ',' ? '.' : ch);
        }
        String number = digits.toString();
        return NUMBER.matcher(number).matches() ? new BigDecimal(number) : null;
    }

    /** Reads a text, or a branch of it, into nodes; every search bounded by the end of what it reads. */
    private static final class Parser {
        private final String text;
        private final boolean conditions;

        Parser(String text, boolean conditions) {
            this.text = text;
            this.conditions = conditions;
        }

        /** The nodes of {@code [from, to)}, {@code depth} the conditions it sits in. */
        List<TemplateNode> parse(int from, int to, int depth) {
            List<TemplateNode> nodes = new ArrayList<>();
            StringBuilder pending = new StringBuilder();
            int pendingStart = from;
            int i = from;
            while (i < to) {
                char ch = text.charAt(i);
                if (ch == '\\') {
                    if (startsWith("{{", i + 1, to)) {
                        pending.append("{{");
                        i += 3;
                    } else if (startsWith("\\{{", i + 1, to)) {
                        // \\{{ : a backslash, then the braces read as usual
                        pending.append('\\');
                        i += 2;
                    } else {
                        pending.append('\\');
                        i++;
                    }
                    continue;
                }
                if (!startsWith("{{", i, to)) {
                    pending.append(ch);
                    i++;
                    continue;
                }
                int open = i;
                TemplateNode node = variable(open, to);
                if (node == null && conditions) node = conditional(open, to, depth);
                if (node == null && conditions) {
                    int failed = failedConditionalEnd(open, to);
                    // Written as a condition but doesn't read through: kept as typed up to its matching }}
                    if (failed > 0) node = new TemplateNode.Text(text.substring(open, failed), open, failed - open);
                }
                if (node == null) {
                    // Not one of ours: one brace as typed, a variable may start at the next one ({{{GAME}}})
                    pending.append('{');
                    i = open + 1;
                    continue;
                }
                flush(nodes, pending, pendingStart, open);
                nodes.add(node);
                i = open + node.length();
                pendingStart = i;
            }
            flush(nodes, pending, pendingStart, to);
            return nodes;
        }

        private static void flush(List<TemplateNode> nodes, StringBuilder pending, int start, int end) {
            if (end > start) nodes.add(new TemplateNode.Text(pending.toString(), start, end - start));
            pending.setLength(0);
        }

        /** {@code {{NAME}}} at {@code open}, spaces tolerated around the name; null otherwise. */
        private TemplateNode.Variable variable(int open, int to) {
            int close = find("}}", open + 2, to);
            if (close < 0) return null;
            String name = stripSpaces(text.substring(open + 2, close));
            return NAME.matcher(name).matches() ? new TemplateNode.Variable(name, open, close + 2 - open) : null;
        }

        /** {@code {{COND ? [[a]] : [[b]]}}} at {@code open}, its condition one that reads through; null otherwise. */
        private TemplateNode.Conditional conditional(int open, int to, int depth) {
            // Deeper than this is kept as typed rather than read (and recursed into) without end
            if (depth >= MAX_DEPTH) return null;
            int question = question(open + 2, to);
            if (question < 0) return null;
            Condition condition = new ConditionParser(text.substring(open + 2, question)).parse();
            if (condition == null) return null;
            int[] whenTrue = branch(skipSpaces(question + 1, to), to);
            if (whenTrue == null) return null;
            int colon = skipSpaces(whenTrue[1], to);
            if (colon >= to || text.charAt(colon) != ':') return null;
            int[] whenFalse = branch(skipSpaces(colon + 1, to), to);
            if (whenFalse == null) return null;
            int close = skipSpaces(whenFalse[1], to);
            if (!startsWith("}}", close, to)) return null;
            int end = close + 2;
            return new TemplateNode.Conditional(condition, parse(whenTrue[0], whenTrue[1] - 2, depth + 1),
                    parse(whenFalse[0], whenFalse[1] - 2, depth + 1), open, end - open);
        }

        /** The first {@code ?} from {@code from} outside a quoted text; -1 when none. */
        private int question(int from, int to) {
            boolean quoted = false;
            for (int i = from; i < to; i++) {
                char ch = text.charAt(i);
                if (quoted && ch == '\\') {
                    i++;
                } else if (ch == '"') {
                    quoted = !quoted;
                } else if (!quoted && ch == '?') {
                    return i;
                }
            }
            return -1;
        }

        /**
         * {@code [[…]]} at {@code at}, nested pairs counted, a run of {@code ]} closing on its last two: {start of its
         * text, end after its {@code ]]}}, or null.
         */
        private int[] branch(int at, int to) {
            if (!startsWith("[[", at, to)) return null;
            int depth = 1;
            int i = at + 2;
            while (i < to) {
                if (startsWith("[[", i, to)) {
                    depth++;
                    i += 2;
                } else if (startsWith("]]", i, to)) {
                    depth--;
                    i += 2;
                    if (depth == 0) {
                        // A run of ] closes on its last two: "[[ [Drops]]]" is the branch " [Drops]"
                        while (i < to && text.charAt(i) == ']') i++;
                        return new int[]{at + 2, i};
                    }
                } else {
                    i++;
                }
            }
            return null;
        }

        /**
         * The end of the {@code {{…}}} opened at {@code open} when it was written as a condition (a {@code ?} and a
         * {@code [[}) that doesn't read through; -1 otherwise, a stray {@code {{} included.
         */
        private int failedConditionalEnd(int open, int to) {
            int end = matchingClose(open, to);
            if (end < 0) return -1;
            String span = text.substring(open, end);
            return span.indexOf('?') > 0 && span.contains("[[") ? end : -1;
        }

        /** The end (exclusive) of the {@code {{…}}} opened at {@code open}, nested pairs counted; -1 when unbalanced. */
        private int matchingClose(int open, int to) {
            int depth = 0;
            int i = open;
            while (i < to - 1) {
                if (startsWith("{{", i, to)) {
                    depth++;
                    i += 2;
                } else if (startsWith("}}", i, to)) {
                    depth--;
                    i += 2;
                    if (depth == 0) return i;
                } else {
                    i++;
                }
            }
            return -1;
        }

        private boolean startsWith(String token, int at, int to) {
            return at + token.length() <= to && text.startsWith(token, at);
        }

        private int find(String token, int from, int to) {
            int at = text.indexOf(token, from);
            return at >= 0 && at + token.length() <= to ? at : -1;
        }

        private int skipSpaces(int i, int to) {
            while (i < to && text.charAt(i) == ' ') i++;
            return i;
        }
    }

    private static String stripSpaces(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && s.charAt(start) == ' ') start++;
        while (end > start && s.charAt(end - 1) == ' ') end--;
        return s.substring(start, end);
    }

    /** Reads a condition's text into its tree; {@link #parse()} is null when it doesn't read through. */
    private static final class ConditionParser {
        private final String text;
        private int at;
        private int depth;
        private int terms;

        ConditionParser(String text) {
            this.text = text;
        }

        Condition parse() {
            Condition condition = or();
            spaces();
            return condition != null && at == text.length() ? condition : null;
        }

        private Condition or() {
            Condition condition = and();
            while (condition != null && take("||")) {
                Condition right = and();
                condition = right == null ? null : new Condition.Or(condition, right);
            }
            return condition;
        }

        private Condition and() {
            Condition condition = not();
            while (condition != null && take("&&")) {
                Condition right = not();
                condition = right == null ? null : new Condition.And(condition, right);
            }
            return condition;
        }

        private Condition not() {
            if (depth >= MAX_DEPTH) return null;
            depth++;
            try {
                return notOrAtom();
            } finally {
                depth--;
            }
        }

        private Condition notOrAtom() {
            if (take("!")) {
                Condition condition = not();
                return condition == null ? null : new Condition.Not(condition);
            }
            if (take("(")) {
                Condition condition = or();
                return condition != null && take(")") ? condition : null;
            }
            return term();
        }

        /** A bare name, {@code HAS_<VAR>} or {@code VAR op operand}. */
        private Condition term() {
            // Bounds the tree, which && and || chains grow one level per term
            if (++terms > MAX_TERMS) return null;
            spaces();
            String name = name();
            if (name == null) return null;
            spaces();
            Condition.Operator operator = operator();
            if (operator == null) {
                if (name.startsWith("HAS_") && NAME.matcher(name.substring(4)).matches()) {
                    return new Condition.Has(name.substring(4));
                }
                return new Condition.Named(name);
            }
            Condition.Operand operand = operand();
            return operand == null ? null : new Condition.Compare(name, operator, operand);
        }

        private String name() {
            int start = at;
            if (at < text.length() && text.charAt(at) == '@') at++;
            if (at >= text.length() || text.charAt(at) < 'A' || text.charAt(at) > 'Z') {
                at = start;
                return null;
            }
            while (at < text.length() && isNameChar(text.charAt(at))) at++;
            String name = text.substring(start, at);
            if (NAME.matcher(name).matches()) return name;
            at = start;
            return null;
        }

        private static boolean isNameChar(char ch) {
            return ch >= 'A' && ch <= 'Z' || ch >= '0' && ch <= '9' || ch == '_';
        }

        private Condition.Operator operator() {
            for (Condition.Operator operator : Condition.Operator.values()) {
                if (text.startsWith(operator.symbol(), at)) {
                    at += operator.symbol().length();
                    return operator;
                }
            }
            return null;
        }

        /** A number ({@code .} decimal point), a quoted text ({@code \"} and {@code \\} escaped) or a variable. */
        private Condition.Operand operand() {
            spaces();
            if (at >= text.length()) return null;
            char ch = text.charAt(at);
            if (ch == '"') return quoted();
            if (ch == '-' || ch >= '0' && ch <= '9') {
                int start = at;
                if (ch == '-') at++;
                int digits = digits();
                if (digits == 0) return null;
                if (at < text.length() && text.charAt(at) == '.') {
                    at++;
                    if (digits() == 0) return null;
                }
                return Condition.Operand.number(text.substring(start, at));
            }
            String name = name();
            return name == null ? null : Condition.Operand.variable(name);
        }

        private int digits() {
            int start = at;
            while (at < text.length() && text.charAt(at) >= '0' && text.charAt(at) <= '9') at++;
            return at - start;
        }

        private Condition.Operand quoted() {
            StringBuilder value = new StringBuilder();
            at++;
            while (at < text.length()) {
                char ch = text.charAt(at);
                if (ch == '"') {
                    at++;
                    return Condition.Operand.text(value.toString());
                }
                if (ch == '\\' && at + 1 < text.length()
                        && (text.charAt(at + 1) == '"' || text.charAt(at + 1) == '\\')) {
                    value.append(text.charAt(at + 1));
                    at += 2;
                } else {
                    value.append(ch);
                    at++;
                }
            }
            return null;
        }

        private boolean take(String token) {
            spaces();
            if (!text.startsWith(token, at)) return false;
            at += token.length();
            return true;
        }

        private void spaces() {
            while (at < text.length() && text.charAt(at) == ' ') at++;
        }
    }
}
