package fr.enimaloc.catapult.service.enrichment.osu;

import fr.enimaloc.catapult.service.enrichment.EnrichmentProperties;
import fr.enimaloc.catapult.service.enrichment.FetchBudget;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Outbound limiter of the osu! API calls (the token requests included), in memory: a sliding one-minute window of
 * {@code per-minute} calls that refuses (osu! asks for no more than 60 a minute), and a spacing of
 * {@code 1 / per-minute} minute between two calls that waits ("generally 1 request per second"). The slot is reserved
 * under the lock and the wait happens outside it; a slot more than {@link #MAX_WAIT} away is refused. A 429 answer
 * {@linkplain #pause pauses} every call. Not shared with the presence detection: osu! is detected by the platforms,
 * never through its API.
 */
@Component
public class OsuRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    /** The longest wait for a slot (a renewal, its check and two reads in a row); beyond it the call is refused. */
    static final Duration MAX_WAIT = Duration.ofSeconds(5);

    /** Waits; {@link Thread#sleep(Duration)} outside of tests. */
    @FunctionalInterface
    interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    private final Clock clock;
    private final Sleeper sleeper;
    private final int cap;
    private final Duration spacing;
    private final Deque<Instant> calls = new ArrayDeque<>();
    private Instant pausedUntil = Instant.MIN;

    @Autowired
    public OsuRateLimiter(EnrichmentProperties properties) {
        this(properties, Clock.systemUTC());
    }

    OsuRateLimiter(EnrichmentProperties properties, Clock clock) {
        this(properties, clock, Thread::sleep);
    }

    OsuRateLimiter(EnrichmentProperties properties, Clock clock, Sleeper sleeper) {
        this.clock = clock;
        this.sleeper = sleeper;
        this.cap = Math.max(1, properties.osuPerMinute());
        this.spacing = Duration.ofMillis(60_000L / cap);
    }

    /** The budget every osu! call is taken from; its {@code tryAcquire} may block up to {@link #MAX_WAIT}. */
    public FetchBudget budget() {
        return new FetchBudget() {
            @Override
            public boolean tryAcquire() {
                return acquire();
            }

            @Override
            public Duration retryAfter() {
                return retryAfterOf();
            }
        };
    }

    /** Refuses every call for {@code duration} (osu! answered 429). */
    public synchronized void pause(Duration duration) {
        Instant until = clock.instant().plus(duration);
        if (until.isAfter(pausedUntil)) {
            pausedUntil = until;
        }
    }

    public synchronized boolean paused() {
        return clock.instant().isBefore(pausedUntil);
    }

    /** Takes a slot only if it is free now, never waiting; false otherwise (no slot taken). */
    public boolean tryAcquireNow() {
        return reserve(Duration.ZERO) != null;
    }

    private boolean acquire() {
        Duration wait = reserve(MAX_WAIT);
        if (wait == null) {
            return false;
        }
        if (!wait.isZero()) {
            try {
                sleeper.sleep(wait);
            } catch (InterruptedException e) {
                // the slot stays reserved: it only makes the next call wait a little longer
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    /**
     * Reserves the next free slot at most {@code maxWait} away; how long to wait for it, or null when the call is
     * refused.
     */
    private synchronized Duration reserve(Duration maxWait) {
        Instant now = clock.instant();
        if (now.isBefore(pausedUntil)) {
            return null;
        }
        evict(now);
        if (calls.size() >= cap) {
            return null;
        }
        Instant slot = now;
        if (!calls.isEmpty() && calls.peekLast().plus(spacing).isAfter(now)) {
            slot = calls.peekLast().plus(spacing);
        }
        Duration wait = Duration.between(now, slot);
        if (wait.compareTo(maxWait) > 0) {
            return null;
        }
        calls.addLast(slot);
        return wait;
    }

    private synchronized Duration retryAfterOf() {
        Instant now = clock.instant();
        if (now.isBefore(pausedUntil)) {
            return Duration.between(now, pausedUntil);
        }
        evict(now);
        Instant free = now;
        if (calls.size() >= cap && !calls.isEmpty()) {
            free = calls.peekFirst().plus(WINDOW);
        }
        if (!calls.isEmpty() && calls.peekLast().plus(spacing).isAfter(free)) {
            free = calls.peekLast().plus(spacing);
        }
        Duration left = Duration.between(now, free);
        return left.compareTo(Duration.ofSeconds(1)) < 0 ? Duration.ofSeconds(1) : left;
    }

    private void evict(Instant now) {
        Instant limit = now.minus(WINDOW);
        while (!calls.isEmpty() && !calls.peekFirst().isAfter(limit)) {
            calls.removeFirst();
        }
    }
}
