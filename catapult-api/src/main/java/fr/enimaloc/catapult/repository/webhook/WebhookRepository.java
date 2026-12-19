package fr.enimaloc.catapult.repository.webhook;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebhookRepository extends JpaRepository<Webhook, UUID> {

    List<Webhook> findByUserOrderByCreatedAt(UserAccount user);

    long countByUser(UserAccount user);

    Optional<Webhook> findByIdAndUser(UUID id, UserAccount user);

    List<Webhook> findByUserAndEnabledTrue(UserAccount user);

    /** The enabled webhooks of {@code user} among {@code ids}: any other id (foreign, disabled) is left out. */
    List<Webhook> findAllByIdInAndUserAndEnabledTrue(Collection<UUID> ids, UserAccount user);

    @Transactional
    @Modifying
    @Query("update Webhook w set w.consecutiveFailures = 0 where w.id = :id and w.consecutiveFailures <> 0")
    int resetFailures(@Param("id") UUID id);

    @Transactional
    @Modifying
    @Query("update Webhook w set w.consecutiveFailures = w.consecutiveFailures + 1 where w.id = :id")
    int incrementFailures(@Param("id") UUID id);

    /** Disables the webhook once it failed {@code threshold} times in a row: 1 for the call that disabled it. */
    @Transactional
    @Modifying
    @Query("update Webhook w set w.enabled = false, w.disabledReason = '" + Webhook.DISABLED_FAILURES + "' "
            + "where w.id = :id and w.enabled = true and w.consecutiveFailures >= :threshold")
    int disableAfterFailures(@Param("id") UUID id, @Param("threshold") int threshold);
}
