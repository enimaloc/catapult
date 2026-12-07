/**
 * The game events' destinations and rules. In a game card (Overview tab, owner only, game-events experiment), the
 * "Events" panel, opened on demand, reads the card's rules (GET /channel/{name}/bindings/{id}/event-rules) and where
 * each line goes (GET .../event-routes): a grid of lines (match ended, achievements, notable stats, each rule) by
 * destinations (Twitchat, each webhook by its name), a tick saved at once (PUT .../event-routes). A fixed line follows
 * the default until customized; "Back to default" puts it back (POST .../event-routes/reset). The panel also adds and
 * deletes rules. In the Settings tab, the "Default events" card ([data-game-events-defaults]) draws the same grid for
 * the All games and Incomplete game blocks (/channel/{name}/event-routes/defaults).
 * A card whose game reports live (the routes' gsiGame: cs2, dota2) also shows the "Live events (GSI)" block: the
 * steps to set the game up, the file to download (GET /channel/{name}/gsi/{game}.cfg), when the game last reported
 * (GET /channel/{name}/gsi, read again every few seconds while the block is shown) and "Regenerate the token" (POST
 * /channel/{name}/gsi/token, after a confirmation: the old file stops working).
 * Texts come from the #game-events-labels and [data-game-event-route-labels] elements' data-label-* attributes;
 * refusals come back as a problem whose code is translated from them.
 */
