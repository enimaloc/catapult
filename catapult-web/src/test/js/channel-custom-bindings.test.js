/*
 * The custom bindings: the overview list (activate, deactivate, the error told per code, create through
 * "New", edit in a row's form, confirmed delete) and the status card's active binding line. The personal API token card is api-token-cards.test.js's.
 */
import { beforeEach, describe, expect, it, vi } from "vitest";
import { flush, html, load, render, response } from "./helpers.js";

let postJson;
let showError;
let refresh;
let pick;

const ART = "11111111-1111-1111-1111-111111111111";
const DEV = "22222222-2222-2222-2222-222222222222";

const byId = id => document.getElementById(id);
const item = id => document.querySelector(`#channel-custom-bindings-list [data-custom-binding-id="${id}"]`);
const fresh = () => document.querySelector("#channel-custom-bindings-list .custom-binding-new");
const activateBtn = id => item(id).querySelector(".custom-binding-activate");
const stopBtn = id => item(id).querySelector(".custom-binding-stop");
const errorLine = () => byId("custom-bindings-error");
const isActive = id => item(id).classList.contains("is-active");
const isHidden = el => el.classList.contains("hidden");

const GAMES = "33333333-3333-3333-3333-333333333333";
const TEMPLATE = `
    <template id="custom-binding-item-template">
        <mdui-collapse-item class="custom-binding-item">
            <mdui-list-item slot="header" tabindex="0"></mdui-list-item>
            <span class="custom-binding-name-label"></span><span class="custom-binding-game-label">—</span>
            <span class="custom-binding-active-chip hidden"></span>
            <span class="custom-binding-uninterruptible-chip hidden"></span>
            ${form({ name: "", gameId: "", gameName: "" })}
        </mdui-collapse-item>
    </template>`;
const art = { id: ART, name: "Art", twitchGameId: "509660", twitchGameName: "Art", ccls: ["Violence"],
    tws: ["spoiler"], uninterruptible: false };
const dev = { id: DEV, name: "Développement", twitchGameId: "1469308723",
    twitchGameName: "Software and Game Development", ccls: [], tws: [], uninterruptible: true };
const games = { id: GAMES, name: "Jeux", twitchGameId: "66082", twitchGameName: "Games + Demos", ccls: ["Drugs"],
    tws: ["spoiler"], uninterruptible: true };
const checked = (row, selector) => Array.from(row.querySelectorAll(selector)).filter(sw => sw.checked)
    .map(sw => sw.value ?? sw.getAttribute("value"));

function form(binding) {
    const actions = binding
        ? `<mdui-button tabindex="0" class="custom-binding-activate${binding.active ? " hidden" : ""}"></mdui-button>
           <mdui-button tabindex="0" class="custom-binding-stop${binding.active ? "" : " hidden"}"></mdui-button>
           <mdui-button tabindex="0" class="custom-binding-save"></mdui-button>
           <mdui-button tabindex="0" class="custom-binding-delete"></mdui-button>`
        : `<mdui-button tabindex="0" class="custom-binding-save"></mdui-button>`;
    const on = (list, value) => (list?.includes(value) ? " checked" : "");
    return `
        <input class="custom-binding-name" type="text" value="${binding?.name ?? ""}"/>
        <input type="text" class="custom-binding-game-input" value="${binding?.gameName ?? ""}"/>
        <input type="hidden" class="custom-binding-game-id" value="${binding?.gameId ?? ""}"/>
        <mdui-list class="custom-binding-game-results"></mdui-list>
        <mdui-switch class="custom-binding-ccl-checkbox" value="Violence"${on(binding?.ccls, "Violence")}></mdui-switch>
        <mdui-switch class="custom-binding-ccl-checkbox" value="Drugs"${on(binding?.ccls, "Drugs")}></mdui-switch>
        <mdui-switch class="custom-binding-tw-checkbox" value="spoiler"${on(binding?.tws, "spoiler")}></mdui-switch>
        <mdui-switch class="custom-binding-uninterruptible"${binding?.uninterruptible ? " checked" : ""}></mdui-switch>
        ${actions}`;
}

