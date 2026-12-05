package fr.enimaloc.catapult.repository.gameevents;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.gameevents.EventDestination;
import fr.enimaloc.catapult.domain.gameevents.GameEventLine;
import fr.enimaloc.catapult.domain.gameevents.GameEventRoute;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameEventRouteRepository extends JpaRepository<GameEventRoute, UUID> {

    List<GameEventRoute> findByLine(GameEventLine line);

    void deleteByLine(GameEventLine line);

    boolean existsByLineUserAndDestination(UserAccount user, EventDestination destination);

    boolean existsByLineUserAndDestinationAndWebhookEnabledTrue(UserAccount user, EventDestination destination);

    List<GameEventRoute> findByWebhookId(UUID webhookId);
}
