package fr.enimaloc.catapult.common.template;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Converts texts saved before the shared template language (stream titles, Twitchat payloads, Discord messages) into
 * texts the new language renders exactly as the old renderers did: old event names renamed ({@code {{gameName}}} →
 * {@code {{GAME_NAME}}}), and a {@code \} put before each {@code {{} the new language would read but the old one
 * didn't ({@code {{ GAME }}}, {@code {{GAME_NAME}}} in a title, a condition in a Twitchat string, an unknown
 * {@code {{NAME}}}), or after which the old one wrote a {@code \} itself. Each result is checked against the old
 * renderer before it is returned: a text whose render can't be kept is not converted (an empty result).
 *
 * <p>The old renderers are reproduced here as <b>frozen copies</b> ({@link #legacyTitle}, {@link #legacyEvent},
 * {@link #legacyDiscord}) of {@code TitleTemplate}, {@code TwitchatPayloadRenderer} and {@code WebhookBodies} as they
 * were before the shared language, with the names they knew. They must never change: they are what the stored texts
 * meant.
 */
public final class LegacyTemplates {

    // ---- frozen names ----

    /** The old title's variables: any other {@code {{NAME}}} stayed as typed. */
    private static final Set<String> TITLE_VARIABLES = Set.of("GAME", "CATEGORY", "TITLE", "ORIGINAL_TITLE",
            "DROP_NAME", "DROP_END", "GUEST_STARS", "@GUEST_STARS");
    /** The old title's conditions. */
    private static final List<String> TITLE_CONDITIONS = List.of("DROP_ENABLED", "HAS_GAME", "IS_CUSTOM",
            "IS_INCOMPLETE", "IS_NO_GAME", "HAS_TW", "IS_MATURE", "HAS_GUEST_STARS");

    private static final List<String> LIVE_EVENTS = List.of("KILL_SCORED", "PLAYER_DIED", "ASSIST_MADE",
            "MULTIKILL_SCORED", "KILLSTREAK_REACHED", "ROUND_WON", "ROUND_LOST", "MVP_EARNED", "BOMB_PLANTED",
            "BOMB_DEFUSED", "BOMB_EXPLODED", "CLUTCH_WON", "OPENING_KILL", "TEAMMATE_ACE", "MATCH_STARTED",
            "HERO_LEVEL_UP", "ITEM_PURCHASED", "ROSHAN_KILLED", "AEGIS_PICKED_UP", "TIP_RECEIVED", "BUILDING_LOST",
            "BUYBACK_USED");
    private static final List<String> LIVE_VARIABLES = List.of("gameName", "provider", "summary");
    private static final Map<String, List<String>> LIVE_DETAIL_VARIABLES = Map.ofEntries(
            Map.entry("KILL_SCORED", List.of("weapon", "headshot", "roundKill", "streak")),
            Map.entry("PLAYER_DIED", List.of("score", "round")),
            Map.entry("MULTIKILL_SCORED", List.of("kills", "label")),
            Map.entry("ROUND_WON", List.of("score", "reason", "round")),
            Map.entry("ROUND_LOST", List.of("score", "reason", "round")),
            Map.entry("BOMB_PLANTED", List.of("byMember", "by", "side")),
            Map.entry("BOMB_DEFUSED", List.of("byMember", "by", "side")),
            Map.entry("BOMB_EXPLODED", List.of("byMember", "by", "side")),
            Map.entry("CLUTCH_WON", List.of("against")),
            Map.entry("OPENING_KILL", List.of("weapon")),
            Map.entry("TEAMMATE_ACE", List.of("teammate")),
            Map.entry("MATCH_STARTED", List.of("map", "mode", "hero")),
            Map.entry("KILLSTREAK_REACHED", List.of("streak", "label")),
            Map.entry("HERO_LEVEL_UP", List.of("level", "ultimate")),
            Map.entry("ITEM_PURCHASED", List.of("item")),
            Map.entry("ROSHAN_KILLED", List.of("team")),
            Map.entry("AEGIS_PICKED_UP", List.of("snatched")),
            Map.entry("TIP_RECEIVED", List.of("from", "amount")),
            Map.entry("BUILDING_LOST", List.of("building")));
    private static final List<String> MATCH_DETAIL_VARIABLES = List.of("champion", "kda", "lpDelta", "map", "score",
            "eloDelta", "pp", "accuracy", "rank", "opponent", "ratingDelta", "kills", "deaths", "assists", "mvps",
            "mode", "hero");

    /** The names each Twitchat event filled, besides {@code baseUrl} and {@code channel}. */
    private static final Map<String, List<String>> TWITCHAT_VARIABLES = twitchatVariables();

    /** Every name a Discord message read, in the order it replaced them. */
    public static final Set<String> DISCORD_NAMES = discordNames();

    // ---- frozen renderers' patterns ----

    private static final Pattern ACTION = Pattern.compile("\\{\\{\\s*(?i:action)\\s*:\\s*([^}]*?)\\s*\\}\\}");
    private static final Pattern EVENT_VARIABLE = Pattern.compile("\\{\\{\\s*([A-Za-z]+)\\s*\\}\\}");

    /** An action token as Twitchat payloads get them (a UUID), to check a conversion with. */
    private static final String SAMPLE_TOKEN = "3f2a9c1e-8b7d-4e6f-a5c4-0d1e2f3a4b5c";
    /** Every name of every event, Twitchat's own included: a converted event text is checked with them. */
    private static final TemplateScope EVERY_EVENT = TemplateScope.union(TemplateCatalog.allTwitchatEvents().stream()
            .toArray(TemplateScope[]::new));

    private LegacyTemplates() {
    }

    /** The names the old Twitchat payloads of {@code eventKey} ({@code MATCH_ENDED}) filled. */
    public static Set<String> twitchatNames(String eventKey) {
        Set<String> names = new LinkedHashSet<>(TWITCHAT_VARIABLES.getOrDefault(eventKey, List.of()));
        names.add("baseUrl");
        names.add("channel");
        return Set.copyOf(names);
    }

    // ---- conversions ----

    /**
     * {@code legacy}, a stream title of the old language, written so that the new one renders it exactly as the old
     * one did, conditions on or off, for any values; empty when that can't be guaranteed. Conditions are kept as
     * typed: an unknown {@code {{NAME}}} or a condition that never read through is escaped when its render allows.
     */
    public static Optional<String> convertTitle(String legacy) {
        if (legacy == null || !legacy.contains("{{")) return Optional.ofNullable(legacy);
        Set<Integer> variables = new HashSet<>();
        for (int i = legacy.indexOf("{{"); i >= 0; i = legacy.indexOf("{{", i + 1)) {
            for (String name : TITLE_VARIABLES) {
                if (legacy.startsWith("{{" + name + "}}", i)) variables.add(i);
            }
        }
        Set<Integer> ternaries = new HashSet<>();
        Set<Integer> failed = new HashSet<>();
        OldTitle.scan(legacy, 0, ternaries, failed);
        // First the failed conditions escaped (what the save validation accepts), else kept as typed
        for (boolean keepFailed : new boolean[]{false, true}) {
            Set<Integer> conditionals = new HashSet<>(ternaries);
            if (keepFailed) conditionals.addAll(failed);
            Rewrite rewrite = new Rewrite(legacy, legacy, Map.of(), variables, conditionals,
                    keepFailed ? failed : Set.of(), new boolean[]{true, false});
            Optional<String> converted = rewrite.run();
            if (converted.isPresent() && sameTitleRender(legacy, converted.get())) return converted;
        }
        return Optional.empty();
    }

    /**
     * {@code legacy}, a string of an old Twitchat payload whose event filled {@code oldNames}, with those names renamed
     * ({@code {{ gameName }}} → {@code {{ GAME_NAME }}}) and every other {@code {{} the new language would read
     * escaped; {@code {{action:…}}} left as is. Empty when it wouldn't send the same text.
     */
    public static Optional<String> convertEvent(String legacy, Set<String> oldNames) {
        if (legacy == null || !legacy.contains("{{")) return Optional.ofNullable(legacy);
        String analysis = blankActions(legacy);
        Map<Integer, String[]> renamed = new HashMap<>();
        Matcher matcher = EVENT_VARIABLE.matcher(analysis);
        while (matcher.find()) {
            String name = matcher.group(1);
            String now = TemplateCatalog.LEGACY_EVENT_NAMES.get(name);
            if (!oldNames.contains(name) || now == null) continue;
            String typed = matcher.group();
            String inside = typed.substring(2, typed.length() - 2);
            // the spaces the new language tolerates are kept, any other blank dropped
            String replacement = inside.chars().allMatch(ch -> ch == ' ' || Character.isLetter(ch))
                    ? "{{" + inside.replace(name, now) + "}}" : "{{" + now + "}}";
            renamed.put(matcher.start(), new String[]{String.valueOf(matcher.end()), replacement});
        }
        Rewrite rewrite = new Rewrite(legacy, analysis, renamed, renamed.keySet(), Set.of(), Set.of(),
                new boolean[]{true});
        Optional<String> converted = rewrite.run();
        if (converted.isEmpty()) return converted;
        Map<String, String> old = new HashMap<>();
        oldNames.forEach(name -> old.put(name, marker(TemplateCatalog.LEGACY_EVENT_NAMES.getOrDefault(name, name))));
        String expected = legacyEvent(legacy, old, type -> SAMPLE_TOKEN);
        for (boolean conditions : new boolean[]{true, false}) {
            for (boolean empty : new boolean[]{false, true}) {
                String actual = Template.parse(ACTION.matcher(converted.get()).replaceAll(SAMPLE_TOKEN), true)
                        .render(markers(EVERY_EVENT, conditions, empty));
                String wanted = empty ? legacyEvent(legacy, blank(old), type -> SAMPLE_TOKEN) : expected;
                if (!wanted.equals(actual)) return Optional.empty();
            }
        }
        return converted;
    }

    /**
     * {@code legacy}, an old Discord message, for a webhook whose messages now read {@code target}: each old name
     * renamed, or dropped when {@code target} doesn't have it (it always rendered empty there), every other
     * {@code {{} the new language would read escaped. Empty when it wouldn't send the same text.
     */
    public static Optional<String> convertDiscord(String legacy, TemplateScope target) {
        if (legacy == null || !legacy.contains("{{")) return Optional.ofNullable(legacy);
        Map<Integer, String[]> renamed = new HashMap<>();
        Set<Integer> variables = new HashSet<>();
        Map<String, String> old = new LinkedHashMap<>();
        for (String name : DISCORD_NAMES) {
            String now = TemplateCatalog.LEGACY_EVENT_NAMES.get(name);
            boolean kept = now != null && target.hasVariable(now);
            old.put(name, kept ? marker(now) : "");
            String typed = "{{" + name + "}}";
            for (int i = legacy.indexOf(typed); i >= 0; i = legacy.indexOf(typed, i + typed.length())) {
                renamed.put(i, new String[]{String.valueOf(i + typed.length()), kept ? "{{" + now + "}}" : ""});
                if (kept) variables.add(i);
            }
        }
        Rewrite rewrite = new Rewrite(legacy, legacy, renamed, variables, Set.of(), Set.of(), new boolean[]{true});
        Optional<String> converted = rewrite.run();
        if (converted.isEmpty()) return converted;
        for (boolean conditions : new boolean[]{true, false}) {
            for (boolean empty : new boolean[]{false, true}) {
                String actual = Template.parse(converted.get(), true).render(markers(target, conditions, empty));
                if (!legacyDiscord(legacy, empty ? blank(old) : old).equals(actual)) return Optional.empty();
            }
        }
        return converted;
    }

    /** A JSON text converted: the text, and how many of its strings were left as they were. */
    public record JsonConversion(String json, int unconvertible) {
    }

    /**
     * Every string of {@code json} (an old Twitchat payload's data, keys included) converted with
     * {@link #convertEvent}; everything else, and every string left as is, kept exactly as written.
     *
     * @throws IllegalArgumentException when a string of it doesn't read as JSON
     */
    public static JsonConversion convertJson(String json, Set<String> oldNames) {
        StringBuilder out = new StringBuilder(json.length());
        int unconvertible = 0;
        int i = 0;
        while (i < json.length()) {
            char ch = json.charAt(i);
            if (ch != '"') {
                out.append(ch);
                i++;
                continue;
            }
            int end = stringEnd(json, i);
            String typed = json.substring(i, end);
            String value = decode(typed);
            Optional<String> converted = convertEvent(value, oldNames);
            if (converted.isEmpty()) {
                unconvertible++;
                out.append(typed);
            } else {
                out.append(converted.get().equals(value) ? typed : encode(converted.get()));
            }
            i = end;
        }
        return new JsonConversion(out.toString(), unconvertible);
    }

    /** A payload's data converted: the data, and how many of its strings were left as they were. */
    public record DataConversion(Map<String, Object> data, int unconvertible) {
    }

    /** Every string of {@code data}, keys included, converted with {@link #convertEvent}; the rest as it is. */
    public static DataConversion convertData(Map<String, Object> data, Set<String> oldNames) {
        int[] unconvertible = {0};
        @SuppressWarnings("unchecked") Map<String, Object> converted =
                (Map<String, Object>) convertNode(data, oldNames, unconvertible);
        return new DataConversion(converted, unconvertible[0]);
    }

    private static Object convertNode(Object node, Set<String> oldNames, int[] unconvertible) {
        return switch (node) {
            case Map<?, ?> map -> {
                Map<String, Object> copy = new LinkedHashMap<>();
                map.forEach((key, value) -> copy.put((String) convertNode(String.valueOf(key), oldNames, unconvertible),
                        convertNode(value, oldNames, unconvertible)));
                yield copy;
            }
            case List<?> list -> {
                List<Object> copy = new ArrayList<>(list.size());
                list.forEach(value -> copy.add(convertNode(value, oldNames, unconvertible)));
                yield copy;
            }
            case String text -> convertEvent(text, oldNames).orElseGet(() -> {
                unconvertible[0]++;
                return text;
            });
            case null, default -> node;
        };
    }

    // ---- frozen renderers ----

    /**
     * The old stream title's render of {@code text} (frozen copy of {@code TitleTemplate.expand}), before trimming:
     * {@code values} by the old names, {@code TITLE}/{@code ORIGINAL_TITLE} absent when they couldn't be read, then
     * null when the render needed them.
     */
    static String legacyTitle(String text, Map<String, String> values, Map<String, Boolean> conditions,
                              boolean conditionsOn) {
        try {
            return OldTitle.expand(text, values, conditions, conditionsOn);
        } catch (OldTitle.UnreadableTitle e) {
            return null;
        }
    }

    /**
     * An old Twitchat string's render (frozen copy of the old {@code TwitchatPayloadRenderer}): each
     * {@code {{action:TYPE}}} its {@code token}, then each {@code {{ name }}} of {@code variables} its value.
     */
    static String legacyEvent(String text, Map<String, String> variables, Function<String, String> token) {
        String withActions = ACTION.matcher(text).replaceAll(match -> Matcher.quoteReplacement(token.apply(match.group(1))));
        return EVENT_VARIABLE.matcher(withActions).replaceAll(match -> {
            String value = variables.get(match.group(1));
            return Matcher.quoteReplacement(value == null ? match.group() : value);
        });
    }

    /** An old Discord message's render (frozen copy of the old {@code WebhookBodies.render}): each exact {@code {{name}}}. */
    static String legacyDiscord(String text, Map<String, String> variables) {
        String out = text;
        for (Map.Entry<String, String> variable : variables.entrySet()) {
            out = out.replace("{{" + variable.getKey() + "}}", variable.getValue());
        }
        return out;
    }

    // ---- checks ----

    /** Whether the new title renders {@code converted} as the old one rendered {@code legacy}, whatever it is given. */
    private static boolean sameTitleRender(String legacy, String converted) {
        List<String> used = TITLE_CONDITIONS.stream().filter(legacy::contains).toList();
        for (boolean on : new boolean[]{true, false}) {
            for (int mask = 0; mask < 1 << used.size(); mask++) {
                Map<String, Boolean> conditions = new HashMap<>();
                for (int c = 0; c < used.size(); c++) conditions.put(used.get(c), (mask & 1 << c) != 0);
                for (int set = 0; set < 3; set++) {
                    Map<String, String> values = new HashMap<>();
                    for (String name : TITLE_VARIABLES) {
                        boolean title = name.equals("TITLE") || name.equals("ORIGINAL_TITLE");
                        if (set == 2 && title) continue;
                        values.put(name, set == 1 ? "" : marker(name));
                    }
                    String actual;
                    try {
                        actual = Template.parse(converted, on).render(titleValues(values, conditions));
                    } catch (ValueUnavailableException e) {
                        actual = null;
                    }
                    String expected = legacyTitle(legacy, values, conditions, on);
                    if (expected == null ? actual != null : !expected.equals(actual)) return false;
                }
            }
        }
        return true;
    }

    /** The values the stream title renders with, as its context answers them. */
    private static TemplateValues titleValues(Map<String, String> values, Map<String, Boolean> conditions) {
        return new TemplateValues() {
            @Override
            public String value(String name) {
                String old = name.equals("GAME_NAME") ? "GAME" : name;
                if (!TITLE_VARIABLES.contains(old)) return null;
                String value = values.get(old);
                if (value == null) throw new ValueUnavailableException(name);
                return value;
            }

            @Override
            public Boolean condition(String name) {
                return TITLE_CONDITIONS.contains(name) ? Boolean.TRUE.equals(conditions.get(name)) : null;
            }
        };
    }

    /** Each variable of {@code scope} its marker (empty when {@code empty}), each condition {@code conditions}. */
    private static TemplateValues markers(TemplateScope scope, boolean conditions, boolean empty) {
        Map<String, String> values = new HashMap<>();
        scope.variables().forEach(def -> values.put(def.name(), empty ? "" : marker(def.name())));
        Map<String, Boolean> named = new HashMap<>();
        scope.conditions().forEach(def -> named.put(def.name(), conditions));
        return TemplateValues.of(values, named);
    }

    private static Map<String, String> blank(Map<String, String> values) {
        Map<String, String> blank = new LinkedHashMap<>();
        values.keySet().forEach(name -> blank.put(name, ""));
        return blank;
    }

    private static String marker(String name) {
        return "⟨" + name + "⟩";
    }

    /** {@code text} with each action placeholder replaced by as many {@code x}: they are replaced before reading. */
    private static String blankActions(String text) {
        Matcher matcher = ACTION.matcher(text);
        if (!matcher.find()) return text;
        StringBuilder out = new StringBuilder(text);
        do {
            for (int i = matcher.start(); i < matcher.end(); i++) out.setCharAt(i, 'x');
        } while (matcher.find());
        return out.toString();
    }

    // ---- the rewrite ----

    /**
     * A text rewritten for the new language: some {@code {{NAME}}} spans {@code renamed} ({start → {end, text}}), a
     * {@code \} put before each {@code {{} preceded by a {@code \} (the new language reads {@code \{{} as an escape),
     * and before each {@code {{} the new language would read and that isn't one of ours: a variable outside
     * {@code variables}, a condition outside {@code conditionals}, a condition that doesn't read through or a name
     * never closed outside {@code keptAsTyped}. Positions are the original text's; {@code analysis} is the text as
     * the new language reads it (actions blanked), of the same length.
     */
    private static final class Rewrite {
        private final String text;
        private final String analysis;
        private final Map<Integer, String[]> renamed;
        private final Set<Integer> variables;
        private final Set<Integer> conditionals;
        private final Set<Integer> keptAsTyped;
        private final boolean[] readings;
        private final Set<Integer> escapes = new HashSet<>();

        Rewrite(String text, String analysis, Map<Integer, String[]> renamed, Set<Integer> variables,
                Set<Integer> conditionals, Set<Integer> keptAsTyped, boolean[] readings) {
            this.text = text;
            this.analysis = analysis;
            this.renamed = renamed;
            this.variables = variables;
            this.conditionals = conditionals;
            this.keptAsTyped = keptAsTyped;
            this.readings = readings;
        }

        /** The rewritten text; what it renders is for the caller to check. */
        Optional<String> run() {
            Set<Integer> unescapable = new HashSet<>();
            while (true) {
                List<Integer> origin = new ArrayList<>();
                String candidate = build(analysis, origin);
                Set<Integer> offending = new LinkedHashSet<>();
                for (boolean conditions : readings) {
                    offending(Template.parse(candidate, conditions).nodes(), origin, offending);
                }
                for (int at : Template.keptAsTyped(candidate)) {
                    int o = origin.get(at);
                    if (!keptAsTyped.contains(o)) offending.add(o);
                }
                boolean added = false;
                for (int o : offending) {
                    if (o < 0 || escapes.contains(o) || unescapable.contains(o)) continue;
                    if (o > 0 && analysis.charAt(o - 1) == '\\') {
                        // "\" then a literal "{{": not writable, its render decides
                        unescapable.add(o);
                    } else {
                        escapes.add(o);
                        added = true;
                    }
                }
                if (!added) return Optional.of(build(text, new ArrayList<>()));
            }
        }

        private void offending(List<TemplateNode> nodes, List<Integer> origin, Set<Integer> offending) {
            for (TemplateNode node : nodes) {
                switch (node) {
                    case TemplateNode.Variable v -> {
                        int o = origin.get(v.start());
                        if (!variables.contains(o)) offending.add(o);
                    }
                    case TemplateNode.Conditional c -> {
                        int o = origin.get(c.start());
                        if (conditionals.contains(o)) {
                            offending(c.whenTrue(), origin, offending);
                            offending(c.whenFalse(), origin, offending);
                        } else {
                            offending.add(o);
                        }
                    }
                    case TemplateNode.Text t -> {
                        // as typed
                    }
                }
            }
        }

        /** {@code source} rewritten, {@code origin} receiving each character's original position (-1 when added). */
        private String build(String source, List<Integer> origin) {
            StringBuilder out = new StringBuilder(source.length() + 8);
            int i = 0;
            while (i < source.length()) {
                String[] span = renamed.get(i);
                // a name dropped writes nothing: no {{ there to escape
                boolean braces = analysis.startsWith("{{", i) && (span == null || !span[1].isEmpty());
                if (braces && (escapes.contains(i) || i > 0 && analysis.charAt(i - 1) == '\\')) {
                    out.append('\\');
                    origin.add(-1);
                }
                if (span != null) {
                    String replacement = span[1];
                    for (int c = 0; c < replacement.length(); c++) {
                        out.append(replacement.charAt(c));
                        origin.add(c == 0 ? i : -1);
                    }
                    i = Integer.parseInt(span[0]);
                    continue;
                }
                out.append(source.charAt(i));
                origin.add(i);
                i++;
            }
            origin.add(source.length());
            return out.toString();
        }
    }

    // ---- JSON strings ----

    /** The end (exclusive) of the JSON string starting at {@code start}. */
    private static int stringEnd(String json, int start) {
        int i = start + 1;
        while (i < json.length()) {
            char ch = json.charAt(i);
            if (ch == '\\') {
                i += 2;
            } else if (ch == '"') {
                return i + 1;
            } else {
                i++;
            }
        }
        throw new IllegalArgumentException("Unterminated JSON string at " + start);
    }

    /** The value of a JSON string as typed, quotes included. */
    private static String decode(String typed) {
        StringBuilder out = new StringBuilder(typed.length());
        for (int i = 1; i < typed.length() - 1; i++) {
            char ch = typed.charAt(i);
            if (ch != '\\') {
                out.append(ch);
                continue;
            }
            char escaped = typed.charAt(++i);
            switch (escaped) {
                case '"', '\\', '/' -> out.append(escaped);
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'u' -> {
                    if (i + 4 >= typed.length()) throw new IllegalArgumentException("Bad JSON escape");
                    try {
                        out.append((char) Integer.parseInt(typed.substring(i + 1, i + 5), 16));
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException("Bad JSON escape", e);
                    }
                    i += 4;
                }
                default -> throw new IllegalArgumentException("Bad JSON escape: \\" + escaped);
            }
        }
        return out.toString();
    }

    /** {@code value} as a JSON string, quotes included. */
    private static String encode(String value) {
        StringBuilder out = new StringBuilder(value.length() + 2).append('"');
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (ch < 0x20) out.append(String.format("\\u%04x", (int) ch));
                    else out.append(ch);
                }
            }
        }
        return out.append('"').toString();
    }

    // ---- frozen names, built ----

    private static Map<String, List<String>> twitchatVariables() {
        Map<String, List<String>> all = new HashMap<>(Map.ofEntries(
                Map.entry("CATEGORY_CHANGED_BY_CATAPULT", List.of("gameName", "previousGameName")),
                Map.entry("CATEGORY_CHANGED_MANUALLY", List.of("gameName", "previousGameName")),
                Map.entry("STREAM_STARTED", List.of()),
                Map.entry("BOT_ENABLED", List.of()),
                Map.entry("BOT_DISABLED", List.of()),
                Map.entry("NO_GAME_DETECTED", List.of()),
                Map.entry("NOTIFICATION", List.of("title", "body", "ctaUrl", "ctaLabel")),
                Map.entry("RAIDED_BY_MEMBER", List.of("raider", "games", "sessionDuration")),
                // Added to dev after this language was designed but shipped before it: its seeded and
                // saved payloads use these camelCase names, so they are converted like the older events'.
                Map.entry("RAIDED_BY_EXTERNAL", List.of("raider", "games", "sessionDuration", "premiumHint")),
                Map.entry("ACHIEVEMENT_UNLOCKED", List.of("gameName", "provider", "achievementName",
                        "achievementDescription", "rarity", "points")),
                Map.entry("STAT_CHANGED", List.of("gameName", "provider", "statName", "oldValue", "newValue")),
                Map.entry("STAT_THRESHOLD_CROSSED",
                        List.of("gameName", "provider", "statName", "oldValue", "newValue", "threshold")),
                Map.entry("MATCH_ENDED", Stream.concat(Stream.of("gameName", "provider", "result", "summary"),
                        MATCH_DETAIL_VARIABLES.stream()).toList())));
        for (String event : LIVE_EVENTS) {
            all.put(event, Stream.concat(LIVE_VARIABLES.stream(),
                    LIVE_DETAIL_VARIABLES.getOrDefault(event, List.of()).stream()).toList());
        }
        return Map.copyOf(all);
    }

    private static Set<String> discordNames() {
        Set<String> names = new LinkedHashSet<>(List.of("channel", "gameName", "previousGameName", "raider", "games",
                "sessionDuration", "provider", "achievementName", "achievementDescription", "rarity", "points",
                "statName", "oldValue", "newValue", "threshold", "result", "summary"));
        names.addAll(MATCH_DETAIL_VARIABLES);
        // a live event's detail, read under its own name
        LIVE_EVENTS.forEach(event -> names.addAll(LIVE_DETAIL_VARIABLES.getOrDefault(event, List.of())));
        return java.util.Collections.unmodifiableSet(names);
    }

    // ---- the old title, frozen ----

    /** A frozen copy of the stream title's renderer before the shared language ({@code TitleTemplate}). */
    private static final class OldTitle {

        /** Where {@code text} (at {@code offset}) holds a ternary that reads through, and one that doesn't. */
        static void scan(String text, int offset, Set<Integer> ternaries, Set<Integer> failed) {
            int i = 0;
            while (i < text.length()) {
                int open = text.indexOf("{{", i);
                if (open < 0) break;
                int close = text.indexOf("}}", open + 2);
                String name = close < 0 ? null : text.substring(open + 2, close);
                Ternary ternary;
                int failedEnd;
                if (name != null && TITLE_VARIABLES.contains(name)) {
                    i = close + 2;
                } else if ((ternary = Ternary.read(text, open)) != null) {
                    ternaries.add(offset + open);
                    scan(text.substring(ternary.whenTrue()[0], ternary.whenTrue()[1] - 2),
                            offset + ternary.whenTrue()[0], ternaries, failed);
                    scan(text.substring(ternary.whenFalse()[0], ternary.whenFalse()[1] - 2),
                            offset + ternary.whenFalse()[0], ternaries, failed);
                    i = ternary.end();
                } else if ((failedEnd = failedTernaryEnd(text, open)) > 0) {
                    failed.add(offset + open);
                    i = failedEnd;
                } else {
                    i = open + 1;
                }
            }
        }

        static String expand(String text, Map<String, String> values, Map<String, Boolean> conditions,
                             boolean conditionsOn) {
            StringBuilder out = new StringBuilder();
            int i = 0;
            while (i < text.length()) {
                int open = text.indexOf("{{", i);
                if (open < 0) {
                    out.append(text, i, text.length());
                    break;
                }
                out.append(text, i, open);
                int close = text.indexOf("}}", open + 2);
                String name = close < 0 ? null : text.substring(open + 2, close);
                Ternary ternary;
                int failed;
                if (name != null && TITLE_VARIABLES.contains(name)) {
                    out.append(value(name, values));
                    i = close + 2;
                } else if (conditionsOn && (ternary = Ternary.read(text, open)) != null) {
                    out.append(expand(ternary.chosen(text, conditions), values, conditions, true));
                    i = ternary.end();
                } else if (conditionsOn && (failed = failedTernaryEnd(text, open)) > 0) {
                    out.append(text, open, failed);
                    i = failed;
                } else {
                    out.append('{');
                    i = open + 1;
                }
            }
            return out.toString();
        }

        private static String value(String name, Map<String, String> values) {
            String value = values.get(name);
            if (value != null) return value;
            if (name.equals("TITLE") || name.equals("ORIGINAL_TITLE")) throw new UnreadableTitle();
            return "";
        }

        private static int failedTernaryEnd(String text, int open) {
            int end = matchingClose(text, open);
            if (end < 0) return -1;
            String span = text.substring(open, end);
            return span.indexOf('?') > 0 && span.contains("[[") ? end : -1;
        }

        private static int matchingClose(String text, int open) {
            int depth = 0;
            int i = open;
            while (i < text.length() - 1) {
                if (text.startsWith("{{", i)) {
                    depth++;
                    i += 2;
                } else if (text.startsWith("}}", i)) {
                    depth--;
                    i += 2;
                    if (depth == 0) return i;
                } else {
                    i++;
                }
            }
            return -1;
        }

        private static final class UnreadableTitle extends RuntimeException {
            UnreadableTitle() {
                super(null, null, false, false);
            }
        }

        private record Ternary(String condition, int[] whenTrue, int[] whenFalse, int end) {

            static Ternary read(String text, int open) {
                int question = text.indexOf('?', open + 2);
                if (question < 0) return null;
                String condition = text.substring(open + 2, question);
                if (new Condition(condition, Map.of()).parse() == null) return null;
                int[] whenTrue = branch(text, skipSpaces(text, question + 1));
                if (whenTrue == null) return null;
                int colon = skipSpaces(text, whenTrue[1]);
                if (colon >= text.length() || text.charAt(colon) != ':') return null;
                int[] whenFalse = branch(text, skipSpaces(text, colon + 1));
                if (whenFalse == null) return null;
                int close = skipSpaces(text, whenFalse[1]);
                if (!text.startsWith("}}", close)) return null;
                return new Ternary(condition, whenTrue, whenFalse, close + 2);
            }

            String chosen(String text, Map<String, Boolean> conditions) {
                int[] chosen = Boolean.TRUE.equals(new Condition(condition, conditions).parse()) ? whenTrue : whenFalse;
                return text.substring(chosen[0], chosen[1] - 2);
            }

            private static int[] branch(String text, int at) {
                if (!text.startsWith("[[", at)) return null;
                int depth = 1;
                int i = at + 2;
                while (i < text.length()) {
                    if (text.startsWith("[[", i)) {
                        depth++;
                        i += 2;
                    } else if (text.startsWith("]]", i)) {
                        depth--;
                        i += 2;
                        if (depth == 0) {
                            while (i < text.length() && text.charAt(i) == ']') i++;
                            return new int[]{at + 2, i};
                        }
                    } else {
                        i++;
                    }
                }
                return null;
            }

            private static int skipSpaces(String text, int i) {
                while (i < text.length() && text.charAt(i) == ' ') i++;
                return i;
            }
        }

        private static final class Condition {
            private final String text;
            private final Map<String, Boolean> conditions;
            private int at;

            Condition(String text, Map<String, Boolean> conditions) {
                this.text = text;
                this.conditions = conditions;
            }

            Boolean parse() {
                Boolean value = or();
                spaces();
                return value != null && at == text.length() ? value : null;
            }

            private Boolean or() {
                Boolean value = and();
                while (value != null && take("||")) {
                    Boolean right = and();
                    value = right == null ? null : value || right;
                }
                return value;
            }

            private Boolean and() {
                Boolean value = not();
                while (value != null && take("&&")) {
                    Boolean right = not();
                    value = right == null ? null : value && right;
                }
                return value;
            }

            private Boolean not() {
                if (take("!")) {
                    Boolean value = not();
                    return value == null ? null : !value;
                }
                if (take("(")) {
                    Boolean value = or();
                    return value != null && take(")") ? value : null;
                }
                spaces();
                int start = at;
                while (at < text.length() && (Character.isUpperCase(text.charAt(at)) || text.charAt(at) == '_')) at++;
                String name = text.substring(start, at);
                if (!TITLE_CONDITIONS.contains(name)) return null;
                return Boolean.TRUE.equals(conditions.get(name));
            }

            private boolean take(String token) {
                spaces();
                if (!text.startsWith(token, at)) return false;
                at += token.length();
                return true;
            }

            private void spaces() {
                while (at < text.length() && text.charAt(at) == ' ') at++;
            }
        }
    }
}
