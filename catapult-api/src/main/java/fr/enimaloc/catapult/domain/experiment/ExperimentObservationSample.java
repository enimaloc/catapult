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

/** What one variant of an observed experiment saw at one moment; its payload is the adapter's own JSON. */
@Entity
@Table(name = "experiment_observation_sample")
@Getter
@Setter
public class ExperimentObservationSample {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "experiment_key", nullable = false)
    private String experimentKey;

    @Column(name = "variant_key", nullable = false)
    private String variantKey;

    @Column(nullable = false)
    private Instant at;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;
}
