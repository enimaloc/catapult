package fr.enimaloc.catapult.api.userapi;

import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.ApiTokenScope;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.security.ApiSecurityConfig;
import fr.enimaloc.catapult.service.account.ApiTokenOwner;
import fr.enimaloc.catapult.service.account.UserApiTokenService;
import fr.enimaloc.catapult.service.gameevents.GameEventsGate;
import fr.enimaloc.catapult.service.gsi.GsiGame;
import fr.enimaloc.catapult.service.gsi.GsiProperties;
import fr.enimaloc.catapult.service.gsi.GsiState;
import fr.enimaloc.catapult.service.gsi.GsiStateStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.thymeleaf.autoconfigure.ThymeleafAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = MeGsiController.class,
        excludeAutoConfiguration = ThymeleafAutoConfiguration.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
                pattern = "fr\\.enimaloc\\.catapult\\.experiment\\.thymeleaf\\..*"))
@Import({ApiSecurityConfig.class, MeGsiControllerTest.Beans.class, ApiUserResolver.class, GsiStateStore.class})
@ActiveProfiles("test")
class MeGsiControllerTest {

    private static final String READ_TOKEN = "catr_" + "r".repeat(43);
    private static final String FULL_TOKEN = "cat_" + "f".repeat(43);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired MockMvc mvc;
    @Autowired GsiStateStore store;
    @MockitoBean UserApiTokenService tokens;
    @MockitoBean UserAccountRepository accounts;
    @MockitoBean GameEventsGate gate;

    private UserAccount user;

    @BeforeEach
    void setUp() {
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        when(accounts.findById(user.getId())).thenReturn(Optional.of(user));
        when(tokens.authenticate(READ_TOKEN)).thenReturn(Optional.of(new ApiTokenOwner(user, ApiTokenScope.READ)));
        when(tokens.authenticate(FULL_TOKEN)).thenReturn(Optional.of(new ApiTokenOwner(user, ApiTokenScope.FULL)));
    }

    private static MockHttpServletRequestBuilder v3(MockHttpServletRequestBuilder request, String token) {
        return request.header("X-API-Version", "3").header("Authorization", "Bearer " + token);
    }

    private GsiState cs2(int kills, Instant receivedAt) {
        return new GsiState(GsiGame.CS2, JSON.readTree("{\"provider\":{\"appid\":730},\"player\":{\"match_stats\":"
                + "{\"kills\":" + kills + "}},\"auth\":{\"token\":\"gsi_secret\"}}"), receivedAt);
    }

    @Test
    void latestStateWithoutAuth() throws Exception {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        store.put(user.getId(), cs2(4, now));

        mvc.perform(v3(get("/api/me/cs2"), FULL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.auth").doesNotExist())
                .andExpect(jsonPath("$.player.match_stats.kills").value(4))
                .andExpect(jsonPath("$.provider.appid").value(730))
                .andExpect(jsonPath("$.receivedAt").value(now.toString()));
    }

    @Test
    void noStateIs404() throws Exception {
        store.put(user.getId(), cs2(4, Instant.now()));

        mvc.perform(v3(get("/api/me/dota2"), FULL_TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("no_state"));
    }

    @Test
    void unknownGameIs404() throws Exception {
        mvc.perform(v3(get("/api/me/csgo"), FULL_TOKEN))
                .andExpect(status().isNotFound());
    }

    @Test
    void readOnlyTokenCanRead() throws Exception {
        store.put(user.getId(), cs2(4, Instant.now()));

        mvc.perform(v3(get("/api/me/cs2"), READ_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.player.match_stats.kills").value(4));
        mvc.perform(get("/api/me/cs2").header("X-API-Version", "3"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownTokenIs401() throws Exception {
        store.put(user.getId(), cs2(4, Instant.now()));

        mvc.perform(v3(get("/api/me/cs2"), "catr_" + "u".repeat(43)))
                .andExpect(status().isUnauthorized());
        mvc.perform(v3(get("/api/me/cs2/stream"), "catr_" + "u".repeat(43)))
                .andExpect(status().isUnauthorized());
    }

    /** A revoked token no longer authenticates: no state, no new stream. */
    @Test
    void revokedTokenIs401() throws Exception {
        store.put(user.getId(), cs2(4, Instant.now()));
        mvc.perform(v3(get("/api/me/cs2"), READ_TOKEN)).andExpect(status().isOk());

        when(tokens.authenticate(READ_TOKEN)).thenReturn(Optional.empty());

        mvc.perform(v3(get("/api/me/cs2"), READ_TOKEN)).andExpect(status().isUnauthorized());
        mvc.perform(v3(get("/api/me/cs2/stream"), READ_TOKEN)).andExpect(status().isUnauthorized());
        assertThat(store.streamCount(user.getId(), GsiGame.CS2)).isZero();
    }

    /** HEAD answers the stream's headers without opening one. */
    @Test
    void headStreamTakesNoSlot() throws Exception {
        mvc.perform(v3(head("/api/me/cs2/stream"), READ_TOKEN))
                .andExpect(status().isOk())
                .andExpect(request().asyncNotStarted())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("text/event-stream")));
        assertThat(store.streamCount(user.getId(), GsiGame.CS2)).isZero();
    }

    @Test
    void closedExperimentIsFeatureDisabled() throws Exception {
        doThrow(new ApiProblem(ErrorCode.FEATURE_DISABLED, "Feature not enabled")).when(gate).requireEnabled(any());
        store.put(user.getId(), cs2(4, Instant.now()));

        mvc.perform(v3(get("/api/me/cs2"), READ_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("feature_disabled"));
        mvc.perform(v3(get("/api/me/cs2/stream"), READ_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("feature_disabled"));
        assertThat(store.streamCount(user.getId(), GsiGame.CS2)).isZero();
    }

    @Test
    void streamSendsCurrentThenUpdates() throws Exception {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        store.put(user.getId(), cs2(1, now));

        MockHttpServletResponse response = mvc.perform(v3(get("/api/me/cs2/stream"), READ_TOKEN))
                .andExpect(request().asyncStarted())
                .andReturn().getResponse();
        awaitContent(response, "\"kills\":1");
        assertThat(response.getContentType()).startsWith("text/event-stream");

        store.put(user.getId(), cs2(2, now.plusSeconds(1)));
        String content = awaitContent(response, "\"kills\":2");

        assertThat(content).startsWith(":open\n\nevent:state\ndata:{").doesNotContain("gsi_secret")
                .contains("\"receivedAt\":\"" + now + "\"");
        assertThat(content.indexOf("\"kills\":1")).isLessThan(content.indexOf("\"kills\":2"));
    }

    /** The store pushes from its own threads: waits up to 5 s for {@code expected} in the response. */
    private static String awaitContent(MockHttpServletResponse response, String expected) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline) {
            String content = response.getContentAsString();
            if (content.contains(expected)) {
                return content;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("No " + expected + " in " + response.getContentAsString());
    }

    @TestConfiguration
    static class Beans {
        @Bean
        SecretKey jwtSecretKey() {
            return new SecretKeySpec(new byte[32], "HmacSHA256");
        }

        @Bean
        GsiProperties gsiProperties() {
            return new GsiProperties();
        }
    }
}
