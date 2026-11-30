package fr.enimaloc.catapult.service.webhook;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookSignatureTest {

    @Test
    void knownVector() throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("whsec_test".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String expected = "sha256=" + HexFormat.of().formatHex(mac.doFinal("1700000000.{}".getBytes(StandardCharsets.UTF_8)));

        assertThat(WebhookSignature.sign("whsec_test", 1700000000L, "{}")).isEqualTo(expected);
    }

    @Test
    void newSecret_isPrefixedAndRandom() {
        String secret = WebhookSignature.newSecret();
        assertThat(secret).startsWith("whsec_").hasSize(49);
        assertThat(WebhookSignature.newSecret()).isNotEqualTo(secret);
    }
}
