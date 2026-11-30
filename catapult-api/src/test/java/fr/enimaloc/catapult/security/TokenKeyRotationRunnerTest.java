package fr.enimaloc.catapult.security;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** On the real schema, so that the names in {@link TokenKeyRotationRunner#SECRETS} are checked against it. */
@Testcontainers
class TokenKeyRotationRunnerTest {
    private static final String OLD_KEY = "old-encryption-key-32-bytes-long!";
    private static final String NEW_KEY = "new-encryption-key-32-bytes-long!";

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    private static JdbcTemplate jdbc;

    private final TokenEncryptionService old = new TokenEncryptionService(OLD_KEY);
    private final TokenEncryptionService current = new TokenEncryptionService(NEW_KEY);
    private final TokenEncryptionService rotating = new TokenEncryptionService(NEW_KEY, OLD_KEY);
    private final TokenKeyRotationRunner runner = new TokenKeyRotationRunner(rotating, jdbc);

    @BeforeAll
    static void migrate() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).outOfOrder(true).load().migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM oauth_token");
        // Not tied to an account (one application row): left over, it would be seen by every other test
        jdbc.update("DELETE FROM bungie_app_credentials");
        jdbc.update("DELETE FROM osu_app_credentials");
        jdbc.update("DELETE FROM user_account");
    }

    private UUID user(String steamToken) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO user_account (id, status, steam_personal_token, created_at, updated_at) "
                + "VALUES (?, 'ACTIVE', ?, now(), now())", id, steamToken);
        return id;
    }

    private String steamToken(UUID id) {
        return jdbc.queryForObject("SELECT steam_personal_token FROM user_account WHERE id = ?", String.class, id);
    }

    @Test
    void everyColumn_existsInTheSchema() {
        for (TokenKeyRotationRunner.Secret secret : TokenKeyRotationRunner.SECRETS) {
            assertThat(jdbc.queryForList("SELECT %s, %s FROM %s".formatted(secret.id(), secret.column(), secret.table())))
                    .isEmpty();
        }
    }

    @Test
    void thePreviousKeysValues_moveToTheCurrentKey_andOtherColumnsToo() {
        UUID user = user(old.encrypt("steam"));
        jdbc.update("INSERT INTO oauth_token (id, user_id, provider, access_token, refresh_token) VALUES (?, ?, 'TWITCH', ?, ?)",
                UUID.randomUUID(), user, old.encrypt("access"), old.encrypt("refresh"));

        runner.run(null);

        assertThat(current.decrypt(steamToken(user))).isEqualTo("steam");
        Map<String, Object> token = jdbc.queryForMap("SELECT access_token, refresh_token FROM oauth_token");
        assertThat(current.decrypt((String) token.get("access_token"))).isEqualTo("access");
        assertThat(current.decrypt((String) token.get("refresh_token"))).isEqualTo("refresh");
    }

    @Test
    void aSpeedrunKey_movesToTheCurrentKey() {
        assertThat(TokenKeyRotationRunner.SECRETS)
                .contains(new TokenKeyRotationRunner.Secret("speedrun_account", "user_id", "api_key_enc"));
        UUID user = user(null);
        jdbc.update("INSERT INTO speedrun_account (user_id, api_key_enc, updated_at) VALUES (?, ?, now())",
                user, old.encrypt("speedrun-key"));

        runner.run(null);

        String key = jdbc.queryForObject("SELECT api_key_enc FROM speedrun_account WHERE user_id = ?", String.class, user);
        assertThat(current.decrypt(key)).isEqualTo("speedrun-key");
    }

    @Test
    void aRetroAchievementsKey_movesToTheCurrentKey() {
        assertThat(TokenKeyRotationRunner.SECRETS)
                .contains(new TokenKeyRotationRunner.Secret("retroachievements_account", "user_id", "api_key_enc"));
        UUID user = user(null);
        jdbc.update("INSERT INTO retroachievements_account (user_id, username, user_ulid, api_key_enc, updated_at)"
                + " VALUES (?, 'Scott', 'U1', ?, now())", user, old.encrypt("ra-key"));

        runner.run(null);

        String key = jdbc.queryForObject("SELECT api_key_enc FROM retroachievements_account WHERE user_id = ?",
                String.class, user);
        assertThat(current.decrypt(key)).isEqualTo("ra-key");
    }

    @Test
    void running_twice_changesNothingMore() {
        UUID user = user(old.encrypt("steam"));
        runner.run(null);
        String once = steamToken(user);

        runner.run(null);

        assertThat(steamToken(user)).isEqualTo(once);
    }

    @Test
    void whatNeitherKeyReads_isLeftAsIs_andTheOthersStillMove() {
        UUID unreadable = user("not encrypted");
        UUID readable = user(old.encrypt("steam"));

        runner.run(null);

        assertThat(steamToken(unreadable)).isEqualTo("not encrypted");
        assertThat(current.decrypt(steamToken(readable))).isEqualTo("steam");
    }

    @Test
    void aValueRefreshedBetweenTheReadAndTheWrite_isNotOverwritten() {
        UUID user = user(old.encrypt("stale"));
        String refreshed = current.encrypt("refreshed");
        JdbcTemplate refreshingAfterTheRead = new JdbcTemplate(jdbc.getDataSource()) {
            @Override
            public List<Map<String, Object>> queryForList(String sql) {
                List<Map<String, Object>> rows = super.queryForList(sql);
                jdbc.update("UPDATE user_account SET steam_personal_token = ? WHERE id = ?", refreshed, user);
                return rows;
            }
        };

        new TokenKeyRotationRunner(rotating, refreshingAfterTheRead).run(null);

        assertThat(steamToken(user)).isEqualTo(refreshed);
    }

    @Test
    void withoutAPreviousKey_itDoesNothing() {
        JdbcTemplate untouched = mock(JdbcTemplate.class);

        new TokenKeyRotationRunner(current, untouched).run(null);

        verifyNoInteractions(untouched);
    }

    @Test
    void theBungieSecrets_moveToTheCurrentKey() {
        assertThat(TokenKeyRotationRunner.SECRETS).contains(
                new TokenKeyRotationRunner.Secret("bungie_app_credentials", "id", "client_secret_enc"),
                new TokenKeyRotationRunner.Secret("bungie_app_credentials", "id", "api_key_enc"),
                new TokenKeyRotationRunner.Secret("bungie_account", "user_id", "refresh_token_enc"));
        UUID user = user(null);
        jdbc.update("INSERT INTO bungie_app_credentials (id, client_id, client_secret_enc, api_key_enc, updated_at)"
                + " VALUES (1, '12345', ?, ?, now())", old.encrypt("client-secret"), old.encrypt("api-key"));
        jdbc.update("INSERT INTO bungie_account (user_id, membership_id, refresh_token_enc, linked_at, updated_at)"
                + " VALUES (?, '42', ?, now(), now())", user, old.encrypt("bungie-refresh"));

        runner.run(null);

        Map<String, Object> app = jdbc.queryForMap("SELECT client_secret_enc, api_key_enc FROM bungie_app_credentials");
        assertThat(current.decrypt((String) app.get("client_secret_enc"))).isEqualTo("client-secret");
        assertThat(current.decrypt((String) app.get("api_key_enc"))).isEqualTo("api-key");
        String refresh = jdbc.queryForObject("SELECT refresh_token_enc FROM bungie_account WHERE user_id = ?",
                String.class, user);
        assertThat(current.decrypt(refresh)).isEqualTo("bungie-refresh");
    }

    @Test
    void theOsuSecrets_moveToTheCurrentKey() {
        assertThat(TokenKeyRotationRunner.SECRETS).contains(
                new TokenKeyRotationRunner.Secret("osu_app_credentials", "id", "client_secret_enc"),
                new TokenKeyRotationRunner.Secret("osu_account", "user_id", "refresh_token_enc"));
        UUID user = user(null);
        jdbc.update("INSERT INTO osu_app_credentials (id, client_id, client_secret_enc, updated_at)"
                + " VALUES (1, '12345', ?, now())", old.encrypt("client-secret"));
        jdbc.update("INSERT INTO osu_account (user_id, osu_user_id, refresh_token_enc, linked_at, updated_at)"
                + " VALUES (?, 42, ?, now(), now())", user, old.encrypt("osu-refresh"));

        runner.run(null);

        String secret = jdbc.queryForObject("SELECT client_secret_enc FROM osu_app_credentials", String.class);
        assertThat(current.decrypt(secret)).isEqualTo("client-secret");
        String refresh = jdbc.queryForObject("SELECT refresh_token_enc FROM osu_account WHERE user_id = ?",
                String.class, user);
        assertThat(current.decrypt(refresh)).isEqualTo("osu-refresh");
    }

    @Test
    void theWebhookSecrets_moveToTheCurrentKey() {
        assertThat(TokenKeyRotationRunner.SECRETS).contains(
                new TokenKeyRotationRunner.Secret("webhook", "id", "url_enc"),
                new TokenKeyRotationRunner.Secret("webhook", "id", "secret_enc"));
        UUID user = user(null);
        jdbc.update("INSERT INTO webhook (user_id, name, url_enc, url_host, format, secret_enc, events, enabled,"
                + " created_at, updated_at) VALUES (?, 'Discord', ?, 'discord.com', 'DISCORD', ?, '*', true, now(), now())",
                user, old.encrypt("https://discord.com/api/webhooks/1/abc"), old.encrypt("whsec_x"));

        runner.run(null);

        Map<String, Object> row = jdbc.queryForMap("SELECT url_enc, secret_enc FROM webhook WHERE user_id = ?", user);
        assertThat(current.decrypt((String) row.get("url_enc"))).isEqualTo("https://discord.com/api/webhooks/1/abc");
        assertThat(current.decrypt((String) row.get("secret_enc"))).isEqualTo("whsec_x");
    }
}
