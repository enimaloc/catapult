package fr.enimaloc.catapult.repository.gsi;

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

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** V144's wider line column and the token table's uniqueness, which the H2 tests never execute. */
@Testcontainers
class GsiMigrationTest {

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
                user, "gsi-test-" + user);
        return user;
    }

    private void line(UUID user, String line) {
        jdbc.update("INSERT INTO game_event_line (user_id, scope, line, created_at) "
                + "VALUES (?, 'ALL_GAMES', ?, now())", user, line);
    }

    private void token(UUID user, String hash) {
        jdbc.update("INSERT INTO gsi_token (user_id, token_encrypted, token_hash, created_at) "
                + "VALUES (?, 'x', ?, now())", user, hash);
    }

    @Test
    void lineAcceptsTheLongestNewKind() {
        UUID user = user();
        assertThatCode(() -> line(user, "KILLSTREAK_REACHED")).doesNotThrowAnyException();
    }

    @Test
    void lineStillAcceptsAnOldKind() {
        UUID user = user();
        assertThatCode(() -> line(user, "MATCH_ENDED")).doesNotThrowAnyException();
    }

    @Test
    void lineStillRejectsAnUnknownKind() {
        UUID user = user();
        assertThatThrownBy(() -> line(user, "NOPE")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void gsiTokenHashIsUnique() {
        String hash = "a".repeat(64);
        token(user(), hash);
        UUID other = user();
        assertThatThrownBy(() -> token(other, hash)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
