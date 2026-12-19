package fr.enimaloc.catapult.common.template;

import java.util.Objects;

/**
 * A variable or named condition of a {@link TemplateScope}: its name as written, the message key of its description,
 * an example of its value (null for a condition) and the experiment it needs ({@code null}: always offered).
 */
public record VariableDef(String name, String descriptionKey, String example, String experiment) {

    public VariableDef {
        Objects.requireNonNull(name);
        Objects.requireNonNull(descriptionKey);
    }
}
