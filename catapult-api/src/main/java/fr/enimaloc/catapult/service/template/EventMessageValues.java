package fr.enimaloc.catapult.service.template;

import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.common.template.TemplateValues;

import java.util.Map;

/**
 * The values of one event's message: the stream's ({@link StreamVariables#forEvent}, {@code CHANNEL} and
 * {@code BASE_URL} included) first, so that no event field can stand in for them, then the event's own
 * ({@code ACHIEVEMENT_NAME}…). A variable of the event's {@code scope} the event doesn't carry is empty; any other
 * name is unknown (null), left as typed by the template.
 */
public record EventMessageValues(TemplateValues stream, Map<String, String> event, TemplateScope scope)
        implements TemplateValues {

    public EventMessageValues {
        event = Map.copyOf(event);
    }

    /** The game the event names ({@code GAME_NAME}, for {@link StreamVariables#forEvent}), null when none. */
    public static String game(Map<String, String> event) {
        String game = event.get("GAME_NAME");
        return game == null || game.isBlank() ? null : game;
    }

    @Override
    public String value(String name) {
        String value = stream.value(name);
        if (value != null) return value;
        value = event.get(name);
        if (value != null) return value;
        return scope.hasVariable(name) ? "" : null;
    }

    @Override
    public Boolean condition(String name) {
        return stream.condition(name);
    }
}
