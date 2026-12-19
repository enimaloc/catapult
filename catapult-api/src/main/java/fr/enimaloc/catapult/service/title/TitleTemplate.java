package fr.enimaloc.catapult.service.title;

import fr.enimaloc.catapult.common.template.Condition;
import fr.enimaloc.catapult.common.template.Template;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateNode;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.common.template.ValueUnavailableException;

import java.util.List;
import java.util.Optional;

/**
 * The stream title's rules on top of the shared template language ({@link Template}): the text rendered with a
 * {@link TitleContext}, its conditions read only with them on, then trimmed, cut to Twitch's limit and never sent
 * empty nor with a title that couldn't be read.
 */
public final class TitleTemplate {

    /** Twitch refuses a longer title. */
    public static final int MAX_LENGTH = 140;
    /** The most a template may hold as typed, its variables and conditions included. */
    public static final int MAX_TEMPLATE_LENGTH = 500;

    /** Every name a title renders, whatever the member's experiments: what doesn't name one stays as typed. */
    private static final TemplateScope RENDERED = TemplateCatalog.TITLE;

    private TitleTemplate() {
    }

    /**
     * {@code template} rendered, trimmed and cut to Twitch's limit; empty when blank, or when a chosen part uses a
     * title that couldn't be read (better left alone than half-rewritten).
     */
    public static Optional<String> render(String template, TitleContext context, boolean conditions) {
        if (template == null || template.isBlank()) return Optional.empty();
        String result;
        try {
            result = Template.parse(template, conditions).render(context).strip();
        } catch (ValueUnavailableException e) {
            return Optional.empty();
        }
        if (result.codePointCount(0, result.length()) > MAX_LENGTH) {
            result = result.substring(0, result.offsetByCodePoints(0, MAX_LENGTH)).strip();
        }
        // Twitch refuses an empty title
        return result.isEmpty() ? Optional.empty() : Optional.of(result);
    }

    /**
     * The characters {@code template} puts in a title by itself, what {@link #MAX_LENGTH} limits: its variables, a
     * condition's syntax and its comparisons left out, a condition counted by its longer branch; what stays as typed
     * at render (a name the title doesn't know, a condition naming one) is counted as typed. Read with conditions on.
     */
    public static int literalLength(String template) {
        if (template == null) return 0;
        Template parsed = Template.parse(template, true);
        return literalLength(parsed.text(), parsed.nodes());
    }

    private static int literalLength(String text, List<TemplateNode> nodes) {
        int length = 0;
        for (TemplateNode node : nodes) {
            length += switch (node) {
                case TemplateNode.Text t -> t.text().codePointCount(0, t.text().length());
                case TemplateNode.Variable v -> RENDERED.hasVariable(v.name()) ? 0 : asTyped(text, v);
                case TemplateNode.Conditional c -> rendered(c.condition())
                        ? Math.max(literalLength(text, c.whenTrue()), literalLength(text, c.whenFalse()))
                        : asTyped(text, c);
            };
        }
        return length;
    }

    private static int asTyped(String text, TemplateNode node) {
        return text.codePointCount(node.start(), node.start() + node.length());
    }

    /** Whether every name {@code condition} uses is one the title knows: else the condition stays as typed. */
    private static boolean rendered(Condition condition) {
        return switch (condition) {
            case Condition.Named n -> RENDERED.hasCondition(n.name()) || RENDERED.hasVariable(n.name());
            case Condition.Has h -> RENDERED.hasCondition("HAS_" + h.variable()) || RENDERED.hasVariable(h.variable());
            case Condition.Compare c -> RENDERED.hasVariable(c.variable())
                    && (c.operand().kind() != Condition.Operand.Kind.VARIABLE
                    || RENDERED.hasVariable(c.operand().value()));
            case Condition.Not n -> rendered(n.condition());
            case Condition.And a -> rendered(a.left()) && rendered(a.right());
            case Condition.Or o -> rendered(o.left()) && rendered(o.right());
        };
    }
}
