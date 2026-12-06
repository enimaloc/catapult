package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.getter.DetectedGame;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Reads a member's achievements and stats on one provider, for the game played now. */
public interface StatsReader {

    ProviderKey provider();

    /**
     * Whether this provider follows {@code game}: a store or a console only the games detected on it, a publisher
     * only the games it knows ({@code igdbId} may be null). Never calls out.
     */
    boolean covers(DetectedGame game, String igdbId);

    /**
     * What to read for {@code game} on this provider (its id there), once per game session; empty when nothing. Also
     * asked for a game it does not cover, when an admin chose this provider for it.
     */
    Optional<Resolved> resolve(UserAccount user, DetectedGame game, String igdbId);

    /** Whether its readings can hold unlocked achievements: if not, the achievements line alone does not read it. */
    default boolean producesAchievements() {
        return false;
    }

    /** Whether its readings can hold finished matches: if not, the match line alone does not read it. */
    default boolean producesMatches() {
        return false;
    }

    /**
     * The rating change {@code match} brought (lpDelta, eloDelta...), read again once right now since the ranks
     * behind the readings are cached; merged into the match's detail before it is sent. Empty when it failed, did
     * not move or the provider has none.
     */
    default Optional<Map<String, Object>> ratingDelta(UserAccount user, Resolved target, Match match) {
        return Optional.empty();
    }

    /**
     * One reading; {@code ruleStats} are the extra stats the member's rules follow (Steam's per-game stats).
     * {@code matches}: whether the finished matches are wanted (the match line goes somewhere and the reader
     * {@linkplain #producesMatches() has some}); when not, the reader makes no match call and its snapshot holds no
     * match, and a failure of the matches alone never skips the reading.
     */
    ReadResult read(UserAccount user, Resolved target, Set<String> ruleStats, boolean matches);

    /**
     * A reading of the finished matches alone, for a session that ended: no stats are read, so a stats failure
     * cannot hide a match; the snapshot holds neither achievements nor stats. Skipped when no match was read (the
     * previous reading stays the reference). By default, a reading with the matches.
     */
    default ReadResult readMatches(UserAccount user, Resolved target) {
        return read(user, target, Set.of(), true);
    }

    /**
     * The provider's id of the game; a publisher read again by the detected game keeps it ({@code game},
     * {@code igdbId}), null for the others.
     */
    record Resolved(ProviderKey provider, String targetId, DetectedGame game, String igdbId) {

        public Resolved(ProviderKey provider, String targetId) {
            this(provider, targetId, null, null);
        }
    }

    sealed interface ReadResult {
        record Ok(Snapshot snapshot) implements ReadResult {
        }

        /**
         * Nothing read this time (outage, quota, private): the previous reading stays the reference.
         * {@code refusedLocally}: refused before any request was sent (a limiter slot taken, a share spent), so the
         * poller tries it again at its next tick rather than a cadence later.
         */
        record Skipped(String reason, boolean refusedLocally) implements ReadResult {

            public Skipped(String reason) {
                this(reason, false);
            }
        }
    }
}
