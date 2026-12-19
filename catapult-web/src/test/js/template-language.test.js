/*
 * template-language.js: the template language of titles, Twitchat payloads and Discord messages, as catapult-common's
 * Template reads it. The cases shared with the Java engine (catapult-common's template/cases.json) are played here
 * against the scopes the Java side writes (template-scopes.json, ScopeSnapshotTest).
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { beforeEach, describe, expect, it } from "vitest";
import { load } from "./helpers.js";

const CASES = JSON.parse(readFileSync(
    resolve(process.cwd(), "../catapult-common/src/test/resources/template/cases.json"), "utf8"));
const SCOPES = JSON.parse(readFileSync(resolve(process.cwd(), "src/test/resources/template-scopes.json"), "utf8"));

const NAME = /^(?:[A-Z][A-Z0-9_]*|@GUEST_STARS)$/;
const TITLE_CONDITIONS = "stream.title.conditions";
const DROPS = "drops";

let T;

beforeEach(async () => {
    await load("template-language");
    T = window.CatapultTemplate;
});

/** The values of a case: a name absent from its map unknown (null). */
function values(c) {
    return {
        value: name => (c.values && Object.hasOwn(c.values, name) ? c.values[name] : null),
        condition: name => (c.flags && Object.hasOwn(c.flags, name) ? c.flags[name] : null),
    };
}

/** `scope` without what needs an experiment not in `open`, as TemplateScope.forExperiments. */
function forExperiments(scope, open) {
    const offered = defs => defs.filter(def => def.experiment == null || open.includes(def.experiment));
    return { ...scope, variables: offered(scope.variables), conditions: offered(scope.conditions) };
}

/** As TemplateValidationTest.scope: experiments absent, every one open; the title as TemplateCatalog.title. */
function scope(id, experiments) {
    const base = SCOPES.find(s => s.id === id);
    if (!base) throw new Error(`No scope ${id} in template-scopes.json`);
    if (experiments == null) return base;
    if (id !== "title") return forExperiments(base, experiments);
    const conditions = experiments.includes(TITLE_CONDITIONS);
    const open = conditions ? experiments : experiments.filter(e => e !== DROPS);
    return { ...forExperiments(base, open), conditionsAllowed: conditions };
}

describe("the cases shared with the Java engine", () => {
    const renders = CASES.filter(c => c.render != null);
    const problems = CASES.filter(c => c.problems != null);

    it("has both kinds of case", () => {
        expect(renders.length).toBeGreaterThan(100);
        expect(problems.length).toBeGreaterThan(20);
    });

    it.each(renders.map(c => [c.name, c]))("renders: %s", (_, c) => {
        expect(T.parse(c.text, c.conditions === true).render(values(c))).toBe(c.render);
    });

    it.each(problems.map(c => [c.name, c]))("checks: %s", (_, c) => {
        expect(T.check(c.text, scope(c.scope, c.experiments))).toEqual(c.problems);
    });

    it("covers every problem code", () => {
        const codes = new Set(problems.flatMap(c => c.problems.map(p => p.code)));
        expect([...codes].sort()).toEqual(["BAD_CONDITION", "CONDITIONS_DISABLED", "TEXT_ORDERING", "UNCLOSED",
            "UNKNOWN_CONDITION", "UNKNOWN_VARIABLE"]);
    });
});