function overview({ empty = false, extra = "", limit = null } = {}) {
    const rows = empty ? "" : `
        <mdui-collapse-item class="custom-binding-item is-active" id="custom-binding-${ART}"
                            data-custom-binding-id="${ART}" value="${ART}">
            <span class="custom-binding-name-label">Art</span><span class="custom-binding-game-label">Art</span>
            <span class="custom-binding-active-chip"></span><span class="custom-binding-uninterruptible-chip hidden"></span>
            ${form({ name: "Art", gameId: "509660", gameName: "Art", ccls: ["Violence"], tws: ["spoiler"], active: true })}
        </mdui-collapse-item>
        <mdui-collapse-item class="custom-binding-item" id="custom-binding-${DEV}"
                            data-custom-binding-id="${DEV}" value="${DEV}">
            <span class="custom-binding-name-label">Développement</span>
            <span class="custom-binding-game-label">Software and Game Development</span>
            <span class="custom-binding-active-chip hidden"></span><span class="custom-binding-uninterruptible-chip"></span>
            ${form({ name: "Développement", gameId: "1469308723", gameName: "Software and Game Development",
                     uninterruptible: true })}
        </mdui-collapse-item>`;
    html(`
        <span id="custom-bindings-count" class="hidden"></span>
        <mdui-button id="custom-binding-new-btn"></mdui-button>
        <a id="custom-bindings-upgrade" class="hidden" href="/premium"></a>
        <mdui-list id="channel-custom-bindings-list"${limit === null ? "" : ` data-limit="${limit}"`}
                   data-error-twitch-unavailable="Reconnecte ton compte Twitch"
                   data-error-bot-disabled="Catapult est en pause sur cette chaîne"
                   data-error-twitch-failed="Twitch n'a pas appliqué la catégorie"
                   data-error-name-taken="Nom déjà pris" data-error-limit-reached="20 bindings maximum"
                   data-error-invalid="Binding invalide">
            <mdui-collapse accordion>
                ${rows}
                <mdui-collapse-item class="custom-binding-item custom-binding-new hidden" value="new">
                    ${form(null)}
                </mdui-collapse-item>
            </mdui-collapse>
            <mdui-list-item id="channel-custom-bindings-empty"${empty ? "" : ' class="hidden"'}></mdui-list-item>
        </mdui-list>
        <p id="custom-bindings-error" class="hidden"></p>
        <mdui-dialog id="custom-binding-delete-dialog">
            <mdui-button class="custom-binding-delete-dismiss"></mdui-button>
            <mdui-button class="custom-binding-delete-confirm"></mdui-button>
        </mdui-dialog>
        ${extra}`);
    // mdui-switch exposes its value/checked attributes as properties; jsdom knows no such element.
    document.querySelectorAll("mdui-switch").forEach(sw => {
        sw.value = sw.getAttribute("value");
        sw.checked = sw.hasAttribute("checked");
    });
    render();
}

/** The GameSearch handle attached to a row's category field. */
function gameOf(row) {
    const input = row.querySelector(".custom-binding-game-input");
    const index = window.GameSearch.attach.mock.calls.findLastIndex(call => call[0] === input);
    return window.GameSearch.attach.mock.results[index].value;
}

beforeEach(async () => {
    history.replaceState(null, "", "/channel/enimaloc");
    postJson = vi.fn(async () => response(204));
    showError = vi.fn();
    refresh = vi.fn(async () => {});
    pick = null;
    window.CatapultCsrf = { postJson };
    window.CatapultChannel = {
        baseUrl: () => "/channel/enimaloc", refresh, showError,
        actionFailed: status => `failed ${status}`, unreachable: () => "unreachable",
        checkedValues: (root, selector) => Array.from(root.querySelectorAll(selector)).filter(s => s.checked).map(s => s.value)
    };
    window.GameSearch = {
        attach: vi.fn((input, results, url, onSelect, options) => {
            pick = onSelect;
            let selected = options?.initial?.id ? options.initial : null;
            return {
                selected: () => selected,
                select: game => { selected = game; input.value = game?.name ?? ""; },
                pick: game => { selected = game; input.value = game.name; onSelect(game); }
            };
        })
    };
    vi.stubGlobal("fetch", vi.fn(async () => response(200, { exists: false, createdAt: null })));
    await load("channel-custom-bindings");
});

