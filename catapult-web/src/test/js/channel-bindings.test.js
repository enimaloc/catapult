/*
 * An association's reset to default: asked for confirmation, posted, then the page drawn anew.
 */
import { beforeEach, describe, expect, it, vi } from "vitest";
import { flush, html, load, render } from "./helpers.js";

let postJson;
let refresh;

function page() {
    html(`
        <mdui-list id="channel-bindings-list">
            <mdui-collapse-item data-binding-id="b1">
                <mdui-button class="binding-reset-btn"></mdui-button>
            </mdui-collapse-item>
        </mdui-list>
        <mdui-dialog id="binding-reset-dialog">
            <mdui-button class="binding-reset-dismiss"></mdui-button>
            <mdui-button class="binding-reset-confirm"></mdui-button>
        </mdui-dialog>`);
    render();
}

const dialog = () => document.getElementById("binding-reset-dialog");
const click = selector => document.querySelector(selector).click();

beforeEach(async () => {
    postJson = vi.fn(async () => ({ ok: true, status: 204 }));
    refresh = vi.fn(async () => {});
    window.CatapultChannel = { baseUrl: () => "/channel/enimaloc", postJson, refresh };
    window.scrollTo = vi.fn();
    await load("channel-bindings");
});

describe("the reset to default", () => {
    it("asks first, and posts nothing when dismissed", async () => {
        page();

        click(".binding-reset-btn");
        expect(dialog().open).toBe(true);

        click(".binding-reset-dismiss");
        await flush();
        expect(dialog().open).toBe(false);
        expect(postJson).not.toHaveBeenCalled();
    });

    it("posts once confirmed and draws the page anew", async () => {
        page();

        click(".binding-reset-btn");
        click(".binding-reset-confirm");
        await flush();

        expect(postJson).toHaveBeenCalledWith("/channel/bindings/b1/reset", {});
        expect(refresh).toHaveBeenCalledTimes(1);
    });

    it("leaves the page as it is when refused", async () => {
        postJson.mockResolvedValue({ ok: false, status: 403 });
        page();

        click(".binding-reset-btn");
        click(".binding-reset-confirm");
        await flush();

        expect(refresh).not.toHaveBeenCalled();
    });
});

describe("the games to make private on Steam", () => {
    function advisedPage() {
        html(`
            <mdui-card id="steam-private-advice">
                <ul>
                    <li class="steam-private-entry"><strong>Wallpaper Engine</strong>
                        <mdui-button class="steam-private-ack" data-binding-id="b1"></mdui-button></li>
                    <li class="steam-private-entry"><strong>Soundpad</strong>
                        <mdui-button class="steam-private-ack" data-binding-id="b2"></mdui-button></li>
                </ul>
            </mdui-card>
            <mdui-list id="channel-bindings-list">
                <mdui-collapse-item data-binding-id="b1"><mdui-icon class="binding-steam-private-icon"></mdui-icon></mdui-collapse-item>
                <mdui-collapse-item data-binding-id="b2"><mdui-icon class="binding-steam-private-icon"></mdui-icon></mdui-collapse-item>
            </mdui-list>`);
        render();
    }

    const banner = () => document.getElementById("steam-private-advice");
    const ack = id => document.querySelector(`.steam-private-ack[data-binding-id="${id}"]`);
    const icon = id => document.querySelector(`[data-binding-id="${id}"] .binding-steam-private-icon`);

    it("ack removes the icon and the banner entry", async () => {
        advisedPage();

        ack("b1").click();
        await flush();

        expect(postJson).toHaveBeenCalledWith("/channel/enimaloc/bindings/b1/steam-private-ack", {});
        expect(ack("b1")).toBeNull();
        expect(icon("b1")).toBeNull();
        expect(icon("b2")).not.toBeNull();
        expect(banner().hidden).toBe(false);
    });

    it("banner hides when its last entry goes", async () => {
        advisedPage();

        ack("b1").click();
        await flush();
        ack("b2").click();
        await flush();

        expect(banner().hidden).toBe(true);
    });

    it("failed ack keeps everything", async () => {
        postJson.mockResolvedValue({ ok: false, status: 403 });
        advisedPage();

        ack("b1").click();
        await flush();

        expect(ack("b1")).not.toBeNull();
        expect(icon("b1")).not.toBeNull();
        expect(banner().hidden).toBe(false);
    });
});