describe("catalogSnapshot_matchesJava", () => {
    it("holds the title and every event, each once", () => {
        const ids = SCOPES.map(s => s.id);
        expect(ids[0]).toBe("title");
        expect(new Set(ids).size).toBe(ids.length);
        expect(ids).toEqual(expect.arrayContaining(["event:match.ended", "event:kill.scored", "event:notification",
            "event:stream.started", "event:raid.received_from_member", "event:achievement.unlocked"]));
        for (const c of CASES.filter(c => c.scope)) expect(ids).toContain(c.scope);
    });

    it("has the scope shape and names the language reads", () => {
        for (const s of SCOPES) {
            expect(Object.keys(s).sort()).toEqual(["conditions", "conditionsAllowed", "id", "variables"]);
            expect(s.conditionsAllowed).toBe(true);
            for (const def of [...s.variables, ...s.conditions]) {
                expect(def.name).toMatch(NAME);
                expect(def.experiment === null || typeof def.experiment === "string").toBe(true);
            }
        }
    });

    it("gives the title the stream's names only, and every event the channel and the site too", () => {
        const names = s => s.variables.map(v => v.name);
        const title = SCOPES[0];
        expect(names(title)).toEqual(["GAME_NAME", "CATEGORY", "TITLE", "ORIGINAL_TITLE", "DROP_NAME", "DROP_END",
            "GUEST_STARS", "@GUEST_STARS"]);
        expect(title.conditions.map(c => c.name)).toEqual(["DROP_ENABLED", "HAS_GAME", "IS_CUSTOM", "IS_INCOMPLETE",
            "IS_NO_GAME", "HAS_TW", "IS_MATURE", "HAS_GUEST_STARS"]);
        for (const s of SCOPES.slice(1)) {
            expect(names(s)).toEqual(expect.arrayContaining([...names(title), "CHANNEL", "BASE_URL"]));
            expect(names(s).some(n => /[a-z]/.test(n))).toBe(false);
        }
        expect(names(SCOPES.find(s => s.id === "event:notification"))).toEqual(expect.arrayContaining([
            "NOTIFICATION_TITLE", "NOTIFICATION_BODY", "NOTIFICATION_URL", "NOTIFICATION_LABEL"]));
    });

    it("accepts every name of a scope in it", () => {
        for (const s of SCOPES) {
            const text = s.variables.map(v => `{{${v.name}}}`).join(" ")
                + s.conditions.map(c => ` {{${c.name} ? [[a]] : [[b]]}}`).join("");
            expect(T.check(text, s)).toEqual([]);
            expect(T.check("{{GAME}}", s)).toEqual([]);
        }
    });
});

describe("parse", () => {
    it("places its nodes in the text as typed", () => {
        const template = T.parse("Hi {{ GAME }} {{HAS_GAME ? [[a]] : [[b]]}}", true);

        expect(template.nodes.map(n => [n.type, n.start, n.length])).toEqual([
            ["text", 0, 3], ["variable", 3, 10], ["text", 13, 1], ["conditional", 14, 28]]);
        expect(template.nodes[1].name).toBe("GAME");
        expect(template.nodes[3].condition).toEqual({ type: "has", variable: "GAME" });
        expect(template.nodes[3].whenTrue[0].start).toBe(29);
        expect(template.text).toBe("Hi {{ GAME }} {{HAS_GAME ? [[a]] : [[b]]}}");
    });

    it("reads a condition into its tree", () => {
        const { condition } = T.parse("{{!A && HAS_B || C >= -1.5 && D == \"x\" && E != F ? [[a]] : [[b]]}}", true)
            .nodes[0];

        expect(condition).toEqual({
            type: "or",
            left: { type: "and", left: { type: "not", condition: { type: "named", name: "A" } },
                right: { type: "has", variable: "B" } },
            right: { type: "and",
                left: { type: "and",
                    left: { type: "compare", variable: "C", operator: ">=", operand: { kind: "number", value: "-1.5" } },
                    right: { type: "compare", variable: "D", operator: "==", operand: { kind: "text", value: "x" } } },
                right: { type: "compare", variable: "E", operator: "!=", operand: { kind: "variable", value: "F" } } },
        });
    });

    it("reads null as empty and never throws", () => {
        expect(T.parse(null, true).nodes).toEqual([]);
        expect(T.parse(undefined, false).render(values({}))).toBe("");
        expect(T.check(null, SCOPES[0])).toEqual([]);
        expect(T.literalLength(null)).toBe(0);
    });
});

describe("check without a scope", () => {
    it("reports only what no scope would accept", () => {
        expect(T.check("{{NOPE}} {{IS_LIVE ? [[a]] : [[b]]}}", null)).toEqual([]);
        expect(T.check("x {{HAS_GAME ? [[a]]}}", null)).toEqual([
            { code: "BAD_CONDITION", start: 2, length: 20, name: null }]);
        expect(T.check("{{R > \"a\" ? [[a]] : [[b]]}} {{GAME", undefined)).toEqual([
            { code: "TEXT_ORDERING", start: 2, length: 7, name: "R" },
            { code: "UNCLOSED", start: 28, length: 2, name: null }]);
    });
});

