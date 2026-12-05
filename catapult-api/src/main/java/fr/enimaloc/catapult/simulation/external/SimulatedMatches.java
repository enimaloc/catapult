package fr.enimaloc.catapult.simulation.external;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * The matches a simulated publisher account has played since the server started, so that its stats move as a
 * player's would and the game events follow them: one every {@link #EVERY}, two won then one lost.
 */
final class SimulatedMatches {

    static final Duration EVERY = Duration.ofMinutes(10);

    private final Clock clock;
    private final Instant start;

    SimulatedMatches(Clock clock) {
        this.clock = clock;
        this.start = clock.instant();
    }

    int played() {
        return (int) (Duration.between(start, clock.instant()).toSeconds() / EVERY.toSeconds());
    }

    /** Every third match is lost. */
    int won() {
        return played() - lost();
    }

    int lost() {
        return played() / 3;
    }

    /** Whether the {@code n}th match (from 1) was lost: every third one, as {@link #lost()} counts them. */
    boolean lostMatch(int n) {
        return n % 3 == 0;
    }

    /** {@code base}, plus {@code gain} for each match won, minus {@code loss} for each one lost. */
    int rating(int base, int gain, int loss) {
        return base + won() * gain - lost() * loss;
    }

    /** When the {@code n}th match (from 1) ended. */
    Instant endOf(int n) {
        return start.plus(EVERY.multipliedBy(n));
    }
}
