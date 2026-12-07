package fr.enimaloc.catapult.api.gsi;

import fr.enimaloc.catapult.security.ApiSecurityConfig;
import fr.enimaloc.catapult.service.account.UserApiTokenService;
import fr.enimaloc.catapult.service.gsi.GsiIngestService;
import fr.enimaloc.catapult.service.gsi.GsiIngestService.Outcome;
import fr.enimaloc.catapult.service.gsi.GsiProperties;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The game's state posts, with the real API security: no credential but the token in the body. */
@WebMvcTest(
        controllers = GsiIngestController.class,
        excludeAutoConfiguration = ThymeleafAutoConfiguration.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
                pattern = "fr\\.enimaloc\\.catapult\\.experiment\\.thymeleaf\\..*"))
@Import({ApiSecurityConfig.class, GsiIngestControllerTest.Keys.class, GsiProperties.class})
@ActiveProfiles("test")
class GsiIngestControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean UserApiTokenService tokens;
    @MockitoBean GsiIngestService ingest;

    @BeforeEach
    void setUp() {
        when(ingest.receive(any())).thenReturn(Outcome.ACCEPTED);
    }

    /** A caller that is neither loopback nor authenticated, as a game client is. */
    private static MockHttpServletRequestBuilder remote(MockHttpServletRequestBuilder request) {
        return request.with(r -> {
            r.setRemoteAddr("203.0.113.7");
            return r;
        });
    }

    @Test
    void alwaysOkForAKnownShape() throws Exception {
        for (Outcome outcome : Outcome.values()) {
            if (outcome == Outcome.UNREADABLE) {
                continue;
            }
            when(ingest.receive(any())).thenReturn(outcome);
            mvc.perform(remote(post("/api/gsi")).contentType("application/json").content("{\"auth\":{}}"))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void badJsonIs400() throws Exception {
        when(ingest.receive(any())).thenReturn(Outcome.UNREADABLE);

        mvc.perform(remote(post("/api/gsi")).contentType("application/json").content("{nope"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tooLargeIs413() throws Exception {
        byte[] body = new byte[262_144 + 1];
        java.util.Arrays.fill(body, (byte) ' ');

        mvc.perform(remote(post("/api/gsi")).contentType("application/json").content(body))
                .andExpect(status().isContentTooLarge());
        verifyNoInteractions(ingest);
    }

    /** A chunked body has no Content-Length: the bytes read tell it is too large. */
    @Test
    void tooLargeChunkedIs413() {
        byte[] body = new byte[262_144 + 1];
        java.util.Arrays.fill(body, (byte) ' ');
        org.springframework.mock.web.MockHttpServletRequest request =
                new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/gsi") {
                    @Override
                    public int getContentLength() {
                        return -1;
                    }

                    @Override
                    public long getContentLengthLong() {
                        return -1;
                    }
                };
        request.setContent(body);
        GsiIngestController controller = new GsiIngestController(ingest, new GsiProperties());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> controller.receive(request))
                .isInstanceOfSatisfying(fr.enimaloc.catapult.api.error.ApiProblem.class,
                        problem -> org.assertj.core.api.Assertions.assertThat(problem.getStatusCode().value())
                                .isEqualTo(413));
        verifyNoInteractions(ingest);
    }

    @Test
    void noAuthenticationRequired() throws Exception {
        mvc.perform(remote(post("/api/gsi")).contentType("text/plain").content("{}"))
                .andExpect(status().isOk());
    }

    @TestConfiguration
    static class Keys {
        @Bean
        SecretKey jwtSecretKey() {
            return new SecretKeySpec(new byte[32], "HmacSHA256");
        }
    }
}
