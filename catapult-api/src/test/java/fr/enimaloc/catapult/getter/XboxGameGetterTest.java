package fr.enimaloc.catapult.getter;

import tools.jackson.databind.JsonNode;
import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.service.binding.SourceIdMigration;
import fr.enimaloc.catapult.service.metrics.ExternalApiObservations;
import fr.enimaloc.catapult.service.dryrun.DryRunRegistry;
import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import fr.enimaloc.catapult.service.xbox.rta.XboxPresenceState;
import fr.enimaloc.catapult.service.xbox.rta.XboxRealtimePresence;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@SuppressWarnings({"rawtypes", "unchecked"})
class XboxGameGetterTest {

    @Mock private RestClient restClient;
    @Mock private RestClient.RequestHeadersUriSpec getSpec;
    @Mock private RestClient.RequestHeadersSpec headersSpec;
    @Mock private RestClient.ResponseSpec responseSpec;
    @Mock private OAuthTokenRepository oAuthTokenRepository;
    @Mock private XboxUserTokenService tokenService;

    private final ExternalApiObservations apiObservations =
        new ExternalApiObservations(ObservationRegistry.create(), new SimpleMeterRegistry());

    @Mock private XboxRealtimePresence realtime;
    @Mock private DryRunRegistry dryRuns;
    @Mock private XboxProductIdLookup productIdLookup;
    @Mock private SourceIdMigration sourceIdMigration;

    private SimpleMeterRegistry meters;
    private XboxTitleDetailCache titleCache;
    private XboxGameGetter getter;
    private UserAccount user;

    @BeforeEach
    void setup() {
        meters = new SimpleMeterRegistry();
        titleCache = new XboxTitleDetailCache(Clock.systemUTC());
        getter = new XboxGameGetter(restClient, oAuthTokenRepository, tokenService, apiObservations, Optional.empty(),
            titleCache, Optional.of(realtime), dryRuns, meters, productIdLookup, sourceIdMigration);
        ReflectionTestUtils.setField(getter, "titleIdBlacklistRaw", "1626579248");
        ReflectionTestUtils.invokeMethod(getter, "init");

        user = new UserAccount();
        user.setId(UUID.randomUUID());

        OAuthToken linked = new OAuthToken();
        linked.setUser(user);
        linked.setProvider(OAuthToken.Provider.XBOX);
        when(oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.XBOX))
            .thenReturn(Optional.of(linked));

        when(tokenService.getToken(user)).thenReturn(
            Optional.of(new XboxUserTokenService.XstsSession("xsts-token", "user-hash", "1234567890")));