describe("overview list: activation", () => {
    it("activates a binding by its id and marks it active", async () => {
        overview();
        activateBtn(DEV).click();
        await flush();

        expect(postJson).toHaveBeenCalledWith(`/channel/enimaloc/custom-bindings/${DEV}/activate`, {});
        expect(isActive(DEV)).toBe(true);
        expect(isActive(ART)).toBe(false);
        expect(isHidden(item(DEV).querySelector(".custom-binding-active-chip"))).toBe(false);
        expect(isHidden(item(ART).querySelector(".custom-binding-active-chip"))).toBe(true);
        expect(isHidden(stopBtn(DEV))).toBe(false);
        expect(isHidden(activateBtn(DEV))).toBe(true);
        expect(isHidden(stopBtn(ART))).toBe(true);
        expect(isHidden(activateBtn(ART))).toBe(false);
        expect(isHidden(errorLine())).toBe(true);
    });

    it("deactivates through the stop button", async () => {
        overview();
        stopBtn(ART).click();
        await flush();

        expect(postJson).toHaveBeenCalledWith("/channel/enimaloc/custom-bindings/deactivate", {});
        expect(document.querySelector(".custom-binding-item.is-active")).toBeNull();
        expect(isHidden(activateBtn(ART))).toBe(false);
    });

    it.each([
        ["twitch_unavailable", 409, "Reconnecte ton compte Twitch"],
        ["bot_disabled", 409, "Catapult est en pause sur cette chaîne"],
        ["twitch_failed", 502, "Twitch n'a pas appliqué la catégorie"],
    ])("tells the %s refusal in its own text and keeps the previous active binding", async (code, status, text) => {
        overview();
        postJson.mockResolvedValueOnce(response(status, { code }));
        activateBtn(DEV).click();
        await flush();

        expect(errorLine().textContent).toBe(text);
        expect(isHidden(errorLine())).toBe(false);
        expect(isActive(ART)).toBe(true);
    });

    it("falls back to the generic failure on a bare 403 or an unreachable server", async () => {
        overview();
        postJson.mockResolvedValueOnce(response(403, ""));
        activateBtn(DEV).click();
        await flush();
        expect(errorLine().textContent).toBe("failed 403");

        postJson.mockRejectedValueOnce(new TypeError("offline"));
        activateBtn(DEV).click();
        await flush();
        expect(errorLine().textContent).toBe("unreachable");
    });

    it("follows the activation made elsewhere (CustomBindingChangedEvent) and clears the error", async () => {
        overview();
        postJson.mockResolvedValueOnce(response(409, { code: "bot_disabled" }));
        activateBtn(DEV).click();
        await flush();

        CatapultCustomBindings.setActive(DEV);
        expect(isActive(DEV)).toBe(true);
        expect(isHidden(errorLine())).toBe(true);

        CatapultCustomBindings.setActive(null);
        expect(document.querySelector(".custom-binding-item.is-active")).toBeNull();
    });

    it("moves the focus to the button that replaced the clicked one", async () => {
        overview();
        activateBtn(DEV).focus();
        activateBtn(DEV).click();
        await flush();
        expect(document.activeElement).toBe(stopBtn(DEV));

        stopBtn(DEV).click();
        await flush();
        expect(document.activeElement).toBe(activateBtn(DEV));
    });

    it("still moves the focus when disabling the clicked button blurs it, as a browser may", async () => {
        overview();
        // A disabled mdui-button whose inner <button> gets disabled loses the focus in Chrome.
        [activateBtn(DEV), stopBtn(DEV)].forEach(button => {
            let disabled = false;
            Object.defineProperty(button, "disabled", {
                configurable: true,
                get: () => disabled,
                set: value => {
                    disabled = value;
                    if (value) button.blur();
                }
            });
        });
        activateBtn(DEV).focus();
        activateBtn(DEV).click();
        await flush();
        expect(document.activeElement).toBe(stopBtn(DEV));

        stopBtn(DEV).click();
        await flush();
        expect(document.activeElement).toBe(activateBtn(DEV));
    });

    it("leaves the focus alone when it was outside the row", async () => {
        overview();
        byId("custom-binding-new-btn").setAttribute("tabindex", "0");
        byId("custom-binding-new-btn").focus();
        activateBtn(DEV).click();
        await flush();
        expect(document.activeElement).toBe(byId("custom-binding-new-btn"));
    });

    it("disables the clicked button while its request is in flight", async () => {
        overview();
        let answer;
        postJson.mockReturnValueOnce(new Promise(resolve => { answer = resolve; }));
        activateBtn(DEV).click();
        activateBtn(DEV).click();
        await flush();

        expect(activateBtn(DEV).disabled).toBe(true);
        expect(postJson).toHaveBeenCalledTimes(1);
        answer(response(204));
        await flush();
        expect(activateBtn(DEV).disabled).toBe(false);
    });

    it("mirrors a row's open/close as .is-open", () => {
        overview();
        item(DEV).dispatchEvent(new Event("open"));
        expect(item(DEV).classList.contains("is-open")).toBe(true);
        item(DEV).dispatchEvent(new Event("close"));
        expect(item(DEV).classList.contains("is-open")).toBe(false);
    });
});

