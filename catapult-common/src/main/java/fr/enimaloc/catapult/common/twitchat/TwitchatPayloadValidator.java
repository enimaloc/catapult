package fr.enimaloc.catapult.common.twitchat;

import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatValidationError;
import fr.enimaloc.catapult.common.template.PathProblem;
import fr.enimaloc.catapult.common.template.Template;
import fr.enimaloc.catapult.common.template.TemplateScope;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks payloads against the catalog: a known action, a JSON object, and in FORM mode the
 * schema of its fields (required, type, choices, rows). RAW mode is the streamer's override and
 * only needs to be a JSON object. A select fed live from Twitchat ({@code source}) accepts any
 * value, the list being unknown here; a value containing a {{placeholder}} passes as a number.
 * A required field the form hides ({@code showIf} unmet) isn't required. The template language of
 * every string, keys included, is checked apart ({@link #checkTemplates}): it needs the event's scope.
 */
public final class TwitchatPayloadValidator {

    public static final String FORM = "FORM";
    public static final String RAW = "RAW";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<LinkedHashMap<String, Object>> OBJECT = new TypeReference<>() {
    };
    private static final Pattern SIMPLE_KEY = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*");

    private final TwitchatCatalog catalog;

    public TwitchatPayloadValidator(TwitchatCatalog catalog) {
        this.catalog = catalog;
    }

    public List<TwitchatValidationError> validate(List<TwitchatEventActionDto> payloads) {
        List<TwitchatValidationError> errors = new ArrayList<>();
        for (int i = 0; i < payloads.size(); i++) {
            TwitchatEventActionDto payload = payloads.get(i);
            Optional<TwitchatCatalog.Action> action = payload.action() == null
                    ? Optional.empty() : catalog.action(payload.action());
            if (action.isEmpty()) {
                errors.add(new TwitchatValidationError(i, "action", "Unknown Twitchat action: " + payload.action()));
                continue;
            }
            if (action.get().dataOnly()) {
                errors.add(new TwitchatValidationError(i, "action", "Only returns data, does nothing: " + payload.action()));
                continue;
            }
            if (!FORM.equals(payload.mode()) && !RAW.equals(payload.mode())) {
                errors.add(new TwitchatValidationError(i, "mode", "Expected FORM or RAW"));
                continue;
            }
            Map<String, Object> data;
            try {
                data = parse(payload.dataJson());
            } catch (IllegalArgumentException e) {
                errors.add(new TwitchatValidationError(i, "dataJson", e.getMessage()));
                continue;
            }
            if (FORM.equals(payload.mode())) {
                if (action.get().rawOnly()) {
                    errors.add(new TwitchatValidationError(i, "mode", "This action has no form"));
                } else {
                    validateFields(i, "", action.get().fields(), data, errors);
                }
            }
        }
        return errors;
    }

    /**
     * What the template language refuses in {@code data}'s strings, keys included, in {@code scope}, each with the
     * JSON path of its string ({@code $.message}, {@code $.actions[0].label}, {@code $.user['a.b']}; a key's
     * problem has the path of its member). An {@code {{action:TYPE}}} placeholder is the renderer's, never a
     * problem; numbers, booleans and nulls hold no template.
     */
    public List<PathProblem> checkTemplates(Map<String, Object> data, TemplateScope scope) {
        List<PathProblem> problems = new ArrayList<>();
        checkTemplates("$", data, scope, problems);
        return problems;
    }

    private static void checkTemplates(String path, Object node, TemplateScope scope, List<PathProblem> problems) {
        switch (node) {
            case Map<?, ?> map -> map.forEach((key, value) -> {
                String member = path + step(String.valueOf(key));
                checkTemplates(member, String.valueOf(key), scope, problems);
                checkTemplates(member, value, scope, problems);
            });
            case List<?> list -> {
                for (int i = 0; i < list.size(); i++) {
                    checkTemplates(path + "[" + i + "]", list.get(i), scope, problems);
                }
            }
            case String text -> Template.check(withoutActions(text), scope)
                    .forEach(problem -> problems.add(new PathProblem(path, problem)));
            case null, default -> {
                // no template
            }
        }
    }

    /** {@code text} with each action placeholder blanked out, keeping every other character where it is. */
    private static String withoutActions(String text) {
        Matcher matcher = TwitchatPayloadRenderer.ACTION.matcher(text);
        if (!matcher.find()) return text;
        StringBuilder out = new StringBuilder(text);
        do {
            for (int i = matcher.start(); i < matcher.end(); i++) out.setCharAt(i, ' ');
        } while (matcher.find());
        return out.toString();
    }

    private static String step(String key) {
        return SIMPLE_KEY.matcher(key).matches() ? "." + key
                : "['" + key.replace("\\", "\\\\").replace("'", "\\'") + "']";
    }

    /** {@code dataJson} as an ordered map; IllegalArgumentException unless it's a JSON object. */
    public Map<String, Object> parse(String dataJson) {
        if (dataJson == null || !dataJson.trim().startsWith("{")) {
            throw new IllegalArgumentException("Not a JSON object");
        }
        try {
            return JSON.readValue(dataJson, OBJECT);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Invalid JSON: " + e.getOriginalMessage());
        }
    }

    private void validateFields(int index, String prefix, List<TwitchatCatalog.Field> fields, Map<String, Object> data,
                                List<TwitchatValidationError> errors) {
        for (TwitchatCatalog.Field field : fields) {
            if (field.path() == null) {
                continue;
            }
            String name = prefix + field.path();
            Object value = valueAt(data, field.path());
            if (value == null || value instanceof String text && text.isBlank()) {
                if (field.required() && shown(field, data)) {
                    errors.add(new TwitchatValidationError(index, name, "Required"));
                }
                continue;
            }
            String problem = switch (field.type()) {
                case "text", "textarea" -> value instanceof String ? null : "Expected text";
                case "number" -> value instanceof Number || value instanceof String text && text.contains("{{")
                        ? null : "Expected a number";
                case "switch" -> value instanceof Boolean ? null : "Expected true or false";
                case "select" -> field.options() == null
                        || field.options().stream().anyMatch(option -> option.value().equals(String.valueOf(value)))
                        ? null : "Not one of the choices";
                case "choice" -> field.options() == null
                        || field.options().stream().anyMatch(option -> option.value().equals(JSON.writeValueAsString(value)))
                        ? null : "Not one of the choices";
                case "repeater" -> value instanceof List<?> ? null : "Expected a list";
                case "list" -> value instanceof List<?> items && items.stream().allMatch(String.class::isInstance)
                        ? null : "Expected a list of texts";
                default -> null;
            };
            if (problem != null) {
                errors.add(new TwitchatValidationError(index, name, problem));
            } else if ("repeater".equals(field.type())) {
                List<?> rows = (List<?>) value;
                for (int r = 0; r < rows.size(); r++) {
                    String rowName = name + "[" + r + "]";
                    if (rows.get(r) instanceof Map<?, ?> row) {
                        @SuppressWarnings("unchecked") Map<String, Object> rowData = (Map<String, Object>) row;
                        validateFields(index, rowName + ".", field.fields(), rowData, errors);
                    } else {
                        errors.add(new TwitchatValidationError(index, rowName, "Expected an object"));
                    }
                }
            }
        }
    }

    /**
     * Whether the form shows {@code field}: no condition, or its sibling (in the same row or form,
     * {@code data}) holding one of the values, as the form compares them (text, "" when absent).
     */
    private static boolean shown(TwitchatCatalog.Field field, Map<String, Object> data) {
        TwitchatCatalog.Condition condition = field.showIf();
        if (condition == null || condition.path() == null) {
            return true;
        }
        Object sibling = valueAt(data, condition.path());
        return condition.values().contains(sibling == null ? "" : String.valueOf(sibling));
    }

    /**
     * The keys of {@code data} no field of the form holds, each reported as "Not in the form":
     * the form would drop them. A field covers its path, a json one its whole subtree, and a
     * repeater's rows are checked against its row fields. Mistyped values are validate()'s job.
     */
    public List<TwitchatValidationError> outsideForm(int index, List<TwitchatCatalog.Field> fields, Map<String, Object> data) {
        List<TwitchatValidationError> errors = new ArrayList<>();
        outsideForm(index, "", coverage(fields), data, errors);
        return errors;
    }

    @SuppressWarnings("unchecked")
    private static void outsideForm(int index, String prefix, Map<String, Object> coverage, Map<String, Object> data,
                                    List<TwitchatValidationError> errors) {
        data.forEach((key, value) -> {
            String name = prefix + key;
            Object covered = coverage.get(key);
            if (covered instanceof TwitchatCatalog.Field field) {
                if ("repeater".equals(field.type()) && value instanceof List<?> rows) {
                    for (int r = 0; r < rows.size(); r++) {
                        if (rows.get(r) instanceof Map<?, ?> row) {
                            outsideForm(index, name + "[" + r + "].", coverage(field.fields()), (Map<String, Object>) row, errors);
                        }
                    }
                }
            } else if (covered instanceof Map<?, ?> children && value instanceof Map<?, ?> object) {
                outsideForm(index, name + ".", (Map<String, Object>) children, (Map<String, Object>) object, errors);
            } else if (covered == null || value != null) {
                errors.add(new TwitchatValidationError(index, name, "Not in the form"));
            }
        });
    }

    /** The fields by path step: a Field where one ends (holding all below it), else the next steps. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> coverage(List<TwitchatCatalog.Field> fields) {
        Map<String, Object> root = new LinkedHashMap<>();
        for (TwitchatCatalog.Field field : fields == null ? List.<TwitchatCatalog.Field>of() : fields) {
            if (field.path() == null) {
                continue;
            }
            String[] steps = field.path().split("\\.");
            Map<String, Object> node = root;
            for (int i = 0; i < steps.length - 1 && node != null; i++) {
                Object child = node.computeIfAbsent(steps[i], ignored -> new LinkedHashMap<String, Object>());
                node = child instanceof Map<?, ?> map ? (Map<String, Object>) map : null; // under a field: covered
            }
            if (node != null) {
                node.put(steps[steps.length - 1], field);
            }
        }
        return root;
    }

    /** The value at a dotted path ("user.name"), null when any step is missing. */
    public static Object valueAt(Map<String, Object> data, String path) {
        Object current = data;
        for (String step : path.split("\\.")) {
            if (!(current instanceof Map<?, ?> map)) {
                return null;
            }
            current = map.get(step);
        }
        return current;
    }
}
