/**
 * Shared helpers for the /channel/{username} dashboard fragment scripts
 * (channel-status.js, channel-bindings.js, channel-connections.js,
 * channel-settings.js, channel-dtdd.js) and for channel-events.js, which
 * patches the DOM in place as each SSE event arrives instead of re-fetching
 * the whole fragment.
 *
 * - username()/baseUrl(): a single place deriving the channel username from the
 *   URL, instead of every file re-deriving `location.pathname.split("/")[2]`.
 *   username() is null outside /channel/{username}.
 * - refresh(): re-renders the current fragment, as the server has it now, through the SPA router, preserving
 *   the query string (page/status/source filters) instead of dropping it. No action
 *   of the page uses it: each patches the page itself or through its SSE echo. Only
 *   the mock profile's popout does, for the changes no event carries (mock-popout.js).
 * - postJson(): wraps CatapultCsrf.postJson and surfaces a visible error (in the page's
 *   language) when the mutation didn't succeed or couldn't be sent; postSwitch() also puts
 *   the switch that triggered it back as it was.
 * - on(): the null-guarded addEventListener every optional control needs (owner-only
 *   and provider-dependent elements simply aren't rendered for everyone).
 * - checkedValues(): values of the checked switches under a root.
 */
window.CatapultChannel = (function () {
    function username() {
        const segments = location.pathname.split("/");
        return segments[1] === "channel" && segments[2] ? segments[2] : null;
    }

    function baseUrl() {
        return `/channel/${username()}`;
    }

    async function refresh() {
        // The query goes as the router's `search`: in the path, it would end up in the route's param.
        await CatapultSpa.navigate(location.pathname.replace(/^\/+|\/+$/g, ""), false, location.search, { fresh: true });
    }

    /** Shows `message` in a snackbar, removed from the page once it closes. */
    function showMessage(message) {
        const snackbar = document.createElement("mdui-snackbar");
        snackbar.textContent = message;
        snackbar.addEventListener("closed", () => snackbar.remove());
        snackbar.open = true;
        document.body.appendChild(snackbar);
    }

    /** Shows an error in a snackbar. */
    function showError(message) {
        showMessage(message);
    }

    /** What a refused action says (index.html's body carries it in the page's language), with its status. */
    function actionFailed(status) {
        return (document.body.dataset.labelActionFailed ?? "Action failed ({0})").replace("{0}", status);
    }

    /** What an action that could not reach the server says. */
    function unreachable() {
        return document.body.dataset.labelActionUnreachable ?? "Catapult could not be reached";
    }

    /**
     * What a refusal's problem lists to tell, a line each: a text refused for its template language
     * ({code: "template_invalid", messages: [...]}, each problem in the page's language); null otherwise.
     */
    async function refusalMessages(response) {
        try {
            const problem = await (response.clone ? response.clone() : response).json();
            const messages = Array.isArray(problem?.messages) ? problem.messages.filter(Boolean) : [];
            return messages.length ? messages.join("\n") : null;
        } catch {
            return null;
        }
    }

    /**
     * Posts through CatapultCsrf and tells a failure in a snackbar: a refused template's problems, else the
     * status. Never rejects: a request that could not be sent at all resolves to a not-ok answer with status 0.
     */
    async function postJson(url, body) {
        let response;
        try {
            response = await CatapultCsrf.postJson(url, body);
        } catch {
            showError(unreachable());
            return { ok: false, status: 0 };
        }
        if (!response.ok) {
            showError(await refusalMessages(response) ?? actionFailed(response.status));
        }
        return response;
    }

    /**
     * Posts the change of switch `sw` (already flipped by the user): when it doesn't go through,
     * the switch is put back as it was, so it never shows a state the server doesn't have.
     */
    async function postSwitch(sw, url, body) {
        const wanted = sw.checked;
        const response = await postJson(url, body);
        if (!response.ok) sw.checked = !wanted;
        return response;
    }

    function on(id, type, handler) {
        const el = document.getElementById(id);
        el?.addEventListener(type, handler);
        return el;
    }

    // These are mdui-switch elements, not native checkboxes: the :checked pseudo-class
    // never matches them, so the checked state has to be read off the property.
    function checkedValues(root, selector) {
        return Array.from(root.querySelectorAll(selector)).filter(sw => sw.checked).map(sw => sw.value);
    }

    // GameChangedEvent's visibility (hasGame) and text (#channel-current-game's
    // textContent) are both driven generically now by spa:on/spa:value (see
    // channel.html). Only the accordion's own selected-item binding is left to do by
    // hand, since mdui-collapse's `value` isn't a plain element property Visibility
    // could target with a stable selector (it's the list's first, unlabelled child).
    //
    // Only when the game played now goes to another binding: the same game told again (by a repeated
    // detection, or the state a reconnected stream catches up on) leaves the row the visitor opened open.
    // The list's data-current-game (rendered with the page) is the binding last moved to.
    function setCurrentGame(bindingId) {
        const list = document.getElementById("channel-bindings-list");
        const id = bindingId ?? "";
        if (list.dataset.currentGame === id) return;
        list.dataset.currentGame = id;
        const bindingList = list.children[0];
        if (bindingList) bindingList.value = bindingId;
    }

    function getBindingsElements() {
        return Array.from(document.getElementById("channel-bindings-list").querySelectorAll("[data-binding-id]"));
    }

    function getBindingElement(id) {
        return getBindingsElements().filter(el => el.dataset.bindingId === id).at(0);
    }

    function removeBinding(id) {
        const row = getBindingElement(id);
        if (!row) return;
        row.remove();
        if (getBindingsElements().length === 0) {
            // #channel-bindings-empty is already server-rendered (hidden) with the right
            // translation; nothing left to build or translate by hand here.
            document.getElementById("channel-bindings-list").querySelector("mdui-collapse")?.remove();
            document.getElementById("channel-bindings-empty")?.classList.remove("hidden");
        }
    }

    // The Steam card always renders every sub-view (connected/not-connected chip,
    // has-token/no-token body, save/delete buttons, shared-token checkbox) for the
    // owner, and the Minecraft card every status sub-view (NONE/PENDING/INVITE_REJECTED/
    // ACCEPTED/REMOVED), all toggled generically by each element's own spa:on/spa:
    // switch/spa:value (see channel.html) instead of being created/destroyed per event.
    // The Battle.net card is the same, switching on BattleNetLinkEvent's status, the Ankama card on
    // AnkamaLinkEvent's and the Epic card on EpicLinkEvent's.
    // No handler is needed here for any Steam, Minecraft, Battle.net, Ankama or Epic event.

    return {
        username, baseUrl, refresh, postJson, postSwitch, showError, showMessage, actionFailed, unreachable,
        on, checkedValues,
        getBindingsElements, getBindingElement,
        setCurrentGame,
        removeBinding
    };
})();