describe("overview list: create, edit, delete", () => {
    it("reveals and opens the empty row on New, hiding the empty notice", () => {
        overview({ empty: true });
        expect(isHidden(fresh())).toBe(true);

        byId("custom-binding-new-btn").click();

        expect(isHidden(fresh())).toBe(false);
        expect(fresh().classList.contains("is-open")).toBe(true);
        expect(document.querySelector("mdui-collapse").value).toBe("new");
        expect(isHidden(byId("channel-custom-bindings-empty"))).toBe(true);
        expect(document.activeElement).toBe(fresh().querySelector(".custom-binding-name"));
    });

    it("hides and empties the New row once closed, the empty notice back when nothing is listed", () => {
        overview({ empty: true });
        byId("custom-binding-new-btn").click();
        fresh().querySelector(".custom-binding-name").value = "Brouillon";
        gameOf(fresh()).pick({ id: "26936", name: "Music" });
        fresh().querySelector(".custom-binding-uninterruptible").checked = true;

        fresh().dispatchEvent(new Event("close"));

        expect(isHidden(fresh())).toBe(true);
        expect(fresh().classList.contains("is-open")).toBe(false);
        expect(fresh().querySelector(".custom-binding-name").value).toBe("");
        expect(fresh().querySelector(".custom-binding-game-input").value).toBe("");
        expect(fresh().querySelector(".custom-binding-game-id").value).toBe("");
        expect(gameOf(fresh()).selected()).toBeNull();
        expect(fresh().querySelector(".custom-binding-uninterruptible").checked).toBe(false);
        expect(isHidden(byId("channel-custom-bindings-empty"))).toBe(false);
    });

    it("keeps the empty notice hidden when a closed New row leaves bindings listed", () => {
        overview();
        byId("custom-binding-new-btn").click();
        fresh().dispatchEvent(new Event("close"));

        expect(isHidden(fresh())).toBe(true);
        expect(isHidden(byId("channel-custom-bindings-empty"))).toBe(true);
    });

    it("ignores a close bubbling from inside a row", () => {
        overview();
        byId("custom-binding-new-btn").click();
        fresh().querySelector(".custom-binding-game-results").dispatchEvent(new Event("close", { bubbles: true }));
        expect(isHidden(fresh())).toBe(false);
    });

    it("creates a binding from the New row", async () => {
        overview();
        byId("custom-binding-new-btn").click();
        fresh().querySelector(".custom-binding-name").value = "  Musique ";
        gameOf(fresh()).pick({ id: "26936", name: "Music" });
        fresh().querySelectorAll(".custom-binding-ccl-checkbox")[1].checked = true;
        fresh().querySelector(".custom-binding-uninterruptible").checked = true;
        postJson.mockResolvedValueOnce(response(201, {}));

        fresh().querySelector(".custom-binding-save").click();
        await flush();

        expect(postJson).toHaveBeenCalledWith("/channel/enimaloc/custom-bindings", {
            name: "Musique", twitchGameId: "26936", twitchGameName: "Music",
            ccls: ["Drugs"], tws: [], uninterruptible: true, title: null
        });
        expect(fresh().querySelector(".custom-binding-game-id").value).toBe("26936");
        expect(refresh).not.toHaveBeenCalled();
    });

    it("shows the created binding at once, before the New row, which closes emptied", async () => {
        overview({ extra: TEMPLATE });
        byId("custom-binding-new-btn").click();
        fresh().querySelector(".custom-binding-name").value = "Jeux";
        gameOf(fresh()).pick({ id: "66082", name: "Games + Demos" });
        const save = fresh().querySelector(".custom-binding-save");
        save.focus();
        postJson.mockResolvedValueOnce(response(201, games));

        save.click();
        await flush();

        const row = item(GAMES);
        expect(row.nextElementSibling).toBe(fresh());
        expect(row.querySelector(".custom-binding-name-label").textContent).toBe("Jeux");
        expect(row.querySelector(".custom-binding-game-label").textContent).toBe("Games + Demos");
        expect(row.querySelector(".custom-binding-name").value).toBe("Jeux");
        expect(gameOf(row).selected()).toEqual({ id: "66082", name: "Games + Demos" });
        expect(isHidden(fresh())).toBe(true);
        expect(fresh().classList.contains("is-open")).toBe(false);
        expect(fresh().querySelector(".custom-binding-name").value).toBe("");
        expect(gameOf(fresh()).selected()).toBeNull();
        expect(document.querySelector("mdui-collapse").value).toBeUndefined();
        expect(document.activeElement).toBe(row.querySelector("[slot=header]"));
        expect(refresh).not.toHaveBeenCalled();

        // Its live event, the list with it, then changes nothing
        const nodes = [];
        new MutationObserver(records => records.forEach(r => nodes.push(...r.addedNodes, ...r.removedNodes)))
            .observe(document.body, { childList: true, subtree: true });
        window.CatapultCustomBindings.apply([art, dev, games], ART);
        await flush();
        expect(nodes).toHaveLength(0);
        expect(document.querySelectorAll(`[data-custom-binding-id="${GAMES}"]`)).toHaveLength(1);
    });

    it("opens the created binding's extension layout to its route", async () => {
        window.CatapultExtensions = { enable: vi.fn() };
        overview({ extra: TEMPLATE });
        byId("custom-binding-new-btn").click();
        fresh().querySelector(".custom-binding-name").value = "Jeux";
        gameOf(fresh()).pick({ id: "66082", name: "Games + Demos" });
        postJson.mockResolvedValueOnce(response(201, games));

        fresh().querySelector(".custom-binding-save").click();
        await flush();

        expect(window.CatapultExtensions.enable)
            .toHaveBeenCalledWith(item(GAMES), `/channel/enimaloc/custom-bindings/${GAMES}/extensions`);
    });

    it("adds no second row when the live event listed the created binding first", async () => {
        overview({ extra: TEMPLATE });
        byId("custom-binding-new-btn").click();
        fresh().querySelector(".custom-binding-name").value = "Jeux";
        gameOf(fresh()).pick({ id: "66082", name: "Games + Demos" });
        let answer;
        postJson.mockReturnValueOnce(new Promise(resolve => { answer = resolve; }));
        fresh().querySelector(".custom-binding-save").click();
        await flush();

        window.CatapultCustomBindings.apply([art, dev, games], ART);
        answer(response(201, games));
        await flush();

        expect(document.querySelectorAll(`[data-custom-binding-id="${GAMES}"]`)).toHaveLength(1);
        expect(isHidden(fresh())).toBe(true);
    });

    it("leaves the created binding to its live event without the row template", async () => {
        overview();
        byId("custom-binding-new-btn").click();
        fresh().querySelector(".custom-binding-name").value = "Jeux";
        gameOf(fresh()).pick({ id: "66082", name: "Games + Demos" });
        postJson.mockResolvedValueOnce(response(201, games));

        fresh().querySelector(".custom-binding-save").click();
        await flush();

        expect(item(GAMES)).toBeNull();
        expect(isHidden(fresh())).toBe(false);
        expect(refresh).not.toHaveBeenCalled();
    });

    it("creates once on a double click of Save", async () => {
        overview();
        byId("custom-binding-new-btn").click();
        fresh().querySelector(".custom-binding-name").value = "Musique";
        gameOf(fresh()).pick({ id: "26936", name: "Music" });
        let answer;
        postJson.mockReturnValueOnce(new Promise(resolve => { answer = resolve; }));
        const save = fresh().querySelector(".custom-binding-save");

        save.click();
        save.click();
        await flush();
        expect(save.disabled).toBe(true);
        answer(response(201, {}));
        await flush();

        expect(postJson).toHaveBeenCalledTimes(1);
        expect(save.disabled).toBe(false);
        expect(showError).not.toHaveBeenCalled();
    });

    it("saves a row's form to its id, with the values it was rendered with", async () => {
        overview();
        item(ART).querySelector(".custom-binding-name").value = "Dessin";
        postJson.mockResolvedValueOnce(response(200, { binding: {}, reapplyOutcome: null }));

        item(ART).querySelector(".custom-binding-save").click();
        await flush();

        expect(postJson).toHaveBeenCalledWith(`/channel/enimaloc/custom-bindings/${ART}`, {
            name: "Dessin", twitchGameId: "509660", twitchGameName: "Art",
            ccls: ["Violence"], tws: ["spoiler"], uninterruptible: false, title: null
        });
        expect(refresh).not.toHaveBeenCalled();
    });

    it("shows the saved binding in its row at once, which stays open, the focus in it", async () => {
        overview();
        const row = item(ART);
        row.dispatchEvent(new Event("open"));
        row.querySelector(".custom-binding-name").value = " Dessin ";
        const save = row.querySelector(".custom-binding-save");
        save.focus();
        postJson.mockResolvedValueOnce(response(200, { binding: { ...art, name: "Dessin", tws: [] }, reapplyOutcome: null }));

        save.click();
        await flush();

        expect(row.querySelector(".custom-binding-name-label").textContent).toBe("Dessin");
        expect(row.querySelector(".custom-binding-name").value).toBe("Dessin");
        expect(checked(row, ".custom-binding-tw-checkbox")).toEqual([]);
        expect(row.classList.contains("is-open")).toBe(true);
        expect(document.activeElement).toBe(save);
        expect(item(ART)).toBe(row);
        expect(refresh).not.toHaveBeenCalled();
    });

    it("saves the title field's value when the row has one, blank too", async () => {
        overview();
        const row = item(ART);
        row.querySelector(".custom-binding-uninterruptible").insertAdjacentHTML("afterend",
            `<input class="custom-binding-title" value="{{GAME}} doodles">`);
        postJson.mockResolvedValue(response(200, { binding: {}, reapplyOutcome: null }));

        row.querySelector(".custom-binding-save").click();
        await flush();
        row.querySelector(".custom-binding-title").value = "";
        row.querySelector(".custom-binding-save").click();
        await flush();

        expect(postJson.mock.calls.map(([, body]) => body.title)).toEqual(["{{GAME}} doodles", ""]);
    });

    it("saves only the row's own switches", async () => {
        overview();
        postJson.mockResolvedValueOnce(response(200, { binding: {}, reapplyOutcome: "applied" }));

        item(DEV).querySelector(".custom-binding-save").click();
        await flush();

        expect(postJson).toHaveBeenCalledWith(`/channel/enimaloc/custom-bindings/${DEV}`, {
            name: "Développement", twitchGameId: "1469308723", twitchGameName: "Software and Game Development",
            ccls: [], tws: [], uninterruptible: true, title: null
        });
        expect(showError).not.toHaveBeenCalled();
    });

    it("tells when the saved active binding could not be re-applied", async () => {
        overview();
        postJson.mockResolvedValueOnce(response(200, { binding: {}, reapplyOutcome: "twitch_failed" }));
        item(ART).querySelector(".custom-binding-save").click();
        await flush();

        expect(showError).toHaveBeenCalledWith("Twitch n'a pas appliqué la catégorie");
        expect(refresh).not.toHaveBeenCalled();
    });

    it.each([
        ["name_taken", "Nom déjà pris"],
        ["limit_reached", "20 bindings maximum"],
        ["invalid", "Binding invalide"],
    ])("tells the %s refusal and does not re-render", async (code, text) => {
        overview();
        byId("custom-binding-new-btn").click();
        fresh().querySelector(".custom-binding-name").value = "Art";
        gameOf(fresh()).pick({ id: "509660", name: "Art" });
        postJson.mockResolvedValueOnce(response(409, { code }));
        fresh().querySelector(".custom-binding-save").click();
        await flush();

        expect(showError).toHaveBeenCalledWith(text);
        expect(refresh).not.toHaveBeenCalled();
    });

    it("tells each problem of a title refused for its template", async () => {
        overview();
        byId("custom-binding-new-btn").click();
        fresh().querySelector(".custom-binding-name").value = "Art";
        gameOf(fresh()).pick({ id: "509660", name: "Art" });
        postJson.mockResolvedValueOnce(response(400, { code: "template_invalid",
            messages: ["Variable inconnue NOPE (position 1)"] }));
        fresh().querySelector(".custom-binding-save").click();
        await flush();

        expect(showError).toHaveBeenCalledWith("Variable inconnue NOPE (position 1)");
        expect(refresh).not.toHaveBeenCalled();
    });

    it("does not post a nameless or categoryless binding", async () => {
        overview();
        fresh().querySelector(".custom-binding-save").click();
        await flush();
        item(ART).querySelector(".custom-binding-name").value = "  ";
        item(ART).querySelector(".custom-binding-save").click();
        await flush();

        expect(postJson).not.toHaveBeenCalled();
        expect(showError).toHaveBeenNthCalledWith(1, "Binding invalide");
        expect(showError).toHaveBeenNthCalledWith(2, "Binding invalide");
    });

    it("deletes only after the confirmation", async () => {
        overview();
        item(DEV).querySelector(".custom-binding-delete").click();
        expect(byId("custom-binding-delete-dialog").open).toBe(true);
        expect(postJson).not.toHaveBeenCalled();

        document.querySelector(".custom-binding-delete-dismiss").click();
        expect(byId("custom-binding-delete-dialog").open).toBe(false);
        expect(postJson).not.toHaveBeenCalled();

        item(DEV).querySelector(".custom-binding-delete").click();
        document.querySelector(".custom-binding-delete-confirm").click();
        await flush();

        expect(postJson).toHaveBeenCalledWith(`/channel/enimaloc/custom-bindings/${DEV}/delete`, {});
        expect(byId("custom-binding-delete-dialog").open).toBe(false);
        expect(item(DEV)).toBeNull();
        expect(item(ART)).not.toBeNull();
        expect(isHidden(byId("channel-custom-bindings-empty"))).toBe(true);
        expect(refresh).not.toHaveBeenCalled();
    });

    it("tells nothing is listed once the last binding is deleted", async () => {
        overview();
        for (const id of [ART, DEV]) {
            item(id).querySelector(".custom-binding-delete").click();
            document.querySelector(".custom-binding-delete-confirm").click();
            await flush();
        }

        expect(document.querySelector("[data-custom-binding-id]")).toBeNull();
        expect(isHidden(byId("channel-custom-bindings-empty"))).toBe(false);
        expect(refresh).not.toHaveBeenCalled();
    });

    it("tells a refused deletion and does not re-render", async () => {
        overview();
        postJson.mockResolvedValueOnce(response(409, { code: "twitch_failed" }));
        item(ART).querySelector(".custom-binding-delete").click();
        document.querySelector(".custom-binding-delete-confirm").click();
        await flush();

        expect(showError).toHaveBeenCalledWith("Twitch n'a pas appliqué la catégorie");
        expect(item(ART)).not.toBeNull();
        expect(refresh).not.toHaveBeenCalled();
    });
});

