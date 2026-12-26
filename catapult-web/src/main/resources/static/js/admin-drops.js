/**
 * The admin drops tab: "Refresh" asks catapult-api to read ttvdrops now and tells what came of it (the campaigns
 * read, or ttvdrops' failure), then patches the tab (admin-tabs.js); a refresh already running is the view's
 * data-error-409. The filter hides the rows whose game and campaign don't contain what is typed. Listeners are
 * delegated to the panel: its content comes and goes. The texts are the view's data-* attributes.
 */
window.CatapultAdminDrops = (function () {
    const TAB = "drops";
    const REFRESH = "/admin/drops/refresh";

    const panelOf = () => document.querySelector(`mdui-tab-panel[value="${TAB}"]`);

    async function refresh(panel, root, button) {
        button.disabled = true;
        let response;
        try {
            response = await CatapultCsrf.postJson(REFRESH, {});
        } catch {
            // not sent at all: no status to tell
        }
        if (!response?.ok) {
            CatapultChannel.showError(CatapultAdminTabs.refusal(root, response?.status));
            button.disabled = false;
            return;
        }
        const outcome = await response.json();
        if (outcome.ok) window.mdui?.snackbar?.({ message: root.dataset.refreshed.replace("{0}", outcome.count) });
        else CatapultChannel.showError(root.dataset.failed.replace("{0}", outcome.error ?? ""));
        await CatapultAdminTabs.patch(panel);
    }

    function filter(root, text) {
        const wanted = (text ?? "").trim().toLowerCase();
        root.querySelectorAll(".admin-drops-row[data-search]").forEach(row => {
            row.hidden = wanted !== "" && !row.dataset.search.includes(wanted);
        });
    }

    function attach() {
        const panel = panelOf();
        if (!panel || panel.dataset.dropsWired) return;
        panel.dataset.dropsWired = "true";

        panel.addEventListener("click", event => {
            const button = event.target.closest(".admin-drops-refresh");
            if (!button || button.disabled) return;
            const root = button.closest(".admin-view");
            if (root) refresh(panel, root, button);
        });
        panel.addEventListener("input", event => {
            if (!event.target.matches(".admin-drops-filter")) return;
            const root = event.target.closest(".admin-view");
            if (root) filter(root, event.target.value);
        });
    }

    document.addEventListener("catapult:render", attach);

    return { attach };
})();
