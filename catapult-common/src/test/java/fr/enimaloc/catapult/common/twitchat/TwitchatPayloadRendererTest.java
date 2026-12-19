package fr.enimaloc.catapult.common.twitchat;

import fr.enimaloc.catapult.common.dto.twitchat.TwitchatActionType;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatPayload;
import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.common.template.ValueUnavailableException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TwitchatPayloadRendererTest {

    private static final TemplateValues VALUES = TemplateValues.of(
            Map.of("GAME_NAME", "Celeste", "BASE_URL", "https://c.test", "KILLS", "3", "STREAK", ""),
            Map.of("HAS_GAME", true, "IS_MATURE", false));

    private final List<TwitchatActionType> minted = new ArrayList<>();

    private TwitchatPayloadRenderer renderer(Set<TwitchatActionType> applicable) {
        return new TwitchatPayloadRenderer(VALUES, applicable,
                type -> { minted.add(type); return "tok-" + type.name(); });
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) map.put((String) kv[i], kv[i + 1]);
        return map;
    }

    @Test
    void renders_upperSnakeNames_inValuesAndKeys() {
        TwitchatPayload payload = renderer(Set.of()).render("SEND_MESSAGE", map("message", "Now {{GAME_NAME}}",
                "{{GAME}}", "key", "nested", map("list", List.of("{{ GAME_NAME }}", 3)))).orElseThrow();

        assertThat(payload.action()).isEqualTo("SEND_MESSAGE");
        assertThat(payload.data()).isEqualTo(map("message", "Now Celeste", "Celeste", "key",
                "nested", map("list", List.of("Celeste", 3))));
    }

    @Test
    void conditionInMessage_rendered() {
        TwitchatPayload payload = renderer(Set.of()).render("SEND_MESSAGE", map("message",
                "{{HAS_GAME ? [[on {{GAME_NAME}}]] : [[off]]}}{{IS_MATURE ? [[ 18+]] : [[]]}}"
                        + "{{KILLS >= 3 ? [[ triple]] : [[]]}}{{STREAK ? [[ streak]] : [[ no streak]]}}")).orElseThrow();

        assertThat(payload.data().get("message")).isEqualTo("on Celeste triple no streak");
    }

    @Test
    void actionPlaceholder_unchanged() {
        TwitchatPayload payload = renderer(Set.of(TwitchatActionType.DISABLE_BOT)).render("SEND_MESSAGE", map("message",
                "{{BASE_URL}}/a/{{action:DISABLE_BOT}} {{HAS_GAME ? [[{{ action : DISABLE_BOT }}]] : [[]]}}"))
                .orElseThrow();

        assertThat(payload.data().get("message")).isEqualTo("https://c.test/a/tok-DISABLE_BOT tok-DISABLE_BOT");
        assertThat(minted).containsExactly(TwitchatActionType.DISABLE_BOT);
    }

    @Test
    void unknownVariable_keptAsTyped() {
        TwitchatPayload payload = renderer(Set.of()).render("SEND_MESSAGE", map("message",
                "{{NOPE}} {{ gameName }} {{NOPE ? [[a]] : [[b]]}} {{HAS_GAME ? [[x]]")).orElseThrow();

        assertThat(payload.data().get("message")).isEqualTo("{{NOPE}} {{ gameName }} {{NOPE ? [[a]] : [[b]]}} {{HAS_GAME ? [[x]]");
    }

    @Test
    void aValueThatCantBeRead_rendersEmpty() {
        TemplateValues failing = new TemplateValues() {
            @Override
            public String value(String name) {
                if (name.equals("TITLE")) throw new ValueUnavailableException(name);
                return VALUES.value(name);
            }

            @Override
            public Boolean condition(String name) {
                return VALUES.condition(name);
            }
        };
        TwitchatPayload payload = new TwitchatPayloadRenderer(failing, Set.of(), type -> "tok")
                .render("SEND_MESSAGE", map("message", "[{{TITLE}}] {{GAME_NAME}}")).orElseThrow();

        assertThat(payload.data().get("message")).isEqualTo("[] Celeste");
    }

    @Test
    void aValueHoldingAnActionPlaceholder_staysText() {
        TwitchatPayloadRenderer renderer = new TwitchatPayloadRenderer(TemplateValues.of(
                Map.of("RAIDER", "{{action:DISABLE_BOT}}"), Map.of()), Set.of(TwitchatActionType.DISABLE_BOT),
                type -> { minted.add(type); return "tok"; });

        assertThat(renderer.render("SEND_MESSAGE", map("message", "{{RAIDER}}")).orElseThrow().data().get("message"))
                .isEqualTo("{{action:DISABLE_BOT}}");
        assertThat(minted).isEmpty();
    }

    @Test
    void chatMessage_dropsOnlyTheButtonsReferencingAnInapplicableAction() {
        Map<String, Object> data = map("message", "Changed", "actions", List.of(
                map("label", "Revert", "url", "{{BASE_URL}}/a/{{action:REVERT_CATEGORY}}"),
                map("label", "Off", "url", "{{BASE_URL}}/a/{{action:DISABLE_BOT}}"),
                map("label", "Docs", "url", "https://docs.test")));

        TwitchatPayload payload = renderer(Set.of(TwitchatActionType.DISABLE_BOT)).render("CUSTOM_CHAT_MESSAGE", data).orElseThrow();

        assertThat(payload.data().get("actions")).isEqualTo(List.of(
                map("label", "Off", "url", "https://c.test/a/tok-DISABLE_BOT"),
                map("label", "Docs", "url", "https://docs.test")));
        assertThat(minted).containsExactly(TwitchatActionType.DISABLE_BOT);
    }

    @Test
    void otherPayload_referencingAnInapplicableAction_isSkippedWhole() {
        assertThat(renderer(Set.of()).render("SEND_MESSAGE", map("message", "!revert {{action:REVERT_CATEGORY}}"))).isEmpty();
        assertThat(minted).isEmpty();
    }

    @Test
    void malformedOrUnknownActionPlaceholder_isTreatedAsInapplicable() {
        TwitchatPayloadRenderer renderer = renderer(Set.of(TwitchatActionType.values()));
        assertThat(renderer.render("SEND_MESSAGE", map("message", "{{ action : revert_category }}"))).isEmpty();
        assertThat(renderer.render("SEND_MESSAGE", map("message", "{{action:LAUNCH_ROCKET}}"))).isEmpty();
    }

    @Test
    void actionKeywordInAnyCase_isStillAPlaceholder_neverShippedAsText() {
        TwitchatPayloadRenderer renderer = renderer(Set.of(TwitchatActionType.values()));
        assertThat(renderer.render("SEND_MESSAGE", map("message", "{{Action:DISABLE_BOT}}")).orElseThrow().data())
                .isEqualTo(map("message", "tok-DISABLE_BOT"));
        assertThat(renderer.render("SEND_MESSAGE", map("message", "{{ ACTION : DISABLE_BOT }}")).orElseThrow().data())
                .isEqualTo(map("message", "tok-DISABLE_BOT"));
        assertThat(renderer.render("SEND_MESSAGE", map("message", "{{ACTION:disable_bot}}"))).isEmpty();
    }

    @Test
    void chatMessage_dropsAButtonWhoseActionKeywordIsUppercase_andInapplicable() {
        TwitchatPayload payload = renderer(Set.of()).render("CUSTOM_CHAT_MESSAGE", map("message", "x", "actions",
                List.of(map("label", "Off", "url", "{{ACTION:DISABLE_BOT}}")))).orElseThrow();
        assertThat(payload.data().get("actions")).isEqualTo(List.of());
    }

    @Test
    void aTokenIsMintedOncePerType_andSharedAcrossPayloads() {
        TwitchatPayloadRenderer renderer = renderer(Set.of(TwitchatActionType.DISABLE_BOT));
        renderer.render("SEND_MESSAGE", map("message", "{{action:DISABLE_BOT}} {{action:DISABLE_BOT}}"));
        TwitchatPayload second = renderer.render("SEND_MESSAGE", map("message", "{{action:DISABLE_BOT}}")).orElseThrow();

        assertThat(second.data().get("message")).isEqualTo("tok-DISABLE_BOT");
        assertThat(minted).containsExactly(TwitchatActionType.DISABLE_BOT);
    }

    @Test
    void doesNotMutateTheInput() {
        Map<String, Object> data = map("message", "{{GAME_NAME}}");
        renderer(Set.of()).render("SEND_MESSAGE", data);
        assertThat(data.get("message")).isEqualTo("{{GAME_NAME}}");
    }

    @Test
    void noData_rendersAnEmptyObject() {
        assertThat(renderer(Set.of()).render("SEND_MESSAGE", null).orElseThrow().data()).isEmpty();
    }

    @Test
    void aMapKeyReferencingAnInapplicableAction_skipsThePayload() {
        assertThat(renderer(Set.of()).render("SEND_MESSAGE",
                map("message", "x", "extra", map("{{action:REVERT_CATEGORY}}", "v")))).isEmpty();
        assertThat(minted).isEmpty();
    }

    @Test
    void mapKeysAreSubstitutedLikeValues() {
        TwitchatPayload payload = renderer(Set.of(TwitchatActionType.DISABLE_BOT)).render("SEND_MESSAGE",
                map("{{GAME_NAME}}", "{{action:DISABLE_BOT}}")).orElseThrow();

        assertThat(payload.data()).isEqualTo(map("Celeste", "tok-DISABLE_BOT"));
    }
}
