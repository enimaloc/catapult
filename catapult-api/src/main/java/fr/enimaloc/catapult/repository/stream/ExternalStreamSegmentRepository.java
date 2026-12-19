package fr.enimaloc.catapult.repository.stream;

import fr.enimaloc.catapult.domain.stream.ExternalStreamSegment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ExternalStreamSegmentRepository extends JpaRepository<ExternalStreamSegment, UUID> {

    /** The running period of a channel; the V144 partial index keeps it to one at most in Postgres. */
    Optional<ExternalStreamSegment> findByTwitchIdAndEndedAtIsNull(String twitchId);

    List<ExternalStreamSegment> findByTwitchIdAndStreamIdOrderByStartedAtAsc(String twitchId, String streamId);

    /** Deletes the closed periods that ended before the cutoff. */
    @Transactional
    @Modifying
    @Query("delete from ExternalStreamSegment s where s.endedAt is not null and s.endedAt < :cutoff")
    int deleteByEndedAtBefore(@Param("cutoff") Instant cutoff);
}
