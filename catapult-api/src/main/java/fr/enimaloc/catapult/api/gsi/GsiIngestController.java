package fr.enimaloc.catapult.api.gsi;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.gsi.GsiIngestService;
import fr.enimaloc.catapult.service.gsi.GsiIngestService.Outcome;
import fr.enimaloc.catapult.service.gsi.GsiProperties;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * Where CS2 and Dota 2 post their state (Game State Integration). No Spring authentication: the member's token is
 * in the body. Answers 200 to anything readable, whatever became of it (the game only retries on failures), 400 to
 * a body that is not a JSON object, and 413 to a body over {@code catapult.gsi.max-body-bytes}, refused before it is
 * parsed.
 */
@Hidden
@RestController
@RequiredArgsConstructor
public class GsiIngestController {

    public static final String PATH = "/api/gsi";

    private final GsiIngestService ingest;
    private final GsiProperties properties;

    @PostMapping(PATH)
    public ResponseEntity<Void> receive(HttpServletRequest request) {
        int max = properties.getMaxBodyBytes();
        if (request.getContentLengthLong() > max) {
            throw tooLarge(max);
        }
        byte[] body;
        try {
            // One byte over the limit is enough to know the body is over it, without reading all of it
            body = request.getInputStream().readNBytes(max + 1);
        } catch (IOException e) {
            return ResponseEntity.badRequest().build();
        }
        if (body.length > max) {
            throw tooLarge(max);
        }
        Outcome outcome = ingest.receive(body);
        return outcome == Outcome.UNREADABLE ? ResponseEntity.badRequest().build() : ResponseEntity.ok().build();
    }

    private static ApiProblem tooLarge(int max) {
        return new ApiProblem(ErrorCode.PAYLOAD_TOO_LARGE, "Body over " + max + " bytes");
    }
}