describe("literalLength", () => {
    const title = () => SCOPES[0];

    it("leaves the variables out and counts a condition by its longer branch", () => {
        expect(T.literalLength("{{GAME}} avec {{GUEST_STARS}}")).toBe(6);
        expect(T.literalLength("{{game}} ok")).toBe(11);
        expect(T.literalLength("🎮 {{TITLE}}")).toBe(2);
        expect(T.literalLength("{{HAS_GUEST_STARS ? [[avec {{GUEST_STARS}}]] : [[solo]]}} !")).toBe(7);
        expect(T.literalLength("{{HAS_GAME ? [[a]] : [[{{IS_MATURE ? [[bbb]] : [[]]}}]]}}")).toBe(3);
        expect(T.literalLength("{{{GAME}}}")).toBe(2);
        expect(T.literalLength("\\{{GAME}}")).toBe(8);
    });

    it("counts as typed what a scope doesn't know, as the title's limit does", () => {
        expect(T.literalLength("{{NOPE ? [[a]] : [[b]]}}", title())).toBe(24);
        expect(T.literalLength("{{NOPE ? [[a]] : [[b]]}}")).toBe(1);
        expect(T.literalLength("{{NOPE}} {{GAME}}", title())).toBe(9);
        expect(T.literalLength("{{HAS_GAME && !(GAME == \"x\") || HAS_CATEGORY ? [[ab]] : [[c]]}}", title())).toBe(2);
        expect(T.literalLength("{{GAME > NOPE ? [[ab]] : [[c]]}}", title())).toBe(32);
        expect(T.literalLength("{{!(HAS_NOPE) ? [[ab]] : [[c]]}}", title())).toBe(32);
    });
});

describe("union", () => {
    it("joins scopes as TemplateScope.union, conditions allowed only when every one allows them", () => {
        const a = { id: "a", variables: [{ name: "X", experiment: null }], conditions: [{ name: "C", experiment: null }],
            conditionsAllowed: true };
        const b = { id: "b", variables: [{ name: "X", experiment: "e" }, { name: "Y", experiment: null }],
            conditions: [], conditionsAllowed: false };

        expect(T.union(a)).toBe(a);
        expect(T.union(a, b, a)).toEqual({ id: "a+b", variables: [{ name: "X", experiment: null },
            { name: "Y", experiment: null }], conditions: [{ name: "C", experiment: null }], conditionsAllowed: false });
        expect(() => T.union()).toThrow();
    });
});

describe("highlight", () => {
    const parts = (text, scope) => T.highlight(text, scope).map(p => [p.text, p.kind, p.problem ?? null]);

    it("cuts a text into plain, variable and condition syntax parts", () => {
        expect(parts("Live {{GAME}} {{DROP_ENABLED ? [[[Drop]]] : [[]]}}!", SCOPES[0])).toEqual([
            ["Live ", "plain", null],
            ["{{GAME}}", "variable", null],
            [" ", "plain", null],
            ["{{DROP_ENABLED ? [[", "syntax", null],
            ["[Drop]", "plain", null],
            ["]] : [[", "syntax", null],
            ["]]}}", "syntax", null],
            ["!", "plain", null]]);
        expect(T.highlight("", SCOPES[0])).toEqual([]);
    });

    it("marks what the scope refuses with its problem", () => {
        expect(parts("a {{NOPE}} {{ GAME }} {{IS_LIVE ? [[{{CHANNEL}}]] : [[b]]}}", SCOPES[0])).toEqual([
            ["a ", "plain", null],
            ["{{NOPE}}", "variable", "UNKNOWN_VARIABLE"],
            [" ", "plain", null],
            ["{{ GAME }}", "variable", null],
            [" ", "plain", null],
            ["{{", "syntax", null],
            ["IS_LIVE", "syntax", "UNKNOWN_CONDITION"],
            [" ? [[", "syntax", null],
            ["{{CHANNEL}}", "variable", "UNKNOWN_VARIABLE"],
            ["]] : [[", "syntax", null],
            ["b", "plain", null],
            ["]]}}", "syntax", null]]);
    });

    it("marks a condition that doesn't read through, and braces never closed", () => {
        expect(parts("x {{HAS_GAME ? [[a]]}} {{GAME", SCOPES[0])).toEqual([
            ["x ", "plain", null],
            ["{{HAS_GAME ? [[a]]}}", "plain", "BAD_CONDITION"],
            [" ", "plain", null],
            ["{{", "plain", "UNCLOSED"],
            ["GAME", "plain", null]]);
    });

    it("keeps an escape as typed, plain", () => {
        expect(parts("\\{{NOPE}} {{GAME}}", SCOPES[0])).toEqual([
            ["\\{{NOPE}} ", "plain", null],
            ["{{GAME}}", "variable", null]]);
    });
});

