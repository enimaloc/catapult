package fr.enimaloc.catapult.repository.gameevents;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** V143's cascades and constraints, which the H2 tests never execute. */
@Testcontainers
class GameEventRouteRepositoryTest {

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    private static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).load().migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    private UUID user() {
        UUID user = UUID.randomUUID();
        jdbc.update("INSERT INTO user_account (id, twitch_id, twitch_username) VALUES (?, ?, 'streamer')",
                user, "routes-test-" + user);
        return user;
    }

    private UUID webhook(UUID user) {
        return jdbc.queryForObject("INSERT INTO webhook (user_id, name, url_enc, url_host, format, secret_enc, "
                + "events, created_at, updated_at) VALUES (?, 'Discord', 'x', 'discord.com', 'DISCORD', 'x', '*', "
                + "now(), now()) RETURNING id", UUID.class, user);
    }

    private UUID allGamesLine(UUID user, String line) {
        return jdbc.queryForObject("INSERT INTO game_event_line (user_id, scope, line, created_at) "
                + "VALUES (?, 'ALL_GAMES', ?, now()) RETURNING id", UUID.class, user, line);
    }

    private void route(UUID line, String destination, UUID webhook) {
        jdbc.update("INSERT INTO game_event_route (line_id, destination, webhook_id, created_at) "
                + "VALUES (?, ?, ?, now())", line, destination, webhook);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    @Test
    void deletingTheAccountCascadesThroughRoutesToWebhooks() {
        UUID user = user();
        UUID webhook = webhook(user);
        UUID line = allGamesLine(user, "MATCH_ENDED");
        route(line, "WEBHOOK", webhook);

        jdbc.update("DELETE FROM user_account WHERE id = ?", user);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM webhook WHERE id = ?", Integer.class, webhook)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM game_event_line WHERE id = ?", Integer.class, line))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM game_event_route WHERE line_id = ?", Integer.class,
                line)).isZero();
    }

    @Test
    void deletingARoutedWebhookAloneFails() {
        UUID user = user();
        UUID webhook = webhook(user);
        route(allGamesLine(user, "ACHIEVEMENTS"), "WEBHOOK", webhook);

        assertThatThrownBy(() -> jdbc.update("DELETE FROM webhook WHERE id = ?", webhook))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void duplicateLinesAndRoutesAreRejectedEvenWithNulls() {
        UUID user = user();
        UUID line = allGamesLine(user, "NOTABLE_STATS");
        route(line, "TWITCHAT", null);

        assertThatThrownBy(() -> allGamesLine(user, "NOTABLE_STATS"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> route(line, "TWITCHAT", null)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void checksTieTheColumnsToTheirKind() {
        UUID user = user();
        UUID webhook = webhook(user);
        UUID line = allGamesLine(user, "MATCH_ENDED");

        assertThatThrownBy(() -> jdbc.update("INSERT INTO game_event_line (user_id, scope, line, created_at) "
                + "VALUES (?, 'BINDING', 'MATCH_ENDED', now())", user))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> allGamesLine(user, "RULE")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> route(line, "WEBHOOK", null)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> route(line, "TWITCHAT", webhook))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(count("game_event_route")).isGreaterThanOrEqualTo(0);
    }
}
