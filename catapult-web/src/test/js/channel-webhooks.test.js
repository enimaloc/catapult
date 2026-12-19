/*
 * The webhooks card of the Integrations tab: the list read from the relay, the form (every event or a few, a
 * Discord message only for Discord, an empty URL keeping the saved one on an edit), the secret shown once after a
 * creation, the refusals translated, a test and the latest deliveries.
 */
import { beforeEach, describe, expect, it, vi } from "vitest";
import { flush, html, load, render, response } from "./helpers.js";

let fetchMock;
let postJson;
let showError;

const STATE = {
    webhooks: [{ id: "w1", name: "Discord", urlHost: "discord.com", format: "DISCORD", events: ["*"], enabled: true,
        consecutiveFailures: 0 }],
    limit: 2, premiumUi: true,
    eventTypes: ["stream.started", "bot.enabled"],
};

function page() {
    html(`
        <mdui-card id="channel-webhooks" data-label-limit-reached="limit" data-label-url-invalid="badurl"
                   data-label-invalid="invalid" data-label-unavailable="down" data-label-disabled-failures="dead"
                   data-label-enabled="on" data-label-disabled="off" data-label-delete-confirm="sure?"
                   data-label-test-sent="sent" data-label-copied="copied" data-label-status-succeeded="OK"
                   data-label-status-failed="Échec" data-label-status-pending="pending"
                   data-label-status-cancelled="cancelled" data-label-status-sending="sending"
                   data-label-url-kept="kept {0}" data-label-all-events="Tout" data-label-test="Tester"
                   data-label-edit="Modifier" data-label-delete="Supprimer" data-label-history="Historique"
                   data-label-no-delivery="none" data-label-too-many="slow"
                   data-label-in-use="Utilisé par {0}. Retirez-le de ces cartes d'abord." data-label-and="et"
                   data-label-scope-all-games="Événements par défaut — Tous les jeux"
                   data-label-scope-incomplete="Événements par défaut — Jeu incomplet"
                   data-label-line-match-ended="Fin de partie" data-label-line-achievements="Succès débloqués"
                   data-label-line-notable-stats="Stats marquantes">
            <span id="webhooks-count" class="hidden"></span>
            <div id="webhooks-list"></div>
            <mdui-button id="webhook-add"></mdui-button>
            <form id="webhook-form" class="hidden">
                <input name="name">
                <input name="url">
                <select name="format"><option value="GENERIC">G</option><option value="DISCORD">D</option></select>
                <label><input type="checkbox" name="enabled" checked></label>
                <label><input type="checkbox" name="all-events" checked></label>
                <label><input type="checkbox" name="event" value="stream.started"> <span>Début du stream</span></label>
                <label><input type="checkbox" name="event" value="bot.enabled"> <span>Catapult activé</span></label>
                <div class="webhook-discord-only"><label><span>Message</span><textarea name="discordContent"
                    data-template-scope='{"id":"event:stream.started","variables":[{"name":"GAME_NAME","experiment":null}],"conditions":[{"name":"HAS_GAME","experiment":null}],"conditionsAllowed":true}'
                    data-template-problem-unknown-variable="Variable inconnue {0}"></textarea></label></div>
                <mdui-button id="webhook-save"></mdui-button>
                <mdui-button id="webhook-cancel"></mdui-button>
            </form>
            <div id="webhook-secret" class="hidden"><code class="webhook-secret-value"></code>
                <mdui-button id="webhook-secret-copy"></mdui-button></div>
            <div id="webhook-deliveries" class="hidden"></div>
        </mdui-card>`);
    render();
}

beforeEach(async () => {
    showError = vi.fn();
    fetchMock = vi.fn(async () => response(200, STATE));
    globalThis.fetch = fetchMock;
    postJson = vi.fn(async () => response(204));
    await load("template-language", "channel-webhooks");
    window.CatapultChannel = { baseUrl: () => "/channel/me", showError, refresh: vi.fn() };
    window.CatapultCsrf = { postJson };
});

const form = () => document.getElementById("webhook-form");

