package fr.enimaloc.catapult.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** V139's cascades, which the H2 tests never execute. */
@Testcontainers
class WebhooksMigrationTest {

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
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO user_account (id, twitch_id, twitch_username) VALUES (?, ?, 'streamer')",
                id, "webhook-test-" + id);
        return id;
    }

    private UUID webhook(UUID user) {
        return jdbc.queryForObject("INSERT INTO webhook (user_id, name, url_enc, url_host, format, secret_enc, events, "
                + "enabled, created_at, updated_at) VALUES (?, 'Discord', 'u', 'discord.com', 'DISCORD', 's', '*', true, "
                + "now(), now()) RETURNING id", UUID.class, user);
    }

    private void delivery(UUID webhook) {
        jdbc.update("INSERT INTO webhook_delivery (webhook_id, event, body, test, status, attempts, next_attempt_at, "
                + "created_at) VALUES (?, 'stream.started', '{}', false, 'PENDING', 0, now(), now())", webhook);
    }

    @Test
    void deletingTheMembersAccountDeletesTheirWebhooksAndDeliveries() {
        UUID user = user();
        UUID webhook = webhook(user);
        delivery(webhook);

        jdbc.update("DELETE FROM user_account WHERE id = ?", user);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM webhook WHERE user_id = ?", Integer.class, user)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM webhook_delivery WHERE webhook_id = ?", Integer.class,
                webhook)).isZero();
    }

    @Test
    void deletingAWebhookDeletesItsDeliveries() {
        UUID webhook = webhook(user());
        delivery(webhook);

        jdbc.update("DELETE FROM webhook WHERE id = ?", webhook);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM webhook_delivery WHERE webhook_id = ?", Integer.class,
                webhook)).isZero();
    }
}
