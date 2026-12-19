/**
 * The template language of stream titles, Twitchat payloads and Discord messages, read exactly as catapult-common's
 * Template reads it (the cases of catapult-common's template/cases.json are played against both).
 *
 * A text has variables ({{GAME_NAME}}, spaces tolerated inside the braces) and, read with conditions,
 * {{COND ? [[if true]] : [[if false]]}}: !, && before ||, parentheses, comparisons and conditions nested in a branch.
 * \{{ writes {{ as typed, \\{{ a \ then what follows; any other \ is a \. Parsing is lenient: what doesn't read
 * through is text, a condition that doesn't read through is kept raw up to its matching }}.
 *
 * A scope is the JSON the pages give (data-template-scope): {id, variables: [{name, experiment}],
 * conditions: [{name, experiment}], conditionsAllowed}, already limited to the member's open experiments.
 *
 * Every search is answered from tables built once per text, as in the Java parser: a text typed in a field is read
 * on every keystroke, and one of many {{ that don't read through costs about its length, not its length squared.
 */
window.CatapultTemplate = (function () {
    /** Older names still accepted, and what they stand for. */
    const ALIASES = { GAME: "GAME_NAME" };
    const NAME = /^(?:[A-Z][A-Z0-9_]*|@GUEST_STARS)$/;
    const NUMBER = /^-?[0-9]+(?:\.[0-9]+)?$/;
    /** The most conditions nested in a branch, and the most !/parentheses nested in a condition. */
    const MAX_DEPTH = 32;
    /** The most terms in one condition. */
    const MAX_TERMS = 64;
    /** In the order Java tries them: the two-character ones first. */
    const OPERATORS = ["==", "!=", ">=", "<=", ">", "<"];
    const ORDERING = new Set([">=", "<=", ">", "<"]);
    const CONDITION_CHARS = " @!()&|=<>-.";

    function canonical(name) {
        return Object.hasOwn(ALIASES, name) ? ALIASES[name] : name;
    }

    function isNameChar(ch) {
        return ch >= "A" && ch <= "Z" || ch >= "0" && ch <= "9" || ch === "_";
    }

    function isDigit(ch) {
        return ch >= "0" && ch <= "9";
    }

    const CONTROL_SPACE = /^[\t\n\u000B\f\r\u001C-\u001F]$/;
    const SEPARATOR = /^[\p{Zs}\p{Zl}\p{Zp}]$/u;

    /** Java's Character.isWhitespace: a Unicode space, line or paragraph separator but a no-break one, or a control. */
    function isWhitespace(ch) {
        return CONTROL_SPACE.test(ch) || ch !== " " && ch !== " " && ch !== " " && SEPARATOR.test(ch);
    }

    /** Java's Character.isSpaceChar: a Unicode space, line or paragraph separator. */
    function isSpaceChar(ch) {
        return SEPARATOR.test(ch);
    }

    /** Java's String.strip. */
    function strip(value) {
        let start = 0;
        let end = value.length;
        while (start < end && isWhitespace(value[start])) start++;
        while (end > start && isWhitespace(value[end - 1])) end--;
        return value.slice(start, end);
    }

    /** Java's String.equalsIgnoreCase: character by character, by their simple upper then lower case. */
    function equalsIgnoreCase(a, b) {
        if (a.length !== b.length) return false;
        const simple = (ch, map) => {
            const mapped = map.call(ch);
            return mapped.length === 1 ? mapped : ch;
        };
        for (let i = 0; i < a.length; i++) {
            const x = a[i];
            const y = b[i];
            if (x === y) continue;
            const ux = simple(x, String.prototype.toUpperCase);
            const uy = simple(y, String.prototype.toUpperCase);
            if (ux === uy) continue;
            if (simple(ux, String.prototype.toLowerCase) !== simple(uy, String.prototype.toLowerCase)) return false;
        }
        return true;
    }

    // ---- Numbers, compared as decimals (never as doubles: BigDecimal's compareTo)

    /** A decimal matching NUMBER: its sign, its integer digits without leading zeros, its fraction without trailing. */
    function decimal(text) {
        const negative = text.startsWith("-");
        const [whole, fraction = ""] = (negative ? text.slice(1) : text).split(".");
        const integer = whole.replace(/^0+/, "");
        const decimals = fraction.replace(/0+$/, "");
        return { negative: negative && (integer !== "" || decimals !== ""), integer, decimals };
    }

    /** -1, 0 or 1 as `a` is below, equal to or above `b`. */
    function compareDecimals(a, b) {
        if (a.negative !== b.negative) return a.negative ? -1 : 1;
        const sign = a.negative ? -1 : 1;
        if (a.integer.length !== b.integer.length) return a.integer.length < b.integer.length ? -sign : sign;
        if (a.integer !== b.integer) return a.integer < b.integer ? -sign : sign;
        const length = Math.max(a.decimals.length, b.decimals.length);
        const x = a.decimals.padEnd(length, "0");
        const y = b.decimals.padEnd(length, "0");
        if (x === y) return 0;
        return x < y ? -sign : sign;
    }

    /** A value read as a number: spaces left out, a , read as the decimal point; null when it isn't one. */
    function number(value) {
        let digits = "";
        for (const ch of value) {
            if (ch.length === 1 && (isWhitespace(ch) || isSpaceChar(ch))) continue;
            digits += ch === "," ? "." : ch;
        }
        return NUMBER.test(digits) ? decimal(digits) : null;
    }

    // ---- Conditions

    /** Reads a condition's text into its tree; parse() is null when it doesn't read through. */
    class ConditionParser {
        constructor(text, read = null) {
            this.text = text;
            this.at = 0;
            this.depth = 0;
            this.terms = 0;
            this.read = read;
        }

        record(term, start, operandStart) {
            this.read?.push({ term, start, end: this.at, operandStart });
            return term;
        }

        parse() {
            const condition = this.or();
            this.spaces();
            return condition !== null && this.at === this.text.length ? condition : null;
        }

        or() {
            let condition = this.and();
            while (condition !== null && this.take("||")) {
                const right = this.and();
                condition = right === null ? null : { type: "or", left: condition, right };
            }
            return condition;
        }

        and() {
            let condition = this.not();
            while (condition !== null && this.take("&&")) {
                const right = this.not();
                condition = right === null ? null : { type: "and", left: condition, right };
            }
            return condition;
        }

        not() {
            if (this.depth >= MAX_DEPTH) return null;
            this.depth++;
            try {
                if (this.take("!")) {
                    const condition = this.not();
                    return condition === null ? null : { type: "not", condition };
                }
                if (this.take("(")) {
                    const condition = this.or();
                    return condition !== null && this.take(")") ? condition : null;
                }
                return this.term();
            } finally {
                this.depth--;
            }
        }

        /** A bare name, HAS_<VAR> or VAR op operand. */
        term() {
            // Bounds the tree, which && and || chains grow one level per term
            if (++this.terms > MAX_TERMS) return null;
            this.spaces();
            const start = this.at;
            const name = this.name();
            if (name === null) return null;
            const nameEnd = this.at;
            this.spaces();
            const operator = this.operator();
            if (operator === null) {
                this.at = nameEnd;
                if (name.startsWith("HAS_") && NAME.test(name.slice(4))) {
                    return this.record({ type: "has", variable: name.slice(4) }, start, -1);
                }
                return this.record({ type: "named", name }, start, -1);
            }
            this.spaces();
            const operandStart = this.at;
            const operand = this.operand();
            return operand === null ? null
                : this.record({ type: "compare", variable: name, operator, operand }, start, operandStart);
        }

        name() {
            const text = this.text;
            const start = this.at;
            if (text[this.at] === "@") this.at++;
            if (this.at >= text.length || text[this.at] < "A" || text[this.at] > "Z") {
                this.at = start;
                return null;
            }
            while (this.at < text.length && isNameChar(text[this.at])) this.at++;
            const name = text.slice(start, this.at);
            if (NAME.test(name)) return name;
            this.at = start;
            return null;
        }

        operator() {
            for (const operator of OPERATORS) {
                if (this.text.startsWith(operator, this.at)) {
                    this.at += operator.length;
                    return operator;
                }
            }
            return null;
        }

        /** A number (. decimal point), a quoted text (\" and \\ escaped) or a variable. */
        operand() {
            this.spaces();
            const text = this.text;
            if (this.at >= text.length) return null;
            const ch = text[this.at];
            if (ch === "\"") return this.quoted();
            if (ch === "-" || isDigit(ch)) {
                const start = this.at;
                if (ch === "-") this.at++;
                if (this.digits() === 0) return null;
                if (text[this.at] === ".") {
                    this.at++;
                    if (this.digits() === 0) return null;
                }
                return { kind: "number", value: text.slice(start, this.at) };
            }
            const name = this.name();
            return name === null ? null : { kind: "variable", value: name };
        }

        digits() {
            const start = this.at;
            while (this.at < this.text.length && isDigit(this.text[this.at])) this.at++;
            return this.at - start;
        }

        quoted() {
            const text = this.text;
            let value = "";
            this.at++;
            while (this.at < text.length) {
                const ch = text[this.at];
                if (ch === "\"") {
                    this.at++;
                    return { kind: "text", value };
                }
                if (ch === "\\" && (text[this.at + 1] === "\"" || text[this.at + 1] === "\\")) {
                    value += text[this.at + 1];
                    this.at += 2;
                } else {
                    value += ch;
                    this.at++;
                }
            }
            return null;
        }

        take(token) {
            this.spaces();
            if (!this.text.startsWith(token, this.at)) return false;
            this.at += token.length;
            return true;
        }

        spaces() {
            while (this.text[this.at] === " ") this.at++;
        }
    }

    // ---- Text

    /** Reads a text, or a branch of it, into nodes; every search bounded by the end of what it reads. */
    class Parser {
        constructor(text, conditions, problems = null, disabled = false) {
            this.text = text;
            this.conditions = conditions;
            this.problems = problems;
            this.disabled = disabled;
            const n = text.length;
            // From each position, where the next }}, {{, ? and [[ start (-1 when none)
            this.nextClose = new Int32Array(n + 1);
            this.nextOpen = new Int32Array(n + 1);
            this.nextQuestion = new Int32Array(n + 1);
            this.nextBranch = new Int32Array(n + 1);
            // From each position, the end of the run of { and of ] starting there (itself when none)
            this.braceRunEnd = new Int32Array(n + 1);
            this.bracketRunEnd = new Int32Array(n + 1);
            this.nextClose[n] = this.nextOpen[n] = this.nextQuestion[n] = this.nextBranch[n] = -1;
            this.braceRunEnd[n] = this.bracketRunEnd[n] = n;
            for (let i = n - 1; i >= 0; i--) {
                const ch = text[i];
                const pair = i + 1 < n && text[i + 1] === ch;
                this.nextClose[i] = ch === "}" && pair ? i : this.nextClose[i + 1];
                this.nextOpen[i] = ch === "{" && pair ? i : this.nextOpen[i + 1];
                this.nextBranch[i] = ch === "[" && pair ? i : this.nextBranch[i + 1];
                this.nextQuestion[i] = ch === "?" ? i : this.nextQuestion[i + 1];
                this.braceRunEnd[i] = ch === "{" ? this.braceRunEnd[i + 1] : i;
                this.bracketRunEnd[i] = ch === "]" ? this.bracketRunEnd[i + 1] : i;
            }
            // Read from the start as {{/}} pairs: the depth before each pair boundary, the }} by the depth after them
            this.braceDepth = new Int32Array(n + 1);
            this.closesByDepth = new Map();
            let depth = 0;
            let i = 0;
            while (i < n) {
                this.braceDepth[i] = depth;
                if (text.startsWith("{{", i)) {
                    depth++;
                    i += 2;
                } else if (text.startsWith("}}", i)) {
                    depth--;
                    if (!this.closesByDepth.has(depth)) this.closesByDepth.set(depth, []);
                    this.closesByDepth.get(depth).push(i);
                    i += 2;
                } else {
                    i++;
                }
            }
            this.braceDepth[n] = depth;
            // Read from the start as [[/]] pairs, apart: for a [[ there, its ]]; -1 otherwise
            this.branchClose = new Int32Array(n).fill(-1);
            const stack = [];
            let bracket = 0;
            while (bracket < n) {
                if (text.startsWith("[[", bracket)) {
                    stack.push(bracket);
                    bracket += 2;
                } else if (text.startsWith("]]", bracket)) {
                    if (stack.length) this.branchClose[stack.pop()] = bracket;
                    bracket += 2;
                } else {
                    bracket++;
                }
            }
        }

        report(code, start, length) {
            this.problems?.push({ code, start, length, name: null });
        }

        /** The nodes of [from, to), `depth` the conditions it sits in. */
        parse(from, to, depth) {
            const text = this.text;
            const nodes = [];
            let pending = "";
            let pendingStart = from;
            let i = from;
            const flush = end => {
                if (end > pendingStart) nodes.push({ type: "text", text: pending, start: pendingStart,
                    length: end - pendingStart });
                pending = "";
            };
            while (i < to) {
                const ch = text[i];
                if (ch === "\\") {
                    if (this.startsWith("{{", i + 1, to)) {
                        pending += "{{";
                        i += 3;
                    } else if (this.startsWith("\\{{", i + 1, to)) {
                        // \\{{ : a backslash, then the braces read as usual
                        pending += "\\";
                        i += 2;
                    } else {
                        pending += "\\";
                        i++;
                    }
                    continue;
                }
                if (!this.startsWith("{{", i, to)) {
                    // up to the next \ or {{, at once
                    let end = i + 1;
                    while (end < to && text[end] !== "\\" && !(text[end] === "{" && text[end + 1] === "{")) end++;
                    pending += text.slice(i, end);
                    i = end;
                    continue;
                }
                const open = i;
                let node = this.variable(open, to);
                if (node === null && this.conditions) node = this.conditional(open, to, depth);
                if (node === null && this.conditions) {
                    const failed = this.failedConditionalEnd(open, to);
                    // Written as a condition but doesn't read through: kept as typed up to its matching }}
                    if (failed > 0) {
                        node = { type: "text", text: text.slice(open, failed), start: open, length: failed - open };
                        this.reportFailed(open, failed, to);
                    }
                }
                if (node === null) {
                    if (this.problems !== null && this.unclosed(open, to)) this.report("UNCLOSED", open, 2);
                    // Not one of ours: one brace as typed, a variable may start at the next one ({{{GAME}}})
                    pending += "{";
                    i = open + 1;
                    continue;
                }
                flush(open);
                nodes.push(node);
                i = open + node.length;
                pendingStart = i;
            }
            flush(to);
            return nodes;
        }

        /** {{NAME}} at `open`, spaces tolerated around the name; null otherwise. */
        variable(open, to) {
            const text = this.text;
            const close = this.find(this.nextClose, open + 2, to);
            if (close < 0) return null;
            let i = this.skipSpaces(open + 2, close);
            const start = i;
            if (text.startsWith("@GUEST_STARS", i) && i + 12 <= close) {
                i += 12;
            } else if (i < close && text[i] >= "A" && text[i] <= "Z") {
                while (i < close && isNameChar(text[i])) i++;
            } else {
                return null;
            }
            const end = i;
            if (this.skipSpaces(i, close) !== close) return null;
            return { type: "variable", name: text.slice(start, end), start: open, length: close + 2 - open };
        }

        /** {{COND ? [[a]] : [[b]]}} at `open`, its condition one that reads through; null otherwise. */
        conditional(open, to, depth) {
            // Deeper than this is kept as typed rather than read (and recursed into) without end
            if (depth >= MAX_DEPTH) return null;
            const question = this.question(open + 2, to);
            if (question < 0) return null;
            const condition = new ConditionParser(this.text.slice(open + 2, question)).parse();
            if (condition === null) return null;
            const whenTrue = this.branch(this.skipSpaces(question + 1, to), to);
            if (whenTrue === null) return null;
            const colon = this.skipSpaces(whenTrue[1], to);
            if (colon >= to || this.text[colon] !== ":") return null;
            const whenFalse = this.branch(this.skipSpaces(colon + 1, to), to);
            if (whenFalse === null) return null;
            const close = this.skipSpaces(whenFalse[1], to);
            if (!this.startsWith("}}", close, to)) return null;
            const end = close + 2;
            const found = this.problems;
            if (this.disabled) {
                this.report("CONDITIONS_DISABLED", open, end - open);
                // refused whole: what is inside doesn't matter
                this.problems = null;
            }
            try {
                return {
                    type: "conditional", condition,
                    whenTrue: this.parse(whenTrue[0], whenTrue[1] - 2, depth + 1),
                    whenFalse: this.parse(whenFalse[0], whenFalse[1] - 2, depth + 1),
                    start: open, length: end - open,
                    // where each branch's text is, for the highlighting
                    trueRange: [whenTrue[0], whenTrue[1] - 2], falseRange: [whenFalse[0], whenFalse[1] - 2],
                };
            } finally {
                this.problems = found;
            }
        }

        /**
         * Why the condition written at [open, end) doesn't read through: a branch's [[ never closed, else a malformed
         * condition (its condition, a missing branch or :, too deep).
         */
        reportFailed(open, end, to) {
            if (this.disabled) {
                this.report("CONDITIONS_DISABLED", open, end - open);
                return;
            }
            const question = this.question(open + 2, end);
            if (question >= 0 && new ConditionParser(this.text.slice(open + 2, question)).parse() !== null) {
                const at = this.skipSpaces(question + 1, to);
                const whenTrue = this.branch(at, to);
                if (whenTrue === null && this.startsWith("[[", at, to)) {
                    this.report("UNCLOSED", at, 2);
                    return;
                }
                if (whenTrue !== null) {
                    const colon = this.skipSpaces(whenTrue[1], to);
                    if (colon < to && this.text[colon] === ":") {
                        const falseAt = this.skipSpaces(colon + 1, to);
                        if (this.startsWith("[[", falseAt, to) && this.branch(falseAt, to) === null) {
                            this.report("UNCLOSED", falseAt, 2);
                            return;
                        }
                    }
                }
            }
            this.report("BAD_CONDITION", open, end - open);
        }

        /** Whether the {{ at `open`, not one of ours, opens a name never closed: no }} after it, or another {{ first. */
        unclosed(open, to) {
            const at = this.skipSpaces(open + 2, to);
            const ch = this.text[at];
            if (at >= to || !(ch >= "A" && ch <= "Z" || ch === "@")) return false;
            const close = this.find(this.nextClose, open + 2, to);
            const next = this.find(this.nextOpen, open + 2, to);
            return close < 0 || next >= 0 && next < close;
        }

        /**
         * The first ? from `from` outside a quoted text; -1 when none, or when a character no condition can hold
         * comes first outside a quoted text.
         */
        question(from, to) {
            const text = this.text;
            let quoted = false;
            for (let i = from; i < to; i++) {
                const ch = text[i];
                if (quoted && ch === "\\") {
                    i++;
                } else if (ch === "\"") {
                    quoted = !quoted;
                } else if (!quoted && ch === "?") {
                    return i;
                } else if (!quoted && !(isNameChar(ch) || CONDITION_CHARS.includes(ch))) {
                    return -1;
                }
            }
            return -1;
        }

        /** [[…]] at `at`, nested pairs counted, a run of ] closing on its last two: [text start, end after ]]], or null. */
        branch(at, to) {
            const text = this.text;
            if (!this.startsWith("[[", at, to)) return null;
            // A [[ the reading from the start sees as one: its ]] is known
            if (this.nextBranch[at] === at && (at === 0 || text[at - 1] !== "[")) {
                const close = this.branchClose[at];
                if (close < 0 || close + 2 > to) return null;
                return [at + 2, Math.min(this.bracketRunEnd[close + 2], to)];
            }
            let depth = 1;
            let i = at + 2;
            while (i < to) {
                if (this.startsWith("[[", i, to)) {
                    depth++;
                    i += 2;
                } else if (this.startsWith("]]", i, to)) {
                    depth--;
                    i += 2;
                    if (depth === 0) {
                        // A run of ] closes on its last two: "[[ [Drops]]]" is the branch " [Drops]"
                        while (i < to && text[i] === "]") i++;
                        return [at + 2, i];
                    }
                } else {
                    i++;
                }
            }
            return null;
        }

        /** The end of the {{…}} at `open` when written as a condition (a ? and a [[) that doesn't read through; else -1. */
        failedConditionalEnd(open, to) {
            const end = this.matchingClose(open, to);
            if (end < 0) return -1;
            const question = this.nextQuestion[open + 1];
            const branch = this.nextBranch[open];
            return question >= 0 && question < end && branch >= 0 && branch + 2 <= end ? end : -1;
        }

        /** The end (exclusive) of the {{…}} opened at `open`, nested pairs counted; -1 when unbalanced. */
        matchingClose(open, to) {
            // The run of { it opens is read in pairs from open; after it, the reading from the start lines up again
            const run = this.braceRunEnd[open];
            if (run >= to) return -1;
            const closes = this.closesByDepth.get(this.braceDepth[run] - Math.floor((run - open) / 2));
            if (!closes) return -1;
            // the first }} at or after the run
            let low = 0;
            let high = closes.length;
            while (low < high) {
                const middle = (low + high) >>> 1;
                if (closes[middle] < run) low = middle + 1;
                else high = middle;
            }
            if (low === closes.length) return -1;
            const close = closes[low];
            return close + 2 <= to ? close + 2 : -1;
        }

        startsWith(token, at, to) {
            return at + token.length <= to && this.text.startsWith(token, at);
        }

        /** The next pair from `from` in `next`, ending by `to`; -1 otherwise. */
        find(next, from, to) {
            const at = from < next.length ? next[from] : -1;
            return at >= 0 && at + 2 <= to ? at : -1;
        }

        skipSpaces(i, to) {
            while (i < to && this.text[i] === " ") i++;
            return i;
        }
    }

    // ---- Render

    /** A bare variable: true when not blank, false (any case) or 0. */
    function truthy(value) {
        const v = strip(value);
        return v !== "" && !equalsIgnoreCase(v, "false") && v !== "0";
    }

    function asValue(value) {
        return value === undefined || value === null ? null : String(value);
    }

    /** The value of `condition`; null when it names an unknown name anywhere (every term is read). */
    function evaluate(condition, values) {
        switch (condition.type) {
            case "named": {
                const named = values.condition(condition.name);
                if (named !== null && named !== undefined) return named;
                const value = asValue(values.value(canonical(condition.name)));
                return value === null ? null : truthy(value);
            }
            case "has": {
                const named = values.condition("HAS_" + condition.variable);
                if (named !== null && named !== undefined) return named;
                const value = asValue(values.value(canonical(condition.variable)));
                return value === null ? null : strip(value) !== "";
            }
            case "compare":
                return compare(condition, values);
            case "not": {
                const value = evaluate(condition.condition, values);
                return value === null ? null : !value;
            }
            default: {
                const left = evaluate(condition.left, values);
                const right = evaluate(condition.right, values);
                if (left === null || right === null) return null;
                return condition.type === "and" ? left && right : left || right;
            }
        }
    }

    function compare(c, values) {
        const left = asValue(values.value(canonical(c.variable)));
        if (left === null) return null;
        let right;
        let rightNumber;
        if (c.operand.kind === "number") {
            right = c.operand.value;
            rightNumber = decimal(right);
        } else if (c.operand.kind === "text") {
            right = c.operand.value;
            rightNumber = null;
        } else {
            right = asValue(values.value(canonical(c.operand.value)));
            if (right === null) return null;
            rightNumber = number(right);
        }
        const leftNumber = number(left);
        // A number literal only compares numbers: anything else, empty included, is false whatever the operator
        if (c.operand.kind === "number" && leftNumber === null) return false;
        if (leftNumber !== null && rightNumber !== null) {
            const order = compareDecimals(leftNumber, rightNumber);
            switch (c.operator) {
                case "==": return order === 0;
                case "!=": return order !== 0;
                case ">": return order > 0;
                case ">=": return order >= 0;
                case "<": return order < 0;
                default: return order <= 0;
            }
        }
        const same = left.toLowerCase() === right.toLowerCase();
        // Text isn't ordered
        return c.operator === "==" ? same : c.operator === "!=" ? !same : false;
    }

    /** A parsed text: its nodes, rendered with values {value(name), condition(name)}, null for an unknown name. */
    class Template {
        constructor(text, nodes) {
            this.text = text;
            this.nodes = nodes;
        }

        render(values) {
            let out = "";
            const walk = nodes => {
                for (const node of nodes) {
                    if (node.type === "text") {
                        out += node.text;
                    } else if (node.type === "variable") {
                        const value = asValue(values.value(canonical(node.name)));
                        out += value === null ? this.raw(node) : value;
                    } else {
                        const chosen = evaluate(node.condition, values);
                        if (chosen === null) out += this.raw(node);
                        else walk(chosen ? node.whenTrue : node.whenFalse);
                    }
                }
            };
            walk(this.nodes);
            return out;
        }

        raw(node) {
            return this.text.slice(node.start, node.start + node.length);
        }
    }

    /** `text` parsed, its conditions read only when `conditions`; never throws, null read as empty. */
    function parse(text, conditions) {
        const source = text ?? "";
        return new Template(source, new Parser(source, !!conditions).parse(0, source.length, 0));
    }

    // ---- Scopes

    function hasVariable(scope, name) {
        if (!scope) return true;
        const wanted = canonical(name);
        return scope.variables.some(def => def.name === wanted);
    }

    function hasCondition(scope, name) {
        return !scope || scope.conditions.some(def => def.name === name);
    }

    /** Every variable and condition of `scopes`, each once; conditions allowed only when in every scope. */
    function union(...scopes) {
        if (scopes.length === 0) throw new Error("A union needs at least one scope");
        if (scopes.length === 1) return scopes[0];
        const variables = new Map();
        const conditions = new Map();
        let conditionsAllowed = true;
        for (const scope of scopes) {
            scope.variables.forEach(def => { if (!variables.has(def.name)) variables.set(def.name, def); });
            scope.conditions.forEach(def => { if (!conditions.has(def.name)) conditions.set(def.name, def); });
            conditionsAllowed &&= scope.conditionsAllowed;
        }
        return { id: [...new Set(scopes.map(s => s.id))].join("+"), variables: [...variables.values()],
            conditions: [...conditions.values()], conditionsAllowed };
    }

    // ---- Check

    /**
     * What `text` would be refused for in `scope`, in the order they appear: [{code, start, length, name}]. Without a
     * scope, every name is known and conditions are allowed: only what no scope accepts is reported.
     */
    function check(text, scope) {
        const source = text ?? "";
        const problems = [];
        const allowed = !scope || scope.conditionsAllowed;
        const parser = new Parser(source, true, problems, !allowed);
        const nodes = parser.parse(0, source.length, 0);
        checkNames(nodes, source, scope, allowed, parser, problems);
        // stable: the problems of one place keep their order
        problems.sort((a, b) => a.start - b.start);
        return problems;
    }

    function checkNames(nodes, text, scope, allowed, parser, problems) {
        for (const node of nodes) {
            if (node.type === "variable") {
                if (!hasVariable(scope, node.name)) {
                    problems.push({ code: "UNKNOWN_VARIABLE", start: node.start, length: node.length, name: node.name });
                }
            } else if (node.type === "conditional" && allowed) {
                const from = node.start + 2;
                const question = parser.question(from, node.start + node.length);
                const terms = [];
                new ConditionParser(text.slice(from, question), terms).parse();
                terms.forEach(term => checkTerm(term, from, scope, problems));
                checkNames(node.whenTrue, text, scope, allowed, parser, problems);
                checkNames(node.whenFalse, text, scope, allowed, parser, problems);
            }
        }
    }

    function checkTerm({ term, start: at, end, operandStart }, offset, scope, problems) {
        const start = offset + at;
        if (term.type === "named") {
            if (!hasCondition(scope, term.name) && !hasVariable(scope, term.name)) {
                problems.push({ code: "UNKNOWN_CONDITION", start, length: term.name.length, name: term.name });
            }
        } else if (term.type === "has") {
            const name = "HAS_" + term.variable;
            if (!hasCondition(scope, name) && !hasVariable(scope, term.variable)) {
                problems.push({ code: "UNKNOWN_CONDITION", start, length: name.length, name });
            }
        } else {
            // a named condition isn't a value: only variables compare
            if (!hasVariable(scope, term.variable)) {
                problems.push({ code: "UNKNOWN_VARIABLE", start, length: term.variable.length, name: term.variable });
            }
            const operand = term.operand;
            if (operand.kind === "variable" && !hasVariable(scope, operand.value)) {
                problems.push({ code: "UNKNOWN_VARIABLE", start: offset + operandStart, length: operand.value.length,
                    name: operand.value });
            }
            if (operand.kind === "text" && ORDERING.has(term.operator)) {
                problems.push({ code: "TEXT_ORDERING", start, length: end - at, name: term.variable });
            }
        }
    }

    // ---- Length

    function codePoints(text, from, to) {
        let count = 0;
        for (let i = from; i < to; i++) {
            const unit = text.charCodeAt(i);
            // a high surrogate followed by a low one is one code point
            if (unit >= 0xD800 && unit <= 0xDBFF && i + 1 < to) {
                const next = text.charCodeAt(i + 1);
                if (next >= 0xDC00 && next <= 0xDFFF) i++;
            }
            count++;
        }
        return count;
    }

    /** Whether every name `condition` uses is one `scope` knows: else the condition stays as typed. */
    function rendered(condition, scope) {
        switch (condition.type) {
            case "named": return hasCondition(scope, condition.name) || hasVariable(scope, condition.name);
            case "has": return hasCondition(scope, "HAS_" + condition.variable) || hasVariable(scope, condition.variable);
            case "compare": return hasVariable(scope, condition.variable)
                && (condition.operand.kind !== "variable" || hasVariable(scope, condition.operand.value));
            case "not": return rendered(condition.condition, scope);
            default: return rendered(condition.left, scope) && rendered(condition.right, scope);
        }
    }

    /**
     * The characters `text` writes by itself, in code points: variables count 0, a condition its longer branch (its
     * comparisons 0), what stays as typed as typed. With a scope, as the title's limit counts (TitleTemplate): a name
     * the scope doesn't know, or a condition naming one, stays as typed.
     */
    function literalLength(text, scope = null) {
        const template = parse(text, true);
        const source = template.text;
        const count = nodes => {
            let length = 0;
            for (const node of nodes) {
                if (node.type === "text") {
                    length += codePoints(node.text, 0, node.text.length);
                } else if (node.type === "variable") {
                    if (scope && !hasVariable(scope, node.name)) {
                        length += codePoints(source, node.start, node.start + node.length);
                    }
                } else if (scope && !rendered(node.condition, scope)) {
                    length += codePoints(source, node.start, node.start + node.length);
                } else {
                    length += Math.max(count(node.whenTrue), count(node.whenFalse));
                }
            }
            return length;
        };
        return count(template.nodes);
    }

    // ---- Highlighting

    /**
     * `text` as typed cut into its parts, in order: [{text, kind, problem?}], kind plain, variable or syntax (a
     * condition's own characters); a part inside a problem `scope` refuses carries its code.
     */
    function highlight(text, scope) {
        const source = text ?? "";
        const ranges = [];
        const add = (start, end, kind) => {
            if (end > start) ranges.push([start, end, kind]);
        };
        const walk = (nodes, from, to) => {
            let at = from;
            for (const node of nodes) {
                add(at, node.start, "plain");
                if (node.type === "text") {
                    add(node.start, node.start + node.length, "plain");
                } else if (node.type === "variable") {
                    add(node.start, node.start + node.length, "variable");
                } else {
                    add(node.start, node.trueRange[0], "syntax");
                    walk(node.whenTrue, node.trueRange[0], node.trueRange[1]);
                    add(node.trueRange[1], node.falseRange[0], "syntax");
                    walk(node.whenFalse, node.falseRange[0], node.falseRange[1]);
                    add(node.falseRange[1], node.start + node.length, "syntax");
                }
                at = node.start + node.length;
            }
            add(at, to, "plain");
        };
        walk(parse(source, true).nodes, 0, source.length);

        // where problems start and end, as cut points
        const problems = check(source, scope);
        const cuts = new Set();
        problems.forEach(p => { cuts.add(p.start); cuts.add(p.start + p.length); });
        const sortedCuts = [...cuts].sort((a, b) => a - b);
        const parts = [];
        let next = 0;
        let open = 0;
        // problems sorted by start: the code of the first not yet ended that covers [start, end)
        const problemAt = (start, end) => {
            while (open < problems.length && problems[open].start + problems[open].length <= start) open++;
            for (let k = open; k < problems.length && problems[k].start <= start; k++) {
                const p = problems[k];
                if (p.start <= start && end <= p.start + p.length) return p.code;
            }
            return null;
        };
        for (const [start, end, kind] of ranges) {
            let from = start;
            while (next < sortedCuts.length && sortedCuts[next] <= from) next++;
            let k = next;
            while (from < end) {
                const to = k < sortedCuts.length && sortedCuts[k] < end ? sortedCuts[k++] : end;
                const problem = problems.length ? problemAt(from, to) : null;
                const last = parts.at(-1);
                const piece = source.slice(from, to);
                if (last && last.kind === kind && (last.problem ?? null) === problem && kind === "plain"
                    && last.end === from) {
                    last.text += piece;
                    last.end = to;
                } else {
                    const part = { text: piece, kind, end: to };
                    if (problem) part.problem = problem;
                    parts.push(part);
                }
                from = to;
            }
        }
        return parts.map(({ text: part, kind, problem }) => (problem ? { text: part, kind, problem }
            : { text: part, kind }));
    }

    /**
     * A problem as the member reads it: the label for its code (data-template-problem-<code> on the field, else the
     * page's own on its <body>, else the field's data-template-invalid), {0} its name and {1} its position from 1;
     * without a label, its code.
     */
    function message(problem, labels) {
        const key = "templateProblem" + problem.code.toLowerCase().split("_")
            .map(word => word.charAt(0).toUpperCase() + word.slice(1)).join("");
        const label = labels?.[key] ?? globalThis.document?.body?.dataset?.[key] ?? labels?.templateInvalid;
        if (label == null) return `${problem.code}${problem.name ? " " + problem.name : ""} (${problem.start + 1})`;
        return label.replaceAll("{0}", problem.name ?? "").replaceAll("{1}", String(problem.start + 1));
    }

    /** The scope a field carries in its data-template-scope, null when none or unreadable. */
    function scopeOf(element) {
        const json = element?.dataset?.templateScope;
        if (!json) return null;
        try {
            return JSON.parse(json);
        } catch {
            return null;
        }
    }

    /** The color of each kind of part; styled inline, as a field's shadow root doesn't see the page's styles. */
    const COLORS = {
        variable: "rgb(var(--mdui-color-primary))",
        syntax: "rgb(var(--mdui-color-tertiary))",
        problem: "rgb(var(--mdui-color-error))",
    };

    /**
     * `container` filled with `text`'s parts: a variable, a condition's syntax and a problem each in their span
     * (template-highlight-<kind>, template-highlight-problem with its data-problem), the rest as text.
     */
    function paint(container, text, scope) {
        const line = document.createElement("span");
        line.className = "template-highlight-line";
        for (const part of highlight(text, scope)) {
            if (part.kind === "plain" && !part.problem) {
                line.append(part.text);
                continue;
            }
            const span = document.createElement("span");
            span.className = `template-highlight-${part.kind}`;
            if (part.kind !== "plain") span.style.color = COLORS[part.kind];
            if (part.problem) {
                span.classList.add("template-highlight-problem");
                span.dataset.problem = part.problem;
                span.style.color = COLORS.problem;
                span.style.textDecoration = `underline wavy ${COLORS.problem}`;
            }
            span.textContent = part.text;
            line.append(span);
        }
        container.replaceChildren(line);
        return line;
    }

    /**
     * Highlights a <textarea> (the Discord message): a colored copy of its text laid under it, its own text made
     * transparent, and its problems listed right after it, each in the textarea's labels. Returns the update to call
     * once a script sets its value (no input event then).
     */
    function attachTextarea(textarea) {
        if (textarea.templateHighlight) return textarea.templateHighlight;
        const wrap = document.createElement("span");
        wrap.className = "template-highlight-wrap";
        const mirror = document.createElement("span");
        mirror.className = "template-highlight template-highlight-textarea";
        mirror.setAttribute("aria-hidden", "true");
        // in the field's <label>: phrasing content only, each problem a block of its own by its class
        const list = document.createElement("span");
        list.className = "template-problems";
        list.setAttribute("role", "status");
        textarea.before(wrap);
        wrap.append(mirror, textarea);
        wrap.after(list);
        textarea.classList.add("template-highlighted");

        // The copy takes the textarea's box and font, its colors the textarea's own, which turns transparent
        const style = getComputedStyle(textarea);
        mirror.style.background = style.backgroundColor;
        mirror.style.color = style.color;
        textarea.style.background = "transparent";
        textarea.style.color = "transparent";
        textarea.style.caretColor = style.color;
        const place = () => {
            const box = getComputedStyle(textarea);
            for (const property of ["font", "letterSpacing", "lineHeight", "paddingTop", "paddingRight",
                "paddingBottom", "paddingLeft", "borderTopWidth", "borderRightWidth", "borderBottomWidth",
                "borderLeftWidth", "textAlign", "tabSize"]) {
                mirror.style[property] = box[property];
            }
            mirror.scrollTop = textarea.scrollTop;
            mirror.scrollLeft = textarea.scrollLeft;
        };
        const update = () => {
            const scope = scopeOf(textarea);
            paint(mirror, textarea.value, scope);
            const problems = check(textarea.value, scope);
            list.replaceChildren(...problems.map(problem => {
                const item = document.createElement("span");
                item.className = "template-problem";
                item.dataset.problem = problem.code;
                item.textContent = message(problem, textarea.dataset);
                return item;
            }));
            list.hidden = problems.length === 0;
            textarea.setCustomValidity(problems.length ? message(problems[0], textarea.dataset) : "");
            place();
            return problems;
        };
        textarea.addEventListener("input", update);
        textarea.addEventListener("scroll", place);
        if (window.ResizeObserver) new ResizeObserver(place).observe(textarea);
        textarea.templateHighlight = update;
        update();
        return update;
    }

    return { parse, check, literalLength, union, highlight, message, scopeOf, paint, attachTextarea, MAX_DEPTH,
        MAX_TERMS };
})();
