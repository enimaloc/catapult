package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.getter.DetectedGame;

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

    /** One reading; {@code ruleStats} are the extra stats the member's rules follow (Steam's per-game stats). */
    ReadResult read(UserAccount user, Resolved target, Set<String> ruleStats);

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

        /** Nothing read this time (outage, quota, private): the previous reading stays the reference. */
        record Skipped(String reason) implements ReadResult {
        }
    }
}
