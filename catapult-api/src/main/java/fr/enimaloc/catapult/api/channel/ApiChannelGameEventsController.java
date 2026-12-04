package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.api.ApiPaths;
import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.service.gameevents.GameEventRuleService;
import fr.enimaloc.catapult.service.gameevents.GameEventsGate;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * The event rules of the owner's game cards: only the owner manages them ({@code @authz.ownsChannel}), while the
 * game-events experiment is open to them (403 otherwise). The rule sits on each handler, not on the class.
 */
@RestController
@RequestMapping(ApiPaths.USER + "/bindings/{bindingId}/event-rules")
@RequiredArgsConstructor
public class ApiChannelGameEventsController {

    private final ApiUserResolver userResolver;
    private final GameEventRuleService rules;
    private final GameEventsGate gate;

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @GetMapping
    public GameEventRulesStateDto state(@PathVariable UUID userId, @PathVariable UUID bindingId) {
        return rules.state(owner(userId), bindingId);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GameEventRuleDto add(@PathVariable UUID userId, @PathVariable UUID bindingId,
                                @RequestBody GameEventRuleRequest body) {
        return rules.add(owner(userId), bindingId, body);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/{ruleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID userId, @PathVariable UUID bindingId, @PathVariable UUID ruleId) {
        rules.delete(owner(userId), bindingId, ruleId);
    }

    private UserAccount owner(UUID userId) {
        UserAccount user = userResolver.user(userId);
        gate.requireEnabled(user);
        return user;
    }
}