describe("overview list: live updates", () => {
    const apply = (bindings, activeId = null) => window.CatapultCustomBindings.apply(bindings, activeId);
    const ids = () => Array.from(document.querySelectorAll(".custom-binding-item[data-custom-binding-id]"),
        row => row.dataset.customBindingId);

    function counting() {
        const nodes = [];
        new MutationObserver(records => records.forEach(r => nodes.push(...r.addedNodes, ...r.removedNodes)))
            .observe(document.body, { childList: true, subtree: true });
        return nodes;
    }

    it("adds a newly listed binding from the page's row template, wired like the others, before the New row", async () => {
        overview({ extra: TEMPLATE });

        expect(apply([art, dev, games], GAMES)).toBe(true);

        expect(ids()).toEqual([ART, DEV, GAMES]);
        const row = item(GAMES);
        expect(row.nextElementSibling).toBe(fresh());
        expect(row.getAttribute("value")).toBe(GAMES);
        expect(row.querySelector(".custom-binding-name-label").textContent).toBe("Jeux");
        expect(row.querySelector(".custom-binding-game-label").textContent).toBe("Games + Demos");
        expect(isHidden(row.querySelector(".custom-binding-uninterruptible-chip"))).toBe(false);
        expect(row.querySelector(".custom-binding-name").value).toBe("Jeux");
        expect(row.querySelector(".custom-binding-game-id").value).toBe("66082");
        expect(checked(row, ".custom-binding-ccl-checkbox")).toEqual(["Drugs"]);
        expect(checked(row, ".custom-binding-tw-checkbox")).toEqual(["spoiler"]);
        expect(row.querySelector(".custom-binding-uninterruptible").checked).toBe(true);
        expect(isActive(GAMES)).toBe(true);
        expect(isActive(ART)).toBe(false);
        expect(gameOf(row).selected()).toEqual({ id: "66082", name: "Games + Demos" });

        row.querySelector(".custom-binding-stop").click();
        await flush();
        expect(postJson).toHaveBeenCalledWith("/channel/enimaloc/custom-bindings/deactivate", {});
        expect(refresh).not.toHaveBeenCalled();
    });

    it("doesn't toggle the row when activating or deactivating from its header", async () => {
        overview();
        const toggled = vi.fn();
        document.addEventListener("click", toggled);

        activateBtn(ART).click();
        await flush();

        document.removeEventListener("click", toggled);
        expect(toggled).not.toHaveBeenCalled();
    });

    it("removes the row of a binding no longer listed, the empty notice back once none is", () => {
        overview({ extra: TEMPLATE });

        apply([dev], null);
        expect(ids()).toEqual([DEV]);
        expect(isHidden(byId("channel-custom-bindings-empty"))).toBe(true);

        apply([], null);
        expect(ids()).toEqual([]);
        expect(isHidden(byId("channel-custom-bindings-empty"))).toBe(false);
    });

    it("brings a closed row up to date, header and form", () => {
        overview({ extra: TEMPLATE });

        apply([{ ...art, name: "Arts", twitchGameId: "1", twitchGameName: "Just Chatting", ccls: ["Drugs"], tws: [],
            uninterruptible: true }, dev], ART);

        const row = item(ART);
        expect(row.querySelector(".custom-binding-name-label").textContent).toBe("Arts");
        expect(row.querySelector(".custom-binding-game-label").textContent).toBe("Just Chatting");
        expect(isHidden(row.querySelector(".custom-binding-uninterruptible-chip"))).toBe(false);
        expect(row.querySelector(".custom-binding-name").value).toBe("Arts");
        expect(row.querySelector(".custom-binding-game-id").value).toBe("1");
        expect(gameOf(row).selected()).toEqual({ id: "1", name: "Just Chatting" });
        expect(checked(row, ".custom-binding-ccl-checkbox")).toEqual(["Drugs"]);
        expect(checked(row, ".custom-binding-tw-checkbox")).toEqual([]);
        expect(row.querySelector(".custom-binding-uninterruptible").checked).toBe(true);
    });

    it("keeps what the owner is typing in an open row, and an open dialog open", () => {
        overview({ extra: TEMPLATE });
        const row = item(DEV);
        document.querySelector("mdui-collapse").value = DEV;
        row.classList.add("is-open");
        row.querySelector(".custom-binding-name").value = "Dév en cours";
        item(ART).querySelector(".custom-binding-delete").click();
        expect(byId("custom-binding-delete-dialog").open).toBe(true);

        apply([art, { ...dev, name: "Dev" }, games], null);

        expect(row.querySelector(".custom-binding-name").value).toBe("Dév en cours");
        expect(row.querySelector(".custom-binding-name-label").textContent).toBe("Dev");
        expect(byId("custom-binding-delete-dialog").open).toBe(true);
        expect(item(DEV)).toBe(row);
        // Applied in place (a schedule saved in the row, for one): the row stays open
        expect(document.querySelector("mdui-collapse").value).toBe(DEV);
    });

    it("closes the deletion dialog of a binding that went away", async () => {
        overview({ extra: TEMPLATE });
        item(ART).querySelector(".custom-binding-delete").click();

        apply([dev], null);
        byId("custom-binding-delete-dialog").querySelector(".custom-binding-delete-confirm").click();
        await flush();

        expect(byId("custom-binding-delete-dialog").open).toBe(false);
        expect(postJson).not.toHaveBeenCalled();
    });

    it("changes nothing for a list it already shows, however many times it comes", () => {
        overview({ extra: TEMPLATE });
        const nodes = counting();

        for (let i = 0; i < 20; i++) apply([{ ...art, ccls: ["Violence"] }, dev], ART);

        expect(nodes).toHaveLength(0);
        expect(ids()).toEqual([ART, DEV]);
        expect(isActive(ART)).toBe(true);
    });

    it("ends on the last of a burst of lists", () => {
        overview({ extra: TEMPLATE });

        for (let i = 0; i < 20; i++) apply([art, { ...dev, name: `Dev ${i}` }, ...(i % 2 ? [] : [games])], i % 2 ? DEV : null);

        expect(ids()).toEqual([ART, DEV]);
        expect(item(DEV).querySelector(".custom-binding-name-label").textContent).toBe("Dev 19");
        expect(isActive(DEV)).toBe(true);
    });

    it("leaves a refusal told under the list for the owner to read", async () => {
        overview({ extra: TEMPLATE });
        postJson.mockResolvedValueOnce(response(409, { code: "bot_disabled" }));
        activateBtn(DEV).click();
        await flush();
        expect(isHidden(errorLine())).toBe(false);

        apply([art, dev], ART);

        expect(isHidden(errorLine())).toBe(false);
        expect(errorLine().textContent).toBe("Catapult est en pause sur cette chaîne");
    });

    it("can't add a binding without the row template, nor take a list it isn't given", () => {
        overview();

        expect(apply([art, dev, games])).toBe(false);
        expect(apply(undefined)).toBe(false);
        expect(ids()).toEqual([ART, DEV]);
    });

    it("drops a list or an activation published before the last one applied, not one without a time", () => {
        overview({ extra: TEMPLATE });
        expect(window.CatapultCustomBindings.apply([art, dev, games], GAMES, 2000)).toBe(true);

        // an older list arriving late: neither its rows nor its active binding, and no re-render either
        expect(window.CatapultCustomBindings.apply([art], ART, 1000)).toBe(true);
        expect(ids()).toEqual([ART, DEV, GAMES]);
        expect(isActive(GAMES)).toBe(true);
        CatapultCustomBindings.setActive(DEV, 1500);
        expect(isActive(GAMES)).toBe(true);

        CatapultCustomBindings.setActive(DEV, 2000); // published at the same time: applied
        expect(isActive(DEV)).toBe(true);
        expect(window.CatapultCustomBindings.apply([art, dev], DEV)).toBe(true); // no time: applied
        expect(ids()).toEqual([ART, DEV]);
        CatapultCustomBindings.setActive(ART, 1999);
        expect(isActive(DEV)).toBe(true);
        CatapultCustomBindings.setActive(null);
        expect(document.querySelector(".custom-binding-item.is-active")).toBeNull();
    });

    it("has nothing to update on a page without the list", () => {
        html("<p></p>");

        expect(apply([art])).toBe(true);
    });
});

