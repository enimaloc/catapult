package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.common.dto.notification.Severity;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookDelivery;
import fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus;
import fr.enimaloc.catapult.domain.webhook.WebhookFormat;
import fr.enimaloc.catapult.repository.webhook.WebhookDeliveryRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.ActivityLogService;
import fr.enimaloc.catapult.service.notification.NotificationService;
import fr.enimaloc.catapult.site.SiteRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebhookSenderTest {

    private static final Instant NOW = Instant.parse("2026-11-30T20:15:00Z");
    private static final String URL = "https://hooks.example.com/abc";

    @Mock WebhookDeliveryRepository deliveries;
    @Mock WebhookRepository webhooks;
    @Mock TokenEncryptionService encryption;
    @Mock WebhookUrlGuard urlGuard;
    @Mock WebhookHttp http;
    @Mock WebhookGate gate;
    @Mock SiteRole siteRole;
    @Mock NotificationService notifications;
    @Mock ActivityLogService activityLog;

    WebhookSender sender;
    UserAccount owner;
    Webhook webhook;

    @BeforeEach
    void setUp() {
        sender = new WebhookSender(deliveries, webhooks, encryption, urlGuard, http, gate, siteRole, notifications,
                activityLog, Clock.fixed(NOW, ZoneOffset.UTC));
        owner = new UserAccount();
        owner.setId(UUID.randomUUID());
        owner.setTwitchUsername("Streamer");
        webhook = new Webhook();
        webhook.setId(UUID.randomUUID());
        webhook.setUser(owner);
        webhook.setName("Mon serveur");
        webhook.setFormat(WebhookFormat.GENERIC);
        webhook.setUrlEnc("enc-url");
        webhook.setUrlHost("hooks.example.com");
        webhook.setSecretEnc("enc-secret");
        webhook.setEvents("*");
        webhook.setEnabled(true);
        lenient().when(encryption.decrypt("enc-url")).thenReturn(URL);
        lenient().when(encryption.decrypt("enc-secret")).thenReturn("whsec_test");
        lenient().when(gate.rolledOut(owner)).thenReturn(true);
        lenient().when(siteRole.isActive()).thenReturn(true);
    }

    private WebhookDelivery delivery(int attempts, boolean test) {
        WebhookDelivery delivery = new WebhookDelivery();
        delivery.setId(UUID.randomUUID());
        delivery.setWebhook(webhook);
        delivery.setEvent("stream.started");
        delivery.setBody("{\"id\":\"x\"}");
        delivery.setTest(test);
        delivery.setStatus(WebhookDeliveryStatus.SENDING);
        delivery.setAttempts(attempts);
        delivery.setNextAttemptAt(NOW);
        delivery.setCreatedAt(NOW);
        when(deliveries.findWithWebhook(delivery.getId())).thenReturn(Optional.of(delivery));
        return delivery;
    }

    private void respond(int status) {
        when(http.post(any(), anyMap(), anyString())).thenReturn(new WebhookHttp.Result(status, 12, null, null, null));
    }

    private WebhookDelivery saved() {
        ArgumentCaptor<WebhookDelivery> saved = ArgumentCaptor.forClass(WebhookDelivery.class);
        verify(deliveries).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void successResetsFailures() {
        WebhookDelivery delivery = delivery(0, false);
        respond(204);

        sender.send(delivery.getId());

        WebhookDelivery done = saved();
        assertThat(done.getStatus()).isEqualTo(WebhookDeliveryStatus.SUCCEEDED);
        assertThat(done.getAttempts()).isOne();
        assertThat(done.getLastStatusCode()).isEqualTo(204);
        assertThat(done.getDurationMs()).isEqualTo(12);
        assertThat(done.getFinishedAt()).isEqualTo(NOW);
        verify(webhooks).resetFailures(webhook.getId());
        verify(activityLog).addEntry(eq(owner.getId()), eq("INFO"), eq(
                "Webhook Mon serveur (hooks.example.com): stream.started → SUCCEEDED in 12 ms"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void signatureHeaderMatchesStoredBody() {
        WebhookDelivery delivery = delivery(0, false);
        respond(200);

        sender.send(delivery.getId());

        ArgumentCaptor<Map<String, String>> headers = ArgumentCaptor.forClass(Map.class);
        verify(http).post(eq(URI.create(URL)), headers.capture(), eq("{\"id\":\"x\"}"));
        long timestamp = NOW.getEpochSecond();
        assertThat(headers.getValue()).containsEntry("X-Catapult-Event", "stream.started")
                .containsEntry("X-Catapult-Delivery", delivery.getId().toString())
                .containsEntry("X-Catapult-Timestamp", Long.toString(timestamp))
                .containsEntry("X-Catapult-Signature", WebhookSignature.sign("whsec_test", timestamp, "{\"id\":\"x\"}"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void discordGetsNoSignature() {
        webhook.setFormat(WebhookFormat.DISCORD);
        WebhookDelivery delivery = delivery(0, false);
        respond(204);

        sender.send(delivery.getId());

        ArgumentCaptor<Map<String, String>> headers = ArgumentCaptor.forClass(Map.class);
        verify(http).post(any(), headers.capture(), anyString());
        assertThat(headers.getValue()).isEmpty();
    }

    @Test
    void serverErrorRetriesWithBackoff() {
        WebhookDelivery delivery = delivery(0, false);
        respond(503);

        sender.send(delivery.getId());

        WebhookDelivery retried = saved();
        assertThat(retried.getStatus()).isEqualTo(WebhookDeliveryStatus.PENDING);
        assertThat(retried.getAttempts()).isOne();
        assertThat(retried.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(30));
        verify(webhooks, never()).incrementFailures(any());
    }

    @Test
    void thirdRetryWaitsTenMinutes_thenTheFourthAttemptFails() {
        WebhookDelivery third = delivery(2, false);
        respond(500);
        sender.send(third.getId());
        assertThat(saved().getNextAttemptAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
    }

    @Test
    void lastAttemptFailsForGood() {
        WebhookDelivery delivery = delivery(3, false);
        respond(500);

        sender.send(delivery.getId());

        WebhookDelivery failed = saved();
        assertThat(failed.getStatus()).isEqualTo(WebhookDeliveryStatus.FAILED);
        assertThat(failed.getAttempts()).isEqualTo(4);
        verify(webhooks).incrementFailures(webhook.getId());
    }

    @Test
    void rateLimitWaitsAtLeastWhatDiscordAsks() {
        WebhookDelivery delivery = delivery(0, false);
        when(http.post(any(), anyMap(), anyString()))
                .thenReturn(new WebhookHttp.Result(429, 5, null, Duration.ofSeconds(90), null));

        sender.send(delivery.getId());

        assertThat(saved().getNextAttemptAt()).isEqualTo(NOW.plusSeconds(90));
    }

    @Test
    void networkErrorRetries() {
        WebhookDelivery delivery = delivery(0, false);
        when(http.post(any(), anyMap(), anyString()))
                .thenReturn(new WebhookHttp.Result(0, 5000, null, null, "HttpTimeoutException: timed out"));

        sender.send(delivery.getId());

        WebhookDelivery retried = saved();
        assertThat(retried.getStatus()).isEqualTo(WebhookDeliveryStatus.PENDING);
        assertThat(retried.getLastError()).isEqualTo("HttpTimeoutException: timed out");
        assertThat(retried.getLastStatusCode()).isNull();
    }

    @Test
    void clientErrorFailsImmediately() {
        WebhookDelivery delivery = delivery(0, false);
        respond(400);

        sender.send(delivery.getId());

        assertThat(saved().getStatus()).isEqualTo(WebhookDeliveryStatus.FAILED);
        verify(webhooks).incrementFailures(webhook.getId());
    }

    @Test
    void redirectFailsImmediately() {
        WebhookDelivery delivery = delivery(0, false);
        respond(302);

        sender.send(delivery.getId());

        assertThat(saved().getStatus()).isEqualTo(WebhookDeliveryStatus.FAILED);
    }

    @Test
    void blockedAddressFailsWithoutRequest() {
        WebhookDelivery delivery = delivery(0, false);
        doThrow(new BlockedAddressException("blocked address")).when(urlGuard).checkResolved(URI.create(URL));

        sender.send(delivery.getId());

        WebhookDelivery failed = saved();
        assertThat(failed.getStatus()).isEqualTo(WebhookDeliveryStatus.FAILED);
        assertThat(failed.getLastError()).isEqualTo("blocked address");
        verifyNoInteractions(http);
    }

    @Test
    void unknownHostRetries() {
        WebhookDelivery delivery = delivery(0, false);
        doThrow(new BlockedAddressException("unknown host")).when(urlGuard).checkResolved(URI.create(URL));

        sender.send(delivery.getId());

        assertThat(saved().getStatus()).isEqualTo(WebhookDeliveryStatus.PENDING);
        verifyNoInteractions(http);
    }

    @Test
    void cancelledWhenExperimentClosed() {
        WebhookDelivery delivery = delivery(0, false);
        when(gate.rolledOut(owner)).thenReturn(false);

        sender.send(delivery.getId());

        assertThat(saved().getStatus()).isEqualTo(WebhookDeliveryStatus.CANCELLED);
        verifyNoInteractions(http);
    }

    @Test
    void cancelledWhenWebhookDisabled() {
        webhook.setEnabled(false);
        WebhookDelivery delivery = delivery(0, false);

        sender.send(delivery.getId());

        assertThat(saved().getStatus()).isEqualTo(WebhookDeliveryStatus.CANCELLED);
        verifyNoInteractions(http);
    }

    @Test
    void aDeletedDeliveryIsSkipped() {
        UUID gone = UUID.randomUUID();
        when(deliveries.findWithWebhook(gone)).thenReturn(Optional.empty());

        sender.send(gone);

        verifyNoInteractions(http);
        verify(deliveries, never()).save(any());
    }

    @Test
    void twentiethFailureDisablesAndNotifiesOnce() {
        WebhookDelivery delivery = delivery(0, false);
        respond(404);
        when(webhooks.disableAfterFailures(webhook.getId(), 20)).thenReturn(1);

        sender.send(delivery.getId());

        ArgumentCaptor<NotificationService.CreateRequest> request =
                ArgumentCaptor.forClass(NotificationService.CreateRequest.class);
        verify(notifications).create(request.capture(), eq(owner));
        assertThat(request.getValue().targetUserId()).isEqualTo(owner.getId());
        assertThat(request.getValue().severity()).isEqualTo(Severity.WARNING);
        assertThat(request.getValue().ctaUrl()).isEqualTo("/channel/streamer?tab=integrations");
        assertThat(request.getValue().body()).contains("Mon serveur");
    }

    @Test
    void aFailureBelowTheThresholdDoesNotNotify() {
        WebhookDelivery delivery = delivery(0, false);
        respond(404);
        when(webhooks.disableAfterFailures(webhook.getId(), 20)).thenReturn(0);

        sender.send(delivery.getId());

        verifyNoInteractions(notifications);
    }

    @Test
    void testDeliveryNeverCountsFailures_andGoesEvenDisabled() {
        webhook.setEnabled(false);
        WebhookDelivery delivery = delivery(3, true);
        respond(500);

        sender.send(delivery.getId());

        assertThat(saved().getStatus()).isEqualTo(WebhookDeliveryStatus.FAILED);
        verify(webhooks, never()).incrementFailures(any());
        verify(webhooks, never()).disableAfterFailures(any(), any(int.class));
        verify(webhooks, never()).resetFailures(any());
    }

    @Test
    void secondClaimSkips() {
        UUID id = UUID.randomUUID();
        when(deliveries.findDueIds(eq(NOW), any(Pageable.class))).thenReturn(List.of(id));
        when(deliveries.claim(id, NOW)).thenReturn(0);

        sender.tick();

        verify(deliveries, never()).findWithWebhook(any());
        verify(deliveries).requeueStale(NOW.minus(Duration.ofMinutes(2)));
    }

    @Test
    void standbySiteSendsNothing() {
        when(siteRole.isActive()).thenReturn(false);

        sender.tick();

        verifyNoInteractions(deliveries, http);
    }

    @Test
    void slowEndpointDoesNotBlockBatch() throws Exception {
        WebhookDelivery slow = delivery(0, false);
        WebhookDelivery fast = delivery(0, false);
        Webhook other = new Webhook();
        other.setId(UUID.randomUUID());
        other.setUser(owner);
        other.setName("fast");
        other.setFormat(WebhookFormat.DISCORD);
        other.setUrlEnc("enc-fast");
        other.setUrlHost("fast.example.com");
        other.setEnabled(true);
        fast.setWebhook(other);
        when(encryption.decrypt("enc-fast")).thenReturn("https://fast.example.com/x");
        when(deliveries.findDueIds(eq(NOW), any(Pageable.class))).thenReturn(List.of(slow.getId(), fast.getId()));
        when(deliveries.claim(any(), eq(NOW))).thenReturn(1);
        CountDownLatch fastDone = new CountDownLatch(1);
        when(http.post(eq(URI.create(URL)), anyMap(), anyString())).thenAnswer(invocation -> {
            assertThat(fastDone.await(2, TimeUnit.SECONDS)).isTrue();
            return new WebhookHttp.Result(0, 5000, null, null, "timed out");
        });
        when(http.post(eq(URI.create("https://fast.example.com/x")), anyMap(), anyString())).thenAnswer(invocation -> {
            fastDone.countDown();
            return new WebhookHttp.Result(204, 3, null, null, null);
        });

        sender.tick();

        assertThat(fast.getStatus()).isEqualTo(WebhookDeliveryStatus.SUCCEEDED);
        assertThat(slow.getStatus()).isEqualTo(WebhookDeliveryStatus.PENDING);
    }
}
