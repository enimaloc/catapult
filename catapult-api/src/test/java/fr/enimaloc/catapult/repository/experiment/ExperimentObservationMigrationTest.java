package fr.enimaloc.catapult.repository.experiment;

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

/** V150's partial unique index, which the H2 tests never execute. */
@Testcontainers
class ExperimentObservationMigrationTest {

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
                user, "obs-test-" + user);
        return user;
    }

    private UUID observe(UUID user, String variant) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO experiment_observation (id, user_id, experiment_key, variant_key, started_at) "
                + "VALUES (?, ?, 'xbox.realtime-presence', ?, now())", id, user, variant);
        return id;
    }

    @Test
    void activeObservationIsUniquePerVariant() {
        UUID user = user();
        UUID first = observe(user, "friend");

        assertThatThrownBy(() -> observe(user, "friend")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatCode(() -> observe(user, "peoplehub")).doesNotThrowAnyException();

        jdbc.update("UPDATE experiment_observation SET stopped_at = now() WHERE id = ?", first);
        assertThatCode(() -> observe(user, "friend")).doesNotThrowAnyException();
    }

    @Test
    void deletingTheMemberDeletesTheirObservationsAndSamples() {
        UUID user = user();
        observe(user, "friend");
        jdbc.update("INSERT INTO experiment_observation_sample (id, user_id, experiment_key, variant_key, at, payload) "
                + "VALUES (?, ?, 'xbox.realtime-presence', 'friend', now(), '{}')", UUID.randomUUID(), user);

        jdbc.update("DELETE FROM user_account WHERE id = ?", user);

        assertThatCode(() -> {
            Integer left = jdbc.queryForObject("SELECT count(*) FROM experiment_observation WHERE user_id = ?",
                    Integer.class, user);
            Integer samples = jdbc.queryForObject(
                    "SELECT count(*) FROM experiment_observation_sample WHERE user_id = ?", Integer.class, user);
            if (left != 0 || samples != 0) throw new AssertionError(left + " / " + samples);
        }).doesNotThrowAnyException();
    }
}
