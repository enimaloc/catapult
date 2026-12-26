package fr.enimaloc.catapult.common.dto.admin;

import java.util.Set;

/**
 * Creates or changes an admin game mapping. {@code ccls} / {@code tws}: null keeps IGDB's, a set (even empty)
 * replaces them. {@code applyLive}: also update now the channels live on this game, else their bindings only serve
 * the next detection. {@code ignoredByDefault}: the game's bindings are ignored, but those whose streamer chose; the
 * category is then optional (none: the bindings keep IGDB's). {@code igdbId}: the IGDB game the
 * source is pinned to, null for none. {@code eventProviders}: the sources the game's events are read from (provider
 * wire names, see {@link fr.enimaloc.catapult.common.dto.gameevents.GameEventProviders}); null keeps Catapult's
 * choice, a set (even empty) replaces it. A mapping that sets them needs no category either.
 * {@code steamPrivateAdvised} (Steam games only): its streamers are advised to make it private on Steam; such a
 * mapping needs no category either.
 */
public record GameMappingRequest(String sourceType, String sourceId, String twitchGameId, String twitchGameName,
                                 Set<String> ccls, Set<String> tws, boolean applyLive, Boolean ignoredByDefault,
                                 String igdbId, Set<String> eventProviders, Boolean steamPrivateAdvised) {

    /** Boxed so a body without them still reads (Jackson refuses a missing primitive): absent, false. */
    public GameMappingRequest {
        ignoredByDefault = Boolean.TRUE.equals(ignoredByDefault);
        steamPrivateAdvised = Boolean.TRUE.equals(steamPrivateAdvised);
    }

    /** A request that advises nothing about Steam. */
    public GameMappingRequest(String sourceType, String sourceId, String twitchGameId, String twitchGameName,
                              Set<String> ccls, Set<String> tws, boolean applyLive, Boolean ignoredByDefault,
                              String igdbId, Set<String> eventProviders) {
        this(sourceType, sourceId, twitchGameId, twitchGameName, ccls, tws, applyLive, ignoredByDefault, igdbId,
                eventProviders, false);
    }

    /** A request that keeps Catapult's event sources. */
    public GameMappingRequest(String sourceType, String sourceId, String twitchGameId, String twitchGameName,
                              Set<String> ccls, Set<String> tws, boolean applyLive, Boolean ignoredByDefault,
                              String igdbId) {
        this(sourceType, sourceId, twitchGameId, twitchGameName, ccls, tws, applyLive, ignoredByDefault, igdbId, null);
    }

    /** A request that doesn't ignore the game and pins no IGDB game. */
    public GameMappingRequest(String sourceType, String sourceId, String twitchGameId, String twitchGameName,
                              Set<String> ccls, Set<String> tws, boolean applyLive) {
        this(sourceType, sourceId, twitchGameId, twitchGameName, ccls, tws, applyLive, false, null);
    }
}
