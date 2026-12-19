import { beforeEach, describe, expect, it, vi } from "vitest";
import { html, load, render, response } from "./helpers.js";

let postJson;

beforeEach(async () => {
    history.replaceState(null, "", "/channel/enimaloc");
    postJson = vi.fn(async () => response(204));
    window.CatapultCsrf = { postJson };
    window.CatapultSpa = { navigate: vi.fn(async () => {}) };
    await load("visibility", "lazy", "channel-page");
});

describe("username / baseUrl", () => {
    it("derives the channel from /channel/{username}", () => {
        expect(CatapultChannel.username()).toBe("enimaloc");
        expect(CatapultChannel.baseUrl()).toBe("/channel/enimaloc");
    });

    it("is null anywhere else", () => {
        for (const path of ["/", "/channels", "/channel/", "/privacy/x"]) {
            history.replaceState(null, "", path);
            expect(CatapultChannel.username()).toBeNull();
        }
    });
});

describe("refresh / postJson", () => {
    it("re-renders the current path and query without pushing history", async () => {
        history.replaceState(null, "", "/channel/enimaloc?status=AUTO#settings");

        await CatapultChannel.refresh();

        expect(CatapultSpa.navigate).toHaveBeenCalledWith("channel/enimaloc", false, "?status=AUTO", { fresh: true });
    });

    it("posts through CatapultCsrf and returns the response", async () => {
        const result = await CatapultChannel.postJson("/x", { a: 1 });

        expect(postJson).toHaveBeenCalledWith("/x", { a: 1 });
        expect(result.status).toBe(204);
        expect(document.querySelector("mdui-snackbar")).toBeNull();
    });

    it("shows a snackbar when the mutation fails", async () => {
        postJson.mockResolvedValueOnce(response(403));

        await CatapultChannel.postJson("/x", {});

        const snackbar = document.querySelector("mdui-snackbar");
        expect(snackbar.textContent).toBe("Action failed (403)");
        expect(snackbar.open).toBe(true);
    });

    it("tells each problem of a refused template rather than the status", async () => {
        postJson.mockResolvedValueOnce(response(400, { code: "template_invalid",
            messages: ["Unknown variable NOPE (position 1)", "Never closed (position 9)"] }));

        const result = await CatapultChannel.postJson("/x", {});

        expect(result.status).toBe(400);
        expect(document.querySelector("mdui-snackbar").textContent)
            .toBe("Unknown variable NOPE (position 1)\nNever closed (position 9)");
    });

    it("tells the status for a refusal whose body lists no problem", async () => {
        postJson.mockResolvedValueOnce(response(400, "not json"));

        await CatapultChannel.postJson("/x", {});

        expect(document.querySelector("mdui-snackbar").textContent).toBe("Action failed (400)");
    });

    it("words the failure in the page's language", async () => {
        document.body.dataset.labelActionFailed = "L'action a échoué ({0}).";
        postJson.mockResolvedValueOnce(response(502));

        await CatapultChannel.postJson("/x", {});

        expect(document.querySelector("mdui-snackbar").textContent).toBe("L'action a échoué (502).");
    });

    it("resolves a request that could not be sent to a not-ok answer, telling it", async () => {
        document.body.dataset.labelActionUnreachable = "Injoignable";
        postJson.mockRejectedValueOnce(new TypeError("Failed to fetch"));

        const result = await CatapultChannel.postJson("/x", {});

        expect(result).toEqual({ ok: false, status: 0 });
        expect(document.querySelector("mdui-snackbar").textContent).toBe("Injoignable");
    });

    it("removes a snackbar from the page once it closes", async () => {
        CatapultChannel.showError("boom");
        const snackbar = document.querySelector("mdui-snackbar");

        snackbar.dispatchEvent(new Event("closed"));

        expect(document.querySelector("mdui-snackbar")).toBeNull();
    });
});

