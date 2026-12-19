package fr.enimaloc.catapult.common.template;

import fr.enimaloc.catapult.common.dto.twitchat.TwitchatActionType;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatPayload;
import fr.enimaloc.catapult.common.twitchat.TwitchatCatalog;
import fr.enimaloc.catapult.common.twitchat.TwitchatPayloadRenderer;
import fr.enimaloc.catapult.common.twitchat.TwitchatPayloadValidator;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class LegacyTemplatesTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String TOKEN = "3f2a9c1e-8b7d-4e6f-a5c4-0d1e2f3a4b5c";
    private static final List<String> OLD_TITLE_NAMES = List.of("GAME", "CATEGORY", "TITLE", "ORIGINAL_TITLE",
            "DROP_NAME", "DROP_END", "GUEST_STARS", "@GUEST_STARS");
    private static final List<String> TITLE_CONDITIONS = List.of("DROP_ENABLED", "HAS_GAME", "IS_CUSTOM",
            "IS_INCOMPLETE", "IS_NO_GAME", "HAS_TW", "IS_MATURE", "HAS_GUEST_STARS");

    // ---- titles ----

    /** The old title's values, by its names; {@code TITLE}/{@code ORIGINAL_TITLE} absent = unreadable. */
    private static Map<String, String> titleValues(Random random, boolean readable) {
        Map<String, String> values = new HashMap<>();
        for (String name : OLD_TITLE_NAMES) {
            if (!readable && (name.equals("TITLE") || name.equals("ORIGINAL_TITLE"))) continue;
            values.put(name, random == null ? "<" + name + ">" : random.nextBoolean() ? "" : "v" + random.nextInt(99));
        }
        return values;
    }

    /** The new title's values, as the stream title (TitleContext) answers them. */
    private static TemplateValues newTitleValues(Map<String, String> values, Map<String, Boolean> conditions) {
        return new TemplateValues() {
            @Override
            public String value(String name) {
                String old = name.equals("GAME_NAME") ? "GAME" : name;
                if (!OLD_TITLE_NAMES.contains(old)) return null;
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

    private static String newTitle(String text, Map<String, String> values, Map<String, Boolean> conditions,
                                   boolean conditionsOn) {
        try {
            return Template.parse(text, conditionsOn).render(newTitleValues(values, conditions));
        } catch (ValueUnavailableException e) {
            return null;
        }
    }

    /** Old and new renders agree for every condition, both flags, values set or empty, title readable or not. */
    private static void assertSameTitleRender(String legacy, String converted) {
        for (boolean on : new boolean[]{true, false}) {
            for (int mask = 0; mask < 1 << TITLE_CONDITIONS.size(); mask++) {
                Map<String, Boolean> conditions = new HashMap<>();
                for (int c = 0; c < TITLE_CONDITIONS.size(); c++) {
                    conditions.put(TITLE_CONDITIONS.get(c), (mask & 1 << c) != 0);
                }
                for (boolean readable : new boolean[]{true, false}) {
                    Map<String, String> values = titleValues(null, readable);
                    assertThat(newTitle(converted, values, conditions, on))
                            .as("%s -> %s (conditions %s, %s)", legacy, converted, on, conditions)
                            .isEqualTo(LegacyTemplates.legacyTitle(legacy, values, conditions, on));
                }
            }
        }
    }

    @Test
    void titles_renderIdenticallyAfterConversion() {
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("\\{{GAME}}", "\\\\{{GAME}}");
        expected.put("{{ GAME }}", "\\{{ GAME }}");
        expected.put("{{GAME_NAME}}", "\\{{GAME_NAME}}");
        expected.put("{{HAS_GAME ? [[a]] : [[b]]}}", "{{HAS_GAME ? [[a]] : [[b]]}}");
        expected.put("{{A == 1 ? [[x]] : [[y]]}}", "\\{{A == 1 ? [[x]] : [[y]]}}");
        expected.put("{{GAME}} - {{TITLE}}", "{{GAME}} - {{TITLE}}");
        expected.put("{{FOO}} {{fooBar}} {GAME} {{{GAME}}}", "\\{{FOO}} {{fooBar}} {GAME} {{{GAME}}}");
        expected.put("{{HAS_CATEGORY ? [[a]] : [[b]]}}", "\\{{HAS_CATEGORY ? [[a]] : [[b]]}}");
        expected.put("{{IS_MATURE ? [[18+ {{GAME}}]] : [[{{ TITLE }}]]}} \\x",
                "{{IS_MATURE ? [[18+ {{GAME}}]] : [[\\{{ TITLE }}]]}} \\x");
        expected.put("{{HAS_GAME ? [[ [Drops]]] : [[none]]}}", "{{HAS_GAME ? [[ [Drops]]] : [[none]]}}");
        expected.put("no template at all", "no template at all");
        expected.forEach((legacy, converted) -> {
            assertThat(LegacyTemplates.convertTitle(legacy)).as(legacy).contains(converted);
            assertSameTitleRender(legacy, converted);
        });
    }

    @Test
    void titles_convertedPassTheSaveValidation() {
        for (String legacy : List.of("\\{{GAME}}", "{{ GAME }}", "{{GAME_NAME}}", "{{HAS_GAME ? [[a]] : [[b]]}}",
                "{{A == 1 ? [[x]] : [[y]]}}", "{{GAME}} - {{TITLE}}", "{{FOO}} {{fooBar}}",
                "{{IS_FOO ? [[a]] : [[b]]}}")) {
            String converted = LegacyTemplates.convertTitle(legacy).orElseThrow();
            assertThat(Template.check(converted, TemplateCatalog.TITLE)).as(converted).isEmpty();
        }
    }

    @Test
    void titles_aFailedConditionHoldingAVariable_keepsItsRawRender() {
        // with conditions on the old title kept it raw, without them it replaced the inner variable
        String legacy = "{{IS_FOO ? [[{{GAME}}]] : [[b]]}}";
        Optional<String> converted = LegacyTemplates.convertTitle(legacy);
        assertThat(converted).isPresent();
        assertSameTitleRender(legacy, converted.get());
    }

    @Test
    void unconvertible_leftAsIs() {
        // "\" then a literal {{GAME_NAME}}: no way to write it in the new language
        assertThat(LegacyTemplates.convertTitle("\\{{GAME_NAME}}")).isEmpty();
        // the old Twitchat left {{TITLE}} as typed after a backslash; the new one would read it
        assertThat(LegacyTemplates.convertEvent("\\{{TITLE}}", LegacyTemplates.twitchatNames("STREAM_STARTED")))
                .isEmpty();
        LegacyTemplates.JsonConversion json = LegacyTemplates.convertJson(
                "{\"message\":\"\\\\{{TITLE}}\",\"icon\":\"{{gameName}}\"}",
                LegacyTemplates.twitchatNames("CATEGORY_CHANGED_MANUALLY"));
        assertThat(json.unconvertible()).isEqualTo(1);
        assertThat(json.json()).isEqualTo("{\"message\":\"\\\\{{TITLE}}\",\"icon\":\"{{GAME_NAME}}\"}");
    }

    @Test
    void titles_randomTexts_renderIdenticallyWhenConverted() {
        List<String> pieces = List.of("{{", "}}", "[[", "]]", "\\", " ", "?", ":", "GAME", "GAME_NAME",
                "HAS_GAME", "IS_MATURE", "HAS_TW", "!", "&&", "||", "(", ")", "a", "TITLE", "==", "1", "\"x\"",
                "{", "}", "@GUEST_STARS", "FOO", "HAS_CATEGORY", "ORIGINAL_TITLE", "]", "\\{{", "{{GAME}}",
                "{{GAME_NAME}}", "{{ GAME }}", "{{TITLE}}", "{{HAS_GAME ? [[", "{{IS_FOO ? [[", "]] : [[", "]]}}",
                "{{IS_MATURE && !HAS_TW ? [[");
        Random random = new Random(20261219L);
        int converted = 0;
        int total = 4000;
        for (int n = 0; n < total; n++) {
            StringBuilder text = new StringBuilder();
            int length = 1 + random.nextInt(14);
            for (int p = 0; p < length; p++) text.append(pieces.get(random.nextInt(pieces.size())));
            String legacy = text.toString();
            Optional<String> result = LegacyTemplates.convertTitle(legacy);
            if (result.isEmpty()) continue;
            converted++;
            for (int probe = 0; probe < 12; probe++) {
                Map<String, Boolean> conditions = new HashMap<>();
                TITLE_CONDITIONS.forEach(name -> conditions.put(name, random.nextBoolean()));
                boolean on = random.nextBoolean();
                Map<String, String> values = titleValues(random, random.nextInt(4) > 0);
                assertThat(newTitle(result.get(), values, conditions, on))
                        .as("%s -> %s", legacy, result.get())
                        .isEqualTo(LegacyTemplates.legacyTitle(legacy, values, conditions, on));
            }
        }
        assertThat(converted).as("most random texts convert").isGreaterThan(total * 95 / 100);
    }

    // ---- Twitchat ----

    /** Every name of every event's scope, each its own marker; the conditions all {@code conditions}. */
    private static TemplateValues eventValues(TemplateScope scope, boolean conditions) {
        Map<String, String> values = new HashMap<>();
        scope.variables().forEach(def -> values.put(def.name(), "<" + def.name() + ">"));
        Map<String, Boolean> named = new HashMap<>();
        scope.conditions().forEach(def -> named.put(def.name(), conditions));
        return TemplateValues.of(values, named);
    }

    /** The old event values: each old name the marker of the name it became. */
    private static Map<String, String> oldEventValues(Set<String> oldNames) {
        Map<String, String> values = new HashMap<>();
        oldNames.forEach(name -> values.put(name, "<" + TemplateCatalog.LEGACY_EVENT_NAMES.get(name) + ">"));
        return values;
    }

    /** The old renderer's output for a payload's data: actions, then the old variables, keys included. */
    private static Object oldRender(Object node, Map<String, String> values) {
        return switch (node) {
            case Map<?, ?> map -> {
                Map<String, Object> copy = new LinkedHashMap<>();
                map.forEach((key, value) -> copy.put((String) oldRender(key, values), oldRender(value, values)));
                yield copy;
            }
            case List<?> list -> list.stream().map(value -> oldRender(value, values)).toList();
            case String text -> LegacyTemplates.legacyEvent(text, values, type -> TOKEN);
            case null, default -> node;
        };
    }

    @Test
    void twitchatPayload_sendsTheSameAfterConversion() {
        String event = "CATEGORY_CHANGED_BY_CATAPULT";
        Set<String> oldNames = LegacyTemplates.twitchatNames(event);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("message", "Now {{gameName}} (was {{ previousGameName }}) on {{ channel }} - {{fooBar}} [[x]] "
                + "{{word ? [[a]] : [[b]]}} {{GAME}} {{HAS_GAME ? [[y]] : [[n]]}} \\{{gameName}} {{{gameName}}}");
        data.put("{{gameName}} key", "{{baseUrl}}/x");
        data.put("[[k]] {{word ? ", "{{fooBar}}");
        data.put("actions", List.of(Map.of("label", "Revert {{gameName}}",
                "url", "{{baseUrl}}/a?t={{action:REVERT_CATEGORY}}")));
        data.put("count", 3);
        String legacy = JSON.writeValueAsString(data);

        LegacyTemplates.JsonConversion conversion = LegacyTemplates.convertJson(legacy, oldNames);

        assertThat(conversion.unconvertible()).isZero();
        @SuppressWarnings("unchecked") Map<String, Object> converted = JSON.readValue(conversion.json(), Map.class);
        assertThat(converted.get("message")).isEqualTo("Now {{GAME_NAME}} (was {{ PREVIOUS_GAME_NAME }}) on "
                + "{{ CHANNEL }} - {{fooBar}} [[x]] \\{{word ? [[a]] : [[b]]}} \\{{GAME}} "
                + "\\{{HAS_GAME ? [[y]] : [[n]]}} \\\\{{GAME_NAME}} {{{GAME_NAME}}}");
        assertThat(converted).containsKey("{{GAME_NAME}} key");
        TemplateScope scope = TemplateCatalog.eventForTwitchat(event);
        for (boolean conditions : new boolean[]{true, false}) {
            Optional<TwitchatPayload> rendered = new TwitchatPayloadRenderer(eventValues(scope, conditions),
                    EnumSet.allOf(TwitchatActionType.class), type -> TOKEN).render("CUSTOM_CHAT_MESSAGE", converted);
            assertThat(rendered).isPresent();
            assertThat(rendered.get().data()).isEqualTo(oldRender(data, oldEventValues(oldNames)));
        }
        assertThat(new TwitchatPayloadValidator(TwitchatCatalog.load()).checkTemplates(converted, scope)).isEmpty();
    }

    @Test
    void twitchat_onlyTheNamesTheOldEventHad_areRenamed() {
        // the stream start never had gameName: it stayed as typed, and still does
        assertThat(LegacyTemplates.convertEvent("{{gameName}} {{channel}}",
                LegacyTemplates.twitchatNames("STREAM_STARTED"))).contains("{{gameName}} {{CHANNEL}}");
        assertThat(LegacyTemplates.convertEvent("{{title}}: {{body}}", LegacyTemplates.twitchatNames("NOTIFICATION")))
                .contains("{{NOTIFICATION_TITLE}}: {{NOTIFICATION_BODY}}");
        assertThat(LegacyTemplates.convertEvent("{{weapon}} {{lpDelta}}", LegacyTemplates.twitchatNames("KILL_SCORED")))
                .contains("{{WEAPON}} {{lpDelta}}");
    }

    /** Whether the old renderer skipped a payload holding {@code text}: an action placeholder of no known type. */
    private static boolean malformedAction(String text) {
        Matcher matcher = Pattern.compile("\\{\\{\\s*(?i:action)\\s*:\\s*([^}]*?)\\s*\\}\\}").matcher(text);
        while (matcher.find()) {
            try {
                TwitchatActionType.valueOf(matcher.group(1));
            } catch (IllegalArgumentException e) {
                return true;
            }
        }
        return false;
    }

    @Test
    void twitchat_randomTexts_sendTheSameWhenConverted() {
        List<String> pieces = List.of("{{", "}}", "[[", "]]", "\\", " ", "?", ":", "gameName", "channel",
                "GAME", "GAME_NAME", "HAS_GAME", "fooBar", "action:REVERT_CATEGORY", "TITLE", "==", "1", "{", "}",
                "baseUrl", "word", "\t", "\\{{", "{{gameName}}", "{{ channel }}", "{{TITLE}}", "{{GAME_NAME}}",
                "{{word ? [[", "]] : [[", "]]}}", "{{action:REVERT_CATEGORY}}", "{{fooBar}}", "{{HAS_GAME ? [[");
        String event = "CATEGORY_CHANGED_BY_CATAPULT";
        Set<String> oldNames = LegacyTemplates.twitchatNames(event);
        TemplateScope scope = TemplateCatalog.eventForTwitchat(event);
        Random random = new Random(19122026L);
        int converted = 0;
        int total = 4000;
        for (int n = 0; n < total; n++) {
            StringBuilder text = new StringBuilder();
            int length = 1 + random.nextInt(12);
            for (int p = 0; p < length; p++) text.append(pieces.get(random.nextInt(pieces.size())));
            String legacy = text.toString();
            Optional<String> result = LegacyTemplates.convertEvent(legacy, oldNames);
            if (result.isEmpty()) continue;
            converted++;
            String expected = LegacyTemplates.legacyEvent(legacy, oldEventValues(oldNames), type -> TOKEN);
            Optional<TwitchatPayload> rendered = new TwitchatPayloadRenderer(eventValues(scope, random.nextBoolean()),
                    EnumSet.allOf(TwitchatActionType.class), type -> TOKEN)
                    .render("CUSTOM_CHAT_MESSAGE", Map.of("message", result.get()));
            // a malformed action placeholder skips the payload, then as now
            assertThat(rendered.isPresent()).as("%s -> %s", legacy, result.get()).isEqualTo(!malformedAction(legacy));
            if (rendered.isEmpty()) continue;
            assertThat(rendered.get().data().get("message")).as("%s -> %s", legacy, result.get()).isEqualTo(expected);
        }
        assertThat(converted).as("most random texts convert").isGreaterThan(total * 95 / 100);
    }

    @Test
    void convertData_convertsKeysAndValues_ofALegacyPreset() {
        Map<String, Object> preset = new LinkedHashMap<>();
        preset.put("message", "Live on {{gameName}} {{HAS_GAME ? [[a]] : [[b]]}}");
        preset.put("actions", List.of(Map.of("{{channel}}", "{{action:DISABLE_BOT}}")));
        LegacyTemplates.DataConversion conversion =
                LegacyTemplates.convertData(preset, LegacyTemplates.twitchatNames("CATEGORY_CHANGED_MANUALLY"));
        assertThat(conversion.unconvertible()).isZero();
        assertThat(conversion.data()).isEqualTo(Map.of(
                "message", "Live on {{GAME_NAME}} \\{{HAS_GAME ? [[a]] : [[b]]}}",
                "actions", List.of(Map.of("{{CHANNEL}}", "{{action:DISABLE_BOT}}"))));
    }

    @Test
    void convertJson_keepsTheRestOfTheTextAsWritten() {
        String legacy = "{ \"message\" : \"caf\\u00e9 {{channel}}\",\n  \"n\": 1.50, \"t\": \"tab\\tx\" }";
        LegacyTemplates.JsonConversion conversion =
                LegacyTemplates.convertJson(legacy, LegacyTemplates.twitchatNames("STREAM_STARTED"));
        assertThat(conversion.json()).isEqualTo("{ \"message\" : \"café {{CHANNEL}}\",\n  \"n\": 1.50, \"t\": \"tab\\tx\" }");
        assertThat(LegacyTemplates.convertJson("{\"a\":\"no template\"}", Set.of()).json())
                .isEqualTo("{\"a\":\"no template\"}");
    }

    // ---- Discord ----

    @Test
    void discord_converted() {
        TemplateScope scope = TemplateScope.union(TemplateCatalog.event("bot.enabled"),
                TemplateCatalog.event("match.ended"));
        String legacy = "{{channel}} {{result}} {{kda}} {{previousGameName}}|{{ gameName }} {{GAME}} {{FOO}} "
                + "{{word ? [[a]] : [[b]]}} {{baseUrl}}";
        Optional<String> converted = LegacyTemplates.convertDiscord(legacy, scope);
        // previousGameName was always empty for these events: it goes; the rest renders as before
        assertThat(converted).contains("{{CHANNEL}} {{RESULT}} {{KDA}} |{{ gameName }} \\{{GAME}} \\{{FOO}} "
                + "\\{{word ? [[a]] : [[b]]}} {{baseUrl}}");
        assertThat(Template.check(converted.get(), scope)).isEmpty();
        Map<String, String> old = new HashMap<>();
        LegacyTemplates.DISCORD_NAMES.forEach(name -> {
            String renamed = TemplateCatalog.LEGACY_EVENT_NAMES.get(name);
            old.put(name, scope.hasVariable(renamed) ? "<" + renamed + ">" : "");
        });
        assertThat(Template.parse(converted.get(), true).render(eventValues(scope, true)))
                .isEqualTo(LegacyTemplates.legacyDiscord(legacy, old));
    }

    @Test
    void everyOldName_hasANewOne() {
        List<String> missing = new ArrayList<>();
        LegacyTemplates.DISCORD_NAMES.stream().filter(name -> !TemplateCatalog.LEGACY_EVENT_NAMES.containsKey(name))
                .forEach(missing::add);
        for (String event : List.of("CATEGORY_CHANGED_BY_CATAPULT", "NOTIFICATION", "RAIDED_BY_MEMBER",
                "RAIDED_BY_EXTERNAL", "MATCH_ENDED", "KILL_SCORED", "BOMB_PLANTED", "TIP_RECEIVED")) {
            TemplateScope scope = TemplateCatalog.eventForTwitchat(event);
            LegacyTemplates.twitchatNames(event).forEach(name -> {
                String renamed = TemplateCatalog.LEGACY_EVENT_NAMES.get(name);
                if (renamed == null || !scope.hasVariable(renamed)) missing.add(event + ":" + name);
            });
        }
        assertThat(missing).isEmpty();
    }

    @Test
    void theSeededPayloadOfTheRaidFromOutsideCatapult_sendsTheSameText() {
        // the message V145 seeds, with the names of its time
        String legacy = "Pendant sa session de stream, {{raider}} a joué à :\n{{games}}\nDonnées approximatives : "
                + "{{raider}} n'utilise pas Catapult, propose-lui d'essayer ! {{premiumHint}}";
        Set<String> oldNames = LegacyTemplates.twitchatNames("RAIDED_BY_EXTERNAL");

        Optional<String> converted = LegacyTemplates.convertEvent(legacy, oldNames);

        assertThat(oldNames).contains("raider", "games", "sessionDuration", "premiumHint");
        assertThat(converted).contains("Pendant sa session de stream, {{RAIDER}} a joué à :\n{{GAMES}}\nDonnées "
                + "approximatives : {{RAIDER}} n'utilise pas Catapult, propose-lui d'essayer ! {{PREMIUM_HINT}}");
        Map<String, String> values = Map.of("raider", "Foo", "games", "- Factorio (1h)", "sessionDuration", "1h",
                "premiumHint", "Historique complet avec Catapult Premium.");
        Map<String, String> now = new HashMap<>();
        values.forEach((name, value) -> now.put(TemplateCatalog.LEGACY_EVENT_NAMES.get(name), value));
        assertThat(Template.parse(converted.get(), true).render(TemplateValues.of(now, Map.of())))
                .isEqualTo(LegacyTemplates.legacyEvent(legacy, values, token -> token));
    }
}
