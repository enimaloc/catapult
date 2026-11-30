package fr.enimaloc.catapult.repository.webhook;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebhookRepository extends JpaRepository<Webhook, UUID> {

    List<Webhook> findByUserOrderByCreatedAt(UserAccount user);

    long countByUser(UserAccount user);

    Optional<Webhook> findByIdAndUser(UUID id, UserAccount user);

    List<Webhook> findByUserAndEnabledTrue(UserAccount user);
}