describe("postSwitch", () => {
    it("leaves the switch as the user set it when the change goes through", async () => {
        const sw = Object.assign(document.createElement("mdui-switch"), { checked: true });

        await CatapultChannel.postSwitch(sw, "/x", { on: true });

        expect(postJson).toHaveBeenCalledWith("/x", { on: true });
        expect(sw.checked).toBe(true);
    });

    it.each([
        ["refused", () => postJson.mockResolvedValueOnce(response(403))],
        ["not sent", () => postJson.mockRejectedValueOnce(new TypeError("offline"))],
    ])("puts the switch back when the change is %s", async (ignored, fail) => {
        fail();
        const sw = Object.assign(document.createElement("mdui-switch"), { checked: true });

        const result = await CatapultChannel.postSwitch(sw, "/x", {});

        expect(result.ok).toBe(false);
        expect(sw.checked).toBe(false);
    });
});

describe("on / checkedValues", () => {
    it("attaches the handler when the element exists and returns it", () => {
        html(`<button id="b"></button>`);
        const handler = vi.fn();

        const el = CatapultChannel.on("b", "click", handler);
        el.click();

        expect(el.id).toBe("b");
        expect(handler).toHaveBeenCalledOnce();
    });

    it("is a no-op returning null when the element is missing", () => {
        expect(CatapultChannel.on("missing", "click", vi.fn())).toBeNull();
    });

    it("reads checked state off the property, not :checked", () => {
        const root = html(`<i class="sw"></i><i class="sw"></i><i class="sw"></i><i class="other"></i>`);
        const switches = root.querySelectorAll("i");
        Object.assign(switches[0], { checked: true, value: "a" });
        Object.assign(switches[1], { checked: false, value: "b" });
        Object.assign(switches[2], { checked: true, value: "c" });
        Object.assign(switches[3], { checked: true, value: "d" });

        expect(CatapultChannel.checkedValues(root, ".sw")).toEqual(["a", "c"]);
    });
});

describe("bindings list helpers", () => {
    beforeEach(() => {
        html(`
            <ul id="channel-bindings-list">
                <mdui-collapse>
                    <li data-binding-id="b1"></li>
                    <li data-binding-id="b2"></li>
                </mdui-collapse>
                <li id="channel-bindings-empty" class="hidden"></li>
            </ul>`);
    });

    it("finds rows by binding id", () => {
        expect(CatapultChannel.getBindingsElements().map(el => el.dataset.bindingId)).toEqual(["b1", "b2"]);
        expect(CatapultChannel.getBindingElement("b2").dataset.bindingId).toBe("b2");
        expect(CatapultChannel.getBindingElement("nope")).toBeUndefined();
    });

    it("selects the current game in the accordion", () => {
        CatapultChannel.setCurrentGame("b2");

        expect(document.querySelector("mdui-collapse").value).toBe("b2");
    });

    it("leaves the row the visitor opened open when the game played now is told again", () => {
        document.getElementById("channel-bindings-list").dataset.currentGame = "b1";
        const accordion = document.querySelector("mdui-collapse");
        accordion.value = "b2";

        CatapultChannel.setCurrentGame("b1");
        expect(accordion.value).toBe("b2");

        CatapultChannel.setCurrentGame(null);
        expect(accordion.value).toBeNull();
        CatapultChannel.setCurrentGame("b1");
        expect(accordion.value).toBe("b1");
    });

    it("removes a row and reveals the empty state once the last one is gone", () => {
        CatapultChannel.removeBinding("b1");
        expect(CatapultChannel.getBindingsElements()).toHaveLength(1);
        expect(document.getElementById("channel-bindings-empty").classList.contains("hidden")).toBe(true);

        CatapultChannel.removeBinding("b2");
        expect(document.querySelector("mdui-collapse")).toBeNull();
        expect(document.getElementById("channel-bindings-empty").classList.contains("hidden")).toBe(false);
    });

    it("ignores unknown rows", () => {
        CatapultChannel.removeBinding("nope");

        expect(CatapultChannel.getBindingsElements()).toHaveLength(2);
    });

    it("does nothing when the list has no accordion", () => {
        html(`<ul id="channel-bindings-list"><li id="channel-bindings-empty"></li></ul>`);

        expect(() => CatapultChannel.setCurrentGame("b1")).not.toThrow();
    });
});