// Keeps the active tab of a page's hash-mirrored tabs (data-hash-tabs: the channel's, the admin
// page's) in location.hash. refresh() re-renders the whole fragment without pushing a history
// entry, so the hash survives it and the restore below lands back on the tab the user was on
// (e.g. after the mock popout's re-render) instead of resetting to the first one. Also makes
// each tab directly linkable. A hash may go on with a sub-view after a slash (#caches/<name>, see
// admin-tabs.js); picking another tab drops it.
// A panel built only once shown (lazy.js: the channel's heavy tabs) is built when its tab is first picked, or
// with the page when it opens on it, before the fragment scripts bind (they listen after this one).
// Tells catapult-web a "new" marker was seen: it keeps that per account, so the marker stays gone on
// every device. Best effort: a failed call brings the marker back on the next render, nothing worse.
function markFeatureSeen(key) {
    CatapultCsrf.postJson(`/spa/seen-features/${encodeURIComponent(key)}`).catch(() => {});
}

document.addEventListener("catapult:render", function () {
    // A one-time notice (the Status card's) has a button that dismisses it: same call as a tab's dot.
    document.querySelectorAll("[data-new-feature-dismiss]").forEach(button => {
        if (button.dataset.bound) return;
        button.dataset.bound = "1";
        button.addEventListener("click", () => {
            const notice = button.closest("[data-new-feature]");
            if (!notice) return;
            notice.remove();
            markFeatureSeen(notice.dataset.newFeature);
        });
    });

    const tabs = document.querySelector("mdui-tabs[data-hash-tabs]");
    if (!tabs) return;
    const first = tabs.value;

    // "#caches/igdb-game-cache": the tab, then the sub-view admin-tabs.js opens in it. A former tab's hash
    // (data-hash-aliases) opens the tab it went into, and the hash then names that one.
    const named = location.hash.slice(1).split("/")[0];
    const aliases = JSON.parse(tabs.dataset.hashAliases || "{}");
    const wanted = Object.hasOwn(aliases, named) ? aliases[named] : named;
    if (wanted !== named) history.replaceState(history.state, "", location.pathname + location.search + `#${wanted}`);
    // Non-owners only get the overview tab: ignore a hash naming one they don't have.
    if (wanted && tabs.querySelector(`mdui-tab[value="${CSS.escape(wanted)}"]`)) {
        tabs.value = wanted;
    }
    const panel = () => tabs.querySelector(`mdui-tab-panel[value="${CSS.escape(tabs.value)}"]`);
    window.CatapultLazy?.showIn(panel(), { quiet: true });

    // The tab now shown loses its "new" dot (fragments/new-feature), and catapult-web keeps that
    // per account so it stays gone on every device. Best effort: a failed call brings the dot
    // back on the next render, nothing worse.
    function markSeen() {
        const dot = tabs.querySelector(`mdui-tab[value="${CSS.escape(tabs.value)}"] [data-new-feature]`);
        if (!dot) return;
        dot.remove();
        markFeatureSeen(dot.dataset.newFeature);
    }
    markSeen();

    // mdui's change events bubble (composed): only the tabs' own is a tab switch, not one of a
    // field or select inside a panel, which would drop the sub-view from the hash.
    tabs.addEventListener("change", event => {
        if (event.target !== tabs) return;
        window.CatapultLazy?.showIn(panel());
        const hash = tabs.value === first ? "" : `#${tabs.value}`;
        history.replaceState(history.state, "", location.pathname + location.search + hash);
        markSeen();
    });
});
