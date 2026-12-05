package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookDelivery;
import fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus;
import fr.enimaloc.catapult.domain.webhook.WebhookFormat;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEvent;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.repository.webhook.WebhookDeliveryRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookRepository;
import fr.enimaloc.catapult.service.ActivityLogService;
import fr.enimaloc.catapult.service.dryrun.DryRunRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebhookEnqueuerTest {

    private static final Instant NOW = Instant.parse("2026-11-30T20:15:00Z");

    @Mock WebhookRepository webhooks;
    @Mock WebhookDeliveryRepository deliveries;
    @Mock WebhookBodies bodies;
    @Mock WebhookGate gate;
    @Mock DryRunRegistry dryRun;
    @Mock ActivityLogService activityLog;

    WebhookEnqueuer enqueuer;
    UserAccount user;
    OutboundEvent event;

    @BeforeEach
    void setUp() {
        enqueuer = new WebhookEnqueuer(webhooks, deliveries, bodies, gate, dryRun, activityLog,
                Clock.fixed(NOW, ZoneOffset.UTC));
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        event = new OutboundEvent(user, OutboundEventType.STREAM_STARTED, NOW, new OutboundData.None());
        lenient().when(gate.rolledOut(user)).thenReturn(true);
        lenient().when(bodies.render(any(), any(), any(), anyBoolean())).thenReturn("{}");
        lenient().when(deliveries.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Webhook webhook(String name, String events) {
        Webhook webhook = new Webhook();
        webhook.setId(UUID.randomUUID());
        webhook.setUser(user);
        webhook.setName(name);
        webhook.setFormat(WebhookFormat.GENERIC);
        webhook.setEvents(events);
        webhook.setEnabled(true);
        return webhook;
    }

    @Test
    void enqueuesOnePerSubscribedEnabledWebhook() {
        Webhook all = webhook("all", "*");
        Webhook listed = webhook("listed", "bot.enabled,stream.started");
        Webhook other = webhook("other", "bot.enabled");
        when(webhooks.findByUserAndEnabledTrue(user)).thenReturn(List.of(all, listed, other));

        enqueuer.onOutboundEvent(event);

        ArgumentCaptor<WebhookDelivery> saved = ArgumentCaptor.forClass(WebhookDelivery.class);
        verify(deliveries, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(WebhookDelivery::getWebhook).containsExactly(all, listed);
        WebhookDelivery first = saved.getAllValues().getFirst();
        assertThat(first.getId()).isNotNull();
        assertThat(first.getStatus()).isEqualTo(WebhookDeliveryStatus.PENDING);
        assertThat(first.getNextAttemptAt()).isEqualTo(NOW);
        assertThat(first.getCreatedAt()).isEqualTo(NOW);
        assertThat(first.getEvent()).isEqualTo("stream.started");
        assertThat(first.getBody()).isEqualTo("{}");
        assertThat(first.isTest()).isFalse();
        verify(bodies).render(all, event, first.getId(), false);
    }

    @Test
    void nothingOutsideExperiment() {
        when(gate.rolledOut(user)).thenReturn(false);

        enqueuer.onOutboundEvent(event);

        verifyNoInteractions(webhooks, deliveries);
    }

    @Test
    void dryRunLogsAndEnqueuesNothing() {
        when(dryRun.isActive(user.getId())).thenReturn(true);
        when(webhooks.findByUserAndEnabledTrue(user)).thenReturn(List.of(webhook("Discord", "*")));

        enqueuer.onOutboundEvent(event);

        verify(deliveries, never()).save(any());
        verify(activityLog).addEntry(user.getId(), "INFO", "[dry run] would have sent webhook Discord (stream.started)");
    }

    @Test
    void rendererFailureIsSwallowed() {
        when(webhooks.findByUserAndEnabledTrue(user)).thenReturn(List.of(webhook("a", "*"), webhook("b", "*")));
        when(bodies.render(any(), any(), any(), anyBoolean())).thenThrow(new IllegalStateException("boom"))
                .thenReturn("{}");

        assertThatCode(() -> enqueuer.onOutboundEvent(event)).doesNotThrowAnyException();
        verify(deliveries, times(1)).save(any());
    }

    @Test
    void enqueueForATest_marksItAndIgnoresDryRun() {
        Webhook webhook = webhook("a", "bot.enabled");
        webhook.setEnabled(false);

        WebhookDelivery delivery = enqueuer.enqueue(webhook, event, true);

        assertThat(delivery.isTest()).isTrue();
        verify(bodies).render(eq(webhook), eq(event), eq(delivery.getId()), eq(true));
        verify(deliveries).save(delivery);
    }

    private OutboundEvent gameEvent(Targets targets) {
        return new OutboundEvent(user, OutboundEventType.STATS_CHANGED, NOW, new OutboundData.None(), targets);
    }

    @Test
    void targetedEventGoesOnlyToListedEnabledWebhooksOfTheMember() {
        Webhook a = webhook("a", "bot.enabled");
        Webhook b = webhook("b", "bot.enabled");
        b.setEnabled(false);
        Webhook c = webhook("c", "bot.enabled");
        UserAccount other = new UserAccount();
        other.setId(UUID.randomUUID());
        c.setUser(other);
        Targets targets = new Targets(java.util.Set.of(a.getId(), b.getId(), c.getId()), false);
        when(webhooks.findAllByIdInAndUserAndEnabledTrue(targets.webhookIds(), user)).thenReturn(List.of(a));

        enqueuer.onOutboundEvent(gameEvent(targets));

        ArgumentCaptor<WebhookDelivery> saved = ArgumentCaptor.forClass(WebhookDelivery.class);
        verify(deliveries, times(1)).save(saved.capture());
        assertThat(saved.getValue().getWebhook()).isEqualTo(a);
        assertThat(saved.getValue().getEvent()).isEqualTo("stats.changed");
    }

    @Test
    void untargetedGameEventGoesToNoWebhook() {
        lenient().when(webhooks.findByUserAndEnabledTrue(user))
                .thenReturn(List.of(webhook("all", "*"), webhook("stats", "stats.changed")));

        enqueuer.onOutboundEvent(gameEvent(null));
        enqueuer.onOutboundEvent(gameEvent(Targets.NONE));

        verify(deliveries, never()).save(any());
        verify(webhooks, never()).findAllByIdInAndUserAndEnabledTrue(any(), any());
    }

    @Test
    void channelEventsStillFollowTheGlobalSubscription() {
        Webhook all = webhook("all", "*");
        Webhook other = webhook("other", "bot.enabled");
        when(webhooks.findByUserAndEnabledTrue(user)).thenReturn(List.of(all, other));

        enqueuer.onOutboundEvent(event);

        ArgumentCaptor<WebhookDelivery> saved = ArgumentCaptor.forClass(WebhookDelivery.class);
        verify(deliveries, times(1)).save(saved.capture());
        assertThat(saved.getValue().getWebhook()).isEqualTo(all);
        verify(webhooks, never()).findAllByIdInAndUserAndEnabledTrue(any(), any());
    }
}