        doReturn(getSpec).when(restClient).get();
        doReturn(headersSpec).when(getSpec).uri(anyString(), any(Object[].class));
        doReturn(headersSpec).when(headersSpec).header(anyString(), anyString());
        doReturn(responseSpec).when(headersSpec).retrieve();
        when(productIdLookup.productIdOf(anyString())).thenReturn(Optional.empty());
        storeKnowsHalo();
    }

    /** The Store names {@code productId} as the product of Halo Infinite's titleId 1234. */
    private void storeKnowsHalo() {
        when(productIdLookup.productIdOf("1234")).thenReturn(Optional.of("9NP1P1WFS0LB"));
    }

    @Test
    void getCurrentGame_activeNonHomeTitle_returnsDetectedGame() {
        Map<String, Object> response = Map.of("devices", List.of(
            Map.of("titles", List.of(
                Map.of("id", "home-id", "name", "Home", "state", "Active"),
                Map.of("id", "1234", "name", "Halo Infinite", "state", "Active")
            ))
        ));
        doReturn(response).when(responseSpec).body(Map.class);

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        assertThat(result).isPresent();
        assertThat(result.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
        assertThat(result.get().getSourceName()).isEqualTo("Halo Infinite");
        assertThat(result.get().getSourceType()).isEqualTo(GameBinding.SourceType.XBOX);
    }

    @Test
    void getCurrentGame_blacklistedTitle_skipsAndReturnsNextTitle() {
        Map<String, Object> response = Map.of("devices", List.of(
            Map.of("titles", List.of(
                Map.of("id", "1626579248", "name", "Xbox", "state", "Active"),
                Map.of("id", "1234", "name", "Halo Infinite", "state", "Active")
            ))
        ));
        doReturn(response).when(responseSpec).body(Map.class);

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        assertThat(result).isPresent();
        assertThat(result.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
        assertThat(result.get().getSourceName()).isEqualTo("Halo Infinite");
    }

    @Test
    void getCurrentGame_onlyBlacklistedTitle_returnsEmpty() {
        Map<String, Object> response = Map.of("devices", List.of(
            Map.of("titles", List.of(
                Map.of("id", "1626579248", "name", "Xbox", "state", "Active")
            ))
        ));
        doReturn(response).when(responseSpec).body(Map.class);

        assertThat(getter.getCurrentGame(user)).isEmpty();
    }

    @Test
    void getCurrentGame_onlyHomeTitle_returnsEmpty() {
        Map<String, Object> response = Map.of("devices", List.of(
            Map.of("titles", List.of(
                Map.of("id", "home-id", "name", "Home", "state", "Active")
            ))
        ));
        doReturn(response).when(responseSpec).body(Map.class);

        assertThat(getter.getCurrentGame(user)).isEmpty();
    }

    @Test
    void getCurrentGame_onlyOnlineTitle_returnsEmpty() {
        Map<String, Object> response = Map.of("devices", List.of(
            Map.of("titles", List.of(
                Map.of("id", "9NJBMZPGPVSS", "name", "Online", "state", "Active")
            ))
        ));
        doReturn(response).when(responseSpec).body(Map.class);

        assertThat(getter.getCurrentGame(user)).isEmpty();
    }

    @Test
    void getCurrentGame_onlineTitle_skipsAndReturnsNextTitle() {
        Map<String, Object> response = Map.of("devices", List.of(
            Map.of("titles", List.of(
                Map.of("id", "9NJBMZPGPVSS", "name", "Online", "state", "Active"),
                Map.of("id", "1234", "name", "Halo Infinite", "state", "Active")
            ))
        ));
        doReturn(response).when(responseSpec).body(Map.class);

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        assertThat(result).isPresent();
        assertThat(result.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
        assertThat(result.get().getSourceName()).isEqualTo("Halo Infinite");
    }

    private static Map<String, Object> titlehub(String type, String availabilityId) {
        return Map.of("titles", List.of(Map.of(
            "type", type,
            "detail", Map.of("availabilities", List.of(Map.of("AvailabilityId", availabilityId))))));
    }

    private static Map<String, Object> presence(Map<String, Object>... titles) {
        return Map.of("devices", List.of(Map.of("titles", List.of(titles))));
    }

    @Test
    void getCurrentGame_titlehubTypeApp_isNotAGame() {
        doReturn(presence(Map.of("id", "5678", "name", "Microsoft Store", "state", "Active")),
            titlehub("App", "9QPQ53BM3J3T")).when(responseSpec).body(Map.class);

        assertThat(getter.getCurrentGame(user)).isEmpty();
    }

    @Test
    void getCurrentGame_appThenGame_returnsTheGame() {
        doReturn(presence(
                Map.of("id", "5678", "name", "Twitch", "state", "Active"),
                Map.of("id", "1234", "name", "Halo Infinite", "state", "Active")),
            titlehub("App", "9Q5CCV8BCC32"), titlehub("game", "9R3F7V8SQ2XD")).when(responseSpec).body(Map.class);

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        assertThat(result).isPresent();
        assertThat(result.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
        assertThat(result.get().getSourceName()).isEqualTo("Halo Infinite");
    }

    @Test
    void getCurrentGame_titlehubTypeGame_returnsProductId() {
        doReturn(presence(Map.of("id", "1234", "name", "Halo Infinite", "state", "Active")),
            titlehub("Game", "9R3F7V8SQ2XD")).when(responseSpec).body(Map.class);

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        assertThat(result).isPresent();
        assertThat(result.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
    }

    @Test
    void getCurrentGame_titlehubTypeDGame_isAGame() {
        doReturn(presence(Map.of("id", "1234", "name", "Halo Infinite", "state", "Active")),
            titlehub("DGame", "9R3F7V8SQ2XD")).when(responseSpec).body(Map.class);

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        assertThat(result).isPresent();
        assertThat(result.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
    }

    @Test
    void getCurrentGame_titlehubFailure_stillTakesTheStoreProductId() {
        Map<String, Object> presence = presence(Map.of("id", "1234", "name", "Halo Infinite", "state", "Active"));
        when(responseSpec.body(Map.class)).thenReturn(presence).thenThrow(new RuntimeException("400"));

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        assertThat(result).isPresent();
        assertThat(result.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
    }

    @Test
    void getCurrentGame_noStoreProduct_fallsBackToTitleId() {
        when(productIdLookup.productIdOf("1234")).thenReturn(Optional.empty());
        doReturn(presence(Map.of("id", "1234", "name", "Halo Infinite", "state", "Active")),
            titlehub("Game", "9R3F7V8SQ2XD")).when(responseSpec).body(Map.class);

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        assertThat(result).isPresent();
        assertThat(result.get().getSourceId()).isEqualTo("1234");
    }

    @Test
    void getCurrentGame_rotatingAvailabilityIds_keepTheSameSourceId() {
        // Seen in prod with GTA VI: Titlehub's first AvailabilityId changed with each offer of the product
        Map<String, Object> halo = Map.of("id", "1234", "name", "Halo Infinite", "state", "Active");
        doReturn(presence(halo), titlehub("Game", "9NNSH80C4LJ7")).when(responseSpec).body(Map.class);
        Optional<DetectedGame> first = getter.getCurrentGame(user);
        titleCache = new XboxTitleDetailCache(Clock.systemUTC());
        getter = new XboxGameGetter(restClient, oAuthTokenRepository, tokenService, apiObservations, Optional.empty(),
            titleCache, Optional.of(realtime), dryRuns, meters, productIdLookup, sourceIdMigration);
        ReflectionTestUtils.setField(getter, "titleIdBlacklistRaw", "1626579248");
        ReflectionTestUtils.invokeMethod(getter, "init");
        doReturn(presence(halo), titlehub("Game", "9T879T557049")).when(responseSpec).body(Map.class);

        Optional<DetectedGame> second = getter.getCurrentGame(user);

        assertThat(first).map(DetectedGame::getSourceId).contains("9NP1P1WFS0LB");
        assertThat(second).map(DetectedGame::getSourceId).contains("9NP1P1WFS0LB");
    }

    @Test
    void getCurrentGame_storeUnavailable_skipsTheDetectionWithoutCaching() {
        when(productIdLookup.productIdOf("1234")).thenThrow(new RestClientException("503"))
            .thenReturn(Optional.of("9NP1P1WFS0LB"));
        Map<String, Object> halo = Map.of("id", "1234", "name", "Halo Infinite", "state", "Active");
        doReturn(presence(halo), titlehub("Game", "9R3F7V8SQ2XD"), presence(halo), titlehub("Game", "9R3F7V8SQ2XD"))
            .when(responseSpec).body(Map.class);

        assertThatThrownBy(() -> getter.getCurrentGame(user)).isInstanceOf(DetectionTimeoutException.class);
        Optional<DetectedGame> second = getter.getCurrentGame(user);

        assertThat(second).map(DetectedGame::getSourceId).contains("9NP1P1WFS0LB");
    }

    @Test
    void getCurrentGame_app_doesNotAskTheStore() {
        doReturn(presence(Map.of("id", "5678", "name", "Microsoft Store", "state", "Active")),
            titlehub("App", "9QPQ53BM3J3T")).when(responseSpec).body(Map.class);

        getter.getCurrentGame(user);

        verify(productIdLookup, never()).productIdOf("5678");
    }

    @Test
    void getCurrentGame_movesTheBindingStoredUnderAnOlderId() {
        doReturn(presence(Map.of("id", "1234", "name", "Halo Infinite", "state", "Active")),
            Map.of("titles", List.of(Map.of("type", "Game", "detail", Map.of("availabilities", List.of(
                Map.of("AvailabilityId", "9R3F7V8SQ2XD"), Map.of("AvailabilityId", "9T879T557049")))))))
            .when(responseSpec).body(Map.class);

        getter.getCurrentGame(user);

        verify(sourceIdMigration).adopt(user, GameBinding.SourceType.XBOX, "9NP1P1WFS0LB",
            List.of("9R3F7V8SQ2XD", "9T879T557049", "1234"));
    }

    @Test
    void getCurrentGame_unknownTitleWithoutName_skipsTheDetection() {
        // Seen in prod: a new title the presence lists without a name, which Titlehub answers 404 with no titles
        Map<String, Object> presence = presence(Map.of("id", "1800597931", "name", "", "state", "Active"));
        when(responseSpec.body(Map.class)).thenReturn(presence).thenThrow(new RuntimeException("404 Not Found"));

        assertThatThrownBy(() -> getter.getCurrentGame(user)).isInstanceOf(DetectionTimeoutException.class);
    }

    @Test
    void getCurrentGame_titlehubWithoutTitlesAndNoName_skipsTheDetection() {
        Map<String, Object> presence = presence(Map.of("id", "1800597931", "name", " ", "state", "Active"));
        doReturn(presence, Map.of("xuid", "1", "titles", List.of())).when(responseSpec).body(Map.class);

        assertThatThrownBy(() -> getter.getCurrentGame(user)).isInstanceOf(DetectionTimeoutException.class);
    }

    @Test
    void getCurrentGame_inactiveTitle_returnsEmpty() {
        Map<String, Object> response = Map.of("devices", List.of(
            Map.of("titles", List.of(
                Map.of("id", "1234", "name", "Halo Infinite", "state", "NotActive")
            ))
        ));
        doReturn(response).when(responseSpec).body(Map.class);

        assertThat(getter.getCurrentGame(user)).isEmpty();
    }

    @Test
    void getCurrentGame_noDevices_returnsEmpty() {
        doReturn(Map.of()).when(responseSpec).body(Map.class);

        assertThat(getter.getCurrentGame(user)).isEmpty();
    }

    @Test
    void getCurrentGame_notLinked_returnsEmptyWithoutCallingTokenService() {
        when(oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.XBOX))
            .thenReturn(Optional.empty());

        assertThat(getter.getCurrentGame(user)).isEmpty();
    }

    @Test
    void getCurrentGame_noXstsToken_returnsEmpty() {
        when(tokenService.getToken(user)).thenReturn(Optional.empty());

        assertThat(getter.getCurrentGame(user)).isEmpty();
    }

    @Test
    void getCurrentGame_apiFailure_returnsEmptyWithoutThrowing() {
        doThrow(new RuntimeException("500")).when(responseSpec).body(Map.class);

        assertThat(getter.getCurrentGame(user)).isEmpty();
    }

    private static HttpServerErrorException serviceUnavailable() {
        return HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable", HttpHeaders.EMPTY, null, null);
    }

    @Test
    void getCurrentGame_presenceUnavailable_skipsTheDetection() {
        doThrow(serviceUnavailable()).when(responseSpec).body(Map.class);

        assertThatThrownBy(() -> getter.getCurrentGame(user)).isInstanceOf(DetectionTimeoutException.class);
    }

    @Test
    void getCurrentGame_titlehubUnavailable_skipsTheDetection() {
        Map<String, Object> presence = presence(Map.of("id", "1234", "name", "Halo Infinite", "state", "Active"));
        when(responseSpec.body(Map.class)).thenReturn(presence).thenThrow(serviceUnavailable());

        assertThatThrownBy(() -> getter.getCurrentGame(user)).isInstanceOf(DetectionTimeoutException.class);
    }

    private static org.springframework.web.client.HttpClientErrorException tooManyRequests() {
        return org.springframework.web.client.HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS,
            "Too Many Requests", HttpHeaders.EMPTY, null, null);
    }

    @Test
    void tooManyRequestsOnPresenceSkipsTheDetection() {
        doThrow(tooManyRequests()).when(responseSpec).body(Map.class);

        assertThatThrownBy(() -> getter.getCurrentGame(user)).isInstanceOf(DetectionTimeoutException.class);
    }

    @Test
    void tooManyRequestsOnTitlehubSkipsTheDetection() {
        Map<String, Object> presence = presence(Map.of("id", "1234", "name", "Halo Infinite", "state", "Active"));
        when(responseSpec.body(Map.class)).thenReturn(presence).thenThrow(tooManyRequests());

        assertThatThrownBy(() -> getter.getCurrentGame(user)).isInstanceOf(DetectionTimeoutException.class);
    }

    // --- Titlehub cache ---

    @Test
    void titleDetailFetchedOncePerTitle() {
        Map<String, Object> halo = Map.of("id", "1234", "name", "Halo Infinite", "state", "Active");
        doReturn(presence(halo), titlehub("Game", "9R3F7V8SQ2XD"), presence(halo)).when(responseSpec).body(Map.class);

        Optional<DetectedGame> first = getter.getCurrentGame(user);
        Optional<DetectedGame> second = getter.getCurrentGame(user);

        verify(getSpec, times(1)).uri(contains("titlehub"), any(Object[].class));
        assertThat(first).isPresent();
        assertThat(second).isPresent();
        assertThat(second.get().getSourceId()).isEqualTo("9NP1P1WFS0LB").isEqualTo(first.get().getSourceId());
    }

    @Test
    void failedTitleDetailIsRetriedNextCycle() {
        Map<String, Object> halo = Map.of("id", "1234", "name", "Halo Infinite", "state", "Active");
        doReturn(presence(halo))
            .doThrow(new RestClientException("boom"))
            .doReturn(presence(halo))
            .doReturn(titlehub("Game", "9R3F7V8SQ2XD"))
            .when(responseSpec).body(Map.class);

        getter.getCurrentGame(user);
        Optional<DetectedGame> second = getter.getCurrentGame(user);

        verify(getSpec, times(2)).uri(contains("titlehub"), any(Object[].class));
        assertThat(second).isPresent();
        assertThat(second.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
    }

    @Test
    void titlehub503IsNotCached() {
        Map<String, Object> halo = Map.of("id", "1234", "name", "Halo Infinite", "state", "Active");
        doReturn(presence(halo))
            .doThrow(HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "unavailable",
                HttpHeaders.EMPTY, new byte[0], null))
            .doReturn(presence(halo))
            .doReturn(titlehub("Game", "9R3F7V8SQ2XD"))
            .when(responseSpec).body(Map.class);

        assertThatThrownBy(() -> getter.getCurrentGame(user)).isInstanceOf(DetectionTimeoutException.class);
        Optional<DetectedGame> second = getter.getCurrentGame(user);

        verify(getSpec, times(2)).uri(contains("titlehub"), any(Object[].class));
        assertThat(second).isPresent();
    }

    // --- Realtime presence ---

    private static final Map<String, Object> HALO = Map.of("id", "1234", "name", "Halo Infinite", "state", "Active");

    private XboxPresenceState healthyState() {
        XboxPresenceState state = new XboxPresenceState();
        state.markHealthy();
        when(realtime.stateFor(user.getId())).thenReturn(Optional.of(state));
        return state;
    }

    private XboxPresenceState cleanState() {
        XboxPresenceState state = healthyState();
        state.storeIfUnchanged(state.generation(), List.of(new XboxActiveTitle("1234", "Halo Infinite")));
        titleCache.put("1234", new XboxTitleDetail("Game", Optional.of("9NP1P1WFS0LB")));
        return state;
    }

    private void verifyPresenceCalls(int count) {
        verify(getSpec, times(count)).uri(contains("userpresence"), any(Object[].class));
    }

    private double source(String source) {
        var counter = meters.find("catapult.xbox.presence.source").tag("source", source).counter();
        return counter == null ? 0 : counter.count();
    }

    @Test
    void cleanRtaPresenceSkipsRest() {
        cleanState();

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        verify(restClient, never()).get();
        assertThat(result).isPresent();
        assertThat(result.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
        assertThat(source("rta-cache")).isEqualTo(1.0);
    }

    @Test
    void dirtyStateCallsRestOnceThenServesCache() {
        healthyState();
        doReturn(presence(HALO), titlehub("Game", "9R3F7V8SQ2XD")).when(responseSpec).body(Map.class);

        Optional<DetectedGame> first = getter.getCurrentGame(user);
        Optional<DetectedGame> second = getter.getCurrentGame(user);

        verifyPresenceCalls(1);
        assertThat(first).isPresent();
        assertThat(second).isPresent();
        assertThat(source("rest")).isEqualTo(1.0);
        assertThat(source("rta-cache")).isEqualTo(1.0);
    }

    @Test
    void restFailureIsNotCached() {
        XboxPresenceState state = healthyState();
        doThrow(new RestClientException("boom"))
            .doReturn(presence(HALO))
            .doReturn(titlehub("Game", "9R3F7V8SQ2XD"))
            .when(responseSpec).body(Map.class);

        assertThat(getter.getCurrentGame(user)).isEmpty();
        assertThat(state.cleanPresence()).isEmpty();
        Optional<DetectedGame> second = getter.getCurrentGame(user);

        verifyPresenceCalls(2);
        assertThat(second).isPresent();
    }

    @Test
    void rest503StillTimesOut() {
        healthyState();
        doThrow(HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "unavailable",
            HttpHeaders.EMPTY, new byte[0], null)).when(responseSpec).body(Map.class);

        assertThatThrownBy(() -> getter.getCurrentGame(user)).isInstanceOf(DetectionTimeoutException.class);
    }

    @Test
    void freshDetectionBypassesCache() {
        cleanState();
        doReturn(presence(HALO)).when(responseSpec).body(Map.class);

        FreshDetection.runIf(true, () -> getter.getCurrentGame(user));

        verifyPresenceCalls(1);
        assertThat(source("rest-fresh")).isEqualTo(1.0);
    }

    @Test
    void debugTraceStillServesTheCache() {
        cleanState();

        JsonNode entry = TraceProbe.entryAfter(user, () -> getter.getCurrentGame(user));

        verify(restClient, never()).get();
        assertThat(entry.at("/details/presenceSource").asString()).isEqualTo("rta-cache");
    }

    @Test
    void dryRunBypassesCache() {
        cleanState();
        when(dryRuns.isActive(user.getId())).thenReturn(true);
        doReturn(presence(HALO)).when(responseSpec).body(Map.class);

        getter.getCurrentGame(user);

        verifyPresenceCalls(1);
    }

    private static Map<String, Object> peoplehub(Map<String, Object>... details) {
        return Map.of("people", List.of(Map.of("xuid", "1234567890", "presenceDetails", List.of(details))));
    }

    @Test
    void peoplehubVariantReadsPeoplehub() {
        when(realtime.stateFor(user.getId())).thenReturn(Optional.empty());
        when(realtime.variantFor(user.getId())).thenReturn(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant.PEOPLEHUB);
        doReturn(peoplehub(Map.of("titleId", "1234", "presenceText", "Halo Infinite", "state", "Active",
                "isGame", true, "isPrimary", true)), titlehub("Game", "9R3F7V8SQ2XD"))
            .when(responseSpec).body(Map.class);

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        assertThat(result).map(DetectedGame::getSourceId).contains("9NP1P1WFS0LB");
        verify(getSpec).uri(eq(XboxGameGetter.PEOPLEHUB_URL), any(Object[].class));
        verify(getSpec, never()).uri(contains("userpresence"), any(Object[].class));
        assertThat(source("rest-peoplehub-no-rta")).isEqualTo(1.0);
    }

    @Test
    void otherVariantsKeepUserpresence() {
        when(realtime.stateFor(user.getId())).thenReturn(Optional.empty());
        when(realtime.variantFor(user.getId())).thenReturn(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant.RICHPRESENCE);
        doReturn(presence(HALO), titlehub("Game", "9R3F7V8SQ2XD")).when(responseSpec).body(Map.class);

        getter.getCurrentGame(user);

        verify(getSpec, never()).uri(eq(XboxGameGetter.PEOPLEHUB_URL), any(Object[].class));
        verifyPresenceCalls(1);
    }

    @Test
    void peoplehubEmptyPeopleGivesNoTitle() {
        when(realtime.stateFor(user.getId())).thenReturn(Optional.empty());
        when(realtime.variantFor(user.getId())).thenReturn(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant.PEOPLEHUB);
        doReturn(Map.of("people", List.of())).when(responseSpec).body(Map.class);

        assertThat(getter.getCurrentGame(user)).isEmpty();
    }

    @Test
    void realtimePresenceIsServedWithItsOrigin_anEmptyOneIncluded() {
        XboxPresenceState state = new XboxPresenceState();
        state.markHealthy();
        state.storeRealtime(List.of(), "rta-richpresence");
        when(realtime.stateFor(user.getId())).thenReturn(Optional.of(state));

        JsonNode entry = TraceProbe.entryAfter(user, () -> assertThat(getter.getCurrentGame(user)).isEmpty());

        verify(restClient, never()).get();
        assertThat(entry.at("/details/presenceSource").asString()).isEqualTo("rta-richpresence");
    }

    @Test
    void friendVariantWithoutFriendAccountSaysSo() {
        when(realtime.stateFor(user.getId())).thenReturn(Optional.empty());
        when(realtime.variantFor(user.getId())).thenReturn(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant.FRIEND);
        when(realtime.friendAccountConfigured()).thenReturn(false);
        doReturn(presence(HALO), titlehub("Game", "9R3F7V8SQ2XD")).when(responseSpec).body(Map.class);

        JsonNode entry = TraceProbe.entryAfter(user, () -> getter.getCurrentGame(user));

        assertThat(entry.at("/details/friendAccount").asString()).isEqualTo("missing");
    }

    @Test
    void theSourceListenerHearsEachRead() {
        java.util.List<String> heard = new java.util.ArrayList<>();
        getter.setSourceListener((id, source) -> heard.add(id + ":" + source));
        when(realtime.stateFor(user.getId())).thenReturn(Optional.empty());
        doReturn(presence(HALO), titlehub("Game", "9R3F7V8SQ2XD")).when(responseSpec).body(Map.class);

        getter.getCurrentGame(user);

        assertThat(heard).containsExactly(user.getId() + ":rest-no-rta");
    }

    @Test
    void noRealtimeStateUsesRestEveryCycle() {
        when(realtime.stateFor(user.getId())).thenReturn(Optional.empty());
        doReturn(presence(HALO), titlehub("Game", "9R3F7V8SQ2XD"), presence(HALO)).when(responseSpec).body(Map.class);

        getter.getCurrentGame(user);
        getter.getCurrentGame(user);

        verifyPresenceCalls(2);
        assertThat(source("rest-no-rta")).isEqualTo(2.0);
    }

    @Test
    void unhealthyUsesRest() {
        XboxPresenceState state = cleanState();
        state.markUnhealthy();
        doReturn(presence(HALO)).when(responseSpec).body(Map.class);

        getter.getCurrentGame(user);
        getter.getCurrentGame(user);

        verifyPresenceCalls(2);
    }

    // --- Realtime presence older than ten minutes ---

    private final java.time.Instant[] stateNow = {java.time.Instant.parse("2026-12-01T10:00:00Z")};

    private XboxPresenceState expiredState() {
        Clock clock = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return java.time.ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public java.time.Instant instant() {
                return stateNow[0];
            }
        };
        XboxPresenceState state = new XboxPresenceState(clock);
        state.markHealthy();
        state.storeIfUnchanged(state.generation(), List.of(new XboxActiveTitle("1234", "Halo Infinite")));
        when(realtime.stateFor(user.getId())).thenReturn(Optional.of(state));
        titleCache.put("1234", new XboxTitleDetail("Game", Optional.of("9NP1P1WFS0LB")));
        stateNow[0] = stateNow[0].plus(java.time.Duration.ofMinutes(10));
        return state;
    }

    @Test
    void expiredCacheTakesAnotherGameFromRest() {
        expiredState();
        when(productIdLookup.productIdOf("5678")).thenReturn(Optional.of("9NKX70BBCDRN"));
        doReturn(presence(Map.of("id", "5678", "name", "Forza Horizon 5", "state", "Active")),
            titlehub("Game", "9PB5CBGG4XQJ")).when(responseSpec).body(Map.class);

        Optional<DetectedGame> first = getter.getCurrentGame(user);
        Optional<DetectedGame> second = getter.getCurrentGame(user);

        verifyPresenceCalls(1);
        assertThat(first).isPresent();
        assertThat(first.get().getSourceId()).isEqualTo("9NKX70BBCDRN");
        assertThat(second.get().getSourceId()).isEqualTo("9NKX70BBCDRN");
        assertThat(source("rest-expired")).isEqualTo(1.0);
    }

    @Test
    void expiredCacheKeepsTheGameWhenRestSeesNone() {
        expiredState();
        doReturn(Map.of("devices", List.of())).when(responseSpec).body(Map.class);

        Optional<DetectedGame> first = getter.getCurrentGame(user);
        Optional<DetectedGame> second = getter.getCurrentGame(user);

        verifyPresenceCalls(1);
        assertThat(first).isPresent();
        assertThat(first.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
        assertThat(second).isPresent();
    }

    @Test
    void expiredCacheKeepsTheGameWhenRestFails() {
        XboxPresenceState state = expiredState();
        doThrow(new RestClientException("boom")).when(responseSpec).body(Map.class);

        Optional<DetectedGame> result = getter.getCurrentGame(user);

        assertThat(result).isPresent();
        assertThat(result.get().getSourceId()).isEqualTo("9NP1P1WFS0LB");
        assertThat(state.expiredPresence()).isPresent();
    }

    // --- Detection trace ---

    @Test
    void traceReason_noLinkedToken() {
        when(oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.XBOX))
            .thenReturn(Optional.empty());

        assertThat(TraceProbe.entryAfter(user, () -> getter.getCurrentGame(user)).path("reason").asString())
            .isEqualTo("no linked Xbox token");
    }

    @Test
    void traceReason_tokenRefreshFailed() {
        when(tokenService.getToken(user)).thenReturn(Optional.empty());

        assertThat(TraceProbe.entryAfter(user, () -> getter.getCurrentGame(user)).path("reason").asString())
            .isEqualTo("token refresh failed");
    }

    @Test
    void traceReason_noActiveTitle() {
        doReturn(Map.of("devices", List.of())).when(responseSpec).body(Map.class);

        assertThat(TraceProbe.entryAfter(user, () -> getter.getCurrentGame(user)).path("reason").asString())
            .isEqualTo("no active title");
    }

    @Test
    void traceReason_onlyAppsAreActive() {
        doReturn(presence(Map.of("id", "5678", "name", "Microsoft Store", "state", "Active")),
            titlehub("App", "9QPQ53BM3J3T")).when(responseSpec).body(Map.class);

        JsonNode entry = TraceProbe.entryAfter(user, () -> getter.getCurrentGame(user));

        assertThat(entry.path("reason").asString()).isEqualTo("only apps are active");
        assertThat(entry.at("/details/skipped/0").asString()).isEqualTo("5678 (App)");
    }

    // --- the observation's reads: never stored in the member's realtime state ---

    private fr.enimaloc.catapult.service.xbox.rta.XboxPresenceReader.Read observe(
            fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant variant) {
        return getter.read(user, new XboxUserTokenService.XstsSession("xsts-token", "user-hash", "1234567890"), variant);
    }

    @Test
    void observationRead_givesTheActiveTitles_withoutTouchingTheRealtimeState() {
        doReturn(Map.of("devices", List.of(Map.of("titles", List.of(
                Map.of("id", "1234", "name", "Halo Infinite", "state", "Active"))))))
            .when(responseSpec).body(Map.class);

        var read = observe(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant.CONTROL);

        assertThat(read).isEqualTo(new fr.enimaloc.catapult.service.xbox.rta.XboxPresenceReader.Read.Titles(
                List.of(new fr.enimaloc.catapult.service.xbox.XboxActiveTitle("1234", "Halo Infinite"))));
        verifyNoInteractions(realtime);
    }

    @Test
    void observationRead_ofPeoplehub_readsPeoplehub() {
        doReturn(peoplehub(Map.of("titleId", "1234", "presenceText", "Halo Infinite", "state", "Active",
                "isGame", true, "isPrimary", true))).when(responseSpec).body(Map.class);

        var read = observe(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant.PEOPLEHUB);

        assertThat(read).isInstanceOf(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceReader.Read.Titles.class);
        verify(getSpec).uri(eq(XboxGameGetter.PEOPLEHUB_URL), any(Object[].class));
    }

    @Test
    void observationRead_tellsARateLimitAnOutageAndARefusalApart() {
        doThrow(org.springframework.web.client.HttpClientErrorException.create(
                org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "", null, null, null))
            .when(responseSpec).body(Map.class);
        assertThat(observe(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant.CONTROL))
            .isEqualTo(new fr.enimaloc.catapult.service.xbox.rta.XboxPresenceReader.Read.RateLimited());

        doThrow(org.springframework.web.client.HttpServerErrorException.create(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "", null, null, null))
            .when(responseSpec).body(Map.class);
        assertThat(observe(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant.CONTROL))
            .isEqualTo(new fr.enimaloc.catapult.service.xbox.rta.XboxPresenceReader.Read.Unavailable());

        doThrow(org.springframework.web.client.HttpClientErrorException.create(
                org.springframework.http.HttpStatus.UNAUTHORIZED, "", null, null, null))
            .when(responseSpec).body(Map.class);
        assertThat(observe(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant.CONTROL))
            .isEqualTo(new fr.enimaloc.catapult.service.xbox.rta.XboxPresenceReader.Read.Refused());

        doThrow(new IllegalStateException("boom")).when(responseSpec).body(Map.class);
        assertThat(observe(fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant.CONTROL))
            .isEqualTo(new fr.enimaloc.catapult.service.xbox.rta.XboxPresenceReader.Read.Unavailable());
    }
}