describe("problem messages", () => {
    it("reads the field's label for the code, the name and position filled in", () => {
        const labels = { templateProblemUnknownVariable: "Variable inconnue {0} (position {1})",
            templateInvalid: "Texte invalide (position {1})" };

        expect(T.message({ code: "UNKNOWN_VARIABLE", start: 4, length: 8, name: "NOPE" }, labels))
            .toBe("Variable inconnue NOPE (position 5)");
        expect(T.message({ code: "UNCLOSED", start: 0, length: 2, name: null }, labels))
            .toBe("Texte invalide (position 1)");
        expect(T.message({ code: "UNCLOSED", start: 0, length: 2, name: null }, {})).toBe("UNCLOSED (1)");
        expect(T.message({ code: "UNKNOWN_CONDITION", start: 2, length: 7, name: "IS_LIVE" }, undefined))
            .toBe("UNKNOWN_CONDITION IS_LIVE (3)");
    });

    it("falls back on the page's labels (the body's), in its language", () => {
        document.body.dataset.templateProblemUnknownVariable = "Unknown variable {0} (position {1})";
        try {
            expect(T.message({ code: "UNKNOWN_VARIABLE", start: 0, length: 8, name: "NOPE" }, {}))
                .toBe("Unknown variable NOPE (position 1)");
            // the field's own label first
            expect(T.message({ code: "UNKNOWN_VARIABLE", start: 0, length: 8, name: "NOPE" },
                { templateProblemUnknownVariable: "Inconnue {0}" })).toBe("Inconnue NOPE");
        } finally {
            delete document.body.dataset.templateProblemUnknownVariable;
        }
    });
});

describe("scopeOf", () => {
    it("reads a field's data-template-scope, null when absent or unreadable", () => {
        const field = document.createElement("textarea");
        expect(T.scopeOf(field)).toBeNull();
        expect(T.scopeOf(null)).toBeNull();
        field.dataset.templateScope = "{not json";
        expect(T.scopeOf(field)).toBeNull();
        field.dataset.templateScope = JSON.stringify(SCOPES[0]);
        expect(T.scopeOf(field)).toEqual(SCOPES[0]);
    });
});

describe("adversarial texts", () => {
    // A member's own 32 KB text, written to cost the most, reads in about its length (TemplateTest's texts)
    const TEXTS = {
        "16k {{": "{{".repeat(16_384),
        "16k {{A ? [[": "{{A ? [[".repeat(4_096),
        "10k {{ then one }}": "{{".repeat(10_000) + "a".repeat(12_000) + "}}",
        "nested [[": "{{A ? [[ [[".repeat(2_978),
        "quotes": "{{A==\"".repeat(5_461),
        "brace runs": "{".repeat(16_000) + "?[[" + "}".repeat(16_000),
        "spaces": "{{ ".repeat(10_922),
        "unclosed names": "{{A ".repeat(8_192),
        "branches": "{{A ? [[x]] : [[".repeat(2_048),
    };

    it.each(Object.entries(TEXTS))("reads %s in near-linear time", (_, text) => {
        T.check(T.parse("{{A ? [[x]] : [[y]]}}", true).render(values({})), SCOPES[0]);
        // the best of three: a busy test worker slows a run down, never the three
        const best = (sample) => {
            let fastest = Infinity;
            for (let run = 0; run < 3; run++) {
                const start = performance.now();
                T.parse(sample, true).render(values({ flags: { A: true } }));
                T.check(sample, SCOPES[0]);
                T.highlight(sample, SCOPES[0]);
                T.literalLength(sample, SCOPES[0]);
                fastest = Math.min(fastest, performance.now() - start);
            }
            return fastest;
        };
        // a slow runner scales both sizes alike: four times the text costs about four times the time when
        // linear, sixteen when quadratic; the absolute bound only catches a runaway
        const quarter = best(text.slice(0, Math.floor(text.length / 4)));
        const full = best(text);
        expect(full).toBeLessThan(3000);
        expect(full).toBeLessThan(10 * Math.max(quarter, 5));
    });
});
