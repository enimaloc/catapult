package fr.enimaloc.catapult.common.template;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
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

    /**
     * What {@code text} would be refused for in {@code scope}, in the order they appear: unknown names, malformed or
     * unclosed conditions, ordering on a text literal, conditions where they aren't allowed. Text escaped with
     * {@code \{{} and what doesn't look like ours (lowercase names, single braces) are never a problem.
     */
    public static List<TemplateProblem> check(String text, TemplateScope scope) {
        String source = text == null ? "" : text;
        List<TemplateProblem> problems = new ArrayList<>();
        Parser parser = new Parser(source, true, problems, !scope.conditionsAllowed());
        List<TemplateNode> nodes = parser.parse(0, source.length(), 0);
        checkNames(nodes, source, scope, parser, problems);
        problems.sort(Comparator.comparingInt(TemplateProblem::start));
        return List.copyOf(problems);
    }

    /**
     * Where {@code text}, read with conditions, keeps as typed a {@code {{} written as one of ours: a condition that
     * doesn't read through, a name never closed; their {@code {{} positions, branches included. Used to convert texts
     * written before this language, which would otherwise be refused at their next save.
     */
    static List<Integer> keptAsTyped(String text) {
        String source = text == null ? "" : text;
        Parser parser = new Parser(source, true);
        parser.keptAsTyped = new ArrayList<>();
        parser.parse(0, source.length(), 0);
        return List.copyOf(parser.keptAsTyped);
    }

    private static void checkNames(List<TemplateNode> nodes, String text, TemplateScope scope, Parser parser,
                                   List<TemplateProblem> problems) {
        for (TemplateNode node : nodes) {
            switch (node) {
                case TemplateNode.Text t -> {
                    // as typed: nothing to check
                }
                case TemplateNode.Variable v -> {
                    if (!scope.hasVariable(v.name())) {
                        problems.add(new TemplateProblem(TemplateProblem.Code.UNKNOWN_VARIABLE, v.start(), v.length(),
                                v.name()));
                    }
                }
                case TemplateNode.Conditional c -> {
                    // without conditions the parser already refused it whole
                    if (!scope.conditionsAllowed()) continue;
                    int from = c.start() + 2;
                    int question = parser.question(from, c.start() + c.length());
                    List<TermAt> terms = new ArrayList<>();
                    new ConditionParser(text.substring(from, question), terms).parse();
                    terms.forEach(term -> checkTerm(term, from, scope, problems));
                    checkNames(c.whenTrue(), text, scope, parser, problems);
                    checkNames(c.whenFalse(), text, scope, parser, problems);
                }
            }
        }
    }

    /** One term of a condition, {@code offset} where its condition's text starts. */
    private static void checkTerm(TermAt term, int offset, TemplateScope scope, List<TemplateProblem> problems) {
        int start = offset + term.start();
        switch (term.term()) {
            case Condition.Named n -> {
                if (!scope.hasCondition(n.name()) && !scope.hasVariable(n.name())) {
                    problems.add(new TemplateProblem(TemplateProblem.Code.UNKNOWN_CONDITION, start, n.name().length(),
                            n.name()));
                }
            }
            case Condition.Has h -> {
                String name = "HAS_" + h.variable();
                if (!scope.hasCondition(name) && !scope.hasVariable(h.variable())) {
                    problems.add(new TemplateProblem(TemplateProblem.Code.UNKNOWN_CONDITION, start, name.length(),
                            name));
                }
            }
            case Condition.Compare c -> {
                // a named condition isn't a value: only variables compare
                if (!scope.hasVariable(c.variable())) {
                    problems.add(new TemplateProblem(TemplateProblem.Code.UNKNOWN_VARIABLE, start,
                            c.variable().length(), c.variable()));
                }
                Condition.Operand operand = c.operand();
                int operandStart = offset + term.operandStart();
                if (operand.kind() == Condition.Operand.Kind.VARIABLE && !scope.hasVariable(operand.value())) {
                    problems.add(new TemplateProblem(TemplateProblem.Code.UNKNOWN_VARIABLE, operandStart,
                            operand.value().length(), operand.value()));
                }
                if (operand.kind() == Condition.Operand.Kind.TEXT && c.operator().ordering()) {
                    problems.add(new TemplateProblem(TemplateProblem.Code.TEXT_ORDERING, start,
                            term.end() - term.start(), c.variable()));
                }
            }
            default -> throw new IllegalStateException("Not a term: " + term.term());
        }
    }

    /** A term read in a condition's text: {@code [start, end)}, {@code operandStart} its compared side's start. */
    private record TermAt(Condition term, int start, int end, int operandStart) {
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

    /**
     * Reads a text, or a branch of it, into nodes; every search bounded by the end of what it reads. Each search a
     * {@code {{} needs (the next {@code }}}, its matching {@code }}}, a branch's matching {@code ]]}) is answered from
     * tables built once per text, so that a text of many {@code {{} that don't read through costs about its length,
     * not its length squared.
     */
    private static final class Parser {
        private final String text;
        private final boolean conditions;
        /** Where the problems found while reading go; null when nobody checks. */
        private List<TemplateProblem> problems;
        /** Where the {@code {{} kept as typed though written as ours go; null when nobody asks. */
        private List<Integer> keptAsTyped;
        /** Whether a condition is itself the problem (a title without its experiment). */
        private final boolean disabled;
        /** From each position, where the next {@code }}}, {@code {{}, {@code ?} and {@code [[} start; -1 when none. */
        private final int[] nextClose;
        private final int[] nextOpen;
        private final int[] nextQuestion;
        private final int[] nextBranch;
        /** From each position, the end of the run of {@code {} and of {@code ]} starting there (itself when none). */
        private final int[] braceRunEnd;
        private final int[] bracketRunEnd;
        /** Read from the start as {@code [[}/{@code ]]} pairs: for a {@code [[} there, its {@code ]]}; -1 otherwise. */
        private final int[] branchClose;
        /** Read from the start as {@code {{}/{@code }}} pairs: the depth before each pair boundary. */
        private final int[] braceDepth;
        /** The {@code }}} of that reading, by the depth after them, in order. */
        private final Map<Integer, List<Integer>> closesByDepth = new HashMap<>();

        Parser(String text, boolean conditions) {
            this(text, conditions, null, false);
        }

        Parser(String text, boolean conditions, List<TemplateProblem> problems, boolean disabled) {
            this.text = text;
            this.conditions = conditions;
            this.problems = problems;
            this.disabled = disabled;
            int n = text.length();
            nextClose = new int[n + 1];
            nextOpen = new int[n + 1];
            nextQuestion = new int[n + 1];
            nextBranch = new int[n + 1];
            braceRunEnd = new int[n + 1];
            bracketRunEnd = new int[n + 1];
            nextClose[n] = nextOpen[n] = nextQuestion[n] = nextBranch[n] = -1;
            braceRunEnd[n] = bracketRunEnd[n] = n;
            for (int i = n - 1; i >= 0; i--) {
                char ch = text.charAt(i);
                boolean pair = i + 1 < n && text.charAt(i + 1) == ch;
                nextClose[i] = ch == '}' && pair ? i : nextClose[i + 1];
                nextOpen[i] = ch == '{' && pair ? i : nextOpen[i + 1];
                nextBranch[i] = ch == '[' && pair ? i : nextBranch[i + 1];
                nextQuestion[i] = ch == '?' ? i : nextQuestion[i + 1];
                braceRunEnd[i] = ch == '{' ? braceRunEnd[i + 1] : i;
                bracketRunEnd[i] = ch == ']' ? bracketRunEnd[i + 1] : i;
            }
            branchClose = new int[n];
            Arrays.fill(branchClose, -1);
            braceDepth = new int[n + 1];
            int[] stack = new int[n / 2 + 1];
            int top = 0;
            int depth = 0;
            int i = 0;
            int bracket = 0;
            while (i < n) {
                // the {{ }} reading: braceDepth is only read where a pair or a single character starts
                braceDepth[i] = depth;
                if (text.startsWith("{{", i)) {
                    depth++;
                    i += 2;
                } else if (text.startsWith("}}", i)) {
                    depth--;
                    closesByDepth.computeIfAbsent(depth, key -> new ArrayList<>()).add(i);
                    i += 2;
                } else {
                    i++;
                }
            }
            braceDepth[n] = depth;
            // the [[ ]] reading, apart: its pairs don't line up with the braces'
            while (bracket < n) {
                if (text.startsWith("[[", bracket)) {
                    stack[top++] = bracket;
                    bracket += 2;
                } else if (text.startsWith("]]", bracket)) {
                    if (top > 0) branchClose[stack[--top]] = bracket;
                    bracket += 2;
                } else {
                    bracket++;
                }
            }
        }

        private void report(TemplateProblem.Code code, int start, int length) {
            if (problems != null) problems.add(new TemplateProblem(code, start, length, null));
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
                    if (failed > 0) {
                        node = new TemplateNode.Text(text.substring(open, failed), open, failed - open);
                        reportFailed(open, failed, to);
                        if (keptAsTyped != null) keptAsTyped.add(open);
                    }
                }
                if (node == null) {
                    if ((problems != null || keptAsTyped != null) && unclosed(open, to)) {
                        report(TemplateProblem.Code.UNCLOSED, open, 2);
                        if (keptAsTyped != null) keptAsTyped.add(open);
                    }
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
            int close = find(nextClose, open + 2, to);
            if (close < 0) return null;
            // read in place: a name, spaces around it, nothing else before the }}
            int i = skipSpaces(open + 2, close);
            int start = i;
            if (text.startsWith("@GUEST_STARS", i) && i + 12 <= close) {
                i += 12;
            } else if (i < close && text.charAt(i) >= 'A' && text.charAt(i) <= 'Z') {
                while (i < close && ConditionParser.isNameChar(text.charAt(i))) i++;
            } else {
                return null;
            }
            int end = i;
            if (skipSpaces(i, close) != close) return null;
            return new TemplateNode.Variable(text.substring(start, end), open, close + 2 - open);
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
            List<TemplateProblem> found = problems;
            if (disabled) {
                report(TemplateProblem.Code.CONDITIONS_DISABLED, open, end - open);
                // refused whole: what is inside doesn't matter
                problems = null;
            }
            try {
                return new TemplateNode.Conditional(condition, parse(whenTrue[0], whenTrue[1] - 2, depth + 1),
                        parse(whenFalse[0], whenFalse[1] - 2, depth + 1), open, end - open);
            } finally {
                problems = found;
            }
        }

        /**
         * Why the condition written at {@code [open, end)} doesn't read through: a branch's {@code [[} never closed,
         * else a malformed condition (its condition, a missing branch or {@code :}, too deep).
         */
        private void reportFailed(int open, int end, int to) {
            if (disabled) {
                report(TemplateProblem.Code.CONDITIONS_DISABLED, open, end - open);
                return;
            }
            int question = question(open + 2, end);
            if (question >= 0 && new ConditionParser(text.substring(open + 2, question)).parse() != null) {
                int at = skipSpaces(question + 1, to);
                int[] whenTrue = branch(at, to);
                if (whenTrue == null && startsWith("[[", at, to)) {
                    report(TemplateProblem.Code.UNCLOSED, at, 2);
                    return;
                }
                if (whenTrue != null) {
                    int colon = skipSpaces(whenTrue[1], to);
                    if (colon < to && text.charAt(colon) == ':') {
                        int falseAt = skipSpaces(colon + 1, to);
                        if (startsWith("[[", falseAt, to) && branch(falseAt, to) == null) {
                            report(TemplateProblem.Code.UNCLOSED, falseAt, 2);
                            return;
                        }
                    }
                }
            }
            report(TemplateProblem.Code.BAD_CONDITION, open, end - open);
        }

        /**
         * Whether the {@code {{} at {@code open}, not one of ours, opens a name ({@code {{NAME}) never closed: no
         * {@code }}} after it, or another {@code {{} first.
         */
        private boolean unclosed(int open, int to) {
            int at = skipSpaces(open + 2, to);
            if (at >= to || !(text.charAt(at) >= 'A' && text.charAt(at) <= 'Z' || text.charAt(at) == '@')) {
                return false;
            }
            int close = find(nextClose, open + 2, to);
            int next = find(nextOpen, open + 2, to);
            return close < 0 || next >= 0 && next < close;
        }

        /**
         * The first {@code ?} from {@code from} outside a quoted text; -1 when none, or when a character no condition
         * can hold comes first outside a quoted text (what is before the {@code ?} would never read as a condition).
         */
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
                } else if (!quoted && !inCondition(ch)) {
                    return -1;
                }
            }
            return -1;
        }

        /** Whether {@code ch} can be part of a condition outside its quoted texts. */
        private static boolean inCondition(char ch) {
            return ConditionParser.isNameChar(ch) || " @!()&|=<>-.".indexOf(ch) >= 0;
        }

        /**
         * {@code [[…]]} at {@code at}, nested pairs counted, a run of {@code ]} closing on its last two: {start of its
         * text, end after its {@code ]]}}, or null.
         */
        private int[] branch(int at, int to) {
            if (!startsWith("[[", at, to)) return null;
            // A [[ the reading from the start sees as one (after a space, ? or :, always): its ]] is known
            if (nextBranch[at] == at && (at == 0 || text.charAt(at - 1) != '[')) {
                int close = branchClose[at];
                if (close < 0 || close + 2 > to) return null;
                return new int[]{at + 2, Math.min(bracketRunEnd[close + 2], to)};
            }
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
            int question = nextQuestion[open + 1];
            int branch = nextBranch[open];
            return question >= 0 && question < end && branch >= 0 && branch + 2 <= end ? end : -1;
        }

        /** The end (exclusive) of the {@code {{…}}} opened at {@code open}, nested pairs counted; -1 when unbalanced. */
        private int matchingClose(int open, int to) {
            // The run of { it opens is read in pairs from open; after it, the reading from the start lines up again
            // (its depth then is the depth the reading from the start has there, plus the pairs of the run)
            int run = braceRunEnd[open];
            // nothing but { up to the end: no }} at all
            if (run >= to) return -1;
            // the first }} after the run bringing the depth back to what it was before the run's pairs
            List<Integer> closes = closesByDepth.get(braceDepth[run] - (run - open) / 2);
            if (closes == null) return -1;
            int first = Collections.binarySearch(closes, run);
            if (first < 0) first = -first - 1;
            if (first == closes.size()) return -1;
            int close = closes.get(first);
            return close + 2 <= to ? close + 2 : -1;
        }

        private boolean startsWith(String token, int at, int to) {
            return at + token.length() <= to && text.startsWith(token, at);
        }

        /** The next pair from {@code from} in {@code next}, ending by {@code to}; -1 otherwise. */
        private static int find(int[] next, int from, int to) {
            int at = from < next.length ? next[from] : -1;
            return at >= 0 && at + 2 <= to ? at : -1;
        }

        private int skipSpaces(int i, int to) {
            while (i < to && text.charAt(i) == ' ') i++;
            return i;
        }
    }


    /** Reads a condition's text into its tree; {@link #parse()} is null when it doesn't read through. */
    private static final class ConditionParser {
        private final String text;
        private int at;
        private int depth;
        private int terms;
        /** Where the terms read go, with their place; null when nobody asks. */
        private final List<TermAt> read;

        ConditionParser(String text) {
            this(text, null);
        }

        ConditionParser(String text, List<TermAt> read) {
            this.text = text;
            this.read = read;
        }

        private Condition read(Condition term, int start, int operandStart) {
            if (read != null) read.add(new TermAt(term, start, at, operandStart));
            return term;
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
            int start = at;
            String name = name();
            if (name == null) return null;
            int nameEnd = at;
            spaces();
            Condition.Operator operator = operator();
            if (operator == null) {
                at = nameEnd;
                if (name.startsWith("HAS_") && NAME.matcher(name.substring(4)).matches()) {
                    return read(new Condition.Has(name.substring(4)), start, -1);
                }
                return read(new Condition.Named(name), start, -1);
            }
            spaces();
            int operandStart = at;
            Condition.Operand operand = operand();
            return operand == null ? null : read(new Condition.Compare(name, operator, operand), start, operandStart);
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

        static boolean isNameChar(char ch) {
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
