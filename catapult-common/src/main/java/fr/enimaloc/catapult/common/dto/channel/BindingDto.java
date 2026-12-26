package fr.enimaloc.catapult.common.dto.channel;

import java.util.List;
import java.util.Set;

/**
 * A game binding; {@code boxArtUrl} is its Twitch category's box art as Twitch names it, null when not known;
 * {@code extensions} is its Twitch extension layout (empty: it changes nothing); {@code title} is its own stream
 * title, null when it uses the channel-wide one. A game variant's binding (Battle.net {@code WoW:Forever}) names its
 * parent game in {@code parentName} (null: not a variant) and the parent's binding in {@code parentBindingId} (null: the
 * channel has none). {@code steamPrivateAdvice}: an admin advises making its (Steam) game private on Steam, and its
 * streamer hasn't said it is done.
 */
public record BindingDto(
        String id,
        String status,
        String sourceType,
        String sourceName,
        String twitchGameId,
        String twitchGameName,
        boolean ignored,
        boolean cclEnabled,
        Set<String> ccls,
        boolean twEnabled,
        boolean twOverride,
        Set<String> tws,
        String boxArtUrl,
        List<ExtensionSlotDto> extensions,
        String title,
        String parentName,
        String parentBindingId,
        Boolean steamPrivateAdvice
) {
    /** Boxed so a catapult-api that predates it still reads (Jackson refuses a missing primitive): absent, false. */
    public BindingDto {
        steamPrivateAdvice = Boolean.TRUE.equals(steamPrivateAdvice);
    }

    /** A binding with no Steam private advice pending. */
    public BindingDto(String id, String status, String sourceType, String sourceName, String twitchGameId,
                      String twitchGameName, boolean ignored, boolean cclEnabled, Set<String> ccls,
                      boolean twEnabled, boolean twOverride, Set<String> tws, String boxArtUrl,
                      List<ExtensionSlotDto> extensions, String title, String parentName, String parentBindingId) {
        this(id, status, sourceType, sourceName, twitchGameId, twitchGameName, ignored, cclEnabled, ccls,
                twEnabled, twOverride, tws, boxArtUrl, extensions, title, parentName, parentBindingId, false);
    }

    /** A binding that is no game variant. */
    public BindingDto(String id, String status, String sourceType, String sourceName, String twitchGameId,
                      String twitchGameName, boolean ignored, boolean cclEnabled, Set<String> ccls,
                      boolean twEnabled, boolean twOverride, Set<String> tws, String boxArtUrl,
                      List<ExtensionSlotDto> extensions, String title) {
        this(id, status, sourceType, sourceName, twitchGameId, twitchGameName, ignored, cclEnabled, ccls,
                twEnabled, twOverride, tws, boxArtUrl, extensions, title, null, null);
    }

    /** A binding without a title of its own. */
    public BindingDto(String id, String status, String sourceType, String sourceName, String twitchGameId,
                      String twitchGameName, boolean ignored, boolean cclEnabled, Set<String> ccls,
                      boolean twEnabled, boolean twOverride, Set<String> tws, String boxArtUrl,
                      List<ExtensionSlotDto> extensions) {
        this(id, status, sourceType, sourceName, twitchGameId, twitchGameName, ignored, cclEnabled, ccls,
                twEnabled, twOverride, tws, boxArtUrl, extensions, null);
    }

    /** A binding with its box art and no extension layout. */
    public BindingDto(String id, String status, String sourceType, String sourceName, String twitchGameId,
                      String twitchGameName, boolean ignored, boolean cclEnabled, Set<String> ccls,
                      boolean twEnabled, boolean twOverride, Set<String> tws, String boxArtUrl) {
        this(id, status, sourceType, sourceName, twitchGameId, twitchGameName, ignored, cclEnabled, ccls,
                twEnabled, twOverride, tws, boxArtUrl, List.of(), null);
    }

    /** A binding whose category's box art isn't known (live events, the mock). */
    public BindingDto(String id, String status, String sourceType, String sourceName, String twitchGameId,
                      String twitchGameName, boolean ignored, boolean cclEnabled, Set<String> ccls,
                      boolean twEnabled, boolean twOverride, Set<String> tws) {
        this(id, status, sourceType, sourceName, twitchGameId, twitchGameName, ignored, cclEnabled, ccls,
                twEnabled, twOverride, tws, null, List.of(), null);
    }
}
