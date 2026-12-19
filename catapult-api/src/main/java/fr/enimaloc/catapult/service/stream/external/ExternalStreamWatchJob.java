package fr.enimaloc.catapult.service.stream.external;

import fr.enimaloc.catapult.domain.stream.WatchedRaider;
import fr.enimaloc.catapult.repository.stream.ExternalStreamSegmentRepository;
import fr.enimaloc.catapult.repository.stream.WatchedRaiderRepository;
import fr.enimaloc.catapult.site.SiteRole;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Follows the lives of the watched raiders outside Catapult, and drops what is no longer needed. */
@Slf4j
@Component
public class ExternalStreamWatchJob {

    static final Duration RETENTION = Duration.ofHours(24);

    private final WatchedRaiderRepository watched;
    private final ExternalStreamSegmentRepository segments;
    private final ExternalStreamsClient client;
    private final ExternalTimelineService timeline;
    private final SiteRole siteRole;
    private final Clock clock;

    @Autowired
    public ExternalStreamWatchJob(WatchedRaiderRepository watched, ExternalStreamSegmentRepository segments,
                                  ExternalStreamsClient client, ExternalTimelineService timeline,
                                  SiteRole siteRole) {
        this(watched, segments, client, timeline, siteRole, Clock.systemUTC());
    }

    ExternalStreamWatchJob(WatchedRaiderRepository watched, ExternalStreamSegmentRepository segments,
                           ExternalStreamsClient client, ExternalTimelineService timeline, SiteRole siteRole,
                           Clock clock) {
        this.watched = watched;
        this.segments = segments;
        this.client = client;
        this.timeline = timeline;
        this.siteRole = siteRole;
        this.clock = clock;
    }

    /** Reads every watched channel in one go; when Helix cannot be read the pass is skipped, periods stay open. */
    @Scheduled(fixedDelayString = "${catapult.raid.external.poll-interval:PT2M}")
    public void poll() {
        if (!siteRole.isActive()) {
            return;
        }
        Instant now = clock.instant();
        List<String> ids = watched.findByWatchUntilAfter(now).stream().map(WatchedRaider::getTwitchId).toList();
        if (ids.isEmpty()) {
            return;
        }
        Map<String, ExternalStream> live;
        try {
            live = client.liveStreams(ids);
        } catch (ExternalStreamsUnavailableException e) {
            log.warn("Skipping the watch pass, Helix could not be read: {}", e.getMessage());
            return;
        }
        for (String id : ids) {
            try {
                timeline.observe(id, live.get(id), now);
            } catch (RuntimeException e) {
                log.warn("Could not record the live of watched raider {}", id, e);
            }
        }
    }

    @Scheduled(cron = "0 20 3 * * *")
    @Transactional
    public void purge() {
        if (!siteRole.isActive()) {
            return;
        }
        Instant now = clock.instant();
        int periods = segments.deleteByEndedAtBefore(now.minus(RETENTION));
        int expired = watched.deleteByWatchUntilBefore(now);
        if (periods > 0 || expired > 0) {
            log.info("Purged {} raider periods and {} expired watches", periods, expired);
        }
    }
}
