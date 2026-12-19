package fr.enimaloc.catapult.repository.template;

import fr.enimaloc.catapult.domain.template.StreamTemplateState;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface StreamTemplateStateRepository extends JpaRepository<StreamTemplateState, UUID> {
}