window.CatapultGameEvents = (function () {
    /** The providers' own names: proper names, not translated. */
    const PROVIDERS = {
        steam: "Steam", xbox: "Xbox", retroachievements: "RetroAchievements", blizzard: "Blizzard",
        bungie: "Bungie", riot: "Riot", faceit: "FACEIT", chess: "Chess.com / Lichess", osu: "osu!",
        hypixel: "Hypixel", supercell: "Supercell",
    };

    /** A rule as the list shows it: the stat, then "at every change" or its threshold and direction. */
    function ruleLabel(rule, labels) {
        if (rule.threshold == null) return `${rule.statName} · ${labels.labelEvery}`;
        const pattern = rule.direction === "DOWN" ? labels.labelDown : labels.labelUp;
        return `${rule.statName} · ${pattern.replace("{0}", rule.threshold)}`;
    }

    /** The request the form describes: no threshold (an empty field) means no direction either. */
    function buildRuleRequest(form) {
        const f = form.elements;
        const [provider, ...key] = f.stat.value.split("|");
        const raw = f.threshold.value.trim();
        const threshold = raw === "" ? null : Number(raw);
        return {
            provider,
            statKey: key.join("|"),
            threshold,
            direction: threshold == null ? null : f.direction.value,
        };
    }

    function el(tag, className, text) {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text != null) node.textContent = text;
        return node;
    }

    /** The rules' texts and the destinations' ones, whichever element of the page carries them. */
    function labels() {
        return {
            ...(document.querySelector("[data-game-event-route-labels]")?.dataset ?? {}),
            ...(document.getElementById("game-events-labels")?.dataset ?? {}),
        };
    }

    function refusal(code, text) {
        if (code === "limit_reached") return text.labelLimitReached;
        if (code === "invalid") return text.labelInvalid;
        return text.labelUnavailable;
    }

    // ---- Destinations grid -------------------------------------------------------------------------------------

    /** The label key of a line kind: MATCH_ENDED is labelMatchEnded, KILL_SCORED labelKillScored. */
    function lineLabelKey(kind) {
        return "label" + kind.toLowerCase().replace(/(^|_)([a-z0-9])/g, (all, sep, c) => c.toUpperCase());
    }

    /** Whether a destination (a column, or a ticked one) is the given one: by kind, then by webhook, never by place. */
    function sameDestination(a, b) {
        return a.kind === b.kind && (a.kind !== "WEBHOOK" || a.webhookId === b.webhookId);
    }

    /**
     * The columns: every webhook of the member; Twitchat while its widget is connected, or while a line still sends
     * to it (else that tick would be invisible).
     */
    function columns(state) {
        const routedToTwitchat = state.lines.some(line => line.routes.some(route => route.kind === "TWITCHAT"));
        return state.destinations.filter(d => d.kind !== "TWITCHAT" || d.enabled || routedToTwitchat);
    }

    /** "↳ default: Discord, Twitchat" (the Incomplete game block: "follows All games"), by the destinations' names. */
    function followsText(line, destinations, text) {
        const names = line.followsDefault
            .map(ref => destinations.find(d => sameDestination(d, ref))?.name)
            .filter(Boolean);
        const pattern = (line.scope === "INCOMPLETE" ? text.labelFollowsAllGames : text.labelFollows) ?? "{0}";
        return pattern.replace("{0}", names.length ? names.join(", ") : (text.labelNothing ?? ""));
    }

    /** One tick or untick of a line, as the relay takes it. */
    function routeRequest(line, destination, on) {
        return {
            scope: line.scope,
            kind: line.kind,
            ruleId: line.ruleId ?? null,
            destination: destination.kind,
            webhookId: destination.kind === "WEBHOOK" ? destination.webhookId : null,
            on,
        };
    }

    /**
     * "Customize": the first tick of a line copies its default (server side), so ticking a destination it already
     * follows customizes it unchanged. A default sending nowhere: tick then untick the first column, which leaves
     * a customized line sending nowhere.
     */
    function customizeRequests(line, shown) {
        if (line.followsDefault.length > 0) return [routeRequest(line, line.followsDefault[0], true)];
        if (shown.length === 0) return [];
        return [routeRequest(line, shown[0], true), routeRequest(line, shown[0], false)];
    }

    /** Whether the line shows its own boxes: a rule and All games always (no default above them), others customized. */
    function ownsItsBoxes(line) {
        return line.kind === "RULE" || line.scope === "ALL_GAMES" || line.customized;
    }

    /** Opens the channel's Integrations tab (webhooks, Twitchat), the way picking it does. */
    function openIntegrations(event) {
        const tabs = document.querySelector("mdui-tabs[data-hash-tabs]");
        if (!tabs?.querySelector('mdui-tab[value="integrations"]')) return;
        event?.preventDefault();
        tabs.value = "integrations";
        tabs.dispatchEvent(new Event("change"));
        tabs.scrollIntoView?.({ block: "start" });
    }

    function integrationsLink(className, text) {
        const link = el("a", className, text);
        link.href = "#integrations";
        link.addEventListener("click", openIntegrations);
        return link;
    }

    /**
     * Draws a state's grid into `target`. `actions`: send(requests) and reset(line) answer the new state (null when
     * refused, already said), ruleCell(line) gives a rule's label cell and deleteRule(line, run) its delete button,
     * guarded by run (card only); redraw(state) draws it again. Blocks (the defaults' scopes) get a heading row each.
     */
    function drawGrid(target, state, text, actions, blocks) {
        target.replaceChildren();
        const shown = columns(state);
        const lines = shown.length > 0 ? state.lines : state.lines.filter(line => line.kind === "RULE");
        if (shown.length === 0) target.append(integrationsLink("game-event-no-destination", text.labelNoDestination));
        if (lines.length === 0) return;

        const table = el("table", "game-event-grid");
        const head = el("tr");
        head.append(el("th"));
        for (const destination of shown) {
            const cell = el("th", "game-event-destination", destination.name);
            if (!destination.enabled) {
                cell.classList.add("disabled");
                cell.append(el("span", "game-event-destination-disabled", text.labelDestinationDisabled));
            }
            head.append(cell);
        }
        head.append(el("th"));
        table.append(el("thead"));
        table.tHead.append(head);
        const body = el("tbody");
        table.append(body);

        let busy = false;
        async function run(work) {
            if (busy) return;
            busy = true;
            table.classList.add("busy");
            table.querySelectorAll("input, mdui-button, mdui-button-icon").forEach(node => { node.disabled = true; });
            const next = await work();
            busy = false;
            actions.redraw(next ?? state);
        }

        let block = null;
        let liveShown = false;
        for (const line of lines) {
            if (blocks && line.scope !== block) {
                block = line.scope;
                const heading = el("tr", "game-event-block");
                const title = el("th", null, block === "INCOMPLETE" ? text.labelIncomplete : text.labelAllGames);
                title.colSpan = shown.length + 2;
                heading.append(title);
                body.append(heading);
            }
            // The live lines (Game State Integration) of a block come together, under their own sub-heading.
            if (line.group === "live" && !liveShown) {
                liveShown = true;
                const heading = el("tr", "game-event-group");
                const title = el("th", null, text.labelGroupLive ?? "");
                title.colSpan = shown.length + 2;
                heading.append(title);
                body.append(heading);
            } else if (line.group !== "live" && liveShown) {
                liveShown = false;
            }
            const row = el("tr", "game-event-line");
            row.dataset.kind = line.kind;
            if (line.ruleId) row.dataset.ruleId = line.ruleId;
            const name = line.kind === "RULE" ? actions.ruleCell(line) : el("td", "game-event-line-label",
                text[lineLabelKey(line.kind)] ?? line.kind);
            row.append(name);
            // A rule's cell holds its provider and its label: named apart, not run together.
            const parts = [...name.querySelectorAll("span")].map(span => span.textContent);
            const lineName = parts.length > 0 ? parts.join(" · ") : name.textContent;
            const end = el("td", "game-event-line-actions");

            if (!line.available) {
                const cell = el("td", "game-event-unavailable", text.labelLineUnavailable);
                cell.colSpan = shown.length;
                row.append(cell);
            } else if (!ownsItsBoxes(line)) {
                const cell = el("td", "game-event-follows", followsText(line, state.destinations, text));
                cell.colSpan = shown.length;
                row.append(cell);
                const customize = el("mdui-button", "game-event-customize", text.labelCustomize);
                customize.setAttribute("variant", "text");
                customize.addEventListener("click", () => run(() => actions.send(customizeRequests(line, shown))));
                end.append(customize);
            } else {
                for (const destination of shown) {
                    const cell = el("td", "game-event-box");
                    const box = el("input");
                    box.type = "checkbox";
                    box.checked = line.routes.some(route => sameDestination(route, destination));
                    box.setAttribute("aria-label", `${lineName} · ${destination.name}`);
                    box.addEventListener("change", () =>
                        run(() => actions.send([routeRequest(line, destination, box.checked)])));
                    cell.append(box);
                    if (destination.kind === "TWITCHAT" && box.checked && !line.twitchatActionEnabled) {
                        const warning = integrationsLink("game-event-twitchat-warning");
                        warning.title = text.labelTwitchatNoAction ?? "";
                        warning.setAttribute("aria-label", text.labelTwitchatNoAction ?? "");
                        const icon = el("mdui-icon");
                        icon.setAttribute("name", "warning");
                        warning.append(icon);
                        cell.append(warning);
                    }
                    row.append(cell);
                }
                if (line.kind !== "RULE" && line.scope !== "ALL_GAMES") {
                    const reset = el("mdui-button", "game-event-reset", text.labelReset);
                    reset.setAttribute("variant", "text");
                    reset.addEventListener("click", () => run(() => actions.reset(line)));
                    end.append(reset);
                }
            }
            if (line.kind === "RULE" && actions.deleteRule) end.append(actions.deleteRule(line, run));
            row.append(end);
            body.append(row);
        }
        target.append(table);
    }

    // ---- Requests ----------------------------------------------------------------------------------------------

    async function getJson(url) {
        try {
            const answer = await fetch(url, { headers: { Accept: "application/json" }, credentials: "same-origin" });
            return answer.ok ? await answer.json() : null;
        } catch (e) {
            return null;
        }
    }

    /** A JSON request with the CSRF header; the answer's body, or null once its refusal is said. */
    async function sendJson(method, url, payload, text) {
        try {
            const answer = method === "POST"
                ? await CatapultCsrf.postJson(url, payload)
                : await fetch(url, {
                    method,
                    headers: { "Content-Type": "application/json",
                        "X-XSRF-TOKEN": CatapultCsrf.readCookie?.("XSRF-TOKEN") ?? "" },
                    credentials: "same-origin",
                    body: JSON.stringify(payload),
                }).finally(() => window.CatapultSpa?.forget?.());
            if (answer.ok) return await answer.json();
            // A refused tick (feature closed, a card or webhook gone): nothing the member can fix from here.
            CatapultChannel.showError(text.labelUnavailable);
        } catch (e) {
            CatapultChannel.showError(text.labelUnavailable);
        }
        return null;
    }

    /**
     * The ticks of one line, in order. The answer is the state after the last one saved: a later refusal stops there
     * but keeps what the earlier ones changed (null only when none was saved).
     */
    async function sendAll(url, requests, text) {
        let state = null;
        for (const request of requests) {
            const next = await sendJson("PUT", url, request, text);
            if (next == null) break;
            state = next;
        }
        return state;
    }

    // ---- The live events (GSI) block of a card ----------------------------------------------------------------

    /** Where the file goes, in the game's install folder. */
    const GSI_FOLDERS = { cs2: "game/csgo/cfg/", dota2: "game/dota/cfg/gamestate_integration/" };
    const GSI_REFRESH_MS = 5000;

    /** "12 s", "3 min", "2 h": how long ago, as the block says it. */
    function gsiAge(at, now) {
        const seconds = Math.max(0, Math.floor((now - Date.parse(at)) / 1000));
        if (seconds < 60) return `${seconds} s`;
        if (seconds < 3600) return `${Math.floor(seconds / 60)} min`;
        return `${Math.floor(seconds / 3600)} h`;
    }

    /** "Received 12 s ago", or "Nothing received yet" for a game that never reported (or not lately). */
    function gsiStatusText(at, text, now = Date.now()) {
        if (!at) return text.labelGsiNothing ?? "";
        return (text.labelGsiAgo ?? "{0}").replace("{0}", gsiAge(at, now));
    }

    /** A step's text with its folder in a code element: the label holds {0} where the folder goes. */
    function gsiStep(pattern, folder) {
        const item = el("li");
        const [before, after] = (pattern ?? "{0}").split("{0}");
        item.append(before ?? "");
        const code = el("code", null, folder);
        item.append(code, after ?? "");
        return item;
    }

    function gsiBlock(game, text) {
        const base = `${CatapultChannel.baseUrl()}/gsi`;
        const block = el("div", "game-event-gsi");
        block.dataset.game = game;
        block.append(el("h4", "game-event-gsi-title", text.labelGsiTitle));

        const steps = el("ol", "game-event-gsi-steps");
        steps.append(el("li", null, text.labelGsiStepDownload));
        steps.append(gsiStep(text.labelGsiStepFolder, GSI_FOLDERS[game] ?? ""));
        steps.append(el("li", null, text.labelGsiStepRestart));
        block.append(steps);
        if (game === "dota2" && text.labelGsiDotaHint) block.append(el("p", "game-events-hint", text.labelGsiDotaHint));

        const status = el("p", "game-event-gsi-status");
        block.append(status);
        async function refresh() {
            const setup = await getJson(base);
            status.textContent = setup ? gsiStatusText(setup.games?.[game]?.lastReceivedAt, text)
                : (text.labelUnavailable ?? "");
        }

        const actions = el("div", "game-event-gsi-actions");
        const download = el("a", "game-event-gsi-download", text.labelGsiDownload);
        download.href = `${base}/${game}.cfg`;
        download.setAttribute("download", "gamestate_integration_catapult.cfg");
        const regenerate = el("mdui-button", "game-event-gsi-regenerate", text.labelGsiRegenerate);
        regenerate.setAttribute("variant", "text");
        actions.append(download, regenerate);
        block.append(actions);

        // The token is only changed after a confirmation, said in the block itself.
        const confirm = el("div", "game-event-gsi-confirm hidden");
        confirm.append(el("p", null, text.labelGsiRegenerateConfirm));
        const ok = el("mdui-button", "game-event-gsi-confirm-ok", text.labelGsiConfirm);
        const cancel = el("mdui-button", "game-event-gsi-confirm-cancel", text.labelGsiCancel);
        cancel.setAttribute("variant", "text");
        confirm.append(ok, cancel);
        block.append(confirm);
        regenerate.addEventListener("click", () => confirm.classList.remove("hidden"));
        cancel.addEventListener("click", () => confirm.classList.add("hidden"));
        ok.addEventListener("click", async () => {
            confirm.classList.add("hidden");
            try {
                const answer = await CatapultCsrf.postJson(`${base}/token`, {});
                if (!answer.ok) CatapultChannel.showError(text.labelUnavailable);
            } catch (e) {
                CatapultChannel.showError(text.labelUnavailable);
            }
            refresh();
        });

        refresh();
        const timer = setInterval(() => {
            if (!block.isConnected) return clearInterval(timer);
            refresh();
        }, GSI_REFRESH_MS);
        return block;
    }

    // ---- A card's panel ----------------------------------------------------------------------------------------

    function attach(panel) {
        if (panel.dataset.bound === "true") return;
        panel.dataset.bound = "true";
        const bindingId = panel.closest("[data-binding-id]")?.dataset.bindingId;
        const body = panel.querySelector(".binding-events-body");
        const open = panel.querySelector(".binding-events-open");
        if (!bindingId || !body || !open) return;
        const base = () => `${CatapultChannel.baseUrl()}/bindings/${bindingId}`;

        async function load() {
            const text = labels();
            const [rules, routes] = await Promise.all([getJson(`${base()}/event-rules`), getJson(`${base()}/event-routes`)]);
            if (!rules || !routes) return CatapultChannel.showError(text.labelUnavailable);
            draw(rules, routes, text);
        }

        async function post(url, payload, text) {
            try {
                const answer = await CatapultCsrf.postJson(url, payload);
                if (answer.ok) return true;
                const problem = await answer.json().catch(() => null);
                CatapultChannel.showError(refusal(problem?.code, text));
            } catch (e) {
                CatapultChannel.showError(text.labelUnavailable);
            }
            return false;
        }

        function draw(state, routes, text) {
            body.replaceChildren();
            if (text.labelHint) body.append(el("p", "game-events-hint", text.labelHint));
            if (routes.gsiGame) body.append(gsiBlock(routes.gsiGame, text));

            const grid = el("div", "game-event-routes");
            const actions = {
                send: requests => sendAll(`${base()}/event-routes`, requests, text),
                reset: line => sendJson("POST", `${base()}/event-routes/reset`,
                    { scope: line.scope, kind: line.kind }, text),
                redraw: next => drawGrid(grid, next, text, actions, false),
                // A rule as the rules list names it (its stat's own name), else as the routes name it.
                ruleCell: line => {
                    const cell = el("td", "game-event-rule");
                    const rule = state.rules.find(r => r.id === line.ruleId);
                    if (rule) cell.append(el("span", "game-event-rule-provider", PROVIDERS[rule.provider] ?? rule.provider));
                    cell.append(el("span", "game-event-rule-label", rule ? ruleLabel(rule, text) : line.label));
                    return cell;
                },
                // Through the grid's guard: never while a tick is being saved, nor twice.
                deleteRule: (line, run) => {
                    const remove = el("mdui-button-icon", "game-event-delete");
                    remove.setAttribute("icon", "delete");
                    remove.setAttribute("aria-label", text.labelDelete ?? "");
                    remove.addEventListener("click", () => run(async () => {
                        if (await post(`${base()}/event-rules/${line.ruleId}/delete`, {}, text)) await load();
                        return null;
                    }));
                    return remove;
                },
            };
            drawGrid(grid, routes, text, actions, false);
            body.append(grid);
            if (state.rules.length === 0) body.append(el("p", "game-event-empty", text.labelEmpty));

            const form = el("form", "game-event-form");
            const stat = el("select");
            stat.name = "stat";
            stat.setAttribute("aria-label", text.labelStat ?? "");
            for (const option of state.options) {
                const item = el("option", null, `${PROVIDERS[option.provider] ?? option.provider} · ${option.label}`);
                item.value = `${option.provider}|${option.statKey}`;
                item.dataset.numeric = String(option.numeric);
                stat.append(item);
            }
            const threshold = el("input");
            threshold.name = "threshold";
            threshold.type = "number";
            threshold.placeholder = text.labelThreshold ?? "";
            const direction = el("select");
            direction.name = "direction";
            for (const [value, label] of [["UP", text.labelDirectionUp], ["DOWN", text.labelDirectionDown]]) {
                const item = el("option", null, label ?? value);
                item.value = value;
                direction.append(item);
            }
            const numericOnly = () => {
                const numeric = stat.selectedOptions[0]?.dataset.numeric !== "false";
                threshold.disabled = !numeric;
                direction.disabled = !numeric;
                if (!numeric) threshold.value = "";
            };
            stat.addEventListener("change", numericOnly);
            numericOnly();
            const add = el("mdui-button", "game-event-add", text.labelAdd);
            add.setAttribute("variant", "tonal");
            add.disabled = state.rules.length >= state.limit;
            add.addEventListener("click", async () => {
                if (add.disabled) return;
                add.disabled = true;
                const saved = await post(`${base()}/event-rules`, buildRuleRequest(form), text);
                add.disabled = false;
                if (saved) load();
            });
            form.addEventListener("submit", event => event.preventDefault());
            form.append(stat, threshold, direction, add);
            body.append(form);
        }

        open.addEventListener("click", () => {
            const hidden = body.classList.toggle("hidden");
            if (!hidden) load();
        });
    }

    // ---- The settings' "Default events" card -------------------------------------------------------------------

    function attachDefaults(target) {
        if (target.dataset.bound === "true") return;
        target.dataset.bound = "true";
        const base = () => `${CatapultChannel.baseUrl()}/event-routes/defaults`;
        const text = labels();
        const actions = {
            send: requests => sendAll(base(), requests, text),
            reset: line => sendJson("POST", `${base()}/reset`, { scope: line.scope, kind: line.kind }, text),
            redraw: next => drawGrid(target, next, text, actions, true),
        };
        getJson(base()).then(state => {
            if (!state) return CatapultChannel.showError(text.labelUnavailable);
            actions.redraw(state);
        });
    }

    function bind() {
        document.querySelectorAll(".binding-events-panel").forEach(attach);
        document.querySelectorAll("[data-game-events-defaults]").forEach(attachDefaults);
    }

    document.addEventListener("catapult:render", bind);
    document.addEventListener("catapult:lazy", bind);

    return {
        ruleLabel, buildRuleRequest, bind,
        sameDestination, columns, followsText, routeRequest, customizeRequests, gsiStatusText,
    };
})();
