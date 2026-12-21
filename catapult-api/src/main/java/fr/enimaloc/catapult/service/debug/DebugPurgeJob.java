package fr.enimaloc.catapult.service.debug;

import fr.enimaloc.catapult.domain.debug.MemberDebugSession;
import fr.enimaloc.catapult.repository.debug.DebugExchangeRepository;
import fr.enimaloc.catapult.repository.debug.MemberDebugSessionRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentObservationRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentObservationSampleRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Deletes the exchanges, the experiment observations, and the session, of members whose debug mode ended more than 30 days ago. */
@Slf4j
@Component
public class DebugPurgeJob {

    private static final Duration RETENTION_AFTER_DISABLE = MemberDebugService.RETENTION_AFTER_DISABLE;

    private final MemberDebugSessionRepository sessions;
    private final DebugExchangeRepository exchanges;
    private final ExperimentObservationRepository observations;
    private final ExperimentObservationSampleRepository observationSamples;
    private final Clock clock;

    @Autowired
    public DebugPurgeJob(MemberDebugSessionRepository sessions, DebugExchangeRepository exchanges,
                         ExperimentObservationRepository observations,
                         ExperimentObservationSampleRepository observationSamples) {
        this(sessions, exchanges, observations, observationSamples, Clock.systemUTC());
    }

    DebugPurgeJob(MemberDebugSessionRepository sessions, DebugExchangeRepository exchanges,
                  ExperimentObservationRepository observations,
                  ExperimentObservationSampleRepository observationSamples, Clock clock) {
        this.sessions = sessions;
        this.exchanges = exchanges;
        this.observations = observations;
        this.observationSamples = observationSamples;
        this.clock = clock;
    }

    @Scheduled(cron = "0 30 4 * * *")
    @Transactional
    public void run() {
        Instant cutoff = Instant.now(clock).minus(RETENTION_AFTER_DISABLE);
        List<MemberDebugSession> expired = sessions.findByActiveFalseAndDisabledAtBefore(cutoff);
        if (expired.isEmpty()) {
            return;
        }
        List<UUID> userIds = expired.stream().map(MemberDebugSession::getUserId).toList();
        exchanges.deleteByUserIdIn(userIds);
        observationSamples.deleteByUserIdIn(userIds);
        observations.deleteByUserIdIn(userIds);
        sessions.deleteAll(expired);
        log.info("Purged the debug records of {} member(s)", expired.size());
    }
}
