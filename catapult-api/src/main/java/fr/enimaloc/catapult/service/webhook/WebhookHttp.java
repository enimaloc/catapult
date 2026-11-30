package fr.enimaloc.catapult.service.webhook;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Posts webhook deliveries. Its own client, not the shared RestClient: that one logs bodies and learns rate limits,
 * neither wanted for members' endpoints. Never follows a redirect (it could lead to a private address), cuts slow
 * endpoints off, and reads at most {@value #MAX_RESPONSE_BYTES} bytes of a response.
 */
@Component
public class WebhookHttp {

    static final int MAX_RESPONSE_BYTES = 64 * 1024;
    static final int EXCERPT_MAX = 300;
    static final String USER_AGENT = "Catapult-Webhooks/1.0";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * What happened: {@code status} 0 with an {@code error} when no response came; {@code retryAfter} what a 429
     * asked to wait (null otherwise).
     */
    public record Result(int status, long durationMs, String bodyExcerpt, Duration retryAfter, String error) {
    }

    private final HttpClient client;
    private final Duration requestTimeout;

    @Autowired
    public WebhookHttp() {
        this(Duration.ofSeconds(5), Duration.ofSeconds(5));
    }

    WebhookHttp(Duration connectTimeout, Duration requestTimeout) {
        this.client = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.requestTimeout = requestTimeout;
    }

    public Result post(URI uri, Map<String, String> headers, String body) {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri)
                .timeout(requestTimeout)
                .header("Content-Type", "application/json")
                .header("User-Agent", USER_AGENT)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        headers.forEach(request::header);
        long start = System.nanoTime();
        try {
            HttpResponse<InputStream> response = client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            String text;
            try (InputStream in = response.body()) {
                text = new String(in.readNBytes(MAX_RESPONSE_BYTES), StandardCharsets.UTF_8);
            }
            long duration = elapsedMs(start);
            Duration retryAfter = response.statusCode() == 429
                    ? retryAfter(text, response.headers().firstValue("Retry-After").orElse(null))
                    : null;
            return new Result(response.statusCode(), duration, excerpt(text), retryAfter, null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(0, elapsedMs(start), null, null, "interrupted");
        } catch (IOException | IllegalArgumentException e) {
            String message = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
            return new Result(0, elapsedMs(start), null, null, excerpt(message));
        }
    }

    /** Discord's {@code retry_after} (seconds, fractional) in the body, else the standard header (seconds). */
    private static Duration retryAfter(String body, String header) {
        try {
            JsonNode node = JSON.readTree(body);
            if (node != null && node.has("retry_after")) {
                return Duration.ofMillis(Math.round(node.get("retry_after").asDouble() * 1000));
            }
        } catch (RuntimeException ignored) {
            // not JSON: the header decides
        }
        if (header != null) {
            try {
                return Duration.ofSeconds(Long.parseLong(header.trim()));
            } catch (NumberFormatException ignored) {
                // an HTTP date: the usual backoff decides
            }
        }
        return null;
    }

    private static String excerpt(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        return text.length() > EXCERPT_MAX ? text.substring(0, EXCERPT_MAX) : text;
    }

    private static long elapsedMs(long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }
}
