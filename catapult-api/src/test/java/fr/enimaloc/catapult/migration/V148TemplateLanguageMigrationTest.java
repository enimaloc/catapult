package fr.enimaloc.catapult.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs V148 on a real Postgres: every stored text converted to the shared template language, once. */
@Testcontainers
class V148TemplateLanguageMigrationTest {

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    private static UUID account(JdbcTemplate jdbc) {
        UUID user = UUID.randomUUID();
        jdbc.update("INSERT INTO user_account (id, twitch_id, twitch_username, created_at, updated_at) "
                + "VALUES (?, ?, 'login', now(), now())", user, "v148-" + user);
        return user;
    }

    private static UUID payload(JdbcTemplate jdbc, UUID user, String event, int position, String json) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO twitchat_event_action (id, user_id, event_type, position, action, mode, data_json, "
                + "enabled, created_at, updated_at) VALUES (?, ?, ?, ?, 'CUSTOM_CHAT_MESSAGE', 'FORM', ?, TRUE, "
                + "now(), now())", id, user, event, position, json);
        return id;
    }

    private static UUID webhook(JdbcTemplate jdbc, UUID user, String events, String content) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO webhook (id, user_id, name, url_enc, url_host, format, secret_enc, events, "
                + "discord_content, created_at, updated_at) VALUES (?, ?, 'w', 'enc', 'discord.com', 'DISCORD', "
                + "'enc', ?, ?, now(), now())", id, user, events, content);
        return id;
    }

    private static String text(JdbcTemplate jdbc, String sql, Object id) {
        return jdbc.queryForObject(sql, String.class, id);
    }

    @Test
    void convertsEveryStoredText_once() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).cleanDisabled(false).load().clean();
        Flyway.configure().dataSource(dataSource).target("147").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        UUID user = account(jdbc);
        jdbc.update("INSERT INTO user_settings (user_id, title_template, no_game_title, incomplete_fallback_title) "
                + "VALUES (?, ?, ?, ?)", user, "{{GAME}} - {{ GAME }}", "\\{{GAME}}", "{{GAME_NAME}}");
        UUID binding = UUID.randomUUID();
        jdbc.update("INSERT INTO game_binding (id, user_id, source_id, source_type, source_name, status, title) "
                + "VALUES (?, ?, 'x', 'STEAM', 'Doom', 'AUTO', ?)", binding, user, "{{HAS_GAME ? [[a]] : [[b]]}}");
        UUID unconvertible = UUID.randomUUID();
        jdbc.update("INSERT INTO game_binding (id, user_id, source_id, source_type, source_name, status, title) "
                + "VALUES (?, ?, 'y', 'STEAM', 'Quake', 'AUTO', ?)", unconvertible, user, "\\{{GAME_NAME}}");
        UUID custom = UUID.randomUUID();
        jdbc.update("INSERT INTO custom_binding (id, user_id, name, twitch_game_id, twitch_game_name, title) "
                + "VALUES (?, ?, 'c', '1', 'Just Chatting', ?)", custom, user, "{{A == 1 ? [[x]] : [[y]]}}");
        UUID category = payload(jdbc, user, "CATEGORY_CHANGED_MANUALLY", 0,
                "{\"message\": \"{{ gameName }} on {{channel}} {{word ? [[a]] : [[b]]}}\", "
                        + "\"{{gameName}}\": \"{{action:BIND_GAME_CATEGORY}}\", \"n\": 1.50}");
        UUID started = payload(jdbc, user, "STREAM_STARTED", 0, "{\"message\":\"{{gameName}} \\\\{{TITLE}}\"}");
        UUID plain = payload(jdbc, user, "BOT_ENABLED", 0, "{\"message\":\"no template\"}");
        // the payload V145 seeds, with the names of its time
        UUID external = payload(jdbc, user, "RAIDED_BY_EXTERNAL", 0, "{\"message\":\"Pendant sa session de stream, "
                + "{{raider}} a joué à :\\n{{games}}\\nDonnées approximatives : {{raider}} n'utilise pas Catapult, "
                + "propose-lui d'essayer ! {{premiumHint}}\",\"style\":\"message\",\"icon\":\"raid\","
                + "\"user\":{\"name\":\"Catapult\"},\"actions\":[]}");
        UUID discord = webhook(jdbc, user, "match.ended", "{{channel}}: {{result}} {{previousGameName}}{{GAME}}");
        UUID all = webhook(jdbc, user, "*", "{{previousGameName}} {{fooBar}}");

        MigrateResult first = Flyway.configure().dataSource(dataSource).load().migrate();

        assertThat(first.migrations).anySatisfy(m -> assertThat(m.version).isEqualTo("148"));
        Map<String, Object> settings = jdbc.queryForMap("SELECT title_template, no_game_title, "
                + "incomplete_fallback_title FROM user_settings WHERE user_id = ?", user);
        assertThat(settings.get("title_template")).isEqualTo("{{GAME}} - \\{{ GAME }}");
        assertThat(settings.get("no_game_title")).isEqualTo("\\\\{{GAME}}");
        assertThat(settings.get("incomplete_fallback_title")).isEqualTo("\\{{GAME_NAME}}");
        assertThat(text(jdbc, "SELECT title FROM game_binding WHERE id = ?", binding))
                .isEqualTo("{{HAS_GAME ? [[a]] : [[b]]}}");
        assertThat(text(jdbc, "SELECT title FROM game_binding WHERE id = ?", unconvertible))
                .as("left as it was").isEqualTo("\\{{GAME_NAME}}");
        assertThat(text(jdbc, "SELECT title FROM custom_binding WHERE id = ?", custom))
                .isEqualTo("\\{{A == 1 ? [[x]] : [[y]]}}");
        assertThat(text(jdbc, "SELECT data_json FROM twitchat_event_action WHERE id = ?", category))
                .isEqualTo("{\"message\": \"{{ GAME_NAME }} on {{CHANNEL}} \\\\{{word ? [[a]] : [[b]]}}\", "
                        + "\"{{GAME_NAME}}\": \"{{action:BIND_GAME_CATEGORY}}\", \"n\": 1.50}");
        assertThat(text(jdbc, "SELECT data_json FROM twitchat_event_action WHERE id = ?", started))
                .as("the stream start never had gameName; \\{{TITLE}} can't be kept")
                .isEqualTo("{\"message\":\"{{gameName}} \\\\{{TITLE}}\"}");
        assertThat(text(jdbc, "SELECT data_json FROM twitchat_event_action WHERE id = ?", plain))
                .isEqualTo("{\"message\":\"no template\"}");
        assertThat(text(jdbc, "SELECT data_json FROM twitchat_event_action WHERE id = ?", external))
                .isEqualTo("{\"message\":\"Pendant sa session de stream, {{RAIDER}} a joué à :\\n{{GAMES}}\\n"
                        + "Données approximatives : {{RAIDER}} n'utilise pas Catapult, propose-lui d'essayer ! "
                        + "{{PREMIUM_HINT}}\",\"style\":\"message\",\"icon\":\"raid\","
                        + "\"user\":{\"name\":\"Catapult\"},\"actions\":[]}");
        assertThat(text(jdbc, "SELECT discord_content FROM webhook WHERE id = ?", discord))
                .isEqualTo("{{CHANNEL}}: {{RESULT}} \\{{GAME}}");
        assertThat(text(jdbc, "SELECT discord_content FROM webhook WHERE id = ?", all))
                .isEqualTo("{{PREVIOUS_GAME_NAME}} {{fooBar}}");

        List<Map<String, Object>> before = snapshot(jdbc);
        MigrateResult second = Flyway.configure().dataSource(dataSource).load().migrate();

        assertThat(second.migrationsExecuted).isZero();
        assertThat(snapshot(jdbc)).isEqualTo(before);
    }

    private static List<Map<String, Object>> snapshot(JdbcTemplate jdbc) {
        return jdbc.queryForList("SELECT 's' AS t, title_template AS v FROM user_settings "
                + "UNION ALL SELECT 'g', title FROM game_binding UNION ALL SELECT 'c', title FROM custom_binding "
                + "UNION ALL SELECT 'a', data_json FROM twitchat_event_action "
                + "UNION ALL SELECT 'w', discord_content FROM webhook ORDER BY 1, 2");
    }
}
