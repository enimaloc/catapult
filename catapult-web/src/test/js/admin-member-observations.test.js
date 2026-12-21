/*
 * A debugged member's observed experiments (the "Observed experiments" section of #members/{id}/debug): a variant
 * ticked is observed, unticked stops, the effective select forces the member's variant, Resume lifts a suspension;
 * each goes through catapult-web, then the section is swapped for the fresh one. A refusal is told with the message
 * catapult-web sends, and the control goes back as it was.
 */
import { beforeEach, describe, expect, it, vi } from "vitest";
import { flush, html, load, response } from "./helpers.js";

const ID = "00000000-0000-0000-0000-000000000001";
const XBOX = "xbox.realtime-presence";
const ENABLED = "00000000-0000-0000-0000-0000000000b1";
const FRIEND = "00000000-0000-0000-0000-0000000000b2";

let fetched;
let posted;
let shown;

function section(label = "") {
    return `<section data-observations>
        <div data-observation-experiment data-experiment="${XBOX}">
            <select data-observation-effective>
                <option value="${ENABLED}" selected>enabled</option>
                <option value="${FRIEND}">friend</option>
            </select>
            <input type="checkbox" data-observation-variant value="friend">
            <button data-observation-resume data-variant="peoplehub">Resume</button>
            <span data-label>${label}</span>
        </div>
    </section>`;
}

function page() {
    html(`<mdui-tab-panel value="members">
        <div class="admin-debug" data-debug-member="${ID}" data-error="Failed ({0})">${section()}</div>
    </mdui-tab-panel>`);
    document.dispatchEvent(new CustomEvent("catapult:admin-panel", { detail: { tab: "members" } }));
}

const variant = () => document.querySelector("[data-observation-variant]");

function tick(checked) {
    variant().checked = checked;
    variant().dispatchEvent(new Event("change", { bubbles: true }));
    return flush();
}

beforeEach(async () => {
    history.replaceState(null, "", `/admin#members/${ID}%2Fdebug`);
    fetched = vi.fn(async () => response(200, `<div class="admin-debug">${section("fresh")}</div>`));
    window.fetch = fetched;
    posted = vi.fn(async () => response(204));
    window.CatapultCsrf = { postJson: posted };
    window.CatapultSpa = { navigate: vi.fn(async () => {}) };
    await load("channel-page", "admin-tabs", "admin-member-observations");
    shown = vi.spyOn(window.CatapultChannel, "showError").mockImplementation(() => {});
});

describe("admin-member-observations", () => {
    it("observes a ticked variant, then swaps the section for the fresh one", async () => {
        page();

        await tick(true);

        expect(posted).toHaveBeenCalledWith(`/admin/members/${ID}/debug/observations/observe`,
            { experimentKey: XBOX, variantKey: "friend" });
        expect(fetched.mock.calls.at(-1)[0]).toBe(`/spa/admin/members/${ID}/debug`);
        expect(document.querySelector("[data-label]").textContent).toBe("fresh");
    });

    it("stops an unticked variant", async () => {
        page();

        await tick(false);

        expect(posted).toHaveBeenCalledWith(`/admin/members/${ID}/debug/observations/stop`,
            { experimentKey: XBOX, variantKey: "friend" });
    });

    it("tells a refusal with catapult-web's message, and unticks the variant again", async () => {
        posted.mockResolvedValueOnce(response(409, { message: "At most 3 <b>variants</b>." }));
        page();

        await tick(true);

        expect(shown).toHaveBeenCalledWith("At most 3 <b>variants</b>.");
        expect(variant().checked).toBe(false);
        expect(variant().disabled).toBe(false);
        expect(fetched).not.toHaveBeenCalled();
    });

    it("tells a failure without message by its status", async () => {
        posted.mockResolvedValueOnce(response(502, ""));
        page();

        await tick(true);

        expect(shown).toHaveBeenCalledWith("Failed (502)");
    });

    it("forces the effective variant picked", async () => {
        page();
        const select = document.querySelector("[data-observation-effective]");

        select.value = FRIEND;
        select.dispatchEvent(new Event("change", { bubbles: true }));
        await flush();

        expect(posted).toHaveBeenCalledWith(`/admin/members/${ID}/debug/observations/effective`,
            { experimentKey: XBOX, variantId: FRIEND });
    });

    it("puts the effective select back when the change is refused", async () => {
        posted.mockResolvedValueOnce(response(404, ""));
        page();
        const select = document.querySelector("[data-observation-effective]");

        select.value = FRIEND;
        select.dispatchEvent(new Event("change", { bubbles: true }));
        await flush();

        expect(select.value).toBe(ENABLED);
    });

    it("resumes a suspended observation", async () => {
        page();

        document.querySelector("[data-observation-resume]").click();
        await flush();

        expect(posted).toHaveBeenCalledWith(`/admin/members/${ID}/debug/observations/resume`,
            { experimentKey: XBOX, variantKey: "peoplehub" });
    });
});
