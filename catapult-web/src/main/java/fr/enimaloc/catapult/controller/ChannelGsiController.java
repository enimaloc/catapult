package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.gameevents.GsiSetupDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.CustomBindingSave;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * Browser-facing relay of the owner's Game State Integration setup (a game card's "live events" block) to
 * catapult-api: whether a token exists and when each game last reported, a new token, and a game's configuration
 * file as a download. A refusal keeps catapult-api's status (403 experiment closed) and its {@code code}; 502 when
 * unreachable.
 */
@RestController
@RequiredArgsConstructor
public class ChannelGsiController {
    private final ApiService apiService;

    @GetMapping("/channel/{username}/gsi")
    public ResponseEntity<?> setup(@PathVariable String username) {
        CustomBindingSave<GsiSetupDto> result = apiService.gsiSetup(username);
        if (result.ok() && result.body() != null) return ResponseEntity.ok(result.body());
        return refusal(result);
    }

    @PostMapping("/channel/{username}/gsi/token")
    public ResponseEntity<Void> regenerate(@PathVariable String username) {
        return ApiStatus.answer(apiService.regenerateGsiToken(username));
    }

    /** The file, saved by the browser under the name the game looks for; creates the owner's token when none. */
    @GetMapping("/channel/{username}/gsi/{game}.cfg")
    public ResponseEntity<?> file(@PathVariable String username, @PathVariable String game) {
        CustomBindingSave<String> result = apiService.gsiConfigFile(username, game);
        if (!result.ok() || result.body() == null) return refusal(result);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("gamestate_integration_catapult.cfg").build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(result.body());
    }

    private static ResponseEntity<?> refusal(CustomBindingSave<?> result) {
        int status = result.status() >= 200 && result.status() < 600 && !result.ok()
                ? result.status() : HttpStatus.BAD_GATEWAY.value();
        ResponseEntity.BodyBuilder response = ResponseEntity.status(status);
        if (result.code() == null) return response.build();
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setProperty(ErrorCode.PROPERTY, result.code().code());
        return response.body(problem);
    }
}
