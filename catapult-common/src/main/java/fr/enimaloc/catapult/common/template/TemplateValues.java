package fr.enimaloc.catapult.common.template;

import java.util.Map;

/**
 * The values a {@link Template} is rendered with. Names are asked as written in the catalogue: the template resolves
 * aliases ({@code GAME} is asked as {@code GAME_NAME}) and {@code HAS_<VAR>} itself before asking.
 */
public interface TemplateValues {

    /**
     * The value of {@code name}, empty when known but absent; null when the name is unknown here.
     *
     * @throws ValueUnavailableException when the name is known but its value can't be read right now
     */
    String value(String name);

    /** The named condition {@code name}; null when it is unknown here. */
    Boolean condition(String name);

    /** Values read from two maps, a name absent from its map unknown. */
    static TemplateValues of(Map<String, String> values, Map<String, Boolean> conditions) {
        return new TemplateValues() {
            @Override
            public String value(String name) {
                return values.get(name);
            }

            @Override
            public Boolean condition(String name) {
                return conditions.get(name);
            }
        };
    }
}
