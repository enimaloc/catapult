package fr.enimaloc.catapult.repository.webhook;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookDelivery;
import fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus;
import fr.enimaloc.catapult.domain.webhook.WebhookFormat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.PageRequest;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** The claim that lets only one instance send a delivery, and the queries of the sender and the purge. */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=KEY,VALUE",
        "logging.level.org.hibernate.tool.schema=ERROR"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class WebhookDeliveryRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    @Autowired WebhookDeliveryRepository deliveries;
    @Autowired WebhookRepository webhooks;
    @Autowired fr.enimaloc.catapult.repository.account.UserAccountRepository users;
    @Autowired TestEntityManager em;

    private Webhook webhook;

    @BeforeEach
    void setUp() {
        UserAccount user = new UserAccount();
        user.setTwitchUsername("streamer1");
        em.persist(user);
        webhook = new Webhook();
        webhook.setUser(user);
        webhook.setName("Discord");
        webhook.setUrlEnc("enc-url");
        webhook.setUrlHost("discord.com");
        webhook.setFormat(WebhookFormat.DISCORD);
        webhook.setSecretEnc("enc-secret");
        webhook.setEvents("*");
        webhook.setEnabled(true);
        webhook.setCreatedAt(NOW);
        webhook.setUpdatedAt(NOW);
        em.persist(webhook);
    }

    private WebhookDelivery delivery(WebhookDeliveryStatus status, Instant nextAttemptAt, Instant finishedAt) {
        WebhookDelivery row = new WebhookDelivery();
        row.setId(java.util.UUID.randomUUID());
        row.setWebhook(webhook);
        row.setEvent("stream.started");
        row.setBody("{}");
        row.setStatus(status);
        row.setNextAttemptAt(nextAttemptAt);
        row.setCreatedAt(NOW.minus(Duration.ofDays(10)));
        row.setFinishedAt(finishedAt);
        em.persist(row);
        em.flush();
        return row;
    }

    @Test
    void claimSucceedsOnceOnly() {
        WebhookDelivery row = delivery(WebhookDeliveryStatus.PENDING, NOW, null);

        assertThat(deliveries.claim(row.getId(), NOW.plusSeconds(1))).isOne();
        assertThat(deliveries.claim(row.getId(), NOW.plusSeconds(1))).isZero();
        em.clear();
        assertThat(deliveries.findById(row.getId())).hasValueSatisfying(fresh -> {
            assertThat(fresh.getStatus()).isEqualTo(WebhookDeliveryStatus.SENDING);
            assertThat(fresh.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(1));
        });
    }

    @Test
    void findDueIdsSkipsFutureAndNonPending() {
        WebhookDelivery due = delivery(WebhookDeliveryStatus.PENDING, NOW.minusSeconds(5), null);
        delivery(WebhookDeliveryStatus.PENDING, NOW.plusSeconds(60), null);
        delivery(WebhookDeliveryStatus.SENDING, NOW.minusSeconds(5), null);

        assertThat(deliveries.findDueIds(NOW, PageRequest.of(0, 50))).containsExactly(due.getId());
    }

    @Test
    void requeueStaleBringsBackOldSendingOnly() {
        WebhookDelivery stale = delivery(WebhookDeliveryStatus.SENDING, NOW.minus(Duration.ofMinutes(5)), null);
        WebhookDelivery fresh = delivery(WebhookDeliveryStatus.SENDING, NOW, null);

        assertThat(deliveries.requeueStale(NOW.minus(Duration.ofMinutes(2)))).isOne();
        em.clear();
        assertThat(deliveries.findById(stale.getId()).orElseThrow().getStatus()).isEqualTo(WebhookDeliveryStatus.PENDING);
        assertThat(deliveries.findById(fresh.getId()).orElseThrow().getStatus()).isEqualTo(WebhookDeliveryStatus.SENDING);
    }

    @Test
    void deleteFinishedBeforeKeepsPendingAndRecent() {
        Instant cutoff = NOW.minus(Duration.ofDays(7));
        delivery(WebhookDeliveryStatus.SUCCEEDED, NOW, NOW.minus(Duration.ofDays(8)));
        delivery(WebhookDeliveryStatus.FAILED, NOW, NOW.minus(Duration.ofDays(9)));
        WebhookDelivery recent = delivery(WebhookDeliveryStatus.SUCCEEDED, NOW, NOW.minus(Duration.ofDays(1)));
        WebhookDelivery pending = delivery(WebhookDeliveryStatus.PENDING, NOW, null);

        assertThat(deliveries.deleteFinishedBefore(cutoff)).isEqualTo(2);
        em.clear();
        assertThat(deliveries.findAll()).extracting(WebhookDelivery::getId)
                .containsExactlyInAnyOrder(recent.getId(), pending.getId());
    }

    @Test
    void latestFiftyNewestFirst() {
        for (int i = 0; i < 55; i++) {
            WebhookDelivery row = delivery(WebhookDeliveryStatus.SUCCEEDED, NOW, NOW);
            row.setCreatedAt(NOW.plusSeconds(i));
        }
        em.flush();

        var latest = deliveries.findTop50ByWebhookOrderByCreatedAtDesc(webhook);
        assertThat(latest).hasSize(50);
        assertThat(latest.getFirst().getCreatedAt()).isEqualTo(NOW.plusSeconds(54));
    }

    @Test
    void disableAfterFailuresFiresOnceAtTheThreshold() {
        for (int i = 0; i < 19; i++) {
            webhooks.incrementFailures(webhook.getId());
        }
        assertThat(webhooks.disableAfterFailures(webhook.getId(), 20)).isZero();
        webhooks.incrementFailures(webhook.getId());
        assertThat(webhooks.disableAfterFailures(webhook.getId(), 20)).isOne();
        assertThat(webhooks.disableAfterFailures(webhook.getId(), 20)).isZero();
        em.clear();
        Webhook fresh = webhooks.findById(webhook.getId()).orElseThrow();
        assertThat(fresh.isEnabled()).isFalse();
        assertThat(fresh.getDisabledReason()).isEqualTo(Webhook.DISABLED_FAILURES);
        assertThat(fresh.getConsecutiveFailures()).isEqualTo(20);

        webhooks.resetFailures(webhook.getId());
        em.clear();
        assertThat(webhooks.findById(webhook.getId()).orElseThrow().getConsecutiveFailures()).isZero();
    }

    @Test
    void findWithWebhookFetchesTheOwner() {
        WebhookDelivery row = delivery(WebhookDeliveryStatus.PENDING, NOW, null);
        em.clear();

        WebhookDelivery found = deliveries.findWithWebhook(row.getId()).orElseThrow();
        em.clear();
        assertThat(found.getWebhook().getUser().getTwitchUsername()).isEqualTo("streamer1");
    }

    @Test
    void lockByIdReadsTheAccountForUpdate() {
        UserAccount owner = webhook.getUser();
        em.flush();

        assertThat(users.lockById(owner.getId())).hasValueSatisfying(locked ->
                assertThat(locked.getTwitchUsername()).isEqualTo("streamer1"));
    }

    @Test
    void existsARecentTest() {
        WebhookDelivery row = delivery(WebhookDeliveryStatus.SUCCEEDED, NOW, NOW);
        row.setTest(true);
        row.setCreatedAt(NOW);
        em.flush();

        UserAccount owner = webhook.getUser();
        assertThat(deliveries.existsByWebhookUserAndTestTrueAndCreatedAtAfter(owner, NOW.minusSeconds(10))).isTrue();
        assertThat(deliveries.existsByWebhookUserAndTestTrueAndCreatedAtAfter(owner, NOW.plusSeconds(1))).isFalse();
    }
}
