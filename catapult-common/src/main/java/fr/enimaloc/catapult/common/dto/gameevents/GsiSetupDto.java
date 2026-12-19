package fr.enimaloc.catapult.common.dto.gameevents;

import java.time.Instant;
import java.util.Map;

/**
 * Where a member stands with the Game State Integration: whether they have a token, and for each game (by its slug,
 * cs2 or dota2) when its last payload was received (null when none was, or none for 10 minutes).
 */
public record GsiSetupDto(boolean tokenExists, Map<String, GsiGameStatusDto> games) {

    /** One game's reception: {@code lastReceivedAt} counts the payloads ignored for being off live. */
    public record GsiGameStatusDto(Instant lastReceivedAt) {
    }
}
