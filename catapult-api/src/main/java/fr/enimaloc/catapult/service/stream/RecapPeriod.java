package fr.enimaloc.catapult.service.stream;

import java.time.Instant;

/**
 * A period of a live as {@link SessionRecap} reads it, whether it comes from a member or from a channel outside
 * Catapult.
 */
public interface RecapPeriod {

    String getCategoryId();

    String getCategoryName();

    /** The detected game, or null when none is known (always the case outside Catapult). */
    String getGameName();

    Instant getStartedAt();

    /** When the period ended, or null while it is still running. */
    Instant getEndedAt();

    /** The current category since the start of the live, still running. */
    record SinglePeriod(String categoryId, String categoryName, Instant startedAt) implements RecapPeriod {

        @Override
        public String getCategoryId() {
            return categoryId;
        }

        @Override
        public String getCategoryName() {
            return categoryName;
        }

        @Override
        public String getGameName() {
            return null;
        }

        @Override
        public Instant getStartedAt() {
            return startedAt;
        }

        @Override
        public Instant getEndedAt() {
            return null;
        }
    }
}
