/**
 * A debugged member's exchanges page (#members/{id}/debug, the members tab's sub-view admin-tabs.js loads). Its
 * filters (service, direction, outcome, period, status, duration, method, text, grouped calls; a typed one once the
 * typing pauses) and its page go to the query string: the request for the list's
 * fragment and the address bar, which admin-tabs.js hands back to the fragment on a reload. The period's fields are
 * in the browser's local time, the query string in ISO instants (the fragment gives the instants back as
 * data-iso). A filter or a page swaps only [data-debug-results]. A row opens the exchange (a JSON read of it) in
 * the page's dialog, bodies and headers indented when they are JSON, the raw frames as hex dumps, a section it has
 * nothing for hidden. Every text from the exchange reaches the page through textContent. The trace id is shown to
 * be copied: no Sentry organisation or project is configured to build a link from. The recording is deleted once
 * confirmed, then the page goes back to the list. Listeners are delegated to the page's root, which comes and goes
 * with the sub-view.
 * <p>
 * Live: catapult-api tells the admins' pages each exchange stored (DebugExchangeRecorded, {memberId, id}, on the
 * page's live stream, live.js). For this member, with "live" on, on the first page and no exchange open, the list is
 * reloaded, once per burst ({@link LIVE_DELAY}); otherwise the refresh button counts what came meanwhile, until it
 * or a filter reloads the list. When the live stream opens again, what it missed is caught up the same way.
 */
