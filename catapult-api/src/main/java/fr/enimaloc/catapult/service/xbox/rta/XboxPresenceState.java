package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;

import java.util.List;
import java.util.Optional;

/**
 * A member's last known Xbox presence, trusted only while their realtime socket is subscribed and has signalled no
 * change since it was read. Each change bumps a generation, so a REST read that raced with a change is stored but
 * leaves the state dirty. Starts unhealthy and dirty.
 */
public final class XboxPresenceState {

    private boolean healthy;
    private boolean dirty = true;
    private long generation;
    private List<XboxActiveTitle> presence;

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

    /** The presence, when the socket is healthy and nothing changed since it was stored. */
    public synchronized Optional<List<XboxActiveTitle>> cleanPresence() {
        return healthy && !dirty && presence != null ? Optional.of(presence) : Optional.empty();
    }

    /** Stores a presence read over REST; clears the dirty flag only if no change was signalled since {@code generationBeforeFetch}. */
    public synchronized void storeIfUnchanged(long generationBeforeFetch, List<XboxActiveTitle> presence) {
        this.presence = List.copyOf(presence);
        if (generation == generationBeforeFetch) {
            dirty = false;
        }
    }
}
