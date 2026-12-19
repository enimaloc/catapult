package fr.enimaloc.catapult.common.twitchat;

import fr.enimaloc.catapult.common.dto.twitchat.TwitchatActionType;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatPayload;
import fr.enimaloc.catapult.common.template.Template;
import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.common.template.ValueUnavailableException;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns configured payloads into what Twitchat receives, for one occurrence of an event:
 * {{action:TYPE}} replaced in every string of the data, then the string rendered as a {@link Template}
 * with its conditions ({{GAME_NAME}}, {{HAS_GAME ? [[…]] : [[…]]}}); a name the values don't know stays
 * as typed, a value that can't be read right now renders empty. Actions come first so that no value can
 * smuggle in an action placeholder. An action placeholder
 * resolves to the raw signed token of that Catapult action, minted once per type and only when
 * referenced. A payload referencing an action that doesn't apply right now (or an unknown or
 * malformed one) is skipped whole — never sent with the placeholder — except the buttons of a
 * CUSTOM_CHAT_MESSAGE, dropped one by one so the message itself still goes. Map keys are data
 * like their values: checked and substituted the same way. No data renders as an empty object.
 */
public final class TwitchatPayloadRenderer {

    public static final String CHAT_MESSAGE = "CUSTOM_CHAT_MESSAGE";
    // Permissive on purpose: any {{action:...}}-shaped text must be recognized as an attempted
    // placeholder (keyword in any case, spaces, unknown or wrong-case type) so the payload is
    // skipped, not shipped as is. The type itself still has to match exactly to resolve.
    static final Pattern ACTION = Pattern.compile("\\{\\{\\s*(?i:action)\\s*:\\s*([^}]*?)\\s*\\}\\}");

    private final TemplateValues values;
    private final Set<TwitchatActionType> applicable;
    private final Function<TwitchatActionType, String> tokenMinter;
    private final Map<TwitchatActionType, String> tokens = new EnumMap<>(TwitchatActionType.class);

    public TwitchatPayloadRenderer(TemplateValues values, Set<TwitchatActionType> applicable,
                                   Function<TwitchatActionType, String> tokenMinter) {
        this.values = new Readable(values);
        this.applicable = applicable;
        this.tokenMinter = tokenMinter;
    }

    public Optional<TwitchatPayload> render(String action, Map<String, Object> data) {
        Map<String, Object> kept = data == null ? new LinkedHashMap<>() : new LinkedHashMap<>(data);
        if (CHAT_MESSAGE.equals(action) && kept.get("actions") instanceof List<?> buttons) {
            kept.put("actions", buttons.stream().filter(this::onlyApplicableActions).toList());
        }
        if (!onlyApplicableActions(kept)) {
            return Optional.empty();
        }
        @SuppressWarnings("unchecked") Map<String, Object> rendered = (Map<String, Object>) substitute(kept);
        return Optional.of(new TwitchatPayload(action, rendered));
    }

    private boolean onlyApplicableActions(Object node) {
        return switch (node) {
            case Map<?, ?> map -> map.entrySet().stream().allMatch(entry ->
                    onlyApplicableActions(entry.getKey()) && onlyApplicableActions(entry.getValue()));
            case List<?> list -> list.stream().allMatch(this::onlyApplicableActions);
            case String text -> {
                Matcher matcher = ACTION.matcher(text);
                while (matcher.find()) {
                    TwitchatActionType type = parse(matcher.group(1));
                    if (type == null || !applicable.contains(type)) {
                        yield false;
                    }
                }
                yield true;
            }
            case null, default -> true;
        };
    }

    private Object substitute(Object node) {
        return switch (node) {
            case Map<?, ?> map -> {
                Map<String, Object> copy = new LinkedHashMap<>();
                map.forEach((key, value) -> copy.put(String.valueOf(substitute(key)), substitute(value)));
                yield copy;
            }
            case List<?> list -> {
                List<Object> copy = new ArrayList<>(list.size());
                list.forEach(value -> copy.add(substitute(value)));
                yield copy;
            }
            case String text -> substituteVariables(substituteActions(text));
            case null, default -> node;
        };
    }

    private String substituteActions(String text) {
        return ACTION.matcher(text).replaceAll(match ->
                Matcher.quoteReplacement(tokens.computeIfAbsent(parse(match.group(1)), tokenMinter)));
    }

    private String substituteVariables(String text) {
        return Template.parse(text, true).render(values);
    }

    /** {@code values} where a value that can't be read right now is empty: a message still goes without it. */
    private record Readable(TemplateValues values) implements TemplateValues {

        @Override
        public String value(String name) {
            try {
                return values.value(name);
            } catch (ValueUnavailableException e) {
                return "";
            }
        }

        @Override
        public Boolean condition(String name) {
            return values.condition(name);
        }
    }

    private static TwitchatActionType parse(String name) {
        try {
            return TwitchatActionType.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