describe("buildRequest", () => {
    it("sends every event as a star", () => {
        page();
        form().elements.name.value = "Mon serveur";
        form().elements.url.value = "https://x.test/h";
        expect(CatapultWebhooks.buildRequest(form(), false)).toEqual({
            name: "Mon serveur", url: "https://x.test/h", format: "GENERIC", events: ["*"], discordContent: null,
            enabled: true,
        });
    });

    it("lists the picked events, keeps the URL on an empty edit and drops the message outside Discord", () => {
        page();
        form().elements["all-events"].checked = false;
        form().querySelector('input[value="bot.enabled"]').checked = true;
        form().elements.name.value = "a";
        form().elements.discordContent.value = "hello";
        const request = CatapultWebhooks.buildRequest(form(), true);
        expect(request.events).toEqual(["bot.enabled"]);
        expect(request.url).toBeNull();
        expect(request.discordContent).toBeNull();
    });

    it("keeps the Discord message for Discord", () => {
        page();
        form().elements.format.value = "DISCORD";
        form().elements.discordContent.value = "On passe sur {{GAME_NAME}}";
        expect(CatapultWebhooks.buildRequest(form(), false).discordContent).toBe("On passe sur {{GAME_NAME}}");
    });
});

describe("enabling", () => {
    it("sends the switch's state", () => {
        page();
        form().elements.name.value = "a";
        form().elements.enabled.checked = false;
        expect(CatapultWebhooks.buildRequest(form(), true).enabled).toBe(false);
    });

    it("opens a disabled webhook with the switch off, so that it can be turned back on", async () => {
        fetchMock.mockResolvedValueOnce(response(200, { ...STATE, webhooks: [{ ...STATE.webhooks[0], enabled: false,
            disabledReason: "FAILURES" }] }));
        page();
        await flush();

        document.querySelector(".webhook-edit").click();
        expect(form().elements.enabled.checked).toBe(false);
        form().elements.enabled.checked = true;
        document.getElementById("webhook-save").click();
        await flush();

        expect(postJson).toHaveBeenCalledWith("/channel/me/webhooks/w1", expect.objectContaining({ enabled: true }));
    });
});

describe("deliveryLabel", () => {
    it("names the status with the code", () => {
        const labels = { statusFailed: "Échec", statusSucceeded: "OK" };
        expect(CatapultWebhooks.deliveryLabel({ status: "FAILED", statusCode: 500 }, labels)).toBe("Échec (500)");
        expect(CatapultWebhooks.deliveryLabel({ status: "SUCCEEDED", statusCode: 204 }, labels)).toBe("OK (204)");
        expect(CatapultWebhooks.deliveryLabel({ status: "FAILED", error: "blocked address" }, labels))
            .toBe("Échec (blocked address)");
    });
});

