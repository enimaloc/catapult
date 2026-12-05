package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookDelivery;
import fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus;
import fr.enimaloc.catapult.event.outbound.OutboundEvent;
import fr.enimaloc.catapult.repository.webhook.WebhookDeliveryRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookRepository;
import fr.enimaloc.catapult.service.ActivityLogService;
import fr.enimaloc.catapult.service.dryrun.DryRunRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Turns each channel event into one PENDING delivery per webhook of the member that subscribes to it, its body
 * rendered now; {@link WebhookSender} sends them. Never lets a failure reach the code that emitted the event.
 */
@Slf4j
@Component
public class WebhookEnqueuer {

    private final WebhookRepository webhooks;
    private final WebhookDeliveryRepository deliveries;
    private final WebhookBodies bodies;
    private final WebhookGate gate;
    private final DryRunRegistry dryRun;
    private final ActivityLogService activityLog;
    private final Clock clock;

    @Autowired
    public WebhookEnqueuer(WebhookRepository webhooks, WebhookDeliveryRepository deliveries, WebhookBodies bodies,
                           WebhookGate gate, DryRunRegistry dryRun, ActivityLogService activityLog) {
        this(webhooks, deliveries, bodies, gate, dryRun, activityLog, Clock.systemUTC());
    }

    WebhookEnqueuer(WebhookRepository webhooks, WebhookDeliveryRepository deliveries, WebhookBodies bodies,
                    WebhookGate gate, DryRunRegistry dryRun, ActivityLogService activityLog, Clock clock) {
        this.webhooks = webhooks;
        this.deliveries = deliveries;
        this.bodies = bodies;
        this.gate = gate;
        this.dryRun = dryRun;
        this.activityLog = activityLog;
        this.clock = clock;
    }

    @EventListener
    public void onOutboundEvent(OutboundEvent event) {
        UserAccount user = event.user();
        try {
            if (!gate.rolledOut(user)) {
                return;
            }
            String eventName = event.type().wireName();
            List<Webhook> subscribed = recipients(event, eventName);
            boolean dryRunActive = dryRun.isActive(user.getId());
            for (Webhook webhook : subscribed) {
                if (dryRunActive) {
                    activityLog.addEntry(user.getId(), "INFO",
                            "[dry run] would have sent webhook " + webhook.getName() + " (" + eventName + ")");
                    continue;
                }
                try {
                    enqueue(webhook, event, false);
                } catch (RuntimeException e) {
                    log.warn("Could not queue the {} delivery of webhook {} for user {}", eventName, webhook.getId(),
                            user.getId(), e);
                }
            }
        } catch (RuntimeException e) {
            log.warn("Could not queue the webhook deliveries of {} for user {}", event.type(), user.getId(), e);
        }
    }

    /**
     * A channel event follows the webhooks' global subscription; a game event goes to exactly the enabled webhooks
     * of the member that its targets list (none when it has no targets).
     */
    private List<Webhook> recipients(OutboundEvent event, String eventName) {
        UserAccount user = event.user();
        if (event.targets() == null) {
            return event.type().gameEvent() ? List.of() : webhooks.findByUserAndEnabledTrue(user).stream()
                    .filter(webhook -> webhook.subscribesTo(eventName))
                    .toList();
        }
        if (event.targets().webhookIds().isEmpty()) {
            return List.of();
        }
        return webhooks.findAllByIdInAndUserAndEnabledTrue(event.targets().webhookIds(), user);
    }

    /** Queues {@code event} for {@code webhook}, whatever its state: the caller decided it should go. */
    public WebhookDelivery enqueue(Webhook webhook, OutboundEvent event, boolean test) {
        Instant now = clock.instant();
        WebhookDelivery delivery = new WebhookDelivery();
        delivery.setId(UUID.randomUUID());
        delivery.setWebhook(webhook);
        delivery.setEvent(event.type().wireName());
        delivery.setBody(bodies.render(webhook, event, delivery.getId(), test));
        delivery.setTest(test);
        delivery.setStatus(WebhookDeliveryStatus.PENDING);
        delivery.setNextAttemptAt(now);
        delivery.setCreatedAt(now);
        return deliveries.save(delivery);
    }
}
