package fr.enimaloc.catapult.service.stream.external;

import fr.enimaloc.catapult.domain.stream.ExternalStreamSegment;
import fr.enimaloc.catapult.repository.stream.ExternalStreamSegmentRepository;
import fr.enimaloc.catapult.repository.stream.WatchedRaiderRepository;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExternalTimelineServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Instant STREAM_START = NOW.minus(Duration.ofHours(2));

    private final WatchedRaiderRepository watched = mock(WatchedRaiderRepository.class);
    private final ExternalStreamSegmentRepository segments = mock(ExternalStreamSegmentRepository.class);
    private final ExternalStreamsClient client = mock(ExternalStreamsClient.class);
    private ExternalTimelineService service;

    @BeforeEach
    void setUp() {
        service = new ExternalTimelineService(watched, segments, client, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static ExternalStream live(String streamId, String categoryId, String categoryName) {
        return new ExternalStream("t1", streamId, categoryId, categoryName, STREAM_START);
    }

    private static ExternalStreamSegment segment(String streamId, String categoryId, String name, Instant start,
                                                 Instant end) {
        ExternalStreamSegment s = new ExternalStreamSegment();
        s.setTwitchId("t1");
        s.setStreamId(streamId);
        s.setCategoryId(categoryId);
        s.setCategoryName(name);
        s.setStartedAt(start);
        s.setEndedAt(end);
        return s;
    }

    @Test
    void watchKeepsTheRaiderForThirtyDays() {
        service.watch("t1", "login", "Login", NOW);

        verify(watched).watch("t1", "login", "Login", NOW.plus(Duration.ofDays(30)), NOW);
    }

    @Test
    void firstObservationStartsAtStreamStart() {
        when(segments.findByTwitchIdAndEndedAtIsNull("t1")).thenReturn(Optional.empty());
        when(segments.findByTwitchIdAndStreamIdOrderByStartedAtAsc("t1", "s1")).thenReturn(List.of());

        service.observe("t1", live("s1", "c1", "Chess"), NOW);

        ArgumentCaptor<ExternalStreamSegment> saved = ArgumentCaptor.forClass(ExternalStreamSegment.class);
        verify(segments).save(saved.capture());
        assertThat(saved.getValue().getStartedAt()).isEqualTo(STREAM_START);
        assertThat(saved.getValue().getStreamId()).isEqualTo("s1");
        assertThat(saved.getValue().getCategoryId()).isEqualTo("c1");
        assertThat(saved.getValue().getEndedAt()).isNull();
    }

    @Test
    void sameStreamSameCategoryKeepsPeriod() {
        when(segments.findByTwitchIdAndEndedAtIsNull("t1"))
                .thenReturn(Optional.of(segment("s1", "c1", "Chess", STREAM_START, null)));

        service.observe("t1", live("s1", "c1", "Chess"), NOW);

        verify(segments, never()).save(any());
        verify(segments, never()).saveAndFlush(any());
    }

    @Test
    void categoryChangeClosesAndOpens() {
        ExternalStreamSegment running = segment("s1", "c1", "Chess", STREAM_START, null);
        when(segments.findByTwitchIdAndEndedAtIsNull("t1")).thenReturn(Optional.of(running));
        when(segments.findByTwitchIdAndStreamIdOrderByStartedAtAsc("t1", "s1")).thenReturn(List.of(running));

        service.observe("t1", live("s1", "c2", "Doom"), NOW);

        assertThat(running.getEndedAt()).isEqualTo(NOW);
        ArgumentCaptor<ExternalStreamSegment> opened = ArgumentCaptor.forClass(ExternalStreamSegment.class);
        var order = inOrder(segments);
        order.verify(segments).saveAndFlush(running);
        order.verify(segments).save(opened.capture());
        assertThat(opened.getValue().getStartedAt()).isEqualTo(NOW);
        assertThat(opened.getValue().getCategoryId()).isEqualTo("c2");
    }

    @Test
    void newStreamSameCategoryOpensNewPeriod() {
        ExternalStreamSegment running = segment("s1", "c1", "Chess", STREAM_START.minus(Duration.ofDays(1)), null);
        when(segments.findByTwitchIdAndEndedAtIsNull("t1")).thenReturn(Optional.of(running));
        when(segments.findByTwitchIdAndStreamIdOrderByStartedAtAsc("t1", "s2")).thenReturn(List.of());

        service.observe("t1", live("s2", "c1", "Chess"), NOW);

        assertThat(running.getEndedAt()).isEqualTo(NOW);
        ArgumentCaptor<ExternalStreamSegment> opened = ArgumentCaptor.forClass(ExternalStreamSegment.class);
        verify(segments).save(opened.capture());
        assertThat(opened.getValue().getStreamId()).isEqualTo("s2");
        assertThat(opened.getValue().getStartedAt()).isEqualTo(STREAM_START);
    }

    @Test
    void offlineClosesOpenPeriod() {
        ExternalStreamSegment running = segment("s1", "c1", "Chess", STREAM_START, null);
        when(segments.findByTwitchIdAndEndedAtIsNull("t1")).thenReturn(Optional.of(running));

        service.observe("t1", null, NOW);

        assertThat(running.getEndedAt()).isEqualTo(NOW);
        verify(segments).saveAndFlush(running);
        verify(segments, never()).save(any());
    }

    @Test
    void fullRecapUsesWatchedPeriods() {
        ExternalStreamSegment first = segment("s1", "c1", "Chess", NOW.minus(Duration.ofHours(2)),
                NOW.minus(Duration.ofHours(1)));
        ExternalStreamSegment second = segment("s1", "c2", "Doom", NOW.minus(Duration.ofHours(1)), null);
        when(client.liveStreams(Set.of("t1"))).thenReturn(Map.of("t1", live("s1", "c2", "Doom")));
        when(segments.findByTwitchIdAndStreamIdOrderByStartedAtAsc("t1", "s1")).thenReturn(List.of(first, second));

        Optional<SessionRecap> recap = service.recap("t1", true, NOW);

        assertThat(recap).isPresent();
        assertThat(recap.get().lines()).hasSize(2);
    }

    @Test
    void fullRecapIgnoresPeriodsOfAnotherStream() {
        ExternalStreamSegment old = segment("A", "c1", "Chess", NOW.minus(Duration.ofHours(5)), null);
        when(segments.findByTwitchIdAndEndedAtIsNull("t1")).thenReturn(Optional.of(old));
        when(segments.findByTwitchIdAndStreamIdOrderByStartedAtAsc("t1", "A")).thenReturn(List.of(old));
        when(segments.findByTwitchIdAndStreamIdOrderByStartedAtAsc("t1", "B")).thenReturn(List.of());
        when(client.liveStreams(Set.of("t1"))).thenReturn(Map.of("t1", live("B", "c2", "Doom")));

        Optional<SessionRecap> recap = service.recap("t1", true, NOW);

        assertThat(recap).isPresent();
        assertThat(recap.get().lines()).hasSize(1);
        assertThat(recap.get().lines().get(0).categoryName()).isEqualTo("Doom");
    }

    @Test
    void fullRecapFallsBackToHelixWithoutPeriods() {
        when(segments.findByTwitchIdAndStreamIdOrderByStartedAtAsc("t1", "s1")).thenReturn(List.of());
        when(client.liveStreams(Set.of("t1"))).thenReturn(Map.of("t1", live("s1", "c1", "Chess")));

        Optional<SessionRecap> recap = service.recap("t1", true, NOW);

        assertThat(recap).isPresent();
        assertThat(recap.get().lines()).hasSize(1);
        assertThat(recap.get().lines().get(0).categoryName()).isEqualTo("Chess");
    }

    @Test
    void previewIsASingleLineFromHelix() {
        when(client.liveStreams(Set.of("t1"))).thenReturn(Map.of("t1", live("s1", "c1", "Chess")));

        Optional<SessionRecap> recap = service.recap("t1", false, NOW);

        assertThat(recap).isPresent();
        assertThat(recap.get().lines()).hasSize(1);
        verify(segments, never()).findByTwitchIdAndEndedAtIsNull(any());
    }

    @Test
    void offlineRaiderGivesNoRecap() {
        when(client.liveStreams(Set.of("t1"))).thenReturn(Map.of());

        assertThat(service.recap("t1", true, NOW)).isEmpty();
    }

    @Test
    void helixUnavailableUsesRecentOpenPeriod() {
        ExternalStreamSegment running = segment("s1", "c1", "Chess", NOW.minus(Duration.ofHours(3)), null);
        when(client.liveStreams(Set.of("t1"))).thenThrow(new ExternalStreamsUnavailableException("down"));
        when(segments.findByTwitchIdAndEndedAtIsNull("t1")).thenReturn(Optional.of(running));
        when(segments.findByTwitchIdAndStreamIdOrderByStartedAtAsc("t1", "s1")).thenReturn(List.of(running));

        Optional<SessionRecap> recap = service.recap("t1", true, NOW);

        assertThat(recap).isPresent();
        assertThat(recap.get().lines()).hasSize(1);
    }

    @Test
    void helixUnavailableIgnoresOldOpenPeriod() {
        ExternalStreamSegment running = segment("s1", "c1", "Chess", NOW.minus(Duration.ofHours(49)), null);
        when(client.liveStreams(Set.of("t1"))).thenThrow(new ExternalStreamsUnavailableException("down"));
        when(segments.findByTwitchIdAndEndedAtIsNull("t1")).thenReturn(Optional.of(running));

        assertThat(service.recap("t1", true, NOW)).isEmpty();
    }

    @Test
    void helixUnavailablePreviewUsesRecentOpenPeriod() {
        ExternalStreamSegment first = segment("s1", "c0", "Go", NOW.minus(Duration.ofHours(5)),
                NOW.minus(Duration.ofHours(3)));
        ExternalStreamSegment running = segment("s1", "c1", "Chess", NOW.minus(Duration.ofHours(3)), null);
        when(client.liveStreams(Set.of("t1"))).thenThrow(new ExternalStreamsUnavailableException("down"));
        when(segments.findByTwitchIdAndEndedAtIsNull("t1")).thenReturn(Optional.of(running));
        when(segments.findByTwitchIdAndStreamIdOrderByStartedAtAsc("t1", "s1")).thenReturn(List.of(first, running));

        Optional<SessionRecap> recap = service.recap("t1", false, NOW);

        assertThat(recap).isPresent();
        assertThat(recap.get().lines()).hasSize(1);
        assertThat(recap.get().lines().get(0).categoryName()).isEqualTo("Chess");
        assertThat(recap.get().total()).isEqualTo(Duration.ofHours(5));
    }

    @Test
    void helixUnavailablePreviewWithoutOpenPeriodIsEmpty() {
        when(client.liveStreams(Set.of("t1"))).thenThrow(new ExternalStreamsUnavailableException("down"));
        when(segments.findByTwitchIdAndEndedAtIsNull("t1")).thenReturn(Optional.empty());

        assertThat(service.recap("t1", false, NOW)).isEmpty();
    }
}
