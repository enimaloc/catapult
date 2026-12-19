package fr.enimaloc.catapult.service.stream.external;

import fr.enimaloc.catapult.service.twitch.TwitchTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

class HelixExternalStreamsClientTest {

    private static final String BASE = "https://api.twitch.tv/helix/streams";

    private MockRestServiceServer server;
    private TwitchTokenService tokens;
    private HelixExternalStreamsClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        tokens = mock(TwitchTokenService.class);
        when(tokens.getAppAccessToken()).thenReturn("tok");
        client = new HelixExternalStreamsClient(builder, tokens, "cid");
    }

    @Test
    void onlyLiveIdsAreReturned() {
        server.expect(once(), requestTo(BASE + "?user_id=1&user_id=2&user_id=3&first=100"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer tok"))
                .andExpect(header("Client-Id", "cid"))
                .andRespond(withSuccess("""
                        {"data":[
                          {"user_id":"1","id":"s1","game_id":"10","game_name":"Chess","started_at":"2026-12-19T10:00:00Z"},
                          {"user_id":"3","id":"s3","game_id":"20","game_name":"Go","started_at":"2026-12-19T11:30:00Z"}
                        ],"pagination":{}}""", MediaType.APPLICATION_JSON));

        Map<String, ExternalStream> live = client.liveStreams(List.of("1", "2", "3"));

        server.verify();
        assertThat(live).containsOnlyKeys("1", "3");
        assertThat(live.get("1")).isEqualTo(new ExternalStream("1", "s1", "10", "Chess",
                Instant.parse("2026-12-19T10:00:00Z")));
        assertThat(live.get("3").categoryName()).isEqualTo("Go");
    }

    @Test
    void idsAreSentByHundred() {
        List<String> ids = IntStream.rangeClosed(1, 150).mapToObj(String::valueOf).toList();
        server.expect(once(), r -> assertThat(r.getURI().getQuery().split("user_id=").length - 1).isEqualTo(100))
                .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));
        server.expect(once(), r -> assertThat(r.getURI().getQuery().split("user_id=").length - 1).isEqualTo(50))
                .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

        assertThat(client.liveStreams(ids)).isEmpty();

        server.verify();
    }

    @Test
    void emptyCollectionMakesNoCall() {
        assertThat(client.liveStreams(List.of())).isEmpty();

        server.verify();
        verify(tokens, never()).getAppAccessToken();
    }

    @Test
    void unauthorizedInvalidatesAppToken() {
        server.expect(once(), requestTo(BASE + "?user_id=1&first=100")).andRespond(withUnauthorizedRequest());

        assertThatThrownBy(() -> client.liveStreams(List.of("1")))
                .isInstanceOf(ExternalStreamsUnavailableException.class);

        verify(tokens).invalidateAppAccessToken("tok");
    }

    @Test
    void tooManyRequestsIsUnavailable() {
        server.expect(once(), requestTo(BASE + "?user_id=1&first=100")).andRespond(withTooManyRequests());

        assertThatThrownBy(() -> client.liveStreams(List.of("1")))
                .isInstanceOf(ExternalStreamsUnavailableException.class);
    }

    @Test
    void serverErrorIsUnavailable() {
        server.expect(once(), requestTo(BASE + "?user_id=1&first=100"))
                .andRespond(withStatus(org.springframework.http.HttpStatus.BAD_GATEWAY));

        assertThatThrownBy(() -> client.liveStreams(List.of("1")))
                .isInstanceOf(ExternalStreamsUnavailableException.class);
    }

    @Test
    void malformedBodyIsUnavailable() {
        server.expect(once(), requestTo(BASE + "?user_id=1&first=100"))
                .andRespond(withSuccess("<html>oops</html>", MediaType.TEXT_HTML));

        assertThatThrownBy(() -> client.liveStreams(List.of("1")))
                .isInstanceOf(ExternalStreamsUnavailableException.class);
    }

    @Test
    void failureOnTheSecondBatchGivesNoPartialResult() {
        List<String> ids = IntStream.rangeClosed(1, 150).mapToObj(String::valueOf).toList();
        server.expect(once(), r -> assertThat(r.getURI().getQuery().split("user_id=").length - 1).isEqualTo(100))
                .andRespond(withSuccess("{\"data\":[{\"user_id\":\"1\",\"id\":\"s\"}]}",
                        MediaType.APPLICATION_JSON));
        server.expect(once(), r -> assertThat(r.getURI().getQuery().split("user_id=").length - 1).isEqualTo(50))
                .andRespond(withStatus(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.liveStreams(ids)).isInstanceOf(ExternalStreamsUnavailableException.class);
        server.verify();
    }

    @Test
    void tokenFailureIsUnavailable() {
        when(tokens.getAppAccessToken()).thenThrow(new IllegalStateException("token endpoint down"));

        assertThatThrownBy(() -> client.liveStreams(List.of("1")))
                .isInstanceOf(ExternalStreamsUnavailableException.class);
    }
}
