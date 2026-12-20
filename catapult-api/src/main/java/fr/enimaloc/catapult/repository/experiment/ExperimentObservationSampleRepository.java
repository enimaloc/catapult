package fr.enimaloc.catapult.repository.experiment;

import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ExperimentObservationSampleRepository extends JpaRepository<ExperimentObservationSample, UUID> {

    List<ExperimentObservationSample> findByUserIdAndExperimentKeyAndAtBetweenOrderByAt(
            UUID userId, String experimentKey, Instant from, Instant to);

    @Modifying
    @Transactional
    @Query("DELETE FROM ExperimentObservationSample s WHERE s.userId IN :userIds")
    void deleteByUserIdIn(@Param("userIds") Collection<UUID> userIds);
}
