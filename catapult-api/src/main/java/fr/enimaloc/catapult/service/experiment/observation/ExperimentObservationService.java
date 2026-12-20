package fr.enimaloc.catapult.service.experiment.observation;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.Experiment;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservation;
import fr.enimaloc.catapult.domain.experiment.ExperimentVariant;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentObservationRepository;
import fr.enimaloc.catapult.service.debug.DebugMemberRegistry;
import fr.enimaloc.catapult.service.experiment.ExperimentAdminService;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Which variants an admin observes on a member in debug mode, and the rules that allow one. This only writes the
 * observations: the {@link ObservationReconciler} runs them on the active instance.
 */
@Service
public class ExperimentObservationService {

    private final ExperimentObservationRepository observations;
    private final ObservableExperiments adapters;
    private final ExperimentService experiments;
    private final ExperimentAdminService admin;
    private final DebugMemberRegistry debug;
    private final UserAccountRepository users;
    private final Clock clock;
    private final int maxPerMember;

    @Autowired
    public ExperimentObservationService(ExperimentObservationRepository observations, ObservableExperiments adapters,
                                        ExperimentService experiments, ExperimentAdminService admin,
                                        DebugMemberRegistry debug, UserAccountRepository users,
                                        @Value("${app.experiment.observation.max-per-member:3}") int maxPerMember) {
        this(observations, adapters, experiments, admin, debug, users, Clock.systemUTC(), maxPerMember);
    }

    ExperimentObservationService(ExperimentObservationRepository observations, ObservableExperiments adapters,
                                 ExperimentService experiments, ExperimentAdminService admin,
                                 DebugMemberRegistry debug, UserAccountRepository users, Clock clock,
                                 int maxPerMember) {
        this.observations = observations;
        this.adapters = adapters;
        this.experiments = experiments;
        this.admin = admin;
        this.debug = debug;
        this.users = users;
        this.clock = clock;
        this.maxPerMember = maxPerMember;
    }

    /** Starts observing a variant; refused with {@link ObservationRefusedException} when a rule does not hold. */
    @Transactional
    public ExperimentObservation add(UUID userId, String experimentKey, String variantKey) {
        UserAccount member = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        Experiment experiment = experiments.getExperiment(experimentKey)
                .filter(e -> e.getStatus() == Experiment.Status.ACTIVE)
                .orElseThrow(() -> new ObservationRefusedException("observation.refused.not-active"));
        if (debug.modeOf(userId).isEmpty()) throw new ObservationRefusedException("observation.refused.not-debug");
        ObservableExperiment adapter = adapters.of(experimentKey)
                .orElseThrow(() -> new ObservationRefusedException("observation.refused.no-adapter"));
        if (experiment.getVariants().stream().noneMatch(v -> v.getKey().equals(variantKey))) {
            throw new ObservationRefusedException("observation.refused.unknown-variant");
        }
        if (experiments.getVariantKey(member, experimentKey).filter(variantKey::equals).isPresent()) {
            throw new ObservationRefusedException("observation.refused.effective");
        }

        List<ExperimentObservation> running = observations.findByUserIdAndStoppedAtIsNull(userId);
        Optional<ExperimentObservation> same = running.stream()
                .filter(o -> o.getExperimentKey().equals(experimentKey) && o.getVariantKey().equals(variantKey))
                .findFirst();
        if (same.isPresent()) return same.get();
        if (running.stream().anyMatch(o -> conflict(adapter, o.getExperimentKey()))) {
            throw new ObservationRefusedException("observation.refused.conflict");
        }
        if (running.size() >= maxPerMember) throw new ObservationRefusedException("observation.refused.limit");
        adapter.validate(member, variantKey).ifPresent(reason -> {
            throw new ObservationRefusedException(reason);
        });

        ExperimentObservation observation = new ExperimentObservation();
        observation.setUserId(userId);
        observation.setExperimentKey(experimentKey);
        observation.setVariantKey(variantKey);
        observation.setStartedAt(clock.instant());
        return observations.save(observation);
    }

    private boolean conflict(ObservableExperiment adapter, String otherKey) {
        if (otherKey.equals(adapter.experimentKey())) return false;
        return adapter.conflictsWith().contains(otherKey)
                || adapters.of(otherKey).map(o -> o.conflictsWith().contains(adapter.experimentKey())).orElse(false);
    }

    @Transactional
    public void remove(UUID userId, String experimentKey, String variantKey) {
        find(userId, experimentKey, variantKey).ifPresent(this::stop);
    }

    @Transactional
    public void resume(UUID userId, String experimentKey, String variantKey) {
        find(userId, experimentKey, variantKey).ifPresent(o -> {
            o.setSuspendedReason(null);
            observations.save(o);
        });
    }

    @Transactional
    public void suspend(UUID observationId, String reason) {
        observations.findById(observationId).filter(o -> o.getStoppedAt() == null).ifPresent(o -> {
            o.setSuspendedReason(reason);
            observations.save(o);
        });
    }

    /** Stops an observation for good, e.g. once it no longer holds. */
    @Transactional
    public void stop(UUID observationId) {
        observations.findById(observationId).filter(o -> o.getStoppedAt() == null).ifPresent(this::stop);
    }

    private void stop(ExperimentObservation observation) {
        observation.setStoppedAt(clock.instant());
        observations.save(observation);
    }

    public List<ExperimentObservation> active(UUID userId) {
        return observations.findByUserIdAndStoppedAtIsNull(userId);
    }

    /** Makes a variant the member's effective one; an observation of that same variant stops. */
    @Transactional
    public void setEffective(UUID userId, String experimentKey, UUID variantId) {
        Experiment experiment = experiments.getExperiment(experimentKey)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Experiment not found"));
        ExperimentVariant variant = admin.forceVariantFor(experiment.getId(), userId, variantId);
        find(userId, experimentKey, variant.getKey()).ifPresent(this::stop);
    }

    private Optional<ExperimentObservation> find(UUID userId, String experimentKey, String variantKey) {
        return observations.findByUserIdAndExperimentKeyAndStoppedAtIsNull(userId, experimentKey).stream()
                .filter(o -> o.getVariantKey().equals(variantKey))
                .findFirst();
    }
}
