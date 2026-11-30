package fr.enimaloc.catapult.service.webhook;

import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.Proxy;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Map;

/**
 * Posts webhook deliveries with its own client (the shared RestClient logs bodies and learns rate limits). Its DNS
 * goes through {@link WebhookUrlGuard}, so it connects to the very addresses the guard approved (no DNS rebinding
 * between the check and the connection), with the host name kept for TLS. No proxy, no redirect followed (one could
 * lead to a private address), one deadline over the whole call, the response included, and at most
 * {@value #MAX_RESPONSE_BYTES} bytes of a response read.
 */
@Component
public class WebhookHttp {

    static final int MAX_RESPONSE_BYTES = 64 * 1024;
    static final int EXCERPT_MAX = 300;
    static final String USER_AGENT = "Catapult-Webhooks/1.0";
    /** The longest a 429 may delay a retry: past it, the usual backoff applies. */
    static final Duration MAX_RETRY_AFTER = Duration.ofHours(1);

    private static final MediaType JSON_TYPE = MediaType.get("application/json");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * What happened: {@code status} 0 with an {@code error} when no response came, {@code blocked} when the host
     * resolves to an address never called (never retried); {@code retryAfter} what a 429 asked to wait (else null).
     */
    public record Result(int status, long durationMs, String bodyExcerpt, Duration retryAfter, String error,
                         boolean blocked) {

        public Result(int status, long durationMs, String bodyExcerpt, Duration retryAfter, String error) {
            this(status, durationMs, bodyExcerpt, retryAfter, error, false);
        }
    }

    /** A lookup refused by the guard, as OkHttp expects a DNS failure. */
    private static final class Refused extends UnknownHostException {
        private final transient BlockedAddressException cause;

        Refused(BlockedAddressException cause) {
            super(cause.getMessage());
            this.cause = cause;
        }
    }

    private final OkHttpClient client;
    private final WebhookUrlGuard guard;

    @Autowired
    public WebhookHttp(WebhookUrlGuard guard) {
        this(guard, Duration.ofSeconds(5), Duration.ofSeconds(10));
    }

    WebhookHttp(WebhookUrlGuard guard, Duration connectTimeout, Duration callTimeout) {
        this.guard = guard;
        Dns dns = host -> {
            try {
                return guard.allowedAddresses(host);
            } catch (BlockedAddressException e) {
                throw new Refused(e);
            }
        };
        this.client = new OkHttpClient.Builder()
                .dns(dns)
                .proxy(Proxy.NO_PROXY)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .connectTimeout(connectTimeout)
                .readTimeout(callTimeout)
                .callTimeout(callTimeout)
                .build();
    }

    public Result post(URI uri, Map<String, String> headers, String body) {
        Request.Builder request = new Request.Builder()
                .header("User-Agent", USER_AGENT)
                .post(RequestBody.create(body, JSON_TYPE));
        headers.forEach(request::header);
        long start = System.nanoTime();
        HttpUrl url = HttpUrl.parse(uri.toString());
        if (url == null) {
            return new Result(0, 0, null, null, "invalid URL", true);
        }
        if (isIpLiteral(url.host())) {
            // OkHttp connects to an IP literal without asking its Dns: the guard checks it here instead
            try {
                guard.allowedAddresses(url.host());
            } catch (BlockedAddressException e) {
                return new Result(0, elapsedMs(start), null, null, e.getMessage(), e.permanent());
            }
        }
        request.url(url);
        try (Response response = client.newCall(request.build()).execute()) {
            String text = response.peekBody(MAX_RESPONSE_BYTES).string();
            Duration retryAfter = response.code() == 429 ? retryAfter(text, response.header("Retry-After")) : null;
            return new Result(response.code(), elapsedMs(start), excerpt(text), retryAfter, null);
        } catch (IOException | IllegalArgumentException e) {
            Refused refused = refused(e);
            if (refused != null) {
                return new Result(0, elapsedMs(start), null, null, refused.getMessage(), refused.cause.permanent());
            }
            String message = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
            return new Result(0, elapsedMs(start), null, null, excerpt(message));
        }
    }

    /**
     * Discord's {@code retry_after} (seconds, fractional) in the body, else the standard header (seconds); null when
     * absent, negative or not a number, at most {@link #MAX_RETRY_AFTER}.
     */
    private static Duration retryAfter(String body, String header) {
        Double seconds = null;
        try {
            JsonNode node = JSON.readTree(body);
            if (node != null && node.has("retry_after") && node.get("retry_after").isNumber()) {
                seconds = node.get("retry_after").asDouble();
            }
        } catch (RuntimeException ignored) {
            // not JSON: the header decides
        }
        if (seconds == null && header != null) {
            try {
                seconds = Double.parseDouble(header.trim());
            } catch (NumberFormatException ignored) {
                // an HTTP date: the usual backoff decides
            }
        }
        if (seconds == null || seconds.isNaN() || seconds < 0) {
            return null;
        }
        if (seconds >= MAX_RETRY_AFTER.toSeconds()) {
            return MAX_RETRY_AFTER;
        }
        return Duration.ofMillis(Math.round(seconds * 1000));
    }

    /** OkHttp's own rule for a host it connects to without its Dns: digits and dots only, or IPv6. */
    private static boolean isIpLiteral(String host) {
        return host.contains(":") || host.matches("[\\d.]+");
    }

    /** The guard's refusal behind {@code e}, which OkHttp may rethrow as its own copy: null when none. */
    private static Refused refused(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof Refused refused) {
                return refused;
            }
            for (Throwable suppressed : t.getSuppressed()) {
                if (suppressed instanceof Refused refused) {
                    return refused;
                }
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
