package fr.enimaloc.catapult.repository.experiment;

import fr.enimaloc.catapult.domain.experiment.ExperimentObservation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExperimentObservationRepository extends JpaRepository<ExperimentObservation, UUID> {

    List<ExperimentObservation> findByStoppedAtIsNull();

    List<ExperimentObservation> findByUserIdAndStoppedAtIsNull(UUID userId);

    List<ExperimentObservation> findByUserIdAndExperimentKeyAndStoppedAtIsNull(UUID userId, String experimentKey);
}
