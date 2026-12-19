package fr.enimaloc.catapult.service.stream.external;

import fr.enimaloc.catapult.domain.stream.WatchedRaider;
import fr.enimaloc.catapult.repository.stream.ExternalStreamSegmentRepository;
import fr.enimaloc.catapult.repository.stream.WatchedRaiderRepository;
import fr.enimaloc.catapult.site.SiteRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ExternalStreamWatchJobTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");

    private final WatchedRaiderRepository watched = mock(WatchedRaiderRepository.class);
    private final ExternalStreamSegmentRepository segments = mock(ExternalStreamSegmentRepository.class);
    private final ExternalStreamsClient client = mock(ExternalStreamsClient.class);
    private final ExternalTimelineService timeline = mock(ExternalTimelineService.class);
    private final SiteRole siteRole = mock(SiteRole.class);
    private ExternalStreamWatchJob job;

    @BeforeEach
    void setUp() {
        when(siteRole.isActive()).thenReturn(true);
        job = new ExternalStreamWatchJob(watched, segments, client, timeline, siteRole,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static WatchedRaider raider(String id) {
        WatchedRaider r = new WatchedRaider();
        r.setTwitchId(id);
        return r;
    }

    @Test
    void pollObservesEveryWatchedRaider() {
        when(watched.findByWatchUntilAfter(NOW)).thenReturn(List.of(raider("a"), raider("b")));
        ExternalStream live = new ExternalStream("a", "s1", "c1", "Chess", NOW);
        when(client.liveStreams(any(Collection.class))).thenReturn(Map.of("a", live));

        job.poll();

        verify(timeline).observe("a", live, NOW);
        verify(timeline).observe("b", null, NOW);
    }

    @Test
    void oneFailingRaiderDoesNotStopTheOthers() {
        when(watched.findByWatchUntilAfter(NOW)).thenReturn(List.of(raider("a"), raider("b")));
        when(client.liveStreams(any(Collection.class))).thenReturn(Map.of());
        doThrow(new IllegalStateException("boom")).when(timeline).observe(eq("a"), any(), any());

        job.poll();

        verify(timeline).observe("b", null, NOW);
    }

    @Test
    void unavailableHelixLeavesPeriodsOpen() {
        when(watched.findByWatchUntilAfter(NOW)).thenReturn(List.of(raider("a")));
        when(client.liveStreams(any(Collection.class))).thenThrow(new ExternalStreamsUnavailableException("429"));

        job.poll();

        verify(timeline, never()).observe(any(), any(), any());
    }

    @Test
    void nothingWatchedSkipsHelix() {
        when(watched.findByWatchUntilAfter(NOW)).thenReturn(List.of());

        job.poll();

        verifyNoInteractions(client, timeline);
    }

    @Test
    void inactiveSiteDoesNothing() {
        when(siteRole.isActive()).thenReturn(false);

        job.poll();
        job.purge();

        verifyNoInteractions(watched, segments, client, timeline);
    }

    @Test
    void purgeDropsOldPeriodsAndExpiredWatches() {
        job.purge();

        verify(segments).deleteByEndedAtBefore(NOW.minus(Duration.ofHours(24)));
        verify(watched).deleteByWatchUntilBefore(NOW);
    }
}
