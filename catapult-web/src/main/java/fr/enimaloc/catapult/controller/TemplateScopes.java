package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.common.template.VariableDef;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A {@link TemplateScope} as the browser's template language reads it (template-language.js, a field's
 * {@code data-template-scope}): {@code {id, variables: [{name, experiment}], conditions: [{name, experiment}],
 * conditionsAllowed}}. The scope given is the one the field is checked against at save, the member's experiments
 * already applied.
 */
public final class TemplateScopes {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private TemplateScopes() {
    }

    /** {@code scope} as the JSON object the browser reads, its keys in that order. */
    public static Map<String, Object> model(TemplateScope scope) {
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("id", scope.id());
        model.put("variables", defs(scope.variables()));
        model.put("conditions", defs(scope.conditions()));
        model.put("conditionsAllowed", scope.conditionsAllowed());
        return model;
    }

    /** {@code scope} written as JSON, for a {@code data-template-scope} attribute. */
    public static String json(TemplateScope scope) {
        return JSON.writeValueAsString(model(scope));
    }

    private static List<Map<String, Object>> defs(List<VariableDef> defs) {
        return defs.stream().map(def -> {
            // not Map.of: the experiment is null when there is none
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", def.name());
            entry.put("experiment", def.experiment());
            return entry;
        }).toList();
    }
}
