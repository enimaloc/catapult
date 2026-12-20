package fr.enimaloc.catapult.domain.experiment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A variant an admin observes on a member in debug mode: it runs beside the member's effective variant and only
 * measures what it would have done.
 */
@Entity
@Table(name = "experiment_observation")
@Getter
@Setter
public class ExperimentObservation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "experiment_key", nullable = false)
    private String experimentKey;

    @Column(name = "variant_key", nullable = false)
    private String variantKey;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    /** Null while the observation runs. */
    @Column(name = "stopped_at")
    private Instant stoppedAt;

    /** Set when the provider refused or rate-limited the observation's own calls: it waits for a manual resume. */
    @Column(name = "suspended_reason")
    private String suspendedReason;
}
