package fr.enimaloc.catapult.service.stream.external;

import fr.enimaloc.catapult.service.twitch.TwitchTokenService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * {@link ExternalStreamsClient} over Helix {@code Get Streams} with the app access token, 100 ids a request.
 * A 401 invalidates the token; a 401, a 429, a 5xx or a network failure makes the whole read unavailable, so a
 * channel is never taken for offline on a partial answer.
 */
@Component
public class HelixExternalStreamsClient implements ExternalStreamsClient {

    static final int BATCH_SIZE = 100;
    private static final String STREAMS = "https://api.twitch.tv/helix/streams";

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final RestClient restClient;
    private final TwitchTokenService tokens;
    private final String clientId;

    public HelixExternalStreamsClient(RestClient.Builder builder, TwitchTokenService tokens,
                                      @Value("${twitch.client-id:}") String clientId) {
        this.restClient = builder.build();
        this.tokens = tokens;
        this.clientId = clientId;
    }

    @Override
    public Map<String, ExternalStream> liveStreams(Collection<String> twitchIds) {
        List<String> ids = new ArrayList<>(new LinkedHashSet<>(twitchIds));
        Map<String, ExternalStream> live = new LinkedHashMap<>();
        for (int i = 0; i < ids.size(); i += BATCH_SIZE) {
            read(ids.subList(i, Math.min(i + BATCH_SIZE, ids.size())), live);
        }
        return live;
    }

    private void read(List<String> batch, Map<String, ExternalStream> live) {
        String token = null;
        String body;
        try {
            token = tokens.getAppAccessToken();
            if (clientId == null || clientId.isBlank() || token == null || token.isBlank()) {
                throw new ExternalStreamsUnavailableException("Twitch is not configured: no client id or app token");
            }
            UriComponentsBuilder b = UriComponentsBuilder.fromUriString(STREAMS);
            batch.forEach(id -> b.queryParam("user_id", id));
            URI uri = b.queryParam("first", BATCH_SIZE).build().encode().toUri();
            body = restClient.get().uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).header("Client-Id", clientId)
                    .retrieve().body(String.class);
        } catch (ExternalStreamsUnavailableException e) {
            throw e;
        } catch (HttpClientErrorException.Unauthorized e) {
            tokens.invalidateAppAccessToken(token);
            throw new ExternalStreamsUnavailableException("Helix rejected the app token", e);
        } catch (RuntimeException e) {
            throw new ExternalStreamsUnavailableException("Helix streams read failed: " + e.getMessage(), e);
        }
        if (body == null || body.isBlank()) {
            throw new ExternalStreamsUnavailableException("Helix streams answered an empty body");
        }
        try {
            for (JsonNode s : mapper.readTree(body).path("data")) {
                String userId = s.path("user_id").asString("");
                if (userId.isEmpty()) {
                    continue;
                }
                live.put(userId, new ExternalStream(userId, s.path("id").asString(""),
                        s.path("game_id").asString(""), s.path("game_name").asString(""),
                        startedAt(s.path("started_at").asString(null))));
            }
        } catch (RuntimeException e) {
            throw new ExternalStreamsUnavailableException("Helix streams answered an unreadable body", e);
        }
    }

    private static Instant startedAt(String raw) {
        try {
            return raw == null ? Instant.now() : Instant.parse(raw);
        } catch (DateTimeParseException e) {
            return Instant.now();
        }
    }
}
