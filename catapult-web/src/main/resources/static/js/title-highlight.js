/**
 * Stream title fields (mdui-text-field[data-title-highlight]): their text colored as the template language reads it
 * (template-language.js), against the field's scope (data-template-scope, the member's title): variables in the
 * primary color, a condition's syntax in the tertiary one, what the scope refuses in the error color, underlined, the
 * first problem as the field's error (its data-template-problem-* labels); anything else as plain text, as it will be
 * sent. Without a scope, only what no scope would accept (a condition that doesn't read through, braces never closed)
 * is refused.
 *
 * An <input> can't color part of its text: the field's own text is made transparent (its caret, selection and
 * scrolling stay the input's) and a copy of it, colored, is laid over it, out of the pointer's way. The copy goes in
 * the field's shadow root, where the input is, so it sits exactly on it; it follows the typing, the scrolling and the
 * values set by the page's scripts. Until it is in place (or without it, as in a test) the field shows its text as
 * usual.
 *
 * Its suffix counts the text's own characters out of 140, as catapult-api limits them (TitleTemplate.literalLength):
 * the variables and a condition's syntax left out, a condition by its longer branch, what the scope doesn't know as
 * typed. Past 140 the field is invalid, with its data-title-too-long message.
 */
window.CatapultTitleHighlight = (function () {
    /** Twitch's limit, on the text a title has of its own. */
    const MAX_LENGTH = 140;
    const SELECTOR = "mdui-text-field[data-title-highlight]";
    // On the field itself: wired once, whichever copy of this script (a reloaded one) sees it
    const ATTACHED = Symbol.for("catapult.titleHighlight");

    /** The field's counter and validity: its first problem, else its text's own length past 140. */
    function count(field) {
        const scope = CatapultTemplate.scopeOf(field);
        const length = CatapultTemplate.literalLength(field.value, scope);
        const problems = CatapultTemplate.check(field.value, scope);
        field.suffix = `${length}/${MAX_LENGTH}`;
        const message = problems.length ? CatapultTemplate.message(problems[0], field.dataset)
            : length > MAX_LENGTH ? (field.dataset.titleTooLong || `${length}/${MAX_LENGTH}`) : "";
        if ((field.customValidity ?? "") === message) return;
        field.customValidity = message;
        field.setCustomValidity?.(message);
        field.reportValidity?.();
    }

    /** The mirror's content for `text`, colored against the field's scope. */
    function fill(field, mirror, text) {
        const line = CatapultTemplate.paint(mirror, text, CatapultTemplate.scopeOf(field));
        line.style.whiteSpace = "pre";
        return line;
    }

    /** Lays the mirror on `input`, with its font and padding, the text scrolled as the input's is. */
    function place(field, input, mirror, line) {
        const style = getComputedStyle(input);
        const host = field.getBoundingClientRect();
        const box = input.getBoundingClientRect();
        Object.assign(mirror.style, {
            left: `${box.left - host.left}px`,
            top: `${box.top - host.top}px`,
            width: `${box.width}px`,
            height: `${box.height}px`,
            paddingLeft: style.paddingLeft,
            paddingRight: style.paddingRight,
            font: style.font,
            letterSpacing: style.letterSpacing,
            textAlign: style.textAlign,
            opacity: field.disabled ? "0.38" : "1",
        });
        line.style.transform = `translateX(${-input.scrollLeft}px)`;
    }

    /** Wires `field` once its input is rendered; a field without a shadow root (not upgraded) is left as is. */
    async function attach(field) {
        if (field[ATTACHED]) return;
        field[ATTACHED] = true;
        await customElements.whenDefined?.("mdui-text-field");
        await field.updateComplete;
        const input = field.shadowRoot?.querySelector("input");
        if (!input) return;

        const mirror = document.createElement("div");
        mirror.className = "title-highlight template-highlight";
        Object.assign(mirror.style, {
            position: "absolute",
            pointerEvents: "none",
            overflow: "hidden",
            boxSizing: "border-box",
            display: "flex",
            alignItems: "center",
            color: "rgb(var(--mdui-color-on-surface))",
        });
        mirror.setAttribute("aria-hidden", "true");
        field.shadowRoot.append(mirror);

        let line = fill(field, mirror, field.value);
        const render = () => {
            line = fill(field, mirror, field.value);
            place(field, input, mirror, line);
            count(field);
        };
        const scroll = () => place(field, input, mirror, line);

        // A value set by a script (a live event, a form filled anew) fires no input event: its setter tells it.
        const accessor = valueAccessor(field);
        if (accessor) {
            Object.defineProperty(field, "value", {
                configurable: true,
                get() { return accessor.get.call(this); },
                set(value) {
                    accessor.set.call(this, value);
                    this.updateComplete.then(render);
                },
            });
        }
        field.addEventListener("input", render);
        input.addEventListener("scroll", scroll);
        ["keyup", "click", "select", "focus", "blur"].forEach(type => input.addEventListener(type, scroll));
        if (window.ResizeObserver) new ResizeObserver(scroll).observe(field);
        new MutationObserver(scroll).observe(field, { attributes: true, attributeFilter: ["disabled"] });

        render();
        field.classList.add("title-highlighted");
    }

    /** The `value` accessor `field` inherits from its class. */
    function valueAccessor(field) {
        for (let proto = Object.getPrototypeOf(field); proto; proto = Object.getPrototypeOf(proto)) {
            const descriptor = Object.getOwnPropertyDescriptor(proto, "value");
            if (descriptor?.get && descriptor.set) return descriptor;
        }
        return null;
    }

    function scan(root) {
        if (root.matches?.(SELECTOR)) attach(root);
        root.querySelectorAll?.(SELECTOR).forEach(attach);
    }

    // The fields come with a page, a tab built once picked (lazy.js) or a row a live event adds: all are added nodes.
    new MutationObserver(records => records.forEach(record => record.addedNodes.forEach(node => {
        if (node.nodeType === Node.ELEMENT_NODE) scan(node);
    }))).observe(document.documentElement, { childList: true, subtree: true });
    scan(document);

    return { scan };
})();
