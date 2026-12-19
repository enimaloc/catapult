package fr.enimaloc.catapult.common.template;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Where a text is written (a title, an event's message) and what it may use there: its variables, its named
 * conditions, and whether conditions are read at all.
 */
public record TemplateScope(String id, List<VariableDef> variables, List<VariableDef> conditions,
                            boolean conditionsAllowed) {

    public TemplateScope {
        Objects.requireNonNull(id);
        variables = List.copyOf(variables);
        conditions = List.copyOf(conditions);
    }

    /**
     * Every variable and condition of {@code scopes}, each once (the first definition kept); conditions allowed only
     * when they are in every scope. The id joins theirs with {@code +}; a single scope is itself.
     */
    public static TemplateScope union(TemplateScope... scopes) {
        if (scopes.length == 0) throw new IllegalArgumentException("A union needs at least one scope");
        if (scopes.length == 1) return scopes[0];
        Map<String, VariableDef> variables = new LinkedHashMap<>();
        Map<String, VariableDef> conditions = new LinkedHashMap<>();
        boolean conditionsAllowed = true;
        for (TemplateScope scope : scopes) {
            scope.variables.forEach(def -> variables.putIfAbsent(def.name(), def));
            scope.conditions.forEach(def -> conditions.putIfAbsent(def.name(), def));
            conditionsAllowed &= scope.conditionsAllowed;
        }
        String id = Arrays.stream(scopes).map(TemplateScope::id).distinct().collect(Collectors.joining("+"));
        return new TemplateScope(id, new ArrayList<>(variables.values()), new ArrayList<>(conditions.values()),
                conditionsAllowed);
    }

    /** This scope without what needs an experiment not in {@code open}. */
    public TemplateScope forExperiments(Set<String> open) {
        return new TemplateScope(id, offered(variables, open), offered(conditions, open), conditionsAllowed);
    }

    /** This scope with conditions allowed or not. */
    public TemplateScope withConditions(boolean allowed) {
        return new TemplateScope(id, variables, conditions, allowed);
    }

    /** Whether {@code name} (an alias such as {@code GAME} included) is one of its variables. */
    public boolean hasVariable(String name) {
        String canonical = Template.canonical(name);
        return variables.stream().anyMatch(def -> def.name().equals(canonical));
    }

    /** Whether {@code name} is one of its named conditions. */
    public boolean hasCondition(String name) {
        return conditions.stream().anyMatch(def -> def.name().equals(name));
    }

    private static List<VariableDef> offered(List<VariableDef> defs, Set<String> open) {
        return defs.stream().filter(def -> def.experiment() == null || open.contains(def.experiment())).toList();
    }
}
