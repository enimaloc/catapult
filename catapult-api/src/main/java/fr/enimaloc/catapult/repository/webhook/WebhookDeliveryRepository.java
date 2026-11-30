package fr.enimaloc.catapult.repository.webhook;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookDelivery;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, UUID> {

    /** The PENDING deliveries due at {@code now}, the longest waiting first. */
    @Query("select d.id from WebhookDelivery d where d.status = fr.enimaloc.catapult.domain.webhook."
            + "WebhookDeliveryStatus.PENDING and d.nextAttemptAt <= :now order by d.nextAttemptAt")
    List<UUID> findDueIds(@Param("now") Instant now, Pageable page);

    /**
     * Takes PENDING delivery {@code id} for this instance at {@code now} (its start, for {@link #requeueStale}): 1 when
     * it won it, 0 when another one did first.
     */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update WebhookDelivery d set d.status = fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus.SENDING, "
            + "d.nextAttemptAt = :now "
            + "where d.id = :id and d.status = fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus.PENDING")
    int claim(@Param("id") UUID id, @Param("now") Instant now);

    /** The delivery with its webhook and the webhook's owner, read outside any transaction. */
    @Query("select d from WebhookDelivery d join fetch d.webhook w join fetch w.user where d.id = :id")
    Optional<WebhookDelivery> findWithWebhook(@Param("id") UUID id);

    /** Gives back the deliveries an instance took and never finished (it stopped while sending them). */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update WebhookDelivery d set d.status = fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus.PENDING "
            + "where d.status = fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus.SENDING "
            + "and d.nextAttemptAt < :before")
    int requeueStale(@Param("before") Instant before);

    List<WebhookDelivery> findTop50ByWebhookOrderByCreatedAtDesc(Webhook webhook);

    Optional<WebhookDelivery> findFirstByWebhookOrderByCreatedAtDesc(Webhook webhook);

    /** Whether a test of one of {@code user}'s webhooks was queued after {@code after}. */
    boolean existsByWebhookUserAndTestTrueAndCreatedAtAfter(UserAccount user, Instant after);

    /** Deletes the finished deliveries older than {@code before}. */
    @Transactional
    @Modifying
    @Query("delete from WebhookDelivery d where d.finishedAt < :before and d.status in ("
            + "fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus.SUCCEEDED, "
            + "fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus.FAILED, "
            + "fr.enimaloc.catapult.domain.webhook.WebhookDeliveryStatus.CANCELLED)")
    int deleteFinishedBefore(@Param("before") Instant before);
}
