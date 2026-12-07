/*
 * The "Events" panel of a game card: its rules read from the relay, a rule's label, the form's request, adding
 * (refusals translated) and deleting; where each line goes (a grid of lines by destinations, ticks saved at once,
 * "Customize" / "Back to default"); the settings' "Default events" card.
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

const WH1 = "11111111-1111-1111-1111-111111111111";
const WH2 = "22222222-2222-2222-2222-222222222222";

const line = (kind, extra = {}) => ({
    scope: "BINDING", kind, ruleId: null, label: null, available: true, customized: false,
    followsDefault: [], routes: [], twitchatActionEnabled: true, ...extra,
});

const ROUTES = {
    destinations: [
        { kind: "TWITCHAT", webhookId: null, name: "Twitchat", enabled: false },
        { kind: "WEBHOOK", webhookId: WH1, name: "Discord", enabled: true },
        { kind: "WEBHOOK", webhookId: WH2, name: "Overlay", enabled: false },
    ],
    lines: [
        line("MATCH_ENDED", { followsDefault: [{ kind: "WEBHOOK", webhookId: WH2 }] }),
        line("ACHIEVEMENTS", { available: false }),
        line("NOTABLE_STATS", { customized: true, routes: [{ kind: "WEBHOOK", webhookId: WH2 }] }),
        line("RULE", { ruleId: "r1", label: "elo", customized: true }),
        line("RULE", { ruleId: "r2", label: "Elo >= 2000", customized: true }),
    ],
};

const LABELS = { labelEvery: "à chaque changement", labelUp: "≥ {0}", labelDown: "≤ {0}" };

function page() {
    html(`
        <div id="game-events-labels" hidden data-label-every="à chaque changement" data-label-up="≥ {0}"
             data-label-down="≤ {0}" data-label-empty="Aucune règle" data-label-add="Ajouter"
             data-label-delete="Supprimer" data-label-stat="Stat" data-label-threshold="Seuil"
             data-label-direction-up="monte" data-label-direction-down="descend" data-label-limit-reached="max"
             data-label-invalid="invalide" data-label-unavailable="indispo" data-label-hint="aide"></div>
        <div data-game-event-route-labels hidden data-label-match-ended="Fin de partie"
             data-label-achievements="Succès" data-label-notable-stats="Stats" data-label-line-unavailable="aucun"
             data-label-all-games="Tous les jeux" data-label-incomplete="Jeu incomplet"
             data-label-follows="par défaut : {0}" data-label-follows-all-games="suit Tous : {0}"
             data-label-nothing="rien" data-label-customize="Personnaliser" data-label-reset="Revenir"
             data-label-twitchat-no-action="pas d'action" data-label-no-destination="Ajoutez un webhook"
             data-label-destination-disabled="désactivé" data-label-unavailable="indispo"
             data-label-group-live="En direct (GSI)" data-label-kill-scored="Kill"
             data-label-bomb-planted="Bombe posée"></div>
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
    fetchMock = vi.fn(async (url, init) => {
        if (init?.method === "PUT") return response(200, ROUTES);
        return response(200, url.includes("event-routes") ? ROUTES : STATE);
    });
    globalThis.fetch = fetchMock;
    postJson = vi.fn(async () => response(201, STATE.rules[0]));
    await load("channel-game-events");
    window.CatapultChannel = { baseUrl: () => "/channel/me", showError, refresh: vi.fn() };
    window.CatapultCsrf = { postJson, readCookie: () => "token" };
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
        expect(fetchMock.mock.calls[1][0]).toBe("/channel/me/bindings/b1/event-routes");
        expect(panel().classList.contains("hidden")).toBe(false);
        // Labelled from the rules (the stat's own name), not from the routes' raw "elo".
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

describe("destinations helpers", () => {
    it("matches a destination by kind and webhook, never by position", () => {
        expect(CatapultGameEvents.sameDestination({ kind: "WEBHOOK", webhookId: WH1 }, ROUTES.destinations[1])).toBe(true);
        expect(CatapultGameEvents.sameDestination({ kind: "WEBHOOK", webhookId: WH2 }, ROUTES.destinations[1])).toBe(false);
        expect(CatapultGameEvents.sameDestination({ kind: "TWITCHAT", webhookId: null }, ROUTES.destinations[0])).toBe(true);
    });

    it("shows Twitchat only while its widget is on or a line still sends to it", () => {
        expect(CatapultGameEvents.columns(ROUTES).map(d => d.name)).toEqual(["Discord", "Overlay"]);
        const routed = { ...ROUTES, lines: [line("RULE", { customized: true, routes: [{ kind: "TWITCHAT", webhookId: null }] })] };
        expect(CatapultGameEvents.columns(routed).map(d => d.name)).toEqual(["Twitchat", "Discord", "Overlay"]);
        const on = { ...ROUTES, destinations: [{ ...ROUTES.destinations[0], enabled: true }] };
        expect(CatapultGameEvents.columns(on).map(d => d.name)).toEqual(["Twitchat"]);
    });

    it("names what a line follows, the Incomplete game block following All games", () => {
        const text = { labelFollows: "par défaut : {0}", labelFollowsAllGames: "suit Tous : {0}", labelNothing: "rien" };
        const follows = [{ kind: "WEBHOOK", webhookId: WH2 }, { kind: "TWITCHAT", webhookId: null }];
        expect(CatapultGameEvents.followsText(line("MATCH_ENDED", { followsDefault: follows }), ROUTES.destinations, text))
            .toBe("par défaut : Overlay, Twitchat");
        expect(CatapultGameEvents.followsText(line("MATCH_ENDED", { scope: "INCOMPLETE" }), ROUTES.destinations, text))
            .toBe("suit Tous : rien");
    });

    it("customizes by ticking a followed destination, or tick then untick when the default sends nowhere", () => {
        const shown = CatapultGameEvents.columns(ROUTES);
        expect(CatapultGameEvents.customizeRequests(ROUTES.lines[0], shown)).toEqual([
            { scope: "BINDING", kind: "MATCH_ENDED", ruleId: null, destination: "WEBHOOK", webhookId: WH2, on: true },
        ]);
        expect(CatapultGameEvents.customizeRequests(line("ACHIEVEMENTS"), shown)).toEqual([
            { scope: "BINDING", kind: "ACHIEVEMENTS", ruleId: null, destination: "WEBHOOK", webhookId: WH1, on: true },
            { scope: "BINDING", kind: "ACHIEVEMENTS", ruleId: null, destination: "WEBHOOK", webhookId: WH1, on: false },
        ]);
    });
});

describe("card destinations grid", () => {
    async function opened() {
        page();
        document.querySelector(".binding-events-open").click();
        await flush();
    }
    const rows = () => [...panel().querySelectorAll("tr.game-event-line")];
    const puts = () => fetchMock.mock.calls.filter(([, init]) => init?.method === "PUT");

    it("draws one column per destination and each line's state", async () => {
        await opened();
        const heads = [...panel().querySelectorAll("th.game-event-destination")];
        expect(heads.map(h => h.firstChild.textContent)).toEqual(["Discord", "Overlay"]);
        expect(heads[1].classList.contains("disabled")).toBe(true);
        expect(heads[1].textContent).toContain("désactivé");

        const [match, achievements, stats, rule] = rows();
        expect(match.querySelector(".game-event-follows").textContent).toBe("par défaut : Overlay");
        expect(match.querySelector(".game-event-customize").textContent).toBe("Personnaliser");
        expect(achievements.querySelector(".game-event-unavailable").textContent).toBe("aucun");
        expect([...stats.querySelectorAll("input")].map(box => box.checked)).toEqual([false, true]);
        expect(stats.querySelector(".game-event-reset").textContent).toBe("Revenir");
        expect(rule.querySelectorAll("input")).toHaveLength(2);
        expect(rule.querySelector(".game-event-reset")).toBeNull();
        expect(rule.querySelector(".game-event-delete")).not.toBeNull();
    });

    it("saves a tick at once and draws the answer", async () => {
        await opened();
        const box = rows()[3].querySelector("input");
        box.checked = true;
        box.dispatchEvent(new Event("change"));
        await flush();

        const [url, init] = puts()[0];
        expect(url).toBe("/channel/me/bindings/b1/event-routes");
        expect(init.headers["X-XSRF-TOKEN"]).toBe("token");
        expect(JSON.parse(init.body)).toEqual(
            { scope: "BINDING", kind: "RULE", ruleId: "r1", destination: "WEBHOOK", webhookId: WH1, on: true });
    });

    it("customizes a line and puts it back on its default", async () => {
        await opened();
        rows()[0].querySelector(".game-event-customize").click();
        await flush();
        expect(JSON.parse(puts()[0][1].body)).toMatchObject({ kind: "MATCH_ENDED", webhookId: WH2, on: true });

        postJson.mockResolvedValueOnce(response(200, ROUTES));
        rows()[2].querySelector(".game-event-reset").click();
        await flush();
        expect(postJson).toHaveBeenCalledWith("/channel/me/bindings/b1/event-routes/reset",
            { scope: "BINDING", kind: "NOTABLE_STATS" });
    });

    it("warns when Twitchat is ticked but no Twitchat action is on for the type", async () => {
        const twitchat = {
            ...ROUTES,
            destinations: [{ ...ROUTES.destinations[0], enabled: true }],
            lines: [line("RULE", { ruleId: "r1", customized: true, twitchatActionEnabled: false,
                routes: [{ kind: "TWITCHAT", webhookId: null }] })],
        };
        fetchMock.mockImplementation(async url => response(200, url.includes("event-routes") ? twitchat : STATE));
        await opened();
        const warning = panel().querySelector(".game-event-twitchat-warning");
        expect(warning.title).toBe("pas d'action");
        expect(warning.getAttribute("href")).toBe("#integrations");
    });

    it("links to the settings when there is nowhere to send", async () => {
        const none = { destinations: [ROUTES.destinations[0]], lines: ROUTES.lines };
        fetchMock.mockImplementation(async url => response(200, url.includes("event-routes") ? none : STATE));
        await opened();
        expect(panel().querySelector(".game-event-no-destination").textContent).toBe("Ajoutez un webhook");
        // The rules stay listed (to delete one), the fixed lines have nothing to show.
        expect(rows().map(row => row.dataset.kind)).toEqual(["RULE", "RULE"]);
    });

    it("draws what was saved when a later tick of Customize is refused", async () => {
        const empty = { ...ROUTES, lines: [line("ACHIEVEMENTS")] };
        const customized = { ...ROUTES, lines: [line("ACHIEVEMENTS", { customized: true,
            routes: [{ kind: "WEBHOOK", webhookId: WH1 }] })] };
        let puts = 0;
        fetchMock.mockImplementation(async (url, init) => {
            if (init?.method === "PUT") return ++puts === 1 ? response(200, customized) : response(502);
            return response(200, url.includes("event-routes") ? empty : STATE);
        });
        await opened();
        rows()[0].querySelector(".game-event-customize").click();
        await flush();

        expect(puts).toBe(2);
        expect(showError).toHaveBeenCalledWith("indispo");
        // The server's line is customized and ticked: the screen says so, not "follows the default".
        expect(rows()[0].querySelector(".game-event-follows")).toBeNull();
        expect([...rows()[0].querySelectorAll("input")].map(box => box.checked)).toEqual([true, false]);
    });

    it("names a rule's box by its provider, its label and the destination", async () => {
        await opened();
        expect(rows()[3].querySelector("input").getAttribute("aria-label"))
            .toBe("FACEIT · Elo · à chaque changement · Discord");
    });

    it("does not delete a rule while a tick is being saved", async () => {
        await opened();
        let release;
        fetchMock.mockImplementationOnce(() => new Promise(resolve => { release = resolve; }));
        const box = rows()[3].querySelector("input");
        box.checked = true;
        box.dispatchEvent(new Event("change"));
        rows()[3].querySelector(".game-event-delete").click();
        await flush();
        expect(postJson).not.toHaveBeenCalled();
        release(response(200, ROUTES));
        await flush();
    });

    it("draws the previous state back when a tick is refused", async () => {
        await opened();
        fetchMock.mockImplementation(async (url, init) => init?.method === "PUT" ? response(404, { code: "not_found" })
            : response(200, url.includes("event-routes") ? ROUTES : STATE));
        const box = rows()[2].querySelector("input");
        box.checked = true;
        box.dispatchEvent(new Event("change"));
        await flush();
        expect(showError).toHaveBeenCalledWith("indispo");
        expect(rows()[2].querySelector("input").checked).toBe(false);
    });
});

describe("live lines", () => {
    const LIVE_ROUTES = {
        destinations: ROUTES.destinations,
        lines: [
            line("MATCH_ENDED", { customized: true }),
            line("KILL_SCORED", { group: "live", customized: true }),
            line("BOMB_PLANTED", { group: "live", customized: true }),
            line("RULE", { ruleId: "r1", label: "elo", customized: true }),
        ],
    };

    async function opened() {
        fetchMock.mockImplementation(async url => response(200, url.includes("event-routes") ? LIVE_ROUTES : STATE));
        page();
        document.querySelector(".binding-events-open").click();
        await flush();
    }

    it("rendersTheLiveSubheadingOnce", async () => {
        await opened();
        const headings = [...panel().querySelectorAll("tr.game-event-group")];
        expect(headings.map(row => row.textContent)).toEqual(["En direct (GSI)"]);
        const order = [...panel().querySelectorAll("tbody tr")].map(row => row.dataset.kind ?? "group");
        expect(order).toEqual(["MATCH_ENDED", "group", "KILL_SCORED", "BOMB_PLANTED", "RULE"]);
    });

    it("liveLineUsesItsLabel", async () => {
        await opened();
        const kill = panel().querySelector('tr[data-kind="KILL_SCORED"] .game-event-line-label');
        const bomb = panel().querySelector('tr[data-kind="BOMB_PLANTED"] .game-event-line-label');
        expect(kill.textContent).toBe("Kill");
        expect(bomb.textContent).toBe("Bombe posée");
    });
});

describe("default events card", () => {
    const DEFAULTS = {
        destinations: ROUTES.destinations,
        lines: [
            line("MATCH_ENDED", { scope: "ALL_GAMES", routes: [{ kind: "WEBHOOK", webhookId: WH1 }] }),
            line("ACHIEVEMENTS", { scope: "ALL_GAMES" }),
            line("MATCH_ENDED", { scope: "INCOMPLETE", followsDefault: [{ kind: "WEBHOOK", webhookId: WH1 }] }),
            line("ACHIEVEMENTS", { scope: "INCOMPLETE", customized: true }),
        ],
    };

    it("draws the All games and Incomplete game blocks and saves to the defaults", async () => {
        fetchMock.mockImplementation(async () => response(200, DEFAULTS));
        html(`<div data-game-event-route-labels hidden data-label-match-ended="Fin de partie"
                   data-label-all-games="Tous les jeux" data-label-incomplete="Jeu incomplet"
                   data-label-follows-all-games="suit Tous : {0}" data-label-customize="Personnaliser"
                   data-label-reset="Revenir"></div>
              <div class="game-event-routes" data-game-events-defaults></div>`);
        render();
        await flush();
        const card = document.querySelector("[data-game-events-defaults]");

        expect(fetchMock.mock.calls[0][0]).toBe("/channel/me/event-routes/defaults");
        expect([...card.querySelectorAll("tr.game-event-block")].map(row => row.textContent))
            .toEqual(["Tous les jeux", "Jeu incomplet"]);
        const lines = [...card.querySelectorAll("tr.game-event-line")];
        // All games has no default above it: its boxes, never "Back to default".
        expect([...lines[0].querySelectorAll("input")].map(box => box.checked)).toEqual([true, false]);
        expect(lines[0].querySelector(".game-event-reset")).toBeNull();
        expect(lines[2].querySelector(".game-event-follows").textContent).toBe("suit Tous : Discord");
        expect(lines[3].querySelector(".game-event-reset")).not.toBeNull();

        lines[1].querySelector("input").checked = true;
        lines[1].querySelector("input").dispatchEvent(new Event("change"));
        await flush();
        const [url, init] = fetchMock.mock.calls.find(([, i]) => i?.method === "PUT");
        expect(url).toBe("/channel/me/event-routes/defaults");
        expect(JSON.parse(init.body)).toMatchObject({ scope: "ALL_GAMES", kind: "ACHIEVEMENTS", webhookId: WH1, on: true });

        postJson.mockResolvedValueOnce(response(200, DEFAULTS));
        card.querySelectorAll("tr.game-event-line")[3].querySelector(".game-event-reset").click();
        await flush();
        expect(postJson).toHaveBeenCalledWith("/channel/me/event-routes/defaults/reset",
            { scope: "INCOMPLETE", kind: "ACHIEVEMENTS" });
    });
});

describe("live events (GSI) block", () => {
    const GSI_LABELS = `data-label-gsi-title="Événements en direct (GSI)" data-label-gsi-step-download="1. Télécharge le fichier"
        data-label-gsi-step-folder="2. Mets-le dans {0}" data-label-gsi-step-restart="3. Relance le jeu"
        data-label-gsi-dota-hint="Ajoute -gamestateintegration" data-label-gsi-download="Télécharger le fichier"
        data-label-gsi-regenerate="Régénérer le jeton" data-label-gsi-regenerate-confirm="L'ancien fichier cessera de marcher."
        data-label-gsi-confirm="Régénérer" data-label-gsi-cancel="Annuler"
        data-label-gsi-nothing="Rien reçu pour l'instant" data-label-gsi-ago="Reçu il y a {0}"`;

    let setup;

    function gsiPage() {
        html(`
            <div data-game-event-route-labels hidden ${GSI_LABELS} data-label-unavailable="indispo"></div>
            <mdui-collapse-item data-binding-id="b1">
                <div class="binding-events-panel">
                    <mdui-button class="binding-events-open">Événements</mdui-button>
                    <div class="binding-events-body hidden"></div>
                </div>
            </mdui-collapse-item>`);
        render();
    }

    function serve(gsiGame) {
        setup = { tokenExists: false, games: { cs2: { lastReceivedAt: null }, dota2: { lastReceivedAt: null } } };
        fetchMock.mockImplementation(async url => {
            if (url.endsWith("/gsi")) return response(200, setup);
            if (url.includes("event-routes")) {
                return response(200, { ...ROUTES, lines: ROUTES.lines.filter(l => l.kind !== "RULE"), gsiGame });
            }
            return response(200, { ...STATE, rules: [] });
        });
    }

    const status = () => panel().querySelector(".game-event-gsi-status")?.textContent;
    const toggle = async () => {
        document.querySelector(".binding-events-open").click();
        await flush();
    };

    it("showsNothingReceivedThenAgo", async () => {
        serve("cs2");
        gsiPage();
        await toggle();

        expect(panel().querySelector(".game-event-gsi-title").textContent).toBe("Événements en direct (GSI)");
        expect(status()).toBe("Rien reçu pour l'instant");

        setup.games.cs2.lastReceivedAt = new Date(Date.now() - 12000).toISOString();
        await toggle();
        await toggle();
        expect(status()).toMatch(/^Reçu il y a (1[2-9]|2\d) s$/);
    });

    it("says how long ago in seconds, minutes and hours", () => {
        const now = Date.parse("2026-12-07T10:00:00Z");
        const labels = { labelGsiNothing: "rien", labelGsiAgo: "il y a {0}" };
        expect(CatapultGameEvents.gsiStatusText(null, labels, now)).toBe("rien");
        expect(CatapultGameEvents.gsiStatusText("2026-12-07T09:59:48Z", labels, now)).toBe("il y a 12 s");
        expect(CatapultGameEvents.gsiStatusText("2026-12-07T09:57:00Z", labels, now)).toBe("il y a 3 min");
        expect(CatapultGameEvents.gsiStatusText("2026-12-07T08:00:00Z", labels, now)).toBe("il y a 2 h");
    });

    it("shows the steps and the download of a cs2 card, without the Dota 2 hint", async () => {
        serve("cs2");
        gsiPage();
        await toggle();

        const steps = [...panel().querySelectorAll(".game-event-gsi-steps li")].map(li => li.textContent);
        expect(steps).toEqual(["1. Télécharge le fichier", "2. Mets-le dans game/csgo/cfg/", "3. Relance le jeu"]);
        expect(panel().querySelector(".game-event-gsi-steps code").textContent).toBe("game/csgo/cfg/");
        expect(panel().querySelector(".game-event-gsi-download").getAttribute("href"))
            .toBe("/channel/me/gsi/cs2.cfg");
        expect(panel().textContent).not.toContain("-gamestateintegration");
    });

    it("gives a Dota 2 card its folder and its launch option hint", async () => {
        serve("dota2");
        gsiPage();
        await toggle();

        expect(panel().querySelector(".game-event-gsi-steps code").textContent)
            .toBe("game/dota/cfg/gamestate_integration/");
        expect(panel().textContent).toContain("Ajoute -gamestateintegration");
        expect(panel().querySelector(".game-event-gsi-download").getAttribute("href"))
            .toBe("/channel/me/gsi/dota2.cfg");
    });

    it("shows nothing for a card whose game does not report live", async () => {
        serve(null);
        gsiPage();
        await toggle();

        expect(panel().querySelector(".game-event-gsi")).toBeNull();
        expect(fetchMock.mock.calls.some(([url]) => url.endsWith("/gsi"))).toBe(false);
    });

    it("regenerates the token only after the warning is confirmed", async () => {
        serve("cs2");
        postJson.mockResolvedValue(response(204));
        gsiPage();
        await toggle();

        const confirm = panel().querySelector(".game-event-gsi-confirm");
        expect(confirm.classList.contains("hidden")).toBe(true);
        panel().querySelector(".game-event-gsi-regenerate").click();
        expect(confirm.classList.contains("hidden")).toBe(false);
        expect(confirm.textContent).toContain("L'ancien fichier cessera de marcher.");
        expect(postJson).not.toHaveBeenCalled();

        panel().querySelector(".game-event-gsi-confirm-cancel").click();
        expect(confirm.classList.contains("hidden")).toBe(true);
        expect(postJson).not.toHaveBeenCalled();

        panel().querySelector(".game-event-gsi-regenerate").click();
        panel().querySelector(".game-event-gsi-confirm-ok").click();
        await flush();
        expect(postJson).toHaveBeenCalledWith("/channel/me/gsi/token", {});
        expect(showError).not.toHaveBeenCalled();
    });
});
