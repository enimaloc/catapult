package fr.enimaloc.catapult.service.stream;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.stream.StreamSession;
import fr.enimaloc.catapult.event.StreamOfflineEvent;
import fr.enimaloc.catapult.event.StreamOnlineEvent;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.template.StreamTemplateStates;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Compares what Twitch says is live with the last stream remembered for the member, at every EventSub (re)connection,
 * so a start or end missed while this site was on standby is handled once, and one the other site already handled is not.
 */
@Slf4j
@Service
public class StreamCatchUp {

    /** The stream Twitch reports as live. */
    public record LiveStream(String id, Instant startedAt, GoLive seed) {
        public LiveStream(String id, Instant startedAt) {
            this(id, startedAt, null);
        }
    }

    /** What the live stream has on Twitch, to seed the stream state with; {@code mature} as Twitch flags it. */
    public record GoLive(String title, String categoryId, String categoryName, boolean mature) {}

    private final StreamSessionService streamSessionService;
    private final StreamStateService streamStateService;
    private final GameStateService gameStateService;
    private final ApplicationEventPublisher eventPublisher;
    private final StreamTemplateStates templateStates;
    private final Clock clock;

    /** Helix /streams can trail EventSub by a few minutes: an offline answer this soon after a start is not an end. */
    static final Duration HELIX_LAG_GRACE = Duration.ofMinutes(5);

    @Autowired
    public StreamCatchUp(StreamSessionService streamSessionService, StreamStateService streamStateService,
                         GameStateService gameStateService, ApplicationEventPublisher eventPublisher,
                         StreamTemplateStates templateStates) {
        this(streamSessionService, streamStateService, gameStateService, eventPublisher, templateStates,
                Clock.systemUTC());
    }

    StreamCatchUp(StreamSessionService streamSessionService, StreamStateService streamStateService,
                  GameStateService gameStateService, ApplicationEventPublisher eventPublisher,
                  StreamTemplateStates templateStates, Clock clock) {
        this.streamSessionService = streamSessionService;
        this.streamStateService = streamStateService;
        this.gameStateService = gameStateService;
        this.eventPublisher = eventPublisher;
        this.templateStates = templateStates;
        this.clock = clock;
    }

    public void reconcile(UserAccount user, Optional<LiveStream> live) {
        Optional<StreamSession> session = streamSessionService.find(user);
        if (live.isPresent()) {
            reconcileLive(user, live.get(), session);
        } else if (session.isPresent() && session.get().isOngoing()
                && session.get().getStartedAt().plus(HELIX_LAG_GRACE).isAfter(clock.instant())) {
            log.debug("Helix reports user {} offline right after a start — taken as lag", user.getId());
            streamStateService.restoreLive(user, true);
        } else if (session.isPresent() && session.get().isOngoing()) {
            log.info("Catching up the end of the stream of user {} missed while away", user.getId());
            streamStateService.setLive(user, false);
            templateStates.clear(user);
            // The real end time is unknown here, so the moment of the catch-up stands in for it
            streamSessionService.recordEnd(user, clock.instant());
            eventPublisher.publishEvent(new StreamOfflineEvent(this, user));
        } else {
            streamStateService.restoreLive(user, false);
        }
    }

    private void reconcileLive(UserAccount user, LiveStream stream, Optional<StreamSession> session) {
        if (session.isEmpty()) {
            // First run with the marker: remember the stream without announcing it
            streamSessionService.recordStart(user, stream.id(), stream.startedAt());
            restoreOngoingLive(user);
        } else if (session.get().isOngoing() && stream.id().equals(session.get().getStreamId())) {
            restoreOngoingLive(user);
        } else if (!session.get().isOngoing() && stream.id().equals(session.get().getStreamId())) {
            // Stream ids are never reused: Helix still lists the broadcast that already ended
            streamStateService.restoreLive(user, false);
        } else {
            log.info("Catching up the start of stream {} of user {} missed while away", stream.id(), user.getId());
            streamSessionService.recordStart(user, stream.id(), stream.startedAt());
            // Before the stream is marked live: the messages of its start read the state
            GoLive seed = stream.seed();
            if (seed != null) {
                templateStates.seedGoLive(user, seed.title(), seed.categoryId(), seed.categoryName(), seed.mature());
            }
            streamStateService.setLive(user, true);
            eventPublisher.publishEvent(new StreamOnlineEvent(this, user));
        }
    }

    /**
     * Puts back the live state of a stream already handled. When this instance did not know it was live (a takeover,
     * a restart), a poll may already have seen the channel offline, kept its binding pending and remembered the game:
     * forgetting the game makes the next poll detect it again, now live, and apply it.
     */
    private void restoreOngoingLive(UserAccount user) {
        boolean knownLive = streamStateService.isLive(user);
        streamStateService.restoreLive(user, true);
        if (!knownLive) {
            gameStateService.clearState(user);
        }
    }
}