window.CatapultAdminMemberDebug = (function () {
    const FILTERS = ["service", "direction", "outcome", "from", "to", "status", "minDurationMs", "maxDurationMs",
        "method", "filtered", "q"];
    // typed in: the list follows a pause in the typing, not each key
    const TYPED_FILTERS = new Set(["status", "minDurationMs", "maxDurationMs", "method", "q"]);
    const TYPING_DELAY = 400;
    const INSTANT_FILTERS = new Set(["from", "to"]);
    // a select's "all" option: mdui-select never selects an item whose value is blank
    const ALL = "all";
    const listening = new WeakSet();
    let latest = 0; // the latest list asked: an older answer is dropped
    let typing = null; // the pending reload of a filter being typed in
    // reload once a burst of exchanges is over, not once each
    const LIVE_DELAY = 1000;
    let page = Number(new URLSearchParams(location.search).get("page")) || 0; // the page shown
    let unseen = 0; // exchanges stored since the list was last loaded, not shown
    let pending = null; // the pending live reload

    const pad = n => String(n).padStart(2, "0");

    /** The value of a datetime-local field showing `iso` in the browser's local time. */
    function toLocalInput(iso) {
        const date = new Date(iso);
        if (Number.isNaN(date.getTime())) return "";
        return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
    }

    /** The filters set, as the query string they travel in (blank and "all" ones left out, the period as ISO instants). */
    function filterQuery(root) {
        const params = new URLSearchParams();
        for (const name of FILTERS) {
            const field = root.querySelector(`[data-debug-filter="${name}"]`);
            const value = (field?.value ?? "").trim();
            if (value === "" || value === ALL) continue;
            if (INSTANT_FILTERS.has(name)) {
                const date = new Date(value);
                if (!Number.isNaN(date.getTime())) params.set(name, date.toISOString());
            } else {
                params.set(name, value);
            }
        }
        return params;
    }

    const baseUrl = root => `/spa/admin/members/${encodeURIComponent(root.dataset.debugMember)}/debug`;

    async function fetchOrNull(url) {
        try {
            return await fetch(url);
        } catch {
            return null;
        }
    }

    /** Swaps the results for those of the filters set and `asked` page; the address bar follows. */
    async function load(root, askedPage) {
        clearTimeout(pending);
        const params = filterQuery(root);
        if (askedPage > 0) params.set("page", String(askedPage));
        const query = params.toString();
        const asked = ++latest;
        const response = await fetchOrNull(baseUrl(root) + (query ? `?${query}` : ""));
        if (asked !== latest) return;
        const fresh = response?.ok
            ? new DOMParser().parseFromString(await response.text(), "text/html").querySelector("[data-debug-results]")
            : null;
        const current = root.querySelector("[data-debug-results]");
        if (!fresh || !current) {
            CatapultChannel.showError(CatapultAdminTabs.refusal(root, response?.status));
            return;
        }
        current.replaceWith(fresh);
        page = askedPage;
        setUnseen(root, 0);
        history.replaceState(history.state, "", location.pathname + (query ? `?${query}` : "") + location.hash);
    }

    /** `text` indented when it is a JSON object or array, as it is otherwise; null when there is nothing to show. */
    function pretty(text) {
        if (text === null || text === undefined || text === "") return null;
        try {
            const parsed = JSON.parse(text);
            if (parsed !== null && typeof parsed === "object") return JSON.stringify(parsed, null, 2);
        } catch {
            // not JSON: as recorded
        }
        return text;
    }

    /**
     * A frame recorded as lowercase hex, laid out as a hex dump: an eight digits offset then 16 bytes per line. A
     * truncation marker ("…(+N chars)") ends it on its own line; any other text (the "omitted" note) is as it is.
     */
    function hexDump(raw) {
        const match = /^((?:[0-9a-f]{2})*)(…\(\+\d+ chars\))?$/.exec(raw ?? "");
        if (!match) return raw ?? "";
        const bytes = match[1].match(/../g) ?? [];
        const lines = [];
        for (let i = 0; i < bytes.length; i += 16) {
            lines.push(`${i.toString(16).padStart(8, "0")}  ${bytes.slice(i, i + 16).join(" ")}`);
        }
        if (match[2]) lines.push(match[2]);
        return lines.join("\n");
    }

    function show(dialog, name, text) {
        const field = dialog.querySelector(`[data-debug-field="${name}"]`);
        const section = dialog.querySelector(`[data-debug-section="${name}"]`);
        if (field) field.textContent = text ?? "";
        if (section) section.hidden = text === null || text === undefined || text === "";
    }

    function render(dialog, e) {
        dialog.querySelector('[data-debug-field="title"]').textContent = `${e.method ?? ""} ${e.url ?? ""}`.trim();
        dialog.querySelector('[data-debug-field="summary"]').textContent =
            [e.direction, e.service, e.operation, e.status ?? "—", `${e.durationMs} ms`].filter(part => part !== null && part !== undefined && part !== "").join(" · ");
        show(dialog, "requestHeaders", pretty(e.requestHeaders));
        show(dialog, "requestBody", pretty(e.requestBody));
        show(dialog, "responseHeaders", pretty(e.responseHeaders));
        show(dialog, "responseBody", pretty(e.responseBody));
        show(dialog, "requestRaw", e.requestRaw ? hexDump(e.requestRaw) : null);
        show(dialog, "responseRaw", e.responseRaw ? hexDump(e.responseRaw) : null);
        show(dialog, "errorMessage", e.errorMessage);
        show(dialog, "traceId", e.traceId);
        dialog.open = true;
    }

    async function openExchange(root, id) {
        const response = await fetchOrNull(`${baseUrl(root)}/${encodeURIComponent(id)}`);
        if (!response?.ok) {
            CatapultChannel.showError(response?.status === 404 ? root.dataset.labelGone : CatapultAdminTabs.refusal(root, response?.status));
            return;
        }
        render(document.getElementById("admin-debug-detail"), await response.json());
    }

    async function clear(root, button) {
        if (!await CatapultAdminTabs.confirmed(root, root.dataset.clearConfirm)) return;
        const done = await CatapultAdminTabs.post(root, button, `/admin/members/${encodeURIComponent(root.dataset.debugMember)}/debug/clear`, {});
        if (done !== "ok") return;
        button.disabled = false;
        root.querySelector("[data-admin-back]")?.click();
    }

    /** The refresh button's label: the count of the exchanges stored meanwhile, when there are any. */
    function setUnseen(root, count) {
        unseen = count;
        const button = root.querySelector("[data-debug-refresh]");
        if (!button) return;
        button.textContent = count > 0
            ? (button.dataset.labelNew ?? "").replace("{0}", String(count))
            : button.dataset.label ?? button.textContent;
    }

    const live = root => root.querySelector("[data-debug-live]")?.selected !== false;
    const reading = () => document.getElementById("admin-debug-detail")?.open === true;

    /** An exchange stored for the member shown: the list follows, or the refresh button counts it. */
    function onRecorded(data) {
        const root = document.querySelector(".admin-debug");
        if (!root || !root.isConnected || data?.memberId !== root.dataset.debugMember) return;
        if (live(root) && page === 0 && !reading()) {
            clearTimeout(pending);
            pending = setTimeout(() => load(root, 0), LIVE_DELAY);
        } else {
            setUnseen(root, unseen + 1);
        }
    }

    /** The live stream opened again: what it missed is caught up, as an exchange would. */
    function onReopen() {
        const root = document.querySelector(".admin-debug");
        if (root?.isConnected) onRecorded({ memberId: root.dataset.debugMember });
    }

    /** Every filter back to unset, then the list again. */
    function reset(root) {
        clearTimeout(typing);
        root.querySelectorAll("[data-debug-filter]").forEach(field => {
            field.value = field.localName === "mdui-select" ? ALL : "";
        });
        load(root, 0);
    }

    function copy(field) {
        navigator.clipboard?.writeText(field.textContent).then(
            () => window.mdui?.snackbar?.({ message: field.closest("[data-copied]")?.dataset.copied ?? "" }),
            () => {});
    }

    function attach() {
        const root = document.querySelector(".admin-debug");
        if (!root || listening.has(root)) return;
        listening.add(root);
        page = Number(new URLSearchParams(location.search).get("page")) || 0;
        unseen = 0;
        FILTERS.filter(name => INSTANT_FILTERS.has(name)).forEach(name => {
            const field = root.querySelector(`[data-debug-filter="${name}"]`);
            if (field?.dataset.iso) field.value = toLocalInput(field.dataset.iso);
        });
        root.addEventListener("input", event => {
            const field = event.target.closest?.("[data-debug-filter]");
            if (!field || !TYPED_FILTERS.has(field.dataset.debugFilter)) return;
            clearTimeout(typing);
            typing = setTimeout(() => load(root, 0), TYPING_DELAY);
        });
        root.addEventListener("change", event => {
            const field = event.target.closest?.("[data-debug-filter]");
            if (!field) return;
            clearTimeout(typing);
            // picking the selected option again unselects it: it shows "all" again, as it now means
            if (field.localName === "mdui-select" && field.value === "") field.value = ALL;
            load(root, 0);
        });
        root.addEventListener("click", event => {
            const target = event.target.closest?.("[data-debug-page],[data-debug-exchange],[data-debug-clear],[data-debug-copy],[data-debug-close],[data-debug-reset],[data-debug-refresh],[data-debug-live]");
            if (!target || !root.contains(target) || target.disabled) return;
            if (target.hasAttribute("data-debug-page")) load(root, Number(target.dataset.debugPage));
            else if (target.hasAttribute("data-debug-exchange")) openExchange(root, target.dataset.debugExchange);
            else if (target.hasAttribute("data-debug-clear")) clear(root, target);
            else if (target.hasAttribute("data-debug-close")) target.closest("mdui-dialog").open = false;
            else if (target.hasAttribute("data-debug-reset")) reset(root);
            else if (target.hasAttribute("data-debug-refresh")) load(root, page);
            else if (target.hasAttribute("data-debug-live")) {
                // mdui-chip toggles itself on the same click: read it once it did
                setTimeout(() => {
                    if (live(root) && page === 0 && unseen > 0) load(root, 0);
                });
            }
            else copy(target);
        });
    }

    window.CatapultLive?.on("DebugExchangeRecorded", onRecorded);
    window.CatapultLive?.onReopen(onReopen);

    document.addEventListener("catapult:admin-panel", event => {
        if (event.detail.tab === "members") attach();
    });

    return { attach, hexDump, onRecorded };
})();
