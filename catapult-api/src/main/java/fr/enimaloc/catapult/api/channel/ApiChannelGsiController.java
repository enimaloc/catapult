package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.api.ApiPaths;
import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.dto.gameevents.GsiSetupDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.service.gameevents.GameEventsGate;
import fr.enimaloc.catapult.service.gsi.GsiConfigFile;
import fr.enimaloc.catapult.service.gsi.GsiGame;
import fr.enimaloc.catapult.service.gsi.GsiStateStore;
import fr.enimaloc.catapult.service.gsi.GsiTokenService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The owner's setup of the Game State Integration, behind the game-events experiment (403 otherwise): whether a
 * token exists and when each game last reported, a new token, and the configuration file of a game (which creates
 * the token when there is none yet).
 */
@RestController
@RequestMapping(ApiPaths.USER + "/gsi")
public class ApiChannelGsiController {

    private final ApiUserResolver userResolver;
    private final GameEventsGate gate;
    private final GsiTokenService tokens;
    private final GsiStateStore store;
    private final String publicBaseUrl;

    public ApiChannelGsiController(ApiUserResolver userResolver, GameEventsGate gate, GsiTokenService tokens,
                                   GsiStateStore store, @Value("${app.base-url:}") String publicBaseUrl) {
        this.userResolver = userResolver;
        this.gate = gate;
        this.tokens = tokens;
        this.store = store;
        this.publicBaseUrl = publicBaseUrl;
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @GetMapping
    public GsiSetupDto setup(@PathVariable UUID userId) {
        UserAccount user = owner(userId);
        Map<String, GsiSetupDto.GsiGameStatusDto> games = new LinkedHashMap<>();
        for (GsiGame game : GsiGame.values()) {
            games.put(game.slug(), new GsiSetupDto.GsiGameStatusDto(store.lastAccepted(user.getId(), game).orElse(null)));
        }
        return new GsiSetupDto(tokens.current(user).isPresent(), games);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void regenerate(@PathVariable UUID userId) {
        tokens.regenerate(owner(userId));
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @GetMapping("/{game}.cfg")
    public ResponseEntity<byte[]> file(@PathVariable UUID userId, @PathVariable String game) {
        UserAccount user = owner(userId);
        GsiGame gsiGame = GsiGame.ofSlug(game).orElseThrow(() -> new ApiProblem(ErrorCode.NOT_FOUND, "Unknown game"));
        String token = tokens.current(user).orElseGet(() -> tokens.regenerate(user));
        byte[] body = GsiConfigFile.render(gsiGame, token, publicBaseUrl).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(GsiConfigFile.FILE_NAME).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(body);
    }

    private UserAccount owner(UUID userId) {
        UserAccount user = userResolver.user(userId);
        gate.requireEnabled(user);
        return user;
    }
}