describe("overview list: the free limit", () => {
    const count = () => byId("custom-bindings-count");
    const newBtn = () => byId("custom-binding-new-btn");
    const upgrade = () => byId("custom-bindings-upgrade");

    it("counts the bindings against the limit and offers New below it", () => {
        overview({ limit: 5 });

        expect(count().textContent).toBe("2/5");
        expect(isHidden(count())).toBe(false);
        expect(newBtn().disabled).toBeFalsy();
        expect(isHidden(upgrade())).toBe(true);
    });

    it("disables New and shows the premium link once the limit is reached by a live update", () => {
        overview({ limit: 3, extra: TEMPLATE });
        window.CatapultCustomBindings.apply([art, dev, games], ART);

        expect(count().textContent).toBe("3/3");
        expect(newBtn().disabled).toBe(true);
        expect(isHidden(upgrade())).toBe(false);
    });

    it("frees New again when a live update drops a binding", () => {
        overview({ limit: 2 });
        expect(newBtn().disabled).toBe(true);
        window.CatapultCustomBindings.apply([art], ART);

        expect(count().textContent).toBe("1/2");
        expect(newBtn().disabled).toBe(false);
        expect(isHidden(upgrade())).toBe(true);
    });

    it("frees New after a confirmed deletion", async () => {
        overview({ limit: 2 });
        item(DEV).querySelector(".custom-binding-delete").click();
        document.querySelector(".custom-binding-delete-confirm").click();
        await flush();

        expect(count().textContent).toBe("1/2");
        expect(newBtn().disabled).toBe(false);
    });

    it("shows no counter and never locks New without a limit (premium)", () => {
        overview();
        window.CatapultCustomBindings.apply([art, dev, games], ART);

        expect(isHidden(count())).toBe(true);
        expect(newBtn().disabled).toBeFalsy();
        expect(isHidden(upgrade())).toBe(true);
    });
});

