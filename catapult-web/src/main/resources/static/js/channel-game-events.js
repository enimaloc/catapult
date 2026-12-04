/**
 * The "Events" panel of a game card (Overview tab, owner only, game-events experiment). Opened on demand, it reads
 * the card's rules and the stats they can follow from the relay (GET /channel/{name}/bindings/{id}/event-rules),
 * lists them, adds one (a stat followed at every change, or a threshold crossed up or down) and deletes one.
 * Its texts come from the #game-events-labels element's data-label-* attributes; refusals come back as a problem
 * whose code is translated from them.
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

    function labels() {
        return document.getElementById("game-events-labels")?.dataset ?? {};
    }

    function refusal(code, text) {
        if (code === "limit_reached") return text.labelLimitReached;
        if (code === "invalid") return text.labelInvalid;
        return text.labelUnavailable;
    }

    function attach(panel) {
        if (panel.dataset.bound === "true") return;
        panel.dataset.bound = "true";
        const bindingId = panel.closest("[data-binding-id]")?.dataset.bindingId;
        const body = panel.querySelector(".binding-events-body");
        const open = panel.querySelector(".binding-events-open");
        if (!bindingId || !body || !open) return;
        const base = () => `${CatapultChannel.baseUrl()}/bindings/${bindingId}/event-rules`;

        async function load() {
            const text = labels();
            try {
                const answer = await fetch(base(), { headers: { Accept: "application/json" }, credentials: "same-origin" });
                if (!answer.ok) return CatapultChannel.showError(text.labelUnavailable);
                draw(await answer.json(), text);
            } catch (e) {
                CatapultChannel.showError(text.labelUnavailable);
            }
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

        function draw(state, text) {
            body.replaceChildren();
            if (text.labelHint) body.append(el("p", "game-events-hint", text.labelHint));
            const list = el("div", "game-event-rules");
            if (state.rules.length === 0) list.append(el("p", "game-event-empty", text.labelEmpty));
            for (const rule of state.rules) {
                const row = el("div", "game-event-rule");
                row.append(el("span", "game-event-rule-provider", PROVIDERS[rule.provider] ?? rule.provider));
                row.append(el("span", "game-event-rule-label", ruleLabel(rule, text)));
                const remove = el("mdui-button-icon", "game-event-delete");
                remove.setAttribute("icon", "delete");
                remove.setAttribute("aria-label", text.labelDelete ?? "");
                remove.addEventListener("click", async () => {
                    if (await post(`${base()}/${rule.id}/delete`, {}, text)) load();
                });
                row.append(remove);
                list.append(row);
            }
            body.append(list);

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
                const saved = await post(base(), buildRuleRequest(form), text);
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

    function bind() {
        document.querySelectorAll(".binding-events-panel").forEach(attach);
    }

    document.addEventListener("catapult:render", bind);
    document.addEventListener("catapult:lazy", bind);

    return { ruleLabel, buildRuleRequest, bind };
})();
