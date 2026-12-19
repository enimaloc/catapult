package fr.enimaloc.catapult.service.stream.external;

import fr.enimaloc.catapult.domain.stream.ExternalStreamSegment;
import fr.enimaloc.catapult.repository.stream.ExternalStreamSegmentRepository;
import fr.enimaloc.catapult.repository.stream.WatchedRaiderRepository;
import fr.enimaloc.catapult.service.stream.RecapPeriod;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps the timeline of the Twitch channels outside Catapult that raided a member: the periods spent on each category
 * of their live, so a later raid back can tell what the stream was made of. Only watched channels get periods, and at
 * most one period per channel is running.
 */
@Service
public class ExternalTimelineService {

    /** How long a raider stays under watch after a raid. */
    static final Duration WATCH = Duration.ofDays(30);

    private final WatchedRaiderRepository watched;
    private final ExternalStreamSegmentRepository segments;
    private final ExternalStreamsClient client;
    private final Clock clock;

    @Autowired
    public ExternalTimelineService(WatchedRaiderRepository watched, ExternalStreamSegmentRepository segments,
                                   ExternalStreamsClient client) {
        this(watched, segments, client, Clock.systemUTC());
    }

    public ExternalTimelineService(WatchedRaiderRepository watched, ExternalStreamSegmentRepository segments,
                                   ExternalStreamsClient client, Clock clock) {
        this.watched = watched;
        this.segments = segments;
        this.client = client;
        this.clock = clock;
    }

    /** Starts watching the channel for {@link #WATCH} from {@code at}, or extends its watch. */
    public void watch(String twitchId, String login, String displayName, Instant at) {
        watched.watch(twitchId, login, displayName, at.plus(WATCH), at);
    }

    /**
     * Records the state of a watched channel at {@code at} ({@code liveOrNull}: offline). A running period is kept
     * while the stream and its category are the same; otherwise it is closed at {@code at} and, if the channel is
     * live, a new one opens. The first period of a stream starts at the stream start (an assumed approximation, the
     * channel may have been on that category for less time), the following ones at {@code at}.
     */
    @Transactional
    public void observe(String twitchId, ExternalStream liveOrNull, Instant at) {
        Optional<ExternalStreamSegment> running = segments.findByTwitchIdAndEndedAtIsNull(twitchId);
        if (liveOrNull != null && running.isPresent()
                && Objects.equals(running.get().getStreamId(), liveOrNull.streamId())
                && Objects.equals(running.get().getCategoryId(), liveOrNull.categoryId())) {
            return;
        }
        running.ifPresent(segment -> close(segment, at));
        if (liveOrNull == null) {
            return;
        }
        boolean firstOfStream = segments
                .findByTwitchIdAndStreamIdOrderByStartedAtAsc(twitchId, liveOrNull.streamId()).isEmpty();
        ExternalStreamSegment opened = new ExternalStreamSegment();
        opened.setTwitchId(twitchId);
        opened.setStreamId(liveOrNull.streamId());
        opened.setCategoryId(liveOrNull.categoryId());
        opened.setCategoryName(liveOrNull.categoryName());
        opened.setStartedAt(firstOfStream ? liveOrNull.startedAt() : at);
        segments.save(opened);
    }

    /**
     * The recap of the channel's live. {@code full} uses the watched periods of the running stream when there are
     * some; otherwise (and for the preview) the current Helix category stands for the whole live, as a single line.
     * Empty when the channel is offline, when Helix cannot be read, or when there is nothing to say.
     */
    @Transactional(readOnly = true)
    public Optional<SessionRecap> recap(String twitchId, boolean full, Instant until) {
        if (full) {
            Optional<ExternalStreamSegment> running = segments.findByTwitchIdAndEndedAtIsNull(twitchId);
            if (running.isPresent()) {
                List<ExternalStreamSegment> periods = segments
                        .findByTwitchIdAndStreamIdOrderByStartedAtAsc(twitchId, running.get().getStreamId());
                return nonEmpty(SessionRecap.of(periods, until));
            }
        }
        ExternalStream live;
        try {
            live = client.liveStreams(Set.of(twitchId)).get(twitchId);
        } catch (ExternalStreamsUnavailableException e) {
            return Optional.empty();
        }
        if (live == null) {
            return Optional.empty();
        }
        return nonEmpty(SessionRecap.of(
                List.of(new RecapPeriod.SinglePeriod(live.categoryId(), live.categoryName(), live.startedAt())),
                until));
    }

    private static Optional<SessionRecap> nonEmpty(SessionRecap recap) {
        return recap.lines().isEmpty() ? Optional.empty() : Optional.of(recap);
    }

    /** Ends a period, never before its start; flushed so the next one does not meet it in the unique index. */
    private void close(ExternalStreamSegment segment, Instant at) {
        segment.setEndedAt(at.isBefore(segment.getStartedAt()) ? segment.getStartedAt() : at);
        segments.saveAndFlush(segment);
    }
}
