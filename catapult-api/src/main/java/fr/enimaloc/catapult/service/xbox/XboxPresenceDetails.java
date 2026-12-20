package fr.enimaloc.catapult.service.xbox;

import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads the {@code presenceDetails} block that Xbox sends both in a {@code richpresence} RTA event and in a peoplehub
 * {@code presencedetail} answer: one entry per device and title, e.g.
 * {@code {"device":"Scarlett","presenceText":"Minecraft","state":"Active","titleId":"1810924247","isGame":true,"isPrimary":true}}.
 *
 * <p>Neither format is documented by Microsoft: every field may be missing or of another type, and anything this
 * cannot read gives no title rather than a guessed one.
 */
public final class XboxPresenceDetails {

    /** The dashboard's own entries: on screen, but never a game. */
    public static final Set<String> DASHBOARD_TITLE_NAMES = Set.of("Home", "Online");

    private XboxPresenceDetails() {
    }

    /**
     * The games running in {@code presenceDetails}: an entry counts when Xbox flags it a game ({@code isGame}) in the
     * foreground ({@code state} "Active"), with a {@code titleId} outside {@code excludedTitleIds} and a name that is
     * not the dashboard's. The device's primary title comes first, then the order Xbox gave; a title running twice
     * is kept once.
     */
    public static List<XboxActiveTitle> activeTitles(JsonNode presenceDetails, Set<String> excludedTitleIds) {
        if (presenceDetails == null || !presenceDetails.isArray()) {
            return List.of();
        }
        List<XboxActiveTitle> primary = new ArrayList<>();
        List<XboxActiveTitle> others = new ArrayList<>();
        for (JsonNode entry : presenceDetails) {
            if (entry == null || !entry.isObject()) {
                continue;
            }
            if (!flag(entry, "isGame") || !"active".equals(text(entry, "state").toLowerCase(Locale.ROOT))) {
                continue;
            }
            String titleId = text(entry, "titleId");
            String name = text(entry, "presenceText");
            if (name.isBlank()) {
                name = text(entry, "titleName");
            }
            // peoplehub puts "<title> - <rich text>" there: keep the title alone
            String rich = text(entry, "richPresenceText");
            if (!rich.isBlank() && name.endsWith(" - " + rich)) {
                name = name.substring(0, name.length() - rich.length() - 3).trim();
            }
            if (titleId.isBlank() || excludedTitleIds.contains(titleId) || DASHBOARD_TITLE_NAMES.contains(name)) {
                continue;
            }
            XboxActiveTitle title = new XboxActiveTitle(titleId, name.isBlank() ? null : name);
            (flag(entry, "isPrimary") ? primary : others).add(title);
        }
        Map<String, XboxActiveTitle> unique = new LinkedHashMap<>();
        primary.forEach(title -> unique.putIfAbsent(title.titleId(), title));
        others.forEach(title -> unique.putIfAbsent(title.titleId(), title));
        return List.copyOf(unique.values());
    }

    /** A string or number field as text; empty when missing or of another kind. */
    /** richpresence answers in camelCase, peoplehub in PascalCase: either spelling of the field. */
    private static JsonNode field(JsonNode entry, String field) {
        JsonNode value = entry.get(field);
        return value != null ? value : entry.get(Character.toUpperCase(field.charAt(0)) + field.substring(1));
    }

    private static String text(JsonNode entry, String field) {
        JsonNode value = field(entry, field);
        if (value == null || !(value.isString() || value.isNumber())) {
            return "";
        }
        return value.asString().trim();
    }

    /** A boolean field, also accepted as the text {@code "true"}; false when missing. */
    private static boolean flag(JsonNode entry, String field) {
        JsonNode value = field(entry, field);
        if (value == null) {
            return false;
        }
        return value.isBoolean() ? value.booleanValue() : "true".equalsIgnoreCase(text(entry, field));
    }
}
