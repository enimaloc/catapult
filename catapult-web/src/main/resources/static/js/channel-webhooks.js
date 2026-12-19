/**
 * The webhooks card of the Integrations tab. The list is read from the relay (GET /channel/{name}/webhooks) and
 * drawn here; the form creates or edits one (every event, or the picked ones; a Discord message only for Discord;
 * an empty URL on an edit keeps the saved one, never shown again; its switch turns it on or off, back on after
 * Catapult disabled it). A creation or a new secret shows the secret once.
 * Refusals come back as a problem whose code is translated from the card's data-label-* attributes. The card sits
 * in the tab's lazy template: it is bound once, on the render or lazy build that brings it. The Discord message is
 * highlighted as typed (template-language.js), its problems listed under it, against its data-template-scope.
 */
window.CatapultWebhooks = (function () {
    const ALL = "*";

    /** The request the form describes; {@code editing}: an empty URL keeps the saved one (null). */
    function buildRequest(form, editing) {
        const f = form.elements;
        const format = f.format.value;
        const all = f["all-events"].checked;
        const events = all ? [ALL]
            : [...form.querySelectorAll('input[name="event"]')].filter(box => box.checked).map(box => box.value);
        const url = f.url.value.trim();
        const content = f.discordContent.value;
        return {
            name: f.name.value.trim(),
            url: url === "" && editing ? null : url,
            format,
            events,
            discordContent: format === "DISCORD" && content.trim() !== "" ? content : null,
            enabled: f.enabled ? f.enabled.checked : null,
        };
    }

    /**
     * Where a refused deletion says the webhook is still used: the games' names (the scope's block for a default),
     * each with its kind of event or its rule's label, joined "a, b and c", in the card's labels.
     */
    function usageMessage(usages, labels) {
        const places = usages.map(usage => {
            const where = usage.scope === "ALL_GAMES" ? labels.labelScopeAllGames
                : usage.scope === "INCOMPLETE" ? labels.labelScopeIncomplete : usage.gameName;
            const kind = usage.line === "RULE" ? usage.ruleLabel
                : labels["labelLine" + usage.line.split("_").map(w => w.charAt(0) + w.slice(1).toLowerCase()).join("")];
            return `${where} (${kind})`;
        });
        const list = places.length < 2 ? places.join("")
            : places.slice(0, -1).join(", ") + " " + labels.labelAnd + " " + places[places.length - 1];
        return labels.labelInUse.replace("{0}", list);
    }

    /** A delivery's outcome: its status's label, with the HTTP code or else the error. */
    function deliveryLabel(delivery, labels) {
        const key = "status" + delivery.status.charAt(0) + delivery.status.slice(1).toLowerCase();
        const name = labels[key] ?? delivery.status;
        const detail = delivery.statusCode ?? delivery.error;
        return detail == null ? name : `${name} (${detail})`;
    }

    function el(tag, className, text) {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text != null) node.textContent = text;
        return node;
    }

    function attach(card) {
        if (card.dataset.bound === "true") return;
        card.dataset.bound = "true";
        const labels = card.dataset;
        const base = () => `${CatapultChannel.baseUrl()}/webhooks`;
        const list = card.querySelector("#webhooks-list");
        const count = card.querySelector("#webhooks-count");
        const form = card.querySelector("#webhook-form");
        const secretBox = card.querySelector("#webhook-secret");
        const deliveriesBox = card.querySelector("#webhook-deliveries");
        let state = null;
        let editing = null;
        const highlightContent = CatapultTemplate.attachTextarea(form.elements.discordContent);

        /** An event's name as the form's checkbox shows it, else its public name. */
        function eventLabel(type) {
            const box = [...form.querySelectorAll('input[name="event"]')].find(input => input.value === type);
            return box?.parentElement?.querySelector("span")?.textContent?.trim() || type;
        }

        async function load() {
            try {
                const answer = await fetch(base(), { headers: { Accept: "application/json" }, credentials: "same-origin" });
                if (!answer.ok) return CatapultChannel.showError(labels.labelUnavailable);
                state = await answer.json();
                draw();
            } catch (e) {
                CatapultChannel.showError(labels.labelUnavailable);
            }
        }

        function draw() {
            list.replaceChildren(...state.webhooks.map(row));
            const atLimit = state.limit != null && state.webhooks.length >= state.limit;
            count.textContent = state.limit == null ? "" : `${state.webhooks.length}/${state.limit}`;
            count.classList.toggle("hidden", state.limit == null);
            card.querySelector("#webhook-add").disabled = atLimit;
        }

        function row(webhook) {
            const line = el("div", "webhook-row");
            line.dataset.id = webhook.id;
            const head = el("div", "webhook-head");
            head.append(el("strong", "webhook-name", webhook.name), el("span", "webhook-format", webhook.format),
                el("span", "webhook-host", webhook.urlHost));
            const status = webhook.enabled ? labels.labelEnabled
                : webhook.disabledReason === "FAILURES" ? labels.labelDisabledFailures : labels.labelDisabled;
            head.append(el("span", "webhook-status", status));
            line.append(head);

            const actions = el("div", "webhook-actions");
            const testEvent = el("select", "webhook-test-event");
            for (const type of state.eventTypes) {
                const option = el("option", null, eventLabel(type));
                option.value = type;
                testEvent.append(option);
            }
            const test = el("mdui-button", "webhook-test", labels.labelTest);
            test.setAttribute("variant", "text");
            test.addEventListener("click", () => sendTest(webhook, testEvent.value));
            const edit = el("mdui-button", "webhook-edit", labels.labelEdit);
            edit.setAttribute("variant", "text");
            edit.addEventListener("click", () => openForm(webhook));
            const history = el("mdui-button", "webhook-history", labels.labelHistory);
            history.setAttribute("variant", "text");
            history.addEventListener("click", () => showDeliveries(webhook));
            const remove = el("mdui-button", "webhook-delete", labels.labelDelete);
            remove.setAttribute("variant", "text");
            remove.addEventListener("click", () => {
                if (remove.dataset.armed !== "true") {
                    remove.dataset.armed = "true";
                    remove.textContent = labels.labelDeleteConfirm;
                    return;
                }
                remove.disabled = true;
                post(`${base()}/${webhook.id}/delete`, {}).then(answer => { if (answer) load(); })
                    .finally(() => { remove.disabled = false; });
            });
            actions.append(testEvent, test, edit, history, remove);
            line.append(actions);
            return line;
        }

        /** Posts {@code body}; the answer when taken, else null after telling why. */
        async function post(url, body) {
            try {
                const answer = await CatapultCsrf.postJson(url, body);
                if (answer.ok) return answer;
                const problem = await answer.json().catch(() => null);
                const code = problem?.code;
                const templateProblems = code === "template_invalid" && Array.isArray(problem.messages)
                    ? problem.messages.filter(Boolean) : [];
                CatapultChannel.showError(templateProblems.length ? templateProblems.join("\n")
                    : code === "webhook_in_use" && Array.isArray(problem.usages)
                    ? usageMessage(problem.usages, labels)
                    : code === "limit_reached" ? labels.labelLimitReached
                    : code === "webhook_url_invalid" ? labels.labelUrlInvalid
                        : answer.status === 429 ? labels.labelTooMany
                        : answer.status === 400 ? labels.labelInvalid : labels.labelUnavailable);
            } catch (e) {
                CatapultChannel.showError(labels.labelUnavailable);
            }
            return null;
        }

        function syncForm() {
            const f = form.elements;
            const all = f["all-events"].checked;
            form.querySelectorAll('input[name="event"]').forEach(box => { box.disabled = all; });
            form.querySelector(".webhook-discord-only")?.classList.toggle("hidden", f.format.value !== "DISCORD");
            narrowContent(all);
        }

        /**
         * The Discord message's scope as catapult-api checks it: the game events' (its data-template-scope-base,
         * always sent) and the subscribed events' (every event's when all are), its help keeping only theirs.
         */
        function narrowContent(all) {
            const content = form.elements.discordContent;
            const base = CatapultTemplate.scopeOf({ dataset: { templateScope: content.dataset.templateScopeBase } });
            if (!base) return;
            const subscribed = [...form.querySelectorAll('input[name="event"]')]
                .filter(box => all || box.checked)
                .map(CatapultTemplate.scopeOf).filter(Boolean);
            const scope = CatapultTemplate.union(base, ...subscribed);
            content.dataset.templateScope = JSON.stringify(scope);
            highlightContent();
            const usable = new Set([...scope.variables, ...(scope.conditionsAllowed ? scope.conditions : [])]
                .map(entry => entry.name));
            form.querySelectorAll("[data-template-name]").forEach(item => {
                item.hidden = !usable.has(item.dataset.templateName);
            });
        }

        function openForm(webhook) {
            editing = webhook ?? null;
            const f = form.elements;
            f.name.value = webhook?.name ?? "";
            f.url.value = "";
            f.url.placeholder = webhook ? (labels.labelUrlKept ?? "").replace("{0}", webhook.urlHost) : "https://";
            f.format.value = webhook?.format ?? "GENERIC";
            if (f.enabled) f.enabled.checked = webhook?.enabled ?? true;
            const events = webhook?.events ?? [ALL];
            f["all-events"].checked = events.includes(ALL);
            form.querySelectorAll('input[name="event"]').forEach(box => { box.checked = events.includes(box.value); });
            f.discordContent.value = webhook?.discordContent ?? "";
            highlightContent();
            secretBox.classList.add("hidden");
            form.classList.remove("hidden");
            syncForm();
        }

        function showSecret(secret) {
            secretBox.querySelector(".webhook-secret-value").textContent = secret;
            secretBox.classList.remove("hidden");
        }

        async function save() {
            const request = buildRequest(form, editing != null);
            const answer = await post(editing ? `${base()}/${editing.id}` : base(), request);
            if (!answer) return;
            const body = await answer.json().catch(() => null);
            form.classList.add("hidden");
            if (body?.secret) showSecret(body.secret);
            editing = null;
            await load();
        }

        async function sendTest(webhook, event) {
            const answer = await post(`${base()}/${webhook.id}/test`, { event });
            if (answer) CatapultChannel.showError(labels.labelTestSent);
        }

        async function showDeliveries(webhook) {
            try {
                const answer = await fetch(`${base()}/${webhook.id}/deliveries`,
                    { headers: { Accept: "application/json" }, credentials: "same-origin" });
                if (!answer.ok) return CatapultChannel.showError(labels.labelUnavailable);
                const deliveries = await answer.json();
                const items = deliveries.map(delivery => {
                    const item = el("div", "webhook-delivery");
                    const when = new Date(delivery.createdAt).toLocaleString();
                    item.append(el("span", "webhook-delivery-when", when),
                        el("span", "webhook-delivery-event", delivery.event + (delivery.test ? " [test]" : "")),
                        el("span", "webhook-delivery-status", deliveryLabel(delivery, {
                            statusSucceeded: labels.labelStatusSucceeded, statusFailed: labels.labelStatusFailed,
                            statusPending: labels.labelStatusPending, statusSending: labels.labelStatusSending,
                            statusCancelled: labels.labelStatusCancelled,
                        })),
                        el("span", "webhook-delivery-duration", delivery.durationMs == null ? "" : `${delivery.durationMs} ms`));
                    return item;
                });
                deliveriesBox.replaceChildren(...(items.length ? items : [el("p", null, labels.labelNoDelivery)]));
                deliveriesBox.classList.remove("hidden");
            } catch (e) {
                CatapultChannel.showError(labels.labelUnavailable);
            }
        }

        card.querySelector("#webhook-add").addEventListener("click", () => openForm(null));
        card.querySelector("#webhook-save").addEventListener("click", save);
        card.querySelector("#webhook-cancel")?.addEventListener("click", () => {
            form.classList.add("hidden");
            editing = null;
        });
        form.addEventListener("change", syncForm);
        form.addEventListener("submit", event => event.preventDefault());
        card.querySelector("#webhook-secret-copy")?.addEventListener("click", () => {
            const secret = secretBox.querySelector(".webhook-secret-value").textContent;
            (navigator.clipboard?.writeText(secret) ?? Promise.reject(new Error("no clipboard")))
                .then(() => CatapultChannel.showError(labels.labelCopied)).catch(() => {});
        });
        load();
    }

    function bind() {
        const card = document.getElementById("channel-webhooks");
        if (card) attach(card);
    }

    document.addEventListener("catapult:render", bind);
    document.addEventListener("catapult:lazy", bind);

    return { attach, buildRequest, deliveryLabel, usageMessage };
})();
