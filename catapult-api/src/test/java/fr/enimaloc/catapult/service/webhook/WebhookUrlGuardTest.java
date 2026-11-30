package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookUrlGuardTest {

    private static InetAddress ip(String literal) {
        try {
            return InetAddress.getByName(literal);
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static final Map<String, InetAddress[]> DNS = Map.of(
            "evil.test", new InetAddress[]{ip("10.0.0.5")},
            "mapped.test", new InetAddress[]{ip("::ffff:192.168.1.1")},
            "metadata.test", new InetAddress[]{ip("169.254.169.254")},
            "mixed.test", new InetAddress[]{ip("8.8.8.8"), ip("127.0.0.1")},
            "cgnat.test", new InetAddress[]{ip("100.64.1.1")},
            "ula.test", new InetAddress[]{ip("fd00::1")},
            "discord.com", new InetAddress[]{ip("162.159.0.1")},
            "localhost", new InetAddress[]{ip("127.0.0.1")});

    private final WebhookUrlGuard guard = new WebhookUrlGuard(false, DNS::get);
    private final WebhookUrlGuard devGuard = new WebhookUrlGuard(true, DNS::get);

    @ParameterizedTest
    @ValueSource(strings = {"http://example.com/hook", "ftp://example.com/hook", "https://user@example.com/hook",
            "https://127.0.0.1/hook", "https://[::1]/hook", "https://10.1.2.3/hook", "not a url", "https:///nohost",
            "https://example.com:0/hook", "https://127.1/hook", "https://2130706433/hook", "https://0x7f.0.0.1/hook",
            "https://017700000001/hook", "https://8.8.8/hook"})
    void validate_refuses(String url) {
        assertThatThrownBy(() -> guard.validate(url))
                .isInstanceOfSatisfying(ApiProblem.class, p -> assertThat(p.code()).isEqualTo(ErrorCode.WEBHOOK_URL_INVALID));
    }

    @Test
    void validate_refusesTooLong() {
        assertThatThrownBy(() -> guard.validate("https://example.com/" + "a".repeat(2048)))
                .isInstanceOf(ApiProblem.class);
    }

    @Test
    void validate_acceptsAPublicHttpsUrl() {
        assertThat(guard.validate("https://discord.com/api/webhooks/1/abc"))
                .isEqualTo(URI.create("https://discord.com/api/webhooks/1/abc"));
    }

    @Test
    void validate_inDev_acceptsHttpAndLoopback() {
        assertThat(devGuard.validate("http://localhost:8080/hook").getHost()).isEqualTo("localhost");
        assertThat(devGuard.validate("http://127.0.0.1:8080/hook").getPort()).isEqualTo(8080);
    }

    @ParameterizedTest
    @ValueSource(strings = {"evil.test", "mapped.test", "metadata.test", "mixed.test", "cgnat.test", "ula.test",
            "localhost"})
    void checkResolved_blocksPrivateAddresses(String host) {
        assertThatThrownBy(() -> guard.checkResolved(URI.create("https://" + host + "/hook")))
                .isInstanceOf(BlockedAddressException.class);
    }

    @Test
    void checkResolved_allowsAPublicAddress() {
        assertThatCode(() -> guard.checkResolved(URI.create("https://discord.com/api/webhooks/1/abc")))
                .doesNotThrowAnyException();
    }

    @Test
    void checkResolved_unknownHostIsBlocked() {
        assertThatThrownBy(() -> guard.checkResolved(URI.create("https://nowhere.test/hook")))
                .isInstanceOf(BlockedAddressException.class);
    }

    @Test
    void checkResolved_inDev_allowsLoopbackOnly() {
        assertThatCode(() -> devGuard.checkResolved(URI.create("http://localhost:8080/hook"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> devGuard.checkResolved(URI.create("https://evil.test/hook")))
                .isInstanceOf(BlockedAddressException.class);
    }
}
