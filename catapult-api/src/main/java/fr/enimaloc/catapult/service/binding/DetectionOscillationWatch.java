package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.debug.MemberDebugService;
import fr.enimaloc.catapult.site.SiteRole;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spots a member whose detection keeps flipping (on 2026-11-29 Steam dropped Deadlock about 2.5 min in every 3) and
 * records what the platforms answer while it lasts.
 * <p>
 * Every cycle's raw answer is compared with the previous one, before the game-end grace hides the gaps: from
 * {@value #MIN_CHANGES_KEY} changes within {@value #WINDOW_KEY} minutes, the member is oscillating. The episode is
 * logged, counted under {@code catapult.detection.oscillations{channel}} for the Grafana alert, and the member's
 * debug mode is switched on (credentials kept, no browser page replayed) so the platform exchanges and the detection trace
 * are kept. Recording stops {@value #RECORD_KEY} minutes after the last change of the episode, and after
 * {@value #MAX_RECORD_KEY} minutes at most. A debug mode an admin switched on is never touched.
 * <p>
 * The provider cannot be trusted while it lasts, so the detection is held: {@link #observe} tells the scheduler to
 * apply nothing until the answer has stayed the same for {@value #RESUME_AFTER_KEY} minutes.
 */
@Slf4j
@Component
public class DetectionOscillationWatch {
    public static final String WINDOW_KEY = "app.detection.oscillation.window-minutes";
    public static final String MIN_CHANGES_KEY = "app.detection.oscillation.min-changes";
    public static final String RECORD_KEY = "app.detection.oscillation.record-minutes";
    public static final String MAX_RECORD_KEY = "app.detection.oscillation.max-record-minutes";
    public static final String RESUME_AFTER_KEY = "app.detection.oscillation.resume-after-minutes";
    static final String METRIC = "catapult.detection.oscillations";

    private final Environment env;
    private final MeterRegistry meterRegistry;
    private final MemberDebugService debugService;
    private final SiteRole siteRole;

    private final Map<UUID, Track> tracks = new ConcurrentHashMap<>();
    /** The members whose debug mode this watch switched on, with when it started and when it stops. */
    private final Map<UUID, Recording> recordings = new ConcurrentHashMap<>();

    public DetectionOscillationWatch(Environment env, MeterRegistry meterRegistry, MemberDebugService debugService,
                                     SiteRole siteRole) {
        this.env = env;
        this.meterRegistry = meterRegistry;
        this.debugService = debugService;
        this.siteRole = siteRole;
    }

    private static final class Track {
        String lastAnswer;
        final Deque<Instant> changes = new ArrayDeque<>();
        boolean oscillating;
    }

    private record Recording(Instant startedAt, Instant until) {}

    /**
     * Notes the answer of one detection cycle of {@code user}, dated {@code now}. True when it must not be applied:
     * the member is oscillating and the answer changed less than {@value #RESUME_AFTER_KEY} minutes ago.
     */
    public boolean observe(UserAccount user, Optional<DetectedGame> detected, Instant now) {
        String answer = detected.map(DetectionOscillationWatch::identity).orElse("");
        Track track = tracks.computeIfAbsent(user.getId(), id -> new Track());
        synchronized (track) {
            if (track.lastAnswer != null && !track.lastAnswer.equals(answer)) {
                track.changes.addLast(now);
            }
            track.lastAnswer = answer;
            Instant windowStart = now.minus(Duration.ofMinutes(setting(WINDOW_KEY, 20)));
            while (!track.changes.isEmpty() && track.changes.peekFirst().isBefore(windowStart)) {
                track.changes.pollFirst();
            }

            if (!track.oscillating && track.changes.size() >= setting(MIN_CHANGES_KEY, 8)) {
                track.oscillating = true;
                startEpisode(user, track.changes.size(), now);
            } else if (track.oscillating && track.changes.isEmpty()) {
                track.oscillating = false;
                log.info("Detection of user {} ({}) is stable again", user.getId(), channel(user));
            }
            if (!track.oscillating) {
                return false;
            }
            extendRecording(user.getId(), now);
            Instant lastChange = track.changes.peekLast();
            return lastChange != null
                && now.isBefore(lastChange.plus(Duration.ofMinutes(setting(RESUME_AFTER_KEY, 5))));
        }
    }

    private void startEpisode(UserAccount user, int changes, Instant now) {
        Counter.builder(METRIC)
            .description("Episodes of a member's game detection flipping back and forth")
            .tag("channel", channel(user))
            .register(meterRegistry)
            .increment();
        boolean recording = debugService.enableAutomatically(user.getId()).isPresent();
        if (recording) {
            recordings.put(user.getId(), new Recording(now, now.plus(Duration.ofMinutes(setting(RECORD_KEY, 30)))));
        }
        log.warn("Detection of user {} ({}) is oscillating: {} changes in {} min — {}", user.getId(), channel(user),
            changes, setting(WINDOW_KEY, 20),
            recording ? "recording its exchanges in its debug mode" : "its debug mode was already on");
    }

    /** Keeps an automatic recording going while the episode lasts, within its maximum length. */
    private void extendRecording(UUID userId, Instant now) {
        recordings.computeIfPresent(userId, (id, r) -> {
            Instant cap = r.startedAt().plus(Duration.ofMinutes(setting(MAX_RECORD_KEY, 120)));
            Instant until = now.plus(Duration.ofMinutes(setting(RECORD_KEY, 30)));
            return new Recording(r.startedAt(), until.isAfter(cap) ? cap : until);
        });
    }

    /**
     * Stops the automatic recordings that are over. Also stops one left by an earlier run of the application (an
     * automatic debug mode this run does not track) once it is older than the maximum length.
     */
    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    public void stopFinishedRecordings() {
        stopFinishedRecordings(Instant.now());
    }

    void stopFinishedRecordings(Instant now) {
        if (!siteRole.isActive()) {
            return;
        }
        recordings.forEach((userId, r) -> {
            if (!now.isBefore(r.until())) {
                recordings.remove(userId);
                debugService.disableAutomatic(userId);
                log.info("Stopped recording the exchanges of user {}: its detection oscillation is over", userId);
            }
        });
        Instant leftoverCutoff = now.minus(Duration.ofMinutes(setting(MAX_RECORD_KEY, 120)));
        debugService.automaticSessions().stream()
            .filter(s -> !recordings.containsKey(s.getUserId()) && s.getEnabledAt().isBefore(leftoverCutoff))
            .forEach(s -> {
                debugService.disableAutomatic(s.getUserId());
                log.info("Stopped the leftover automatic recording of user {}", s.getUserId());
            });
    }

    /** What the cycle saw, as compared from one cycle to the next: the game's source, or "" for none. */
    private static String identity(DetectedGame game) {
        String id = game.getSourceId() != null ? game.getSourceId() : game.getSourceName();
        return game.getSourceType() + ":" + id;
    }

    /** The member's Twitch login, public and readable in an alert; the id when there is none. */
    private static String channel(UserAccount user) {
        return user.getTwitchUsername() != null ? user.getTwitchUsername() : String.valueOf(user.getId());
    }

    /** A positive setting, read on each call so an override applies live; the default when unreadable. */
    private long setting(String key, long fallback) {
        String raw = env.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            return Math.max(1, Long.parseLong(raw.trim()));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
