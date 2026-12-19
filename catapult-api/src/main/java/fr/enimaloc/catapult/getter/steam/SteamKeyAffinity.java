package fr.enimaloc.catapult.getter.steam;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The pooled key each member's game was seen through, kept while the game lasts.
 *
 * <p>Steam only shows some games to keys whose account can play them: on 2026-12-18, Deadlock (invite-only)
 * was in the player summary under one key of the pool and absent under the nine others, so a rotation over
 * ten keys saw it once in ten polls (every 5 min) and the detection kept ending the game. A key that saw a
 * member's game is therefore asked again for that member when the rotation sees no game, and an empty answer
 * from any other key says nothing about it. Several keys seeing the game does not mean every key does (two
 * pool keys may belong to accounts that own it), so the pin stays until its own key sees no game: a game every
 * key sees costs one more call, when it ends.
 *
 * <p>In memory only: detection runs on one instance, and a restart just goes back to the rotation until a
 * key sees the game again.
 */
final class SteamKeyAffinity {

    private final SteamApiKeyRotator rotator;
    private final Map<String, String> keyBySteamId = new ConcurrentHashMap<>();

    SteamKeyAffinity(SteamApiKeyRotator rotator) {
        this.rotator = rotator;
    }

    /** The key {@code steamId}'s game was first seen through, unless the admin has since removed it from the pool. */
    Optional<String> pinnedKey(String steamId) {
        String key = keyBySteamId.get(steamId);
        if (key == null) return Optional.empty();
        if (!rotator.contains(key)) {
            keyBySteamId.remove(steamId, key);
            return Optional.empty();
        }
        return Optional.of(key);
    }

    /**
     * Notes the answer that pooled {@code key} gave for {@code steamId}: {@code playing} when Steam showed a
     * game. Only called for a successful call (a failure or a 429 tells nothing).
     */
    void record(String steamId, String key, boolean playing) {
        if (playing) {
            keyBySteamId.putIfAbsent(steamId, key);
        } else {
            // only the pinned key can tell the game is over: another one may just not see it
            keyBySteamId.remove(steamId, key);
        }
    }
}