describe("channel-webhooks", () => {
    it("lists the webhooks with the count against the limit", async () => {
        page();
        await flush();

        expect(fetchMock).toHaveBeenCalledWith("/channel/me/webhooks", expect.anything());
        expect(document.querySelector("#webhooks-list .webhook-row .webhook-name").textContent).toBe("Discord");
        expect(document.querySelector("#webhooks-list .webhook-host").textContent).toBe("discord.com");
        const count = document.getElementById("webhooks-count");
        expect(count.textContent).toBe("1/2");
        expect(count.classList.contains("hidden")).toBe(false);
    });

    it("shows the secret once after a creation", async () => {
        page();
        await flush();
        postJson.mockResolvedValueOnce(response(201, { webhook: { ...STATE.webhooks[0], id: "w2" }, secret: "whsec_abc" }));

        document.getElementById("webhook-add").click();
        form().elements.name.value = "Serveur";
        form().elements.url.value = "https://x.test/h";
        document.getElementById("webhook-save").click();
        await flush();

        expect(postJson).toHaveBeenCalledWith("/channel/me/webhooks", expect.objectContaining({ name: "Serveur" }));
        expect(document.querySelector(".webhook-secret-value").textContent).toBe("whsec_abc");
        expect(document.getElementById("webhook-secret").classList.contains("hidden")).toBe(false);
    });

    it("translates the refusals", async () => {
        page();
        await flush();
        postJson.mockResolvedValueOnce(response(409, { code: "limit_reached" }));
        document.getElementById("webhook-add").click();
        form().elements.name.value = "x";
        form().elements.url.value = "https://x.test/h";
        document.getElementById("webhook-save").click();
        await flush();
        expect(showError).toHaveBeenCalledWith("limit");

        postJson.mockResolvedValueOnce(response(400, { code: "webhook_url_invalid" }));
        document.getElementById("webhook-save").click();
        await flush();
        expect(showError).toHaveBeenCalledWith("badurl");
    });

    it("tells each problem of a message refused for its template", async () => {
        page();
        await flush();
        postJson.mockResolvedValueOnce(response(400, { code: "template_invalid",
            messages: ["Variable inconnue NOPE (position 1)", "Jamais fermé (position 9)"] }));
        document.getElementById("webhook-add").click();
        form().elements.name.value = "x";
        form().elements.url.value = "https://x.test/h";
        document.getElementById("webhook-save").click();
        await flush();
        expect(showError).toHaveBeenCalledWith("Variable inconnue NOPE (position 1)\nJamais fermé (position 9)");
    });

    it("asks before deleting", async () => {
        page();
        await flush();
        const remove = document.querySelector(".webhook-delete");

        remove.click();
        expect(postJson).not.toHaveBeenCalled();
        expect(remove.textContent).toBe("sure?");
        remove.click();
        await flush();
        expect(postJson).toHaveBeenCalledWith("/channel/me/webhooks/w1/delete", {});
    });

    it("tells where a webhook is used when deleting it is refused", async () => {
        page();
        await flush();
        postJson.mockResolvedValueOnce(response(409, { code: "webhook_in_use", usages: [
            { scope: "BINDING", bindingId: "b1", gameName: "League of Legends", line: "MATCH_ENDED" },
            { scope: "ALL_GAMES", line: "ACHIEVEMENTS" }] }));
        const remove = document.querySelector(".webhook-delete");

        remove.click();
        remove.click();
        await flush();

        expect(showError).toHaveBeenCalledWith("Utilisé par League of Legends (Fin de partie) et "
            + "Événements par défaut — Tous les jeux (Succès débloqués). Retirez-le de ces cartes d'abord.");
    });

    it("names a rule by its label and an incomplete game by its block", () => {
        page();
        const labels = document.getElementById("channel-webhooks").dataset;
        expect(CatapultWebhooks.usageMessage([
            { scope: "BINDING", gameName: "Dota 2", line: "RULE", ruleLabel: "Kills > 10" },
            { scope: "INCOMPLETE", line: "NOTABLE_STATS" },
            { scope: "ALL_GAMES", line: "MATCH_ENDED" }], labels))
            .toBe("Utilisé par Dota 2 (Kills > 10), Événements par défaut — Jeu incomplet (Stats marquantes) et "
                + "Événements par défaut — Tous les jeux (Fin de partie). Retirez-le de ces cartes d'abord.");
    });

    it("names the test events as the form does", async () => {
        page();
        await flush();

        const options = [...document.querySelectorAll(".webhook-test-event option")];
        expect(options.map(o => o.textContent)).toEqual(["Début du stream", "Catapult activé"]);
        expect(options.map(o => o.value)).toEqual(["stream.started", "bot.enabled"]);
    });

    it("sends a test of the picked event", async () => {
        page();
        await flush();
        document.querySelector(".webhook-test-event").value = "bot.enabled";

        document.querySelector(".webhook-test").click();
        await flush();

        expect(postJson).toHaveBeenCalledWith("/channel/me/webhooks/w1/test", { event: "bot.enabled" });
        expect(showError).toHaveBeenCalledWith("sent");
    });

    it("says to wait when tests come too fast", async () => {
        page();
        await flush();
        postJson.mockResolvedValueOnce(response(429, ""));

        document.querySelector(".webhook-test").click();
        await flush();

        expect(showError).toHaveBeenCalledWith("slow");
    });

    it("shows the latest deliveries", async () => {
        page();
        await flush();
        fetchMock.mockResolvedValueOnce(response(200, [{ id: "d1", event: "stream.started", status: "FAILED",
            statusCode: 500, attempts: 4, test: false, createdAt: "2026-11-30T20:00:00Z" }]));

        document.querySelector(".webhook-history").click();
        await flush();

        expect(fetchMock).toHaveBeenLastCalledWith("/channel/me/webhooks/w1/deliveries", expect.anything());
        const deliveries = document.getElementById("webhook-deliveries");
        expect(deliveries.classList.contains("hidden")).toBe(false);
        expect(deliveries.textContent).toContain("Échec (500)");
        expect(deliveries.textContent).toContain("stream.started");
    });

    it("highlights the Discord message as typed, its unknown variables marked and listed", async () => {
        page();
        await flush();
        document.getElementById("webhook-add").click();
        const content = form().elements.discordContent;
        const problems = () => [...form().querySelectorAll(".template-problem")].map(p => p.textContent);
        const marked = () => [...form().querySelectorAll(".template-highlight-problem")]
            .map(p => [p.textContent, p.dataset.problem]);

        content.value = "Live {{GAME_NAME}} {{NOPE}} {{HAS_GAME ? [[a]] : [[b]]}}";
        content.dispatchEvent(new Event("input"));

        const mirror = form().querySelector(".template-highlight-textarea");
        expect(mirror.textContent).toBe(content.value);
        expect(mirror.getAttribute("aria-hidden")).toBe("true");
        expect([...mirror.querySelectorAll(".template-highlight-variable")].map(v => v.textContent))
            .toEqual(["{{GAME_NAME}}", "{{NOPE}}"]);
        expect(marked()).toEqual([["{{NOPE}}", "UNKNOWN_VARIABLE"]]);
        expect(problems()).toEqual(["Variable inconnue NOPE"]);
        expect(form().querySelector(".template-problems").hidden).toBe(false);
        expect(content.validationMessage).toBe("Variable inconnue NOPE");
        expect(content.style.color).toBe("transparent");

        // a webhook opened for an edit: its saved message is checked at once
        CatapultWebhooks.attach(document.getElementById("channel-webhooks"));
        document.querySelector(".webhook-edit").click();
        expect(content.value).toBe("");
        expect(problems()).toEqual([]);
        expect(form().querySelector(".template-problems").hidden).toBe(true);
        expect(content.validationMessage).toBe("");
        expect(form().querySelectorAll(".template-highlight-textarea")).toHaveLength(1);
    });

    it("shows an edited webhook's saved message highlighted", async () => {
        fetchMock = vi.fn(async () => response(200, { ...STATE, webhooks: [{ ...STATE.webhooks[0],
            discordContent: "{{GAME_NAME}} {{ROUND}}" }] }));
        globalThis.fetch = fetchMock;
        page();
        await flush();

        document.querySelector(".webhook-edit").click();

        expect([...form().querySelectorAll(".template-problem")].map(p => p.textContent))
            .toEqual(["Variable inconnue ROUND"]);
        expect(form().querySelector(".template-highlight-textarea").textContent).toBe("{{GAME_NAME}} {{ROUND}}");
    });

    it("narrows the Discord message's check and help to the subscribed events, the game events always in", async () => {
        page();
        const content = form().elements.discordContent;
        const scope = (id, names) => JSON.stringify({ id, variables: names.map(name => ({ name, experiment: null })),
            conditions: [{ name: "HAS_GAME", experiment: null }], conditionsAllowed: true });
        content.dataset.templateScopeBase = scope("event:kill.scored", ["GAME_NAME", "KILLS"]);
        const started = form().querySelector('input[value="stream.started"]');
        const enabled = form().querySelector('input[value="bot.enabled"]');
        started.dataset.templateScope = scope("event:stream.started", ["GAME_NAME", "CHANNEL"]);
        enabled.dataset.templateScope = scope("event:bot.enabled", ["GAME_NAME", "RAIDER"]);
        content.closest(".webhook-discord-only").insertAdjacentHTML("beforeend", `<details class="template-help"><ul>
            <li data-template-name="KILLS"></li><li data-template-name="CHANNEL"></li>
            <li data-template-name="RAIDER"></li><li data-template-name="HAS_GAME"></li></ul></details>`);
        await flush();
        const problems = () => [...form().querySelectorAll(".template-problem")].map(p => p.textContent);
        const shown = () => [...form().querySelectorAll("[data-template-name]")].filter(li => !li.hidden)
            .map(li => li.dataset.templateName);

        document.getElementById("webhook-add").click();
        content.value = "{{KILLS}} {{CHANNEL}} {{RAIDER}}";
        content.dispatchEvent(new Event("input"));
        expect(problems()).toEqual([]);
        expect(shown()).toEqual(["KILLS", "CHANNEL", "RAIDER", "HAS_GAME"]);

        form().elements["all-events"].checked = false;
        started.checked = true;
        form().dispatchEvent(new Event("change"));
        expect(problems()).toEqual(["Variable inconnue RAIDER"]);
        expect(shown()).toEqual(["KILLS", "CHANNEL", "HAS_GAME"]);
        expect(JSON.parse(content.dataset.templateScope).id).toBe("event:kill.scored+event:stream.started");

        // nothing picked: the game events still reach it
        started.checked = false;
        form().dispatchEvent(new Event("change"));
        expect(problems()).toEqual(["Variable inconnue CHANNEL", "Variable inconnue RAIDER"]);
        expect(shown()).toEqual(["KILLS", "HAS_GAME"]);
    });
});
