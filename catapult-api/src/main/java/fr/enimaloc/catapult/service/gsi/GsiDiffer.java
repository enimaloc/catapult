package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.service.gameevents.GameEvent;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;

/**
 * Turns the successive Game State Integration payloads of a member into live events, for one game. The caller keeps
 * two previous payloads per member and game: {@code previousOwn}, the last one whose {@code player} block was the
 * member, and {@code previousAny}, the last one of the member's client whatever it showed. Null previous payloads
 * make {@code current} a reference (nothing is told). A match ending in {@code current} started at
 * {@code matchStartedAt}, null when unknown.
 */
public interface GsiDiffer {

    List<GameEvent> diff(JsonNode previousOwn, JsonNode previousAny, JsonNode current, String memberSteamId,
                         Instant matchStartedAt);
}
