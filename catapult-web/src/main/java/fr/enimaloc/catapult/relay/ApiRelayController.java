package fr.enimaloc.catapult.relay;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import fr.enimaloc.catapult.controller.ImpersonationController;
import fr.enimaloc.catapult.service.http.ApiClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The paths of catapult-api a browser reaches itself, relayed from catapult-web's own origin: its Twitch
 * login ({@code /oauth2/}, {@code /login/oauth2/}), Steam's return, the public API by resource ({@code /api/me/**},
 * authenticated by a personal token alone, which a Stream Deck, a script or a chat bot sends; {@code /api/games/**}),
 * the legacy game and user APIs (catapult-api gates them itself), the state CS2 and Dota 2 post
 * ({@code /api/gsi}, its token in the body), and its OpenAPI spec
 * (its Swagger UI is not: the site serves its own, see ApiDocsController). catapult-web is the site's only entry
 * point: the login keeps its cookies and its callback URLs on the one public host.
 *
 * <p>What goes through is the request as the visitor sent it (cookies and authorization included), minus
 * the hop-by-hop headers, plus the {@code X-Forwarded-*} catapult-api builds its public URLs from (its
 * Twitch and Steam return addresses): the scheme, host, port and client IP as catapult-web saw them,
 * through its own {@code server.forward-headers-strategy}. The answer comes back as is, redirects
 * included (never followed here); an event stream ({@code /api/me/<game>/stream}) event by event, for as long
 * as it lasts. An unreachable catapult-api, or one whose answer does not start within {@link #READ_TIMEOUT},
 * answers the maintenance page (503).
 *
 * <p>Not in the mock profile: there is no catapult-api, MockAuthController stands in for its login.
 */
@Slf4j
@Controller
@Profile("!mock")
public class ApiRelayController {
    /**
     * Every path relayed (WebSecurityConfig leaves them to catapult-api's own CSRF rules); {@link #relay}'s
     * mapping repeats them, an annotation taking no array constant.
     */
    public static final String[] PATHS = {
            "/oauth2/**", "/login/oauth2/**", "/api/connect/steam/callback", "/api/game/**", "/api/user/**",
            "/api/me/game", "/api/me/game/**", "/api/me/bindings/**",
            "/api/me/custom-bindings", "/api/me/custom-bindings/**", "/api/me/drops", "/api/me/speedrun",
            "/api/me/stats", "/api/me/stats/**",
            "/api/me/cs2", "/api/me/cs2/stream", "/api/me/dota2", "/api/me/dota2/stream",
            "/api/games/**", "/api/gsi",
            "/api/v3/api-docs", "/api/v3/api-docs/**",
    };
    private static final String LINK_PREFIX = "/oauth2/authorization/";
    /** A relayed request's body is read whole: these endpoints only take small ones. */
    static final int MAX_BODY_BYTES = 2 * 1024 * 1024;
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    /** How long catapult-api's answer may take to start (its headers); its body is never timed out. */
    static final Duration READ_TIMEOUT = Duration.ofSeconds(60);
    private static final String EVENT_STREAM = "text/event-stream";
    /** Hop-by-hop headers (RFC 9110 §7.6.1), and those the JDK client sets itself. */
    private static final Set<String> NOT_RELAYED = Set.of("connection", "keep-alive", "proxy-connection",
            "proxy-authenticate", "proxy-authorization", "te", "trailer", "transfer-encoding", "upgrade",
            "http2-settings", "host", "content-length", "expect");
    /** Replaced by the ones catapult-web vouches for. */
    private static final Set<String> FORWARDING = Set.of("forwarded", "x-forwarded-for", "x-forwarded-proto",
            "x-forwarded-host", "x-forwarded-port", "x-real-ip");

    private final HttpClient http;
    private final String apiUrl;
    private final Duration answerTimeout;
    private final byte[] maintenancePage;

    @Autowired
    public ApiRelayController(@Value("${catapult.backend-url}") String apiUrl) {
        this(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(CONNECT_TIMEOUT)
                .build(), apiUrl);
    }

    ApiRelayController(HttpClient http, String apiUrl) {
        this(http, apiUrl, READ_TIMEOUT);
    }

    ApiRelayController(HttpClient http, String apiUrl, Duration answerTimeout) {
        this.http = http;
        this.apiUrl = apiUrl.replaceAll("/+$", "");
        this.answerTimeout = answerTimeout;
        this.maintenancePage = MaintenancePage.bytes();
    }

    @RequestMapping({
            "/oauth2/**", "/login/oauth2/**", "/api/connect/steam/callback", "/api/game/**", "/api/user/**",
            "/api/me/game", "/api/me/game/**", "/api/me/bindings/**",
            "/api/me/custom-bindings", "/api/me/custom-bindings/**", "/api/me/drops", "/api/me/speedrun",
            "/api/me/stats", "/api/me/stats/**",
            "/api/me/cs2", "/api/me/cs2/stream", "/api/me/dota2", "/api/me/dota2/stream",
            "/api/games/**", "/api/gsi",
            "/api/v3/api-docs", "/api/v3/api-docs/**",
    })
    public void relay(HttpServletRequest request, HttpServletResponse response) throws IOException {
        byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            response.sendError(HttpStatus.CONTENT_TOO_LARGE.value());
            return;
        }
        HttpResponse<InputStream> answer;
        // Bounded until the answer's headers only, whatever the JDK's request timeout covers: an event stream
        // (/api/me/<game>/stream) stays open as long as its client keeps it
        CompletableFuture<HttpResponse<InputStream>> pending =
                http.sendAsync(upstream(request, body), HttpResponse.BodyHandlers.ofInputStream());
        try {
            answer = pending.get(answerTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException e) {
            abandon(pending);
            Throwable cause = e instanceof ExecutionException ? e.getCause() : e;
            if (cause instanceof RuntimeException failure) {
                // not a connection problem: a bug, as when send threw it
                throw failure;
            }
            log.warn("catapult-api unreachable for {} {}: {}", request.getMethod(), request.getRequestURI(),
                    String.valueOf(cause));
            unavailable(response);
            return;
        } catch (InterruptedException e) {
            abandon(pending);
            Thread.currentThread().interrupt();
            unavailable(response);
            return;
        }
        response.setStatus(answer.statusCode());
        // Answered by catapult-web's own CORS (PublicApiCorsConfig): catapult-api's would repeat them, and a
        // browser refuses an Access-Control-Allow-Origin given twice
        boolean corsAnsweredHere = response.containsHeader("Access-Control-Allow-Origin");
        answer.headers().map().forEach((name, values) -> {
            String lower = name.toLowerCase(Locale.ROOT);
            if (corsAnsweredHere && lower.startsWith("access-control-")) {
                return;
            }
            if (lower.equals("content-length")) {
                values.stream().findFirst().ifPresent(length -> response.setContentLengthLong(Long.parseLong(length)));
            } else if (!NOT_RELAYED.contains(lower) && !lower.startsWith(":")) {
                values.forEach(value -> response.addHeader(name, value));
            }
        });
        try (InputStream in = answer.body()) {
            if (eventStream(answer)) {
                stream(in, response.getOutputStream());
            } else {
                in.transferTo(response.getOutputStream());
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    /**
     * Gives up on an answer: cancelled while it is still awaited; one that comes all the same (it came as the wait
     * ended) has its body closed, and so its connection, rather than left open by nobody.
     */
    private static void abandon(CompletableFuture<HttpResponse<InputStream>> pending) {
        pending.cancel(true);
        pending.thenAccept(late -> {
            try {
                late.body().close();
            } catch (IOException e) {
                // closing anyway
            }
        });
    }

    private static boolean eventStream(HttpResponse<?> answer) {
        return answer.headers().firstValue("Content-Type")
                .map(type -> type.toLowerCase(Locale.ROOT).startsWith(EVENT_STREAM)).orElse(false);
    }

    /**
     * An event stream, passed on as it comes: each read flushed to the client at once rather than held in the
     * response buffer. It ends when catapult-api ends it, or when the client is gone (the write fails, and closing
     * the answer's body closes the connection to catapult-api, which drops the stream).
     */
    private static void stream(InputStream in, OutputStream out) throws IOException {
        out.flush();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = in.read(chunk)) != -1) {
            out.write(chunk, 0, read);
            out.flush();
        }
    }

    /** The visitor's request, for catapult-api, as it reached catapult-web. */
    HttpRequest upstream(HttpServletRequest request, byte[] body) {
        String query = request.getQueryString();
        // The URI as sent (still encoded): Spring Security's firewall has already refused any "..".
        URI uri = URI.create(apiUrl + request.getRequestURI() + (query == null ? "" : "?" + query));
        HttpRequest.Builder upstream = HttpRequest.newBuilder(uri)
                .method(request.getMethod(), body.length == 0
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofByteArray(body));
        String linkJwt = linkJwt(request);
        for (String name : Collections.list(request.getHeaderNames())) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (NOT_RELAYED.contains(lower) || FORWARDING.contains(lower)) continue;
            if (linkJwt != null && lower.equals("authorization")) continue;
            for (String value : Collections.list(request.getHeaders(name))) upstream.header(name, value);
        }
        if (linkJwt != null) upstream.header("Authorization", "Bearer " + linkJwt);
        return upstream
                .header("X-Forwarded-For", request.getRemoteAddr())
                .header("X-Real-IP", request.getRemoteAddr())
                .header("X-Forwarded-Proto", request.getScheme())
                .header("X-Forwarded-Host", request.getServerName())
                .header("X-Forwarded-Port", String.valueOf(request.getServerPort()))
                .build();
    }

    /**
     * The logged-in user's JWT when a secondary link (Steam, Xbox, Battle.net) starts: catapult-api's session, which
     * its callback reads the user from, may have been lost (restart, other replica), so catapult-api restores it
     * from this token (its LinkSessionRestoreFilter). Null for any other request, and while an admin impersonates a
     * member: the admin's own account must never be linked to the member's.
     */
    private static String linkJwt(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (!uri.startsWith(LINK_PREFIX) || uri.equals(LINK_PREFIX + "twitch")) return null;
        if (ImpersonationController.impersonating(request)) return null;
        HttpSession session = request.getSession(false);
        return session != null && session.getAttribute(ApiClient.SESSION_JWT_KEY) instanceof String jwt
                && !jwt.isBlank() ? jwt : null;
    }

    private void unavailable(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        response.setHeader("Retry-After", "30");
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("text/html;charset=UTF-8");
        response.setContentLength(maintenancePage.length);
        response.getOutputStream().write(maintenancePage);
    }
}
