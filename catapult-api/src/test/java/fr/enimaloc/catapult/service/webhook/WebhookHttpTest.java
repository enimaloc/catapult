package fr.enimaloc.catapult.service.webhook;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookHttpTest {

    HttpServer server;
    // dev mode: loopback allowed, as for a local receiver
    WebhookHttp http = new WebhookHttp(new WebhookUrlGuard(true, java.net.InetAddress::getAllByName),
            Duration.ofMillis(500), Duration.ofMillis(800));
    AtomicReference<Boolean> hit = new AtomicReference<>(false);
    AtomicReference<String> receivedBody = new AtomicReference<>();
    AtomicReference<String> receivedSignature = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ok", exchange -> {
            hit.set(true);
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            receivedSignature.set(exchange.getRequestHeaders().getFirst("X-Catapult-Signature"));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "http://127.0.0.1:1/internal");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.createContext("/limited", exchange -> {
            byte[] body = "{\"message\":\"You are being rate limited.\",\"retry_after\":1.5,\"global\":false}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(429, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/trickle", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try {
                for (int i = 0; i < 30; i++) {
                    exchange.getResponseBody().write('x');
                    exchange.getResponseBody().flush();
                    Thread.sleep(100);
                }
            } catch (InterruptedException | IOException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        server.createContext("/huge-wait", exchange -> {
            byte[] body = "{\"retry_after\":99999999}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(429, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/negative-wait", exchange -> {
            byte[] body = "{\"retry_after\":-5}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(429, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/error", exchange -> {
            byte[] body = ("boom " + "x".repeat(1000)).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
    }

    @Test
    void postsTheBodyAndHeaders() {
        WebhookHttp.Result result = http.post(uri("/ok"), Map.of("X-Catapult-Signature", "sha256=ab"), "{\"a\":1}");

        assertThat(result.status()).isEqualTo(204);
        assertThat(result.error()).isNull();
        assertThat(receivedBody.get()).isEqualTo("{\"a\":1}");
        assertThat(receivedSignature.get()).isEqualTo("sha256=ab");
    }

    @Test
    void aRedirectIsNotFollowed() {
        assertThat(http.post(uri("/redirect"), Map.of(), "{}").status()).isEqualTo(302);
    }

    @Test
    void aSlowEndpointIsCutOff() {
        long start = System.nanoTime();
        WebhookHttp.Result result = http.post(uri("/slow"), Map.of(), "{}");

        assertThat(result.error()).isNotNull();
        assertThat(result.status()).isZero();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void discordRateLimit_readsRetryAfter() {
        WebhookHttp.Result result = http.post(uri("/limited"), Map.of(), "{}");

        assertThat(result.status()).isEqualTo(429);
        assertThat(result.retryAfter()).isEqualTo(Duration.ofMillis(1500));
    }

    @Test
    void anErrorBodyIsCutTo300() {
        WebhookHttp.Result result = http.post(uri("/error"), Map.of(), "{}");

        assertThat(result.status()).isEqualTo(500);
        assertThat(result.bodyExcerpt()).startsWith("boom ").hasSize(300);
    }

    @Test
    void anUnreachableHostIsANetworkError() {
        WebhookHttp.Result result = http.post(URI.create("http://127.0.0.1:1/nothing"), Map.of(), "{}");

        assertThat(result.status()).isZero();
        assertThat(result.error()).isNotBlank();
    }

    @Test
    void aBodyTrickledSlowlyIsCutOffByTheTotalDeadline() {
        long start = System.nanoTime();
        WebhookHttp.Result result = http.post(uri("/trickle"), Map.of(), "{}");

        assertThat(result.error()).isNotNull();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(2500));
    }

    @Test
    void retryAfterIsClampedToOneHour() {
        assertThat(http.post(uri("/huge-wait"), Map.of(), "{}").retryAfter()).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void aNegativeRetryAfterIsIgnored() {
        assertThat(http.post(uri("/negative-wait"), Map.of(), "{}").retryAfter()).isNull();
    }

    @Test
    void aBlockedAddressIsNeverConnectedTo() {
        WebhookHttp strict = new WebhookHttp(new WebhookUrlGuard(false, java.net.InetAddress::getAllByName),
                Duration.ofMillis(500), Duration.ofMillis(800));

        WebhookHttp.Result result = strict.post(uri("/ok"), Map.of(), "{}");

        assertThat(result.blocked()).isTrue();
        assertThat(result.status()).isZero();
        assertThat(result.error()).isEqualTo("blocked address");
        assertThat(hit.get()).isFalse();
    }

    @Test
    void anUnknownHostIsNotBlockedForGood() {
        WebhookHttp unresolvable = new WebhookHttp(new WebhookUrlGuard(false, host -> null),
                Duration.ofMillis(500), Duration.ofMillis(800));

        WebhookHttp.Result result = unresolvable.post(URI.create("https://nowhere.test/hook"), Map.of(), "{}");

        assertThat(result.blocked()).isFalse();
        assertThat(result.error()).isEqualTo("unknown host");
    }

    @Test
    void aNameResolvingToAPrivateAddressIsNeverConnectedTo() {
        WebhookHttp pinned = new WebhookHttp(new WebhookUrlGuard(false,
                host -> new java.net.InetAddress[]{java.net.InetAddress.getByName("127.0.0.1")}),
                Duration.ofMillis(500), Duration.ofMillis(800));

        WebhookHttp.Result result = pinned.post(
                URI.create("http://rebind.test:" + server.getAddress().getPort() + "/ok"), Map.of(), "{}");

        assertThat(result.blocked()).isTrue();
        assertThat(hit.get()).isFalse();
    }

    @Test
    void aShortNumericHostIsCheckedLikeAnyIp() {
        WebhookHttp strict = new WebhookHttp(new WebhookUrlGuard(false, java.net.InetAddress::getAllByName),
                Duration.ofMillis(500), Duration.ofMillis(800));

        WebhookHttp.Result result = strict.post(
                URI.create("http://127.1:" + server.getAddress().getPort() + "/ok"), Map.of(), "{}");

        assertThat(result.blocked()).isTrue();
        assertThat(hit.get()).isFalse();
    }
}
