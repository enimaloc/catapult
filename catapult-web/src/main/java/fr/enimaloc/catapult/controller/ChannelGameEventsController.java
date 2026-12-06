package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.CustomBindingSave;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Browser-facing relay of a game card's event rules and event routes, and of the default routes, to catapult-api (the session JWT never reaches the browser).
 * Each answers catapult-api's own outcome, 502 when unreachable, with the refusal's {@code code} for the page to
 * translate (403 experiment closed, 404 unknown card or rule, 409 limit reached, 400 invalid).
 */
@RestController
@RequiredArgsConstructor
public class ChannelGameEventsController {
    private final ApiService apiService;

    @GetMapping("/channel/{username}/bindings/{bindingId}/event-rules")
    public ResponseEntity<?> state(@PathVariable String username, @PathVariable UUID bindingId) {
        return relay(apiService.gameEventRules(username, bindingId));
    }

    @PostMapping("/channel/{username}/bindings/{bindingId}/event-rules")
    public ResponseEntity<?> add(@PathVariable String username, @PathVariable UUID bindingId,
                                 @RequestBody GameEventRuleRequest body) {
        return relay(apiService.addGameEventRule(username, bindingId, body));
    }

    @PostMapping("/channel/{username}/bindings/{bindingId}/event-rules/{ruleId}/delete")
    public ResponseEntity<Void> delete(@PathVariable String username, @PathVariable UUID bindingId,
                                       @PathVariable UUID ruleId) {
        return ApiStatus.answer(apiService.deleteGameEventRule(username, bindingId, ruleId));
    }

    @GetMapping("/channel/{username}/bindings/{bindingId}/event-routes")
    public ResponseEntity<?> routes(@PathVariable String username, @PathVariable UUID bindingId) {
        return relay(apiService.gameEventRoutes(username, bindingId));
    }

    @PutMapping("/channel/{username}/bindings/{bindingId}/event-routes")
    public ResponseEntity<?> setRoute(@PathVariable String username, @PathVariable UUID bindingId,
                                      @RequestBody EventRouteRequest body) {
        return relay(apiService.setGameEventRoute(username, bindingId, body));
    }

    @PostMapping("/channel/{username}/bindings/{bindingId}/event-routes/reset")
    public ResponseEntity<?> resetRoute(@PathVariable String username, @PathVariable UUID bindingId,
                                        @RequestBody EventLineResetRequest body) {
        return relay(apiService.resetGameEventRoute(username, bindingId, body));
    }

    @GetMapping("/channel/{username}/event-routes/defaults")
    public ResponseEntity<?> defaultRoutes(@PathVariable String username) {
        return relay(apiService.defaultEventRoutes(username));
    }

    @PutMapping("/channel/{username}/event-routes/defaults")
    public ResponseEntity<?> setDefaultRoute(@PathVariable String username, @RequestBody EventRouteRequest body) {
        return relay(apiService.setDefaultEventRoute(username, body));
    }

    @PostMapping("/channel/{username}/event-routes/defaults/reset")
    public ResponseEntity<?> resetDefaultRoute(@PathVariable String username,
                                               @RequestBody EventLineResetRequest body) {
        return relay(apiService.resetDefaultEventRoute(username, body));
    }

    private static ResponseEntity<?> relay(CustomBindingSave<?> result) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(status(result.status()));
        if (result.ok()) return result.body() != null ? response.body(result.body()) : response.build();
        if (result.code() == null) return response.build();
        ProblemDetail problem = ProblemDetail.forStatus(status(result.status()));
        problem.setProperty(ErrorCode.PROPERTY, result.code().code());
        return response.body(problem);
    }

    private static int status(int status) {
        return status >= 200 && status < 600 ? status : HttpStatus.BAD_GATEWAY.value();
    }
}