describe("tab <-> location.hash", () => {
    function tabs(...values) {
        html(`<mdui-tabs id="channel-tabs" data-hash-tabs>${values.map(v => `<mdui-tab value="${v}"></mdui-tab>`).join("")}</mdui-tabs>`);
        const el = document.getElementById("channel-tabs");
        el.value = "overview";
        return el;
    }

    it("restores the tab named by the hash", () => {
        const el = tabs("overview", "settings");
        history.replaceState(null, "", "/channel/enimaloc#settings");

        render();

        expect(el.value).toBe("settings");
    });

    it("ignores a hash naming a tab the viewer doesn't have", () => {
        const el = tabs("overview");
        history.replaceState(null, "", "/channel/enimaloc#settings");

        render();

        expect(el.value).toBe("overview");
    });

    it("mirrors tab changes into the hash, keeping the query", () => {
        const el = tabs("overview", "integrations");
        history.replaceState({ s: 1 }, "", "/channel/enimaloc?page=2");
        render();

        el.value = "integrations";
        el.dispatchEvent(new Event("change"));
        expect(location.search + location.hash).toBe("?page=2#integrations");
        expect(history.state).toEqual({ s: 1 });

        el.value = "overview";
        el.dispatchEvent(new Event("change"));
        expect(location.hash).toBe("");
    });

    it("clears the hash back on the first tab, whatever it is", () => {
        html(`<mdui-tabs data-hash-tabs><mdui-tab value="members"></mdui-tab><mdui-tab value="caches"></mdui-tab></mdui-tabs>`);
        const el = document.querySelector("mdui-tabs");
        el.value = "members";
        history.replaceState(null, "", "/admin#caches");
        render();
        expect(el.value).toBe("caches");

        el.value = "members";
        el.dispatchEvent(new Event("change"));
        expect(location.pathname + location.hash).toBe("/admin");
    });

    it("opens the tab a former tab's hash went into, and names it in the hash", () => {
        history.replaceState(null, "", "/admin#rate-limits");
        html(`<mdui-tabs data-hash-tabs data-hash-aliases='{"rate-limits": "keys"}'><mdui-tab value="members"></mdui-tab><mdui-tab value="keys"></mdui-tab></mdui-tabs>`);
        const el = document.querySelector("mdui-tabs");
        el.value = "members";
        render();

        expect(el.value).toBe("keys");
        expect(location.hash).toBe("#keys");
    });

    it("selects the tab of a hash naming a sub-view", () => {
        history.replaceState(null, "", "/admin#caches/igdb-game-cache");
        html(`<mdui-tabs data-hash-tabs><mdui-tab value="members"></mdui-tab><mdui-tab value="caches"></mdui-tab></mdui-tabs>`);
        const el = document.querySelector("mdui-tabs");
        el.value = "members";
        render();

        expect(el.value).toBe("caches");
    });

    it("keeps the hash when a field or select inside a panel changes", () => {
        history.replaceState(null, "", "/admin#caches/igdb-game-cache");
        html(`<mdui-tabs data-hash-tabs><mdui-tab value="members"></mdui-tab><mdui-tab value="caches"></mdui-tab>
            <mdui-tab-panel value="caches"><mdui-text-field data-admin-search></mdui-text-field>
                <mdui-dialog><mdui-text-field name="name"></mdui-text-field></mdui-dialog></mdui-tab-panel></mdui-tabs>`);
        const el = document.querySelector("mdui-tabs");
        el.value = "members";
        render();

        // mdui's text fields and selects emit a bubbling change on blur, Enter or clear.
        document.querySelector("[data-admin-search]").dispatchEvent(new Event("change", { bubbles: true }));
        document.querySelector('[name="name"]').dispatchEvent(new Event("change", { bubbles: true }));

        expect(location.hash).toBe("#caches/igdb-game-cache");
    });

    it("drops the new dot of the tab opened, and tells catapult-web once", () => {
        html(`<mdui-tabs data-hash-tabs><mdui-tab value="overview"></mdui-tab>
            <mdui-tab value="commands">Commands<mdui-badge slot="badge" data-new-feature="channel.commands"></mdui-badge></mdui-tab></mdui-tabs>`);
        const el = document.querySelector("mdui-tabs");
        el.value = "overview";
        render();
        expect(postJson).not.toHaveBeenCalled();

        el.value = "commands";
        el.dispatchEvent(new Event("change"));
        el.value = "overview";
        el.dispatchEvent(new Event("change"));
        el.value = "commands";
        el.dispatchEvent(new Event("change"));

        expect(document.querySelector("[data-new-feature]")).toBeNull();
        expect(postJson).toHaveBeenCalledTimes(1);
        expect(postJson).toHaveBeenCalledWith("/spa/seen-features/channel.commands");
    });

    it("counts a new tab reached by its hash as opened", () => {
        history.replaceState(null, "", "/channel/enimaloc#commands");
        html(`<mdui-tabs data-hash-tabs><mdui-tab value="overview"></mdui-tab>
            <mdui-tab value="commands"><mdui-badge slot="badge" data-new-feature="channel.commands"></mdui-badge></mdui-tab></mdui-tabs>`);
        document.querySelector("mdui-tabs").value = "overview";

        render();

        expect(document.querySelector("[data-new-feature]")).toBeNull();
        expect(postJson).toHaveBeenCalledWith("/spa/seen-features/channel.commands");
    });

    it("dismisses a one-time notice by its button, and tells catapult-web once", () => {
        html(`<div id="n" data-new-feature="channel.emergency-notice"><button data-new-feature-dismiss>ok</button></div>`);
        render();
        render();

        document.querySelector("[data-new-feature-dismiss]").click();

        expect(document.getElementById("n")).toBeNull();
        expect(postJson).toHaveBeenCalledTimes(1);
        expect(postJson).toHaveBeenCalledWith("/spa/seen-features/channel.emergency-notice");
    });

    it("does nothing on pages without tabs", () => {
        expect(() => render()).not.toThrow();
    });

    describe("a panel built only once shown", () => {
        function lazyTabs() {
            html(`<mdui-tabs id="channel-tabs" data-hash-tabs>
                <mdui-tab value="overview"></mdui-tab><mdui-tab value="settings"></mdui-tab>
                <mdui-tab-panel value="overview"><p id="overview-content"></p></mdui-tab-panel>
                <mdui-tab-panel value="settings"><template data-lazy><p id="settings-content"></p></template></mdui-tab-panel>
            </mdui-tabs>`);
            const el = document.getElementById("channel-tabs");
            el.value = "overview";
            return el;
        }

        it("is built when its tab is first picked, and the page told", () => {
            const el = lazyTabs();
            const shown = vi.fn();
            document.addEventListener("catapult:lazy", shown, { once: true });
            render();
            expect(document.getElementById("settings-content")).toBeNull();

            el.value = "settings";
            el.dispatchEvent(new Event("change"));

            expect(document.getElementById("settings-content")).not.toBeNull();
            expect(shown.mock.calls[0][0].detail.root.getAttribute("value")).toBe("settings");
        });

        it("is built with the page when its hash opens it, before the scripts bind, without telling", () => {
            lazyTabs();
            history.replaceState(null, "", "/channel/enimaloc#settings");
            const shown = vi.fn();
            document.addEventListener("catapult:lazy", shown);
            let seen = null;
            document.addEventListener("catapult:render", () => { seen = document.getElementById("settings-content"); },
                { once: true });

            render();

            expect(seen).not.toBeNull();
            expect(shown).not.toHaveBeenCalled();
            document.removeEventListener("catapult:lazy", shown);
        });
    });
});
