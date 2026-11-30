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
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Sends the due webhook deliveries. Each one is claimed first (only one instance wins it), then sent on its own
 * virtual thread, so a slow endpoint never holds the others. A failure is retried {@value #RETRIES} times on a
 * network error, a 5xx or a 429; any other answer fails it for good. {@value #FAILURES_BEFORE_DISABLE} deliveries
 * failed in a row disable the webhook and tell its owner. A test delivery never counts.
 */
@Slf4j
@Component
public class WebhookSender {

    static final int RETRIES = 3;
    static final int FAILURES_BEFORE_DISABLE = 20;
    private static final List<Duration> BACKOFF = List.of(Duration.ofSeconds(30), Duration.ofMinutes(2),
            Duration.ofMinutes(10));
    private static final int BATCH = 50;
    /** A delivery claimed longer ago than this was left by an instance that stopped: due again. */
    private static final Duration STALE_AFTER = Duration.ofMinutes(2);
    private static final String UNKNOWN_HOST = "unknown host";

    private final WebhookDeliveryRepository deliveries;
    private final WebhookRepository webhooks;
    private final TokenEncryptionService encryption;
    private final WebhookUrlGuard urlGuard;
    private final WebhookHttp http;
    private final WebhookGate gate;
    private final SiteRole siteRole;
    private final NotificationService notifications;
    private final ActivityLogService activityLog;
    private final Clock clock;

    @Autowired
    public WebhookSender(WebhookDeliveryRepository deliveries, WebhookRepository webhooks,
                         TokenEncryptionService encryption, WebhookUrlGuard urlGuard, WebhookHttp http,
                         WebhookGate gate, SiteRole siteRole, NotificationService notifications,
                         ActivityLogService activityLog) {
        this(deliveries, webhooks, encryption, urlGuard, http, gate, siteRole, notifications, activityLog,
                Clock.systemUTC());
    }

    WebhookSender(WebhookDeliveryRepository deliveries, WebhookRepository webhooks, TokenEncryptionService encryption,
                  WebhookUrlGuard urlGuard, WebhookHttp http, WebhookGate gate, SiteRole siteRole,
                  NotificationService notifications, ActivityLogService activityLog, Clock clock) {
        this.deliveries = deliveries;
        this.webhooks = webhooks;
        this.encryption = encryption;
        this.urlGuard = urlGuard;
        this.http = http;
        this.gate = gate;
        this.siteRole = siteRole;
        this.notifications = notifications;
        this.activityLog = activityLog;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${catapult.webhooks.sender-delay-ms:2000}")
    public void tick() {
        if (!siteRole.isActive()) {
            return;
        }
        Instant now = clock.instant();
        deliveries.requeueStale(now.minus(STALE_AFTER));
        List<UUID> due = deliveries.findDueIds(now, PageRequest.of(0, BATCH));
        if (due.isEmpty()) {
            return;
        }
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (UUID id : due) {
                executor.submit(() -> {
                    try {
                        if (deliveries.claim(id, now) == 1) {
                            send(id);
                        }
                    } catch (RuntimeException e) {
                        log.error("Webhook delivery {} failed unexpectedly", id, e);
                    }
                });
            }
        }
    }

    /** Sends delivery {@code id}, which this instance claimed. */
    void send(UUID id) {
        WebhookDelivery delivery = deliveries.findWithWebhook(id).orElse(null);
        if (delivery == null) {
            return;
        }
        Webhook webhook = delivery.getWebhook();
        UserAccount owner = webhook.getUser();
        Instant now = clock.instant();
        if (!delivery.isTest() && (!webhook.isEnabled() || !gate.rolledOut(owner))) {
            delivery.setStatus(WebhookDeliveryStatus.CANCELLED);
            delivery.setFinishedAt(now);
            deliveries.save(delivery);
            return;
        }
        URI uri = URI.create(encryption.decrypt(webhook.getUrlEnc()));
        WebhookHttp.Result result;
        try {
            urlGuard.checkResolved(uri);
            result = http.post(uri, headers(webhook, delivery, now), delivery.getBody());
        } catch (BlockedAddressException e) {
            // an unresolvable host may come back; a private address never becomes a public one
            result = new WebhookHttp.Result(UNKNOWN_HOST.equals(e.getMessage()) ? 0 : -1, 0, null, null, e.getMessage());
        }
        record(delivery, webhook, owner, result, now);
    }

    private Map<String, String> headers(Webhook webhook, WebhookDelivery delivery, Instant now) {
        if (webhook.getFormat() != WebhookFormat.GENERIC) {
            return Map.of();
        }
        long timestamp = now.getEpochSecond();
        String secret = encryption.decrypt(webhook.getSecretEnc());
        return Map.of(
                "X-Catapult-Event", delivery.getEvent(),
                "X-Catapult-Delivery", delivery.getId().toString(),
                "X-Catapult-Timestamp", Long.toString(timestamp),
                "X-Catapult-Signature", WebhookSignature.sign(secret, timestamp, delivery.getBody()));
    }

    private void record(WebhookDelivery delivery, Webhook webhook, UserAccount owner, WebhookHttp.Result result,
                        Instant now) {
        int attempts = delivery.getAttempts() + 1;
        delivery.setAttempts(attempts);
        delivery.setLastStatusCode(result.status() > 0 ? result.status() : null);
        delivery.setLastError(result.error() != null ? result.error() : result.status() >= 300 ? result.bodyExcerpt() : null);
        delivery.setDurationMs((int) result.durationMs());
        boolean success = result.status() >= 200 && result.status() < 300;
        boolean retryable = result.status() == 0 || result.status() == 429 || result.status() >= 500;
        if (success) {
            delivery.setStatus(WebhookDeliveryStatus.SUCCEEDED);
            delivery.setFinishedAt(now);
        } else if (retryable && attempts <= RETRIES) {
            Duration wait = BACKOFF.get(attempts - 1);
            if (result.retryAfter() != null && result.retryAfter().compareTo(wait) > 0) {
                wait = result.retryAfter();
            }
            delivery.setStatus(WebhookDeliveryStatus.PENDING);
            delivery.setNextAttemptAt(now.plus(wait));
        } else {
            delivery.setStatus(WebhookDeliveryStatus.FAILED);
            delivery.setFinishedAt(now);
        }
        deliveries.save(delivery);
        if (!delivery.isTest()) {
            if (success) {
                webhooks.resetFailures(webhook.getId());
            } else if (delivery.getStatus() == WebhookDeliveryStatus.FAILED) {
                webhooks.incrementFailures(webhook.getId());
                if (webhooks.disableAfterFailures(webhook.getId(), FAILURES_BEFORE_DISABLE) == 1) {
                    notifyDisabled(webhook, owner);
                }
            }
        }
        activityLog.addEntry(owner.getId(), success ? "INFO" : "WARN", "Webhook " + webhook.getName() + " ("
                + webhook.getUrlHost() + "): " + delivery.getEvent() + " → " + delivery.getStatus() + " in "
                + result.durationMs() + " ms");
    }

    private void notifyDisabled(Webhook webhook, UserAccount owner) {
        String login = owner.getTwitchUsername() == null ? "" : owner.getTwitchUsername().toLowerCase(Locale.ROOT);
        try {
            notifications.create(new NotificationService.CreateRequest("Webhook désactivé",
                    "Le webhook « " + webhook.getName() + " » a échoué " + FAILURES_BEFORE_DISABLE + " fois de suite : "
                            + "Catapult l'a désactivé. Vérifie son adresse puis réactive-le.",
                    Severity.WARNING, "/channel/" + login + "?tab=integrations", "Voir mes webhooks", null,
                    owner.getId()), owner);
        } catch (RuntimeException e) {
            log.warn("Could not tell user {} their webhook {} was disabled", owner.getId(), webhook.getId(), e);
        }
    }
}
