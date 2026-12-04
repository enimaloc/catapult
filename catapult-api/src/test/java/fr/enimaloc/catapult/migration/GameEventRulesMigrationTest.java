package fr.enimaloc.catapult.migration;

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

/** V141's constraints and cascade, which the H2 tests never execute. */
@Testcontainers
class GameEventRulesMigrationTest {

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

    private UUID binding() {
        UUID user = UUID.randomUUID();
        jdbc.update("INSERT INTO user_account (id, twitch_id, twitch_username) VALUES (?, ?, 'streamer')",
                user, "rules-test-" + user);
        return jdbc.queryForObject("INSERT INTO game_binding (user_id, source_id, source_type, source_name, status) "
                + "VALUES (?, '730', 'STEAM', 'CS2', 'AUTO') RETURNING id", UUID.class, user);
    }

    private void rule(UUID binding, String key, String threshold, String direction) {
        jdbc.update("INSERT INTO game_event_rule (binding_id, provider, stat_key, threshold, direction, created_at) "
                + "VALUES (?, 'faceit', ?, ?::numeric, ?, now())", binding, key, threshold, direction);
    }

    @Test
    void rulesCascadeWithBinding() {
        UUID binding = binding();
        rule(binding, "elo", null, null);

        jdbc.update("DELETE FROM game_binding WHERE id = ?", binding);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM game_event_rule WHERE binding_id = ?", Integer.class,
                binding)).isZero();
    }

    @Test
    void duplicateRuleRejected() {
        UUID binding = binding();
        rule(binding, "elo", null, null);
        rule(binding, "elo", "2000", "UP");

        assertThatThrownBy(() -> rule(binding, "elo", null, null)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> rule(binding, "elo", "2000", "UP"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void thresholdNeedsDirection() {
        UUID binding = binding();

        assertThatThrownBy(() -> rule(binding, "elo", "2000", null)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> rule(binding, "elo", null, "UP")).isInstanceOf(DataIntegrityViolationException.class);
    }
}
