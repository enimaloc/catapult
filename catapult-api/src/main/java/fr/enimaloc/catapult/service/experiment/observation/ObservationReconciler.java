package fr.enimaloc.catapult.service.experiment.observation;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.Experiment;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservation;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentObservationRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentObservationSampleRepository;
import fr.enimaloc.catapult.service.debug.DebugMemberRegistry;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import fr.enimaloc.catapult.site.SiteRole;
import fr.enimaloc.catapult.site.SiteRoleChangedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Runs the observed variants, and the effective variant beside them, on the active instance only. The admin writes
 * the observations; this reads them every minute (and on a role change) and starts or stops the adapters to match.
 */
@Slf4j
@Component
public class ObservationReconciler {

    private record Running(UUID userId, String experimentKey, String variantKey) {}

    /** What should run: the variant, and the observation behind it (null for the effective variant). */
    private record Wanted(UserAccount member, ObservedVariant variant, UUID observationId) {}

    private final ExperimentObservationRepository observations;
    private final ExperimentObservationSampleRepository samples;
    private final ExperimentObservationService service;
    private final ObservableExperiments adapters;
    private final ExperimentService experiments;
    private final DebugMemberRegistry debug;
    private final UserAccountRepository users;
    private final SiteRole siteRole;
    private final Clock clock;
    private final Map<Running, Wanted> running = new ConcurrentHashMap<>();

    @Autowired
    public ObservationReconciler(ExperimentObservationRepository observations,
                                 ExperimentObservationSampleRepository samples, ExperimentObservationService service,
                                 ObservableExperiments adapters, ExperimentService experiments,
                                 DebugMemberRegistry debug, UserAccountRepository users, SiteRole siteRole) {
        this(observations, samples, service, adapters, experiments, debug, users, siteRole, Clock.systemUTC());
    }

    ObservationReconciler(ExperimentObservationRepository observations, ExperimentObservationSampleRepository samples,
                          ExperimentObservationService service, ObservableExperiments adapters,
                          ExperimentService experiments, DebugMemberRegistry debug, UserAccountRepository users,
                          SiteRole siteRole, Clock clock) {
        this.observations = observations;
        this.samples = samples;
        this.service = service;
        this.adapters = adapters;
        this.experiments = experiments;
        this.debug = debug;
        this.users = users;
        this.siteRole = siteRole;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.experiment.observation.reconcile-ms:60000}")
    public synchronized void reconcile() {
        if (!siteRole.isActive()) {
            stopAll();
            return;
        }
        Map<Running, Wanted> wanted = new HashMap<>();
        Map<List<Object>, List<ExperimentObservation>> byMemberAndExperiment = observations.findByStoppedAtIsNull()
                .stream()
                .collect(Collectors.groupingBy(o -> List.of(o.getUserId(), o.getExperimentKey())));
        byMemberAndExperiment.values().forEach(group -> {
            try {
                wanted.putAll(wanted(group));
            } catch (RuntimeException e) {
                log.warn("Observation of {} for member {} not reconciled: {}",
                        group.getFirst().getExperimentKey(), group.getFirst().getUserId(), e.toString());
            }
        });

        for (Running r : Set.copyOf(running.keySet())) {
            Wanted now = wanted.get(r);
            // a variant that switched between observed and effective restarts with its new role (and sink)
            if (now == null || !now.variant().equals(running.get(r).variant())) stop(r);
        }
        wanted.forEach((r, w) -> {
            if (!running.containsKey(r)) start(r, w);
        });
    }

    /** The variants one member's observations of one experiment should run; stops the ones that no longer hold. */
    private Map<Running, Wanted> wanted(List<ExperimentObservation> group) {
        UUID userId = group.getFirst().getUserId();
        String experimentKey = group.getFirst().getExperimentKey();
        Optional<UserAccount> member = users.findById(userId);
        boolean holds = adapters.of(experimentKey).isPresent()
                && member.isPresent()
                && debug.modeOf(userId).isPresent()
                && experiments.getExperiment(experimentKey)
                        .filter(e -> e.getStatus() == Experiment.Status.ACTIVE).isPresent();
        if (!holds) {
            group.forEach(o -> service.stop(o.getId()));
            return Map.of();
        }
        Optional<String> effective = experiments.getVariantKey(member.get(), experimentKey);
        Map<Running, Wanted> wanted = new HashMap<>();
        for (ExperimentObservation o : group) {
            if (effective.filter(o.getVariantKey()::equals).isPresent()) {
                service.stop(o.getId());
            } else if (o.getSuspendedReason() == null) {
                wanted.put(new Running(userId, experimentKey, o.getVariantKey()),
                        new Wanted(member.get(), new ObservedVariant(o.getVariantKey(), false), o.getId()));
            }
        }
        if (!wanted.isEmpty() && effective.isPresent()) {
            wanted.put(new Running(userId, experimentKey, effective.get()),
                    new Wanted(member.get(), new ObservedVariant(effective.get(), true), null));
        }
        return wanted;
    }

    private void start(Running r, Wanted w) {
        ObservableExperiment adapter = adapters.of(r.experimentKey()).orElseThrow();
        try {
            adapter.start(w.member(), w.variant(), sink(r, w.observationId()));
            running.put(r, w);
        } catch (RuntimeException e) {
            log.warn("Observation of {} variant {} for member {} did not start: {}",
                    r.experimentKey(), r.variantKey(), r.userId(), e.toString());
        }
    }

    private void stop(Running r) {
        if (running.remove(r) == null) return;
        adapters.of(r.experimentKey()).ifPresent(adapter -> {
            try {
                adapter.stop(r.userId(), r.variantKey());
            } catch (RuntimeException e) {
                log.warn("Observation of {} variant {} for member {} did not stop cleanly: {}",
                        r.experimentKey(), r.variantKey(), r.userId(), e.toString());
            }
        });
    }

    private ObservationSink sink(Running r, UUID observationId) {
        return new ObservationSink() {
            @Override
            public void sample(String payloadJson) {
                if (debug.modeOf(r.userId()).isEmpty()) return;
                ExperimentObservationSample sample = new ExperimentObservationSample();
                sample.setUserId(r.userId());
                sample.setExperimentKey(r.experimentKey());
                sample.setVariantKey(r.variantKey());
                sample.setAt(clock.instant());
                sample.setPayload(payloadJson);
                samples.save(sample);
            }

            @Override
            public void suspend(String reason) {
                if (observationId == null) {
                    // the effective variant's shadow runs only for its observers: suspending them all stops it too,
                    // so it no longer spends the member's calls (a 429 there would skip the member's own detection)
                    log.info("Effective variant {} of {} suspended ({}): its observations are suspended",
                            r.variantKey(), r.experimentKey(), reason);
                    for (Running other : Set.copyOf(running.keySet())) {
                        Wanted w = running.get(other);
                        if (w == null || !other.userId().equals(r.userId())
                                || !other.experimentKey().equals(r.experimentKey())) continue;
                        if (w.observationId() != null) service.suspend(w.observationId(), reason);
                        stop(other);
                    }
                    return;
                }
                service.suspend(observationId, reason);
                stop(r);
            }
        };
    }

    @EventListener
    public void onSiteRoleChanged(SiteRoleChangedEvent event) {
        if (event.isActive()) {
            reconcile();
        } else {
            stopAll();
        }
    }

    public synchronized void stopAll() {
        Set.copyOf(running.keySet()).forEach(this::stop);
    }
}
