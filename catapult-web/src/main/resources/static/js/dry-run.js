/**
 * The banners of a member's dry run (fragments/dry-run.html), rendered with the shell, outside the SPA's #app:
 * - in dry run, "Turn off" opens its confirmation; confirming posts the member's way out (MeDryRunController), then
 *   shows the discreet banner, since they may now switch it back on;
 * - out of it, "Turn on again" opens its confirmation; confirming posts their way back in, then shows the dry run one.
 * Cancelling only closes the dialog. A failure keeps the banner as it was and is told in the standard snackbar
 * (CatapultChannel.postJson). Bound once, when the page loads or on the first render that finds the banners.
 */
window.CatapultDryRun = (function () {
    /** Opens {@code dialog} from {@code openId}; confirming posts to {@code url} and, when it succeeds, runs {@code done}. */
    function bindSwitch(dialog, openId, cancelId, confirmId, url, done) {
        document.getElementById(openId)?.addEventListener("click", () => { dialog.open = true; });
        document.getElementById(cancelId)?.addEventListener("click", () => { dialog.open = false; });

        const confirmButton = document.getElementById(confirmId);
        confirmButton?.addEventListener("click", async () => {
            if (confirmButton.disabled) return;
            confirmButton.disabled = true;
            try {
                // Closed first, so a failure's snackbar isn't hidden behind it.
                dialog.open = false;
                const response = await CatapultChannel.postJson(url, {});
                if (response.ok) done();
            } finally {
                confirmButton.disabled = false;
            }
        });
    }

    function attach() {
        const banner = document.getElementById("dry-run-banner");
        const offBanner = document.getElementById("dry-run-off-banner");
        const disableDialog = document.getElementById("dry-run-dialog");
        const enableDialog = document.getElementById("dry-run-enable-dialog");
        if (!banner || !offBanner || !disableDialog || !enableDialog || banner.dataset.bound) return;
        banner.dataset.bound = "1";

        bindSwitch(disableDialog, "dry-run-disable", "dry-run-cancel", "dry-run-confirm", "/me/dry-run/disable", () => {
            banner.hidden = true;
            offBanner.hidden = false;
        });
        bindSwitch(enableDialog, "dry-run-enable", "dry-run-enable-cancel", "dry-run-enable-confirm",
            "/me/dry-run/enable", () => {
                offBanner.hidden = true;
                banner.hidden = false;
            });
    }

    attach();
    document.addEventListener("catapult:render", attach);

    return { attach };
})();
