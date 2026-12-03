package fr.enimaloc.catapult.repository.gameevents;

import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.GameEventRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameEventRuleRepository extends JpaRepository<GameEventRule, UUID> {

    List<GameEventRule> findByBindingOrderByCreatedAt(GameBinding binding);

    List<GameEventRule> findByBindingIn(Collection<GameBinding> bindings);

    long countByBinding(GameBinding binding);

    Optional<GameEventRule> findByIdAndBinding(UUID id, GameBinding binding);
}
