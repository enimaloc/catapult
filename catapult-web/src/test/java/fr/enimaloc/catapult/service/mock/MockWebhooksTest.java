package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.CustomBindingSave;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MockWebhooksTest {

    private final MockGameEvents gameEvents = new MockGameEvents();
    private final MockWebhooks webhooks = new MockWebhooks(gameEvents);

    private static WebhookRequest request(String name) {
        return new WebhookRequest(name, "https://discord.com/api/webhooks/1/a", "DISCORD", List.of("*"), null, true);
    }

    @Test
    void aThirdWebhookIsRefusedOnAFreeAccount() {
        assertThat(webhooks.create(request("a"), false).ok()).isTrue();
        assertThat(webhooks.create(request("b"), false).ok()).isTrue();

        CustomBindingSave<WebhookCreatedDto> third = webhooks.create(request("c"), false);

        assertThat(third.status()).isEqualTo(409);
        assertThat(third.code()).isEqualTo(ErrorCode.LIMIT_REACHED);
        assertThat(webhooks.create(request("c"), true).ok()).isTrue();
    }

    @Test
    void theSecretIsGivenOnce_andTheUrlNeverShown() {
        CustomBindingSave<WebhookCreatedDto> created = webhooks.create(request("a"), false);

        assertThat(created.body().secret()).startsWith("whsec_");
        assertThat(created.body().webhook().urlHost()).isEqualTo("discord.com");
        assertThat(webhooks.state(false, true).webhooks()).hasSize(1);
        assertThat(webhooks.state(false, true).limit()).isEqualTo(2);
        assertThat(webhooks.state(true, true).limit()).isNull();
    }

    @Test
    void aNonHttpsUrlIsRefused() {
        CustomBindingSave<WebhookCreatedDto> created = webhooks.create(
                new WebhookRequest("a", "http://example.com", "GENERIC", List.of("*"), null, true), false);

        assertThat(created.code()).isEqualTo(ErrorCode.WEBHOOK_URL_INVALID);
    }

    @Test
    void aTestShowsInTheDeliveries() {
        var id = webhooks.create(request("a"), false).body().webhook().id();

        assertThat(webhooks.test(id, new WebhookTestRequest("stream.started"))).isEqualTo(202);

        assertThat(webhooks.deliveries(id)).singleElement().satisfies(delivery -> {
            assertThat(delivery.test()).isTrue();
            assertThat(delivery.status()).isEqualTo("SUCCEEDED");
            assertThat(delivery.event()).isEqualTo("stream.started");
        });
    }

    @Test
    void updateDeleteAndRegenerate() {
        var id = webhooks.create(request("a"), false).body().webhook().id();

        assertThat(webhooks.update(id, new WebhookRequest("b", null, "DISCORD", List.of("stream.started"), null, false))
                .body().name()).isEqualTo("b");
        assertThat(webhooks.regenerateSecret(id).body().secret()).startsWith("whsec_");
        assertThat(webhooks.delete(id).status()).isEqualTo(204);
        assertThat(webhooks.delete(id).status()).isEqualTo(404);
    }

    @Test
    void doesNotOfferTheGameEventsForSubscription() {
        assertThat(MockWebhooks.EVENT_TYPES).contains("stream.started")
                .doesNotContain("achievement.unlocked", "stats.changed", "stats.threshold_crossed", "match.ended");
    }

    @Test
    void theTestButtonSendsMatchEnded() {
        var id = webhooks.create(request("a"), false).body().webhook().id();

        assertThat(webhooks.test(id, new WebhookTestRequest("match.ended"))).isEqualTo(202);
    }

    @Test
    void refusesWhatCatapultApiRefuses() {
        WebhookRequest ok = new WebhookRequest("Discord", "https://discord.com/api/webhooks/1/a", "DISCORD",
                List.of("*"), " ", true);
        WebhookRequest badUrl = new WebhookRequest("Discord", "http://x", "DISCORD", List.of("*"), null, true);
        WebhookRequest noName = new WebhookRequest(" ", "https://x.test/h", "GENERIC", List.of("*"), null, true);
        WebhookRequest keepUrl = new WebhookRequest("Renamed", null, "GENERIC", List.of("*"), null, null);

        assertThat(webhooks.create(badUrl, true).code()).isEqualTo(ErrorCode.WEBHOOK_URL_INVALID);
        assertThat(webhooks.create(noName, true).code()).isEqualTo(ErrorCode.INVALID);
        java.util.UUID id = webhooks.create(ok, true).body().webhook().id();
        assertThat(webhooks.update(java.util.UUID.randomUUID(), ok).code()).isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(webhooks.update(id, badUrl).code()).isEqualTo(ErrorCode.WEBHOOK_URL_INVALID);
        assertThat(webhooks.update(id, noName).code()).isEqualTo(ErrorCode.INVALID);
        assertThat(webhooks.update(id, keepUrl).body().urlHost()).isEqualTo("discord.com");
        assertThat(webhooks.update(id, keepUrl).body().enabled()).isTrue();
        assertThat(webhooks.regenerateSecret(java.util.UUID.randomUUID()).code()).isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(webhooks.test(java.util.UUID.randomUUID(), new WebhookTestRequest("stream.started"))).isEqualTo(404);
        assertThat(webhooks.test(id, new WebhookTestRequest("nope"))).isEqualTo(400);
        assertThat(webhooks.test(id, null)).isEqualTo(400);
        assertThat(webhooks.deliveries(java.util.UUID.randomUUID())).isNull();
        assertThat(webhooks.delete(java.util.UUID.randomUUID()).status()).isEqualTo(404);
    }

    @Test
    void aDeletionIsRefusedOnlyWhileACardOrADefaultIsRoutedToIt() {
        var id = webhooks.create(request("a"), false).body().webhook().id();
        var other = webhooks.create(request("b"), false).body().webhook().id();
        java.util.UUID binding = java.util.UUID.randomUUID();
        var destinations = new MockGameEvents.Destinations(webhooks.state(false, true).webhooks(), false,
                event -> false);
        gameEvents.setRoute(binding, "League of Legends", new fr.enimaloc.catapult.common.dto.gameevents
                .EventRouteRequest(null, "MATCH_ENDED", null, "WEBHOOK", id, true), destinations);

        var refused = webhooks.delete(id);
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.usages()).singleElement().satisfies(usage -> {
            assertThat(usage.gameName()).isEqualTo("League of Legends");
            assertThat(usage.line()).isEqualTo("MATCH_ENDED");
        });
        assertThat(webhooks.delete(other).status()).isEqualTo(204);

        gameEvents.resetRoute(binding, new fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest(null,
                "MATCH_ENDED"), destinations);
        assertThat(webhooks.delete(id).status()).isEqualTo(204);
    }
}
