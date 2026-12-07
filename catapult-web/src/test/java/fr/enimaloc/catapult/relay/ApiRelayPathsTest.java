package fr.enimaloc.catapult.relay;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * The paths catapult-web relays to catapult-api are the external routes: a path added or dropped here changes what
 * outside callers reach. The public API by resource ({@code /api/me/**}, {@code /api/games/**}) replaced
 * {@code /api/v2/custom-bindings}; the legacy {@code /api/game/**} and {@code /api/user/**} stay relayed (catapult-api
 * gates them itself), and so does {@code /api/gsi}, where CS2 and Dota 2 post their state. Swagger UI is no longer
 * relayed: catapult-web serves its own at /docs/api, where catapult-api's addresses redirect (ApiDocsController).
 */
class ApiRelayPathsTest {

    private static final String[] FROZEN = {
        "/oauth2/**",
        "/login/oauth2/**",
        "/api/connect/steam/callback",
        "/api/game/**",
        "/api/user/**",
        "/api/me/game",
        "/api/me/game/**",
        "/api/me/bindings/**",
        "/api/me/custom-bindings",
        "/api/me/custom-bindings/**",
        "/api/me/drops",
        "/api/me/speedrun",
        "/api/me/stats",
        "/api/me/stats/**",
        "/api/me/cs2",
        "/api/me/cs2/stream",
        "/api/me/dota2",
        "/api/me/dota2/stream",
        "/api/games/**",
        "/api/gsi",
        "/api/v3/api-docs",
        "/api/v3/api-docs/**",
    };

    @Test
    void relay_forwardsNewPublicRoutes_andNotV2CustomBindings() {
        assertThat(ApiRelayController.PATHS).containsExactly(FROZEN);
        assertThat(ApiRelayController.PATHS).noneMatch(path -> path.startsWith("/api/v2/"));
    }

    @Test
    void mappingRepeatsThePaths() throws NoSuchMethodException {
        Method relay = ApiRelayController.class.getMethod(
                "relay", jakarta.servlet.http.HttpServletRequest.class, jakarta.servlet.http.HttpServletResponse.class);

        assertThat(relay.getAnnotation(RequestMapping.class).value()).containsExactly(FROZEN);
    }

    /** A relayed {@code /api/me} path without CORS here would be refused to a browser page (Twitchat). */
    @Test
    void everyRelayedMePath_hasACorsMapping() {
        Map<String, CorsConfiguration> mappings = new Registry().of(new PublicApiCorsConfig());

        assertThat(Arrays.stream(ApiRelayController.PATHS).filter(path -> path.startsWith("/api/me")))
                .allSatisfy(path -> assertThat(mappings).containsKey(path));
    }

    private static final class Registry extends CorsRegistry {
        Map<String, CorsConfiguration> of(PublicApiCorsConfig config) {
            config.addCorsMappings(this);
            return getCorsConfigurations();
        }
    }
}
