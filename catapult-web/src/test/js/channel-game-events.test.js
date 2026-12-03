/*
 * The "Events" panel of a game card: its rules read from the relay, a rule's label, the form's request, adding
 * (refusals translated) and deleting.
 */
import { beforeEach, describe, expect, it, vi } from "vitest";
import { flush, html, load, render, response } from "./helpers.js";

let fetchMock;
let postJson;
let showError;

const STATE = {
    rules: [
        { id: "r1", provider: "faceit", statKey: "elo", statName: "Elo", threshold: null, direction: null },
        { id: "r2", provider: "faceit", statKey: "elo", statName: "Elo", threshold: 2000, direction: "UP" },
    ],
    options: [
        { provider: "faceit", statKey: "elo", label: "Elo", numeric: true },
        { provider: "riot", statKey: "solo", label: "Classé solo/duo", numeric: false },
    ],
    limit: 10,
};

const LABELS = { labelEvery: "à chaque changement", labelUp: "≥ {0}", labelDown: "≤ {0}" };

function page() {
    html(`
        <div id="game-events-labels" hidden data-label-every="à chaque changement" data-label-up="≥ {0}"
             data-label-down="≤ {0}" data-label-empty="Aucune règle" data-label-add="Ajouter"
             data-label-delete="Supprimer" data-label-stat="Stat" data-label-threshold="Seuil"
             data-label-direction-up="monte" data-label-direction-down="descend" data-label-limit-reached="max"
             data-label-invalid="invalide" data-label-unavailable="indispo" data-label-hint="aide"></div>
        <mdui-collapse-item data-binding-id="b1">
            <div class="binding-events-panel">
                <mdui-button class="binding-events-open">Événements</mdui-button>
                <div class="binding-events-body hidden"></div>
            </div>
        </mdui-collapse-item>`);
    render();
}

const panel = () => document.querySelector(".binding-events-body");

beforeEach(async () => {
    showError = vi.fn();
    fetchMock = vi.fn(async () => response(200, STATE));
    globalThis.fetch = fetchMock;
    postJson = vi.fn(async () => response(201, STATE.rules[0]));
    await load("channel-game-events");
    window.CatapultChannel = { baseUrl: () => "/channel/me", showError, refresh: vi.fn() };
    window.CatapultCsrf = { postJson };
});

describe("ruleLabel", () => {
    it("names a followed stat and a threshold with its direction", () => {
        expect(CatapultGameEvents.ruleLabel(STATE.rules[0], LABELS)).toBe("Elo · à chaque changement");
        expect(CatapultGameEvents.ruleLabel(STATE.rules[1], LABELS)).toBe("Elo · ≥ 2000");
        expect(CatapultGameEvents.ruleLabel({ ...STATE.rules[1], direction: "DOWN" }, LABELS)).toBe("Elo · ≤ 2000");
    });
});

describe("buildRuleRequest", () => {
    function form(stat, threshold, direction) {
        html(`<form><select name="stat"><option value="${stat}" selected></option></select>
              <input name="threshold" value="${threshold}">
              <select name="direction"><option value="${direction}" selected></option></select></form>`);
        return document.querySelector("form");
    }

    it("sends no threshold nor direction when the threshold is empty", () => {
        expect(CatapultGameEvents.buildRuleRequest(form("faceit|elo", " ", "UP")))
            .toEqual({ provider: "faceit", statKey: "elo", threshold: null, direction: null });
    });

    it("sends the threshold as a number with its direction", () => {
        expect(CatapultGameEvents.buildRuleRequest(form("faceit|elo", "2000", "DOWN")))
            .toEqual({ provider: "faceit", statKey: "elo", threshold: 2000, direction: "DOWN" });
    });

    it("keeps a stat key holding a separator", () => {
        expect(CatapultGameEvents.buildRuleRequest(form("chess|lichess.rapid", "", "UP")).statKey)
            .toBe("lichess.rapid");
    });
});

describe("panel", () => {
    it("opens on demand and lists the card's rules", async () => {
        page();
        expect(fetchMock).not.toHaveBeenCalled();
        document.querySelector(".binding-events-open").click();
        await flush();

        expect(fetchMock.mock.calls[0][0]).toBe("/channel/me/bindings/b1/event-rules");
        expect(panel().classList.contains("hidden")).toBe(false);
        expect([...panel().querySelectorAll(".game-event-rule-label")].map(node => node.textContent))
            .toEqual(["Elo · à chaque changement", "Elo · ≥ 2000"]);
        expect(panel().querySelectorAll('select[name="stat"] option')).toHaveLength(2);
    });

    it("adds a rule and translates a refusal", async () => {
        page();
        document.querySelector(".binding-events-open").click();
        await flush();
        panel().querySelector(".game-event-add").click();
        await flush();
        expect(postJson).toHaveBeenCalledWith("/channel/me/bindings/b1/event-rules",
            { provider: "faceit", statKey: "elo", threshold: null, direction: null });

        postJson.mockResolvedValueOnce(response(409, { code: "limit_reached" }));
        panel().querySelector(".game-event-add").click();
        await flush();
        expect(showError).toHaveBeenCalledWith("max");
    });

    it("sends one request while the previous one runs", async () => {
        page();
        document.querySelector(".binding-events-open").click();
        await flush();
        let release;
        postJson.mockImplementationOnce(() => new Promise(resolve => { release = resolve; }));
        panel().querySelector(".game-event-add").click();
        panel().querySelector(".game-event-add").click();
        expect(postJson).toHaveBeenCalledTimes(1);
        release(response(201, STATE.rules[0]));
        await flush();
    });

    it("deletes a rule", async () => {
        page();
        document.querySelector(".binding-events-open").click();
        await flush();
        postJson.mockResolvedValueOnce(response(204));
        panel().querySelector(".game-event-delete").click();
        await flush();
        expect(postJson).toHaveBeenCalledWith("/channel/me/bindings/b1/event-rules/r1/delete", {});
    });

    it("says when the rules cannot be read", async () => {
        fetchMock.mockResolvedValueOnce(response(502));
        page();
        document.querySelector(".binding-events-open").click();
        await flush();
        expect(showError).toHaveBeenCalledWith("indispo");
    });
});
