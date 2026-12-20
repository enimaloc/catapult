package fr.enimaloc.catapult.repository.experiment;

import fr.enimaloc.catapult.domain.experiment.ExperimentObservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;

import java.util.List;
import java.util.UUID;

public interface ExperimentObservationRepository extends JpaRepository<ExperimentObservation, UUID> {

    List<ExperimentObservation> findByStoppedAtIsNull();

    List<ExperimentObservation> findByUserIdAndStoppedAtIsNull(UUID userId);

    List<ExperimentObservation> findByUserIdAndExperimentKeyAndStoppedAtIsNull(UUID userId, String experimentKey);

    @Modifying
    @Transactional
    @Query("DELETE FROM ExperimentObservation o WHERE o.userId IN :userIds")
    void deleteByUserIdIn(@Param("userIds") Collection<UUID> userIds);
}
