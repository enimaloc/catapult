package fr.enimaloc.catapult.migration;

import fr.enimaloc.catapult.repository.stream.WatchedRaiderRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V144 on a real Postgres: the native upsert that only moves the expiry forward, the one-running-period partial
 * index and the cascade from a watched raider to its periods, none of which H2 has.
 */
@Testcontainers
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=none"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ExternalRaiderWatchMigrationTest {

    private static final Instant NOW = Instant.parse("2026-12-19T18:00:00Z");

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @BeforeAll
    static void migrate() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).target("144").load().migrate();
    }

    @Autowired WatchedRaiderRepository watched;
    @Autowired DataSource dataSource;

    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc = new JdbcTemplate(dataSource);
        jdbc.update("DELETE FROM watched_raider");
    }

    private Instant watchUntil(String twitchId) {
        return jdbc.queryForObject("SELECT watch_until FROM watched_raider WHERE twitch_id = ?",
                Timestamp.class, twitchId).toInstant();
    }

    private void insertRunning(String twitchId, String streamId) {
        jdbc.update("INSERT INTO external_stream_segment (id, twitch_id, stream_id, started_at) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), twitchId, streamId, Timestamp.from(NOW));
    }

    @Test
    void watchTwiceKeepsOneRowAndLatestExpiry() {
        watched.watch("42", "raider", "Raider", NOW.plus(Duration.ofDays(30)), NOW);
        watched.watch("42", "raider", "Raider", NOW.plus(Duration.ofDays(10)), NOW);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM watched_raider", Integer.class)).isEqualTo(1);
        assertThat(watchUntil("42")).isEqualTo(NOW.plus(Duration.ofDays(30)));

        watched.watch("42", "raider", "Raider", NOW.plus(Duration.ofDays(40)), NOW);

        assertThat(watchUntil("42")).isEqualTo(NOW.plus(Duration.ofDays(40)));
    }

    @Test
    void secondOpenPeriodIsRefused() {
        watched.watch("42", "raider", "Raider", NOW.plus(Duration.ofDays(30)), NOW);
        insertRunning("42", "stream-1");

        assertThatThrownBy(() -> insertRunning("42", "stream-2")).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void deletingWatchDeletesItsPeriods() {
        watched.watch("42", "raider", "Raider", NOW.minus(Duration.ofDays(1)), NOW);
        insertRunning("42", "stream-1");

        assertThat(watched.deleteByWatchUntilBefore(NOW)).isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM external_stream_segment", Integer.class)).isZero();
    }
}
