package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.api.ApiPaths;
import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.service.gameevents.GameEventRoutesPanel;
import fr.enimaloc.catapult.service.gameevents.GameEventsGate;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Where the game events of the owner's cards and of their defaults go: only the owner manages them
 * ({@code @authz.ownsChannel}), while the game-events experiment is open to them (403 otherwise). A change answers
 * the whole state again; a refusal is a 400 (invalid line or destination) or a 404 (card, rule or webhook unknown).
 */
@RestController
@RequestMapping(ApiPaths.USER)
@RequiredArgsConstructor
public class ApiChannelEventRoutesController {

    private final ApiUserResolver userResolver;
    private final GameEventRoutesPanel panel;
    private final GameEventsGate gate;

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @GetMapping("/bindings/{bindingId}/event-routes")
    public EventRoutesStateDto card(@PathVariable UUID userId, @PathVariable UUID bindingId) {
        return panel.card(owner(userId), bindingId);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/bindings/{bindingId}/event-routes")
    public EventRoutesStateDto setOnCard(@PathVariable UUID userId, @PathVariable UUID bindingId,
                                         @RequestBody EventRouteRequest body) {
        return panel.setOnCard(owner(userId), bindingId, body);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/bindings/{bindingId}/event-routes/reset")
    public EventRoutesStateDto resetOnCard(@PathVariable UUID userId, @PathVariable UUID bindingId,
                                           @RequestBody EventLineResetRequest body) {
        return panel.resetOnCard(owner(userId), bindingId, body);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @GetMapping("/event-routes/defaults")
    public EventRoutesStateDto defaults(@PathVariable UUID userId) {
        return panel.defaults(owner(userId));
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/event-routes/defaults")
    public EventRoutesStateDto setDefault(@PathVariable UUID userId, @RequestBody EventRouteRequest body) {
        return panel.setDefault(owner(userId), body);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/event-routes/defaults/reset")
    public EventRoutesStateDto resetDefault(@PathVariable UUID userId, @RequestBody EventLineResetRequest body) {
        return panel.resetDefault(owner(userId), body);
    }

    private UserAccount owner(UUID userId) {
        UserAccount user = userResolver.user(userId);
        gate.requireEnabled(user);
        return user;
    }
}
