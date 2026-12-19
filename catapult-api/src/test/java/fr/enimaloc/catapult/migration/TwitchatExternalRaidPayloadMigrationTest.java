package fr.enimaloc.catapult.migration;

import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.service.notification.TwitchatEventDefaults;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** Reads V145 as text: the seed needs a database to run, the payload it writes does not. */
class TwitchatExternalRaidPayloadMigrationTest {

    private static String sql() throws IOException {
        return new ClassPathResource("db/migration/V145__twitchat_external_raid_payload.sql")
                .getContentAsString(StandardCharsets.UTF_8);
    }

    /** V145 seeds the Java default of its time: today's once its variables carry their current names (V148). */
    @Test
    void seedsExactlyTheJavaDefault() throws IOException {
        Matcher json = Pattern.compile("'(\\{\"message\".*\\})'").matcher(sql());
        assertThat(json.find()).isTrue();
        // SQL escapes the apostrophe of the message by doubling it
        String seeded = json.group(1).replace("''", "'");
        for (Map.Entry<String, String> name : TemplateCatalog.LEGACY_EVENT_NAMES.entrySet()) {
            seeded = seeded.replace("{{" + name.getKey() + "}}", "{{" + name.getValue() + "}}");
        }
        assertThat(seeded).isEqualTo(JsonMapper.builder().build().writeValueAsString(
                TwitchatEventDefaults.chatMessage(TwitchatNotificationEventType.RAIDED_BY_EXTERNAL)));
    }

    @Test
    void seedsOnlyInitializedAccountsWithoutTheExternalRaidPayload() throws IOException {
        assertThat(sql())
                .contains("'RAIDED_BY_EXTERNAL', 0, 'CUSTOM_CHAT_MESSAGE', 'FORM'")
                .contains("WHERE s.event_actions_initialized = TRUE")
                .contains("a.user_id = s.user_id AND a.event_type = 'RAIDED_BY_EXTERNAL'");
    }
}
