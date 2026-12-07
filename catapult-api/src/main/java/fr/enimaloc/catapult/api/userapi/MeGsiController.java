package fr.enimaloc.catapult.api.userapi;

import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.gameevents.GameEventsGate;
import fr.enimaloc.catapult.service.gsi.GsiGame;
import fr.enimaloc.catapult.service.gsi.GsiStateStore;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.node.ObjectNode;

import java.util.UUID;

/**
 * The live state CS2 and Dota 2 send for the token owner (Game State Integration), as the game sent it without its
 * {@code auth} block: the last one, kept 10 minutes after it came in, and a stream of each new one. Refused with
 * feature_disabled while the game events experiment is closed to the member. Version 3 and later only.
 */
@RestController
@RequestMapping(path = ApiV2.ME_GSI_PATH, version = ApiV2.VERSION_3 + "+")
@RequiredArgsConstructor
@Tag(name = "Me — game state", description = "The live state CS2 and Dota 2 send while you play (Game State "
        + "Integration, set up from your channel's game events), by your personal API token (Authorization: "
        + "Bearer cat_… or catr_…).")
public class MeGsiController {

    private static final String GAME_DESCRIPTION = "The game: cs2 or dota2.";

    private final GsiStateStore store;
    private final GameEventsGate gate;
    private final ApiUserResolver userResolver;

    @GetMapping
    @Operation(summary = "Get the last state your game sent",
            description = "The last payload the game sent, as it sent it (its auth block, your token, left out), "
                    + "plus receivedAt (ISO-8601): what the game reports, which depends on your configuration file "
                    + "and on whether you play or spectate. Kept 10 minutes after the last payload, live or not.")
    @ApiResponse(responseCode = "200", description = "The last state, with receivedAt.",
            content = @Content(mediaType = "application/json", schema = @Schema(type = "object")))
    @ApiResponse(responseCode = "403", description = "feature_disabled: game events are not offered to your "
            + "channel.", content = @Content)
    @ApiResponse(responseCode = "404", description = "no_state: nothing received from that game in the last 10 "
            + "minutes.", content = @Content)
    public ObjectNode latest(
            @AuthenticationPrincipal UUID userId,
            @Parameter(description = GAME_DESCRIPTION, in = ParameterIn.PATH, example = "cs2")
            @PathVariable String game) {
        GsiGame gsiGame = allowed(userId, game);
        return store.latest(userId, gsiGame).map(GsiStateStore::view)
                .orElseThrow(() -> new ApiProblem(ErrorCode.NO_STATE,
                        "No state received from " + gsiGame.slug() + " in the last 10 minutes"));
    }

    @GetMapping("/stream")
    @Operation(summary = "Stream the states your game sends",
            description = "Server-sent events: one \"state\" event at once with the last state "
                    + "when there is one (as GET /api/me/{game}), then one per state the game sends, and a comment "
                    + "every 30 s. A client that falls behind skips to the newest state. The stream ends after 25 minutes, "
                    + "and when one of your tokens is revoked or regenerated: reconnect (an EventSource does). At "
                    + "most 5 streams per game: opening a sixth closes the oldest.")
    @ApiResponse(responseCode = "200", description = "The event stream.",
            content = @Content(mediaType = "text/event-stream", schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "403", description = "feature_disabled: game events are not offered to your "
            + "channel.", content = @Content)
    public ResponseEntity<SseEmitter> stream(
            @AuthenticationPrincipal UUID userId,
            @Parameter(description = GAME_DESCRIPTION, in = ParameterIn.PATH, example = "cs2")
            @PathVariable String game,
            HttpMethod method) {
        GsiGame gsiGame = allowed(userId, game);
        // A proxy on the way must not hold the events back
        ResponseEntity.BodyBuilder ok = ResponseEntity.ok().header("X-Accel-Buffering", "no");
        if (method == HttpMethod.HEAD) {
            // The headers only: no stream opened, none of the member's taken
            return ok.contentType(MediaType.TEXT_EVENT_STREAM).build();
        }
        return ok.body(store.stream(userId, gsiGame));
    }

    /** The game named by {@code slug}, once the experiment is open to the token owner. */
    private GsiGame allowed(UUID userId, String slug) {
        gate.requireEnabled(userResolver.tokenOwner(userId));
        return GsiGame.ofSlug(slug).orElseThrow(() -> new ApiProblem(ErrorCode.NOT_FOUND, "Unknown game"));
    }
}
