package fr.enimaloc.catapult.common.dto.admin;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * An admin game mapping as catapult-api lists it: a detected game (platform + its ID) set to a Twitch category for
 * every streamer. {@code ccls} / {@code tws} are null when the bindings keep IGDB's, else the admin's (even empty).
 * {@code sourceName} is the game's most frequent detected name, null when it was never detected;
 * {@code bindingCount} the number of bindings that follow it (MAPPED); {@code updatedBy} the admin's Twitch login.
 * {@code ignoredByDefault}: the game's bindings are ignored, but those whose streamer chose; its category
 * ({@code twitchGameId}, {@code twitchGameName}) is then null when it sets none.
 * {@code igdbId}: the IGDB game the source is pinned to, null for none; {@code igdbGameName} its name when known.
 * {@code eventProviders}: the sources the game's events are read from, null when Catapult picks them.
 * {@code steamPrivateAdvised}: its streamers are advised to make the (Steam) game private on Steam.
 */
public record GameMappingDto(UUID id, String sourceType, String sourceId, String sourceName, String twitchGameId,
                             String twitchGameName, Set<String> ccls, Set<String> tws, long bindingCount,
                             Instant updatedAt, String updatedBy, Boolean ignoredByDefault,
                             String igdbId, String igdbGameName, Set<String> eventProviders,
                             Boolean steamPrivateAdvised) {

    /** Boxed so a catapult-api that predates them still reads (Jackson refuses a missing primitive): absent, false. */
    public GameMappingDto {
        ignoredByDefault = Boolean.TRUE.equals(ignoredByDefault);
        steamPrivateAdvised = Boolean.TRUE.equals(steamPrivateAdvised);
    }

    /** A mapping that advises nothing about Steam. */
    public GameMappingDto(UUID id, String sourceType, String sourceId, String sourceName, String twitchGameId,
                          String twitchGameName, Set<String> ccls, Set<String> tws, long bindingCount,
                          Instant updatedAt, String updatedBy, Boolean ignoredByDefault, String igdbId,
                          String igdbGameName, Set<String> eventProviders) {
        this(id, sourceType, sourceId, sourceName, twitchGameId, twitchGameName, ccls, tws, bindingCount, updatedAt,
                updatedBy, ignoredByDefault, igdbId, igdbGameName, eventProviders, false);
    }

    /** A mapping whose events come from the sources Catapult picks. */
    public GameMappingDto(UUID id, String sourceType, String sourceId, String sourceName, String twitchGameId,
                          String twitchGameName, Set<String> ccls, Set<String> tws, long bindingCount,
                          Instant updatedAt, String updatedBy, Boolean ignoredByDefault, String igdbId,
                          String igdbGameName) {
        this(id, sourceType, sourceId, sourceName, twitchGameId, twitchGameName, ccls, tws, bindingCount, updatedAt,
                updatedBy, ignoredByDefault, igdbId, igdbGameName, null, false);
    }

    /** A mapping that doesn't ignore its game and pins no IGDB game. */
    public GameMappingDto(UUID id, String sourceType, String sourceId, String sourceName, String twitchGameId,
                          String twitchGameName, Set<String> ccls, Set<String> tws, long bindingCount,
                          Instant updatedAt, String updatedBy) {
        this(id, sourceType, sourceId, sourceName, twitchGameId, twitchGameName, ccls, tws, bindingCount, updatedAt,
                updatedBy, false, null, null);
    }
}
