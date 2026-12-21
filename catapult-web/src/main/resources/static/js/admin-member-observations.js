/**
 * A debugged member's observed experiments: the "Observed experiments" section of the member's debug page
 * (#members/{id}/debug, member-debug.html). Per experiment, a variant ticked is observed beside the effective one and
 * unticked stops; the effective select forces the member's variant; Resume lifts a suspension the provider caused.
 * Each action goes through catapult-web (/admin/members/{id}/debug/observations/{action}), then the section is
 * swapped for the page's fresh one. A refusal is told with the message catapult-web sends (catapult-api's reason, in
 * the admin's language) or by its status, and the control goes back as it was. Listeners are delegated to the page's
 * root, which comes and goes with the sub-view.
 */
window.CatapultAdminMemberObservations = (function () {
    const listening = new WeakSet();

    const member = root => encodeURIComponent(root.dataset.debugMember);

    /** The refusal's message: catapult-web's text when it sent one, else the page's for the status. */
    async function refusalOf(root, response) {
        let message = null;
        try {
            message = (await response?.json())?.message ?? null;
        } catch {
            // no JSON body: the status tells it
        }
        return message ?? CatapultAdminTabs.refusal(root, response?.status);
    }

    /** Swaps the section for the one of the page as it is now. */
    async function refresh(root) {
        let response;
        try {
            response = await fetch(`/spa/admin/members/${member(root)}/debug`);
        } catch {
            return;
        }
        if (!response?.ok) return;
        const fresh = new DOMParser().parseFromString(await response.text(), "text/html")
            .querySelector("[data-observations]");
        root.querySelector("[data-observations]")?.replaceWith(fresh ?? "");
    }

    /** Sends `action`; true when it went through (the section is then refreshed), else told and false. */
    async function act(root, control, action, body) {
        control.disabled = true;
        let response = null;
        try {
            response = await CatapultCsrf.postJson(`/admin/members/${member(root)}/debug/observations/${action}`, body);
        } catch {
            // not sent at all: no status to tell
        }
        if (response?.ok) {
            await refresh(root);
            return true;
        }
        CatapultChannel.showError(await refusalOf(root, response));
        control.disabled = false;
        return false;
    }

    const experimentOf = control => control.closest("[data-observation-experiment]")?.dataset.experiment;

    async function onVariant(root, box) {
        const checked = box.checked;
        const done = await act(root, box, checked ? "observe" : "stop",
            { experimentKey: experimentOf(box), variantKey: box.value });
        if (!done) box.checked = !checked;
    }

    async function onEffective(root, select) {
        const previous = [...select.options].find(option => option.defaultSelected)?.value ?? "";
        const done = await act(root, select, "effective",
            { experimentKey: experimentOf(select), variantId: select.value });
        if (!done) select.value = previous;
    }

    function attach() {
        const root = document.querySelector(".admin-debug");
        if (!root || listening.has(root)) return;
        listening.add(root);
        root.addEventListener("change", event => {
            const box = event.target.closest?.("[data-observation-variant]");
            if (box && root.contains(box)) return void onVariant(root, box);
            const select = event.target.closest?.("[data-observation-effective]");
            if (select && root.contains(select)) onEffective(root, select);
        });
        root.addEventListener("click", event => {
            const button = event.target.closest?.("[data-observation-resume]");
            if (!button || !root.contains(button) || button.disabled) return;
            act(root, button, "resume", { experimentKey: experimentOf(button), variantKey: button.dataset.variant });
        });
    }

    document.addEventListener("catapult:admin-panel", event => {
        if (event.detail.tab === "members") attach();
    });

    return { attach };
})();