describe("status card: the active binding", () => {
    const STATUS = `
        <div id="channel-active-binding">
            <span>Binding actif</span><a id="channel-active-binding-link" href="#custom-binding-${ART}">Art</a>
        </div>`;
    const line = () => byId("channel-active-binding");
    const link = () => byId("channel-active-binding-link");

    it("follows the active binding, and hides while none is", () => {
        overview({ extra: STATUS });

        CatapultCustomBindings.setActive(DEV);
        expect(link().textContent).toBe("Développement");
        expect(link().getAttribute("href")).toBe(`#custom-binding-${DEV}`);
        expect(isHidden(line())).toBe(false);

        CatapultCustomBindings.setActive(null);
        expect(isHidden(line())).toBe(true);
    });

    it("names an active binding added or renamed by a live event", () => {
        overview({ extra: STATUS + TEMPLATE });

        window.CatapultCustomBindings.apply([art, dev, games], GAMES);
        expect(link().textContent).toBe("Jeux");
        expect(link().getAttribute("href")).toBe(`#custom-binding-${GAMES}`);
        expect(item(GAMES).id).toBe(`custom-binding-${GAMES}`);

        window.CatapultCustomBindings.apply([art, dev, { ...games, name: "Jeux vidéo" }], GAMES);
        expect(link().textContent).toBe("Jeux vidéo");
    });

    it("opens the active binding's row and scrolls to it, the URL left alone", () => {
        overview({ extra: STATUS });
        const scroll = vi.fn();
        item(ART).scrollIntoView = scroll;

        const click = new MouseEvent("click", { bubbles: true, cancelable: true, button: 0 });
        link().dispatchEvent(click);

        expect(click.defaultPrevented).toBe(true);
        expect(document.querySelector("mdui-collapse").value).toBe(ART);
        expect(scroll).toHaveBeenCalledWith({ behavior: "smooth", block: "start" });
        expect(location.hash).toBe("");
    });

    it("leaves a modified click to the browser", () => {
        overview({ extra: STATUS });

        const click = new MouseEvent("click", { bubbles: true, cancelable: true, button: 0, ctrlKey: true });
        link().dispatchEvent(click);

        expect(click.defaultPrevented).toBe(false);
    });
});
