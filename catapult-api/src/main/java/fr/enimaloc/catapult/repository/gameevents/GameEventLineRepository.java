package fr.enimaloc.catapult.repository.gameevents;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.domain.gameevents.EventScope;
import fr.enimaloc.catapult.domain.gameevents.GameEventLine;
import fr.enimaloc.catapult.domain.gameevents.GameEventRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface GameEventLineRepository extends JpaRepository<GameEventLine, UUID> {

    /** The fixed line of a card. */
    Optional<GameEventLine> findByUserAndScopeAndBindingAndKind(UserAccount user, EventScope scope,
                                                                GameBinding binding, EventLineKind kind);

    /** The fixed line of ALL_GAMES or INCOMPLETE. */
    Optional<GameEventLine> findByUserAndScopeAndBindingIsNullAndKind(UserAccount user, EventScope scope,
                                                                      EventLineKind kind);

    Optional<GameEventLine> findByRule(GameEventRule rule);
}
