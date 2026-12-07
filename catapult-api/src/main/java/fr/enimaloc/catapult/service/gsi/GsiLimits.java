package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.service.gameevents.GameEvent;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

/**
 * Bounds on what one payload may announce: the counters come from the member's game client, so a forged payload
 * must not make a differ loop or flood the destinations.
 */
@Slf4j
final class GsiLimits {

    /** A counter rising by more than this in one payload is taken as a new reference, not as that many events. */
    static final int MAX_COUNTER_STEP = 10;
    /** The most events one payload produces; the rest is dropped. */
    static final int MAX_EVENTS = 30;

    private GsiLimits() {
    }

    /** How much a counter rose; 0 when unknown, lower, or risen by more than {@link #MAX_COUNTER_STEP}. */
    static int step(Integer was, Integer is) {
        if (was == null || is == null) {
            return 0;
        }
        long step = (long) is - was;
        return step < 0 || step > MAX_COUNTER_STEP ? 0 : (int) step;
    }

    /** The events, at most {@link #MAX_EVENTS} of them. */
    static List<GameEvent> capped(List<GameEvent> events) {
        if (events.size() <= MAX_EVENTS) {
            return List.copyOf(events);
        }
        log.debug("Dropped {} GSI events over the limit of {} per payload", events.size() - MAX_EVENTS, MAX_EVENTS);
        return List.copyOf(events.subList(0, MAX_EVENTS));
    }
}
