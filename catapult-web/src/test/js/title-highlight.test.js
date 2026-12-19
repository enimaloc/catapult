/*
 * title-highlight.js: the stream title fields' text, colored as the template language reads it against the field's
 * scope by a copy of the text laid over the input, its problems as the field's error.
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { beforeAll, beforeEach, describe, expect, it } from "vitest";
import { flush, html, load } from "./helpers.js";

// A stand-in for mdui's text field: an input in an open shadow root, its value an accessor of the class.
beforeAll(() => {
    if (customElements.get("mdui-text-field")) return;
    customElements.define("mdui-text-field", class extends HTMLElement {
        constructor() {
            super();
            this.attachShadow({ mode: "open" }).innerHTML = "<input>";
            this.updateComplete = Promise.resolve(true);
        }
        get value() { return this.shadowRoot.querySelector("input").value; }
        set value(value) { this.shadowRoot.querySelector("input").value = value; }
        setCustomValidity(message) { this.customValidity = message; }
        reportValidity() { return !this.customValidity; }
    });
});

beforeEach(async () => {
    html("");
    await load("template-language", "title-highlight");
});

// The member's title as the Java side writes it, and one without the drops nor conditions
const TITLE = JSON.parse(readFileSync(resolve(process.cwd(), "src/test/resources/template-scopes.json"), "utf8"))
    .find(scope => scope.id === "title");
const CLOSED = { ...TITLE, variables: TITLE.variables.filter(v => v.experiment !== "drops"),
    conditions: TITLE.conditions.filter(c => c.experiment !== "drops"), conditionsAllowed: false };

const mirror = field => field.shadowRoot.querySelector(".title-highlight");
const variables = field => [...mirror(field).querySelectorAll(".template-highlight-variable:not(.template-highlight-problem)")]
    .map(v => v.textContent);
const problems = field => [...mirror(field).querySelectorAll(".template-highlight-problem")]
    .map(p => [p.textContent, p.dataset.problem]);

async function field(value, highlighted = true, scope = TITLE) {
    const el = document.createElement("mdui-text-field");
    if (highlighted) el.setAttribute("data-title-highlight", "");
    if (scope) el.dataset.templateScope = JSON.stringify(scope);
    el.value = value;
    document.body.append(el);
    await flush();
    await flush();
    return el;
}

describe("the field's counter", () => {
    it("shows the text's own length out of 140", async () => {
        const el = await field("{{GAME}} avec {{GUEST_STARS}}");
        expect(el.suffix).toBe("6/140");
    });

    it("counts as typed what the member's title doesn't know, as catapult-api does", async () => {
        expect((await field("{{NOPE ? [[a]] : [[b]]}} {{GAME}}")).suffix).toBe("25/140");
        expect((await field("{{NOPE ? [[a]] : [[b]]}}", true, null)).suffix).toBe("1/140");
    });

    it("marks the field invalid past 140, its variables left out", async () => {
        const el = await field("{{GAME}}".repeat(30) + "x".repeat(140));
        el.dataset.titleTooLong = "Trop long";
        el.value = "x".repeat(141);
        await flush();
        expect(el.suffix).toBe("141/140");
        expect(el.customValidity).toBe("Trop long");
        el.value = "x".repeat(140) + "{{GAME}}";
        await flush();
        expect(el.customValidity).toBe("");
    });
});

describe("the field's copy", () => {
    it("lays the text over the input, only its variables colored, once in place", async () => {
        const el = await field("Live {{GAME}} {{game}}");
        expect(mirror(el).querySelector(".template-highlight-variable").style.color)
            .toBe("rgb(var(--mdui-color-primary))");

        expect(mirror(el).textContent).toBe("Live {{GAME}} {{game}}");
        expect(variables(el)).toEqual(["{{GAME}}"]);
        expect(mirror(el).getAttribute("aria-hidden")).toBe("true");
        expect(mirror(el).style.pointerEvents).toBe("none");
        expect(el.classList.contains("title-highlighted")).toBe(true);
    });

    it("colors a ternary's syntax apart from its variables", async () => {
        const el = await field("{{DROP_ENABLED ? [[[Drop]]] : [[]]}} {{GAME}}");

        expect(mirror(el).textContent).toBe("{{DROP_ENABLED ? [[[Drop]]] : [[]]}} {{GAME}}");
        expect([...mirror(el).querySelectorAll(".template-highlight-syntax")].map(s => s.textContent))
            .toEqual(["{{DROP_ENABLED ? [[", "]] : [[", "]]}}"]);
        expect(variables(el)).toEqual(["{{GAME}}"]);
    });

    it("follows the typing and a value set by a script", async () => {
        const el = await field("");

        el.shadowRoot.querySelector("input").value = "{{TITLE}} now";
        el.dispatchEvent(new Event("input"));
        expect(variables(el)).toEqual(["{{TITLE}}"]);

        el.value = "Back to {{ORIGINAL_TITLE}}";
        await flush();
        expect(mirror(el).textContent).toBe("Back to {{ORIGINAL_TITLE}}");
        expect(variables(el)).toEqual(["{{ORIGINAL_TITLE}}"]);
        expect(el.value).toBe("Back to {{ORIGINAL_TITLE}}");
    });

    it("dims the copy of a disabled field", async () => {
        const el = await field("{{GAME}}");

        el.disabled = true;
        el.setAttribute("disabled", "");
        await flush();

        expect(mirror(el).style.opacity).toBe("0.38");
    });

    it("marks what the member's title refuses, its first problem as the field's error", async () => {
        const el = await field("{{DROP_NAME}} {{ GAME }} {{HAS_GAME ? [[a]] : [[b]]}}", true, CLOSED);
        el.dataset.templateProblemUnknownVariable = "Variable inconnue {0} (position {1})";
        el.value = el.value;
        await flush();

        expect(problems(el)).toEqual([["{{DROP_NAME}}", "UNKNOWN_VARIABLE"],
            ["{{HAS_GAME ? [[", "CONDITIONS_DISABLED"], ["a", "CONDITIONS_DISABLED"],
            ["]] : [[", "CONDITIONS_DISABLED"], ["b", "CONDITIONS_DISABLED"], ["]]}}", "CONDITIONS_DISABLED"]]);
        expect(variables(el)).toEqual(["{{ GAME }}"]);
        expect(el.customValidity).toBe("Variable inconnue DROP_NAME (position 1)");
        expect(mirror(el).querySelector(".template-highlight-problem").style.color)
            .toBe("rgb(var(--mdui-color-error))");

        el.value = "{{GAME}} {{GAME";
        await flush();
        expect(problems(el)).toEqual([["{{", "UNCLOSED"]]);
        expect(el.customValidity).toBe("UNCLOSED (10)");

        el.value = "{{GAME}}";
        await flush();
        expect(problems(el)).toEqual([]);
        expect(el.customValidity).toBe("");
    });

    it("refuses only what no scope accepts on a field without its scope", async () => {
        const el = await field("{{NOPE}} {{HAS_GAME ? [[a]]}}", true, null);

        expect(problems(el)).toEqual([["{{HAS_GAME ? [[a]]}}", "BAD_CONDITION"]]);
        expect(variables(el)).toEqual(["{{NOPE}}"]);
        expect(el.customValidity).toBe("BAD_CONDITION (10)");
    });

    it("leaves the other text fields alone", async () => {
        const el = await field("{{GAME}}", false);

        expect(mirror(el)).toBeNull();
        expect(el.classList.contains("title-highlighted")).toBe(false);
    });
});
