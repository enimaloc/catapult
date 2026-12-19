package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * A member's last known Xbox presence, trusted only while their realtime socket is subscribed and has signalled no
 * change since it was read. Each change bumps a generation, so a REST read that raced with a change is stored but
 * leaves the state dirty. A presence is trusted for {@link #MAX_AGE} at most. Starts unhealthy and dirty.
 *
 * <p>A presence without any game read over REST is never trusted: the {@code /devices} subscription only signals a
 * device going on or off, so a game started on a console already on, or brought back after Xbox briefly showed the
 * account offline, would stay unseen until the presence expires. A presence a realtime source stored
 * ({@link #storeRealtime}: a {@code richpresence} event carries the game) is trusted even empty.
 */
public final class XboxPresenceState {

    /** How long a presence with no signalled change is trusted before it is read again. */
    public static final Duration MAX_AGE = Duration.ofMinutes(10);

    private final Clock clock;
    private boolean healthy;
    private boolean dirty = true;
    private long generation;
    private List<XboxActiveTitle> presence;
    private Instant storedAt;
    /** Where the presence comes from: {@code rest}, or the realtime source that stored it. */
    private String origin = "rest";

    public XboxPresenceState() {
        this(Clock.systemUTC());
    }

    public XboxPresenceState(Clock clock) {
        this.clock = clock;
    }

    public synchronized void markHealthy() {
        healthy = true;
    }

    /** The socket is gone: what it might have missed is unknown, so the presence must be read again. */
    public synchronized void markUnhealthy() {
        healthy = false;
        markDirty();
    }

    public synchronized boolean healthy() {
        return healthy;
    }

    public synchronized void markDirty() {
        dirty = true;
        generation++;
    }

    public synchronized long generation() {
        return generation;
    }

    /** The presence, when the socket is healthy, nothing changed since it was stored and it is not {@link #MAX_AGE} old. */
    public synchronized Optional<List<XboxActiveTitle>> cleanPresence() {
        return trusted() && !expired() ? Optional.of(presence) : Optional.empty();
    }

    /**
     * The presence, when nothing changed since it was stored but it is {@link #MAX_AGE} old or more: the switch
     * from one game to another does not always produce an event, so it is read again, but RTA does signal a game
     * being left, so an empty answer then does not end it.
     */
    public synchronized Optional<List<XboxActiveTitle>> expiredPresence() {
        return trusted() && expired() ? Optional.of(presence) : Optional.empty();
    }

    /** Starts the presence's age again without changing it, unless a change was signalled since {@code generationBeforeFetch}. */
    public synchronized void confirmUnchanged(long generationBeforeFetch) {
        if (generation == generationBeforeFetch && presence != null) {
            storedAt = clock.instant();
        }
    }

    private boolean trusted() {
        return healthy && !dirty && presence != null && (!presence.isEmpty() || !"rest".equals(origin));
    }

    /** Where the stored presence comes from: {@code rest}, {@code rta-richpresence} or {@code rta-friend}. */
    public synchronized String origin() {
        return origin;
    }

    /**
     * Stores a presence a realtime event carried ({@code origin} names the source): it is current, so it is trusted
     * as is, even without any game. A REST read asked before it is outdated: its later store keeps the state dirty.
     */
    public synchronized void storeRealtime(List<XboxActiveTitle> presence, String origin) {
        generation++;
        this.presence = List.copyOf(presence);
        this.storedAt = clock.instant();
        this.origin = origin;
        dirty = false;
    }

    private boolean expired() {
        return !storedAt.plus(MAX_AGE).isAfter(clock.instant());
    }

    /** Stores a presence read over REST; clears the dirty flag only if no change was signalled since {@code generationBeforeFetch}. */
    public synchronized void storeIfUnchanged(long generationBeforeFetch, List<XboxActiveTitle> presence) {
        if (generation != generationBeforeFetch && !"rest".equals(origin)) {
            // A realtime event came during the read: it is newer than this answer
            return;
        }
        this.presence = List.copyOf(presence);
        this.storedAt = clock.instant();
        this.origin = "rest";
        if (generation == generationBeforeFetch) {
            dirty = false;
        }
    }
}
