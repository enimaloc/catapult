package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.api.ApiPaths;
import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhookSecretDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto;
import fr.enimaloc.catapult.service.webhook.WebhookService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * The channel owner's webhooks: only the owner manages them ({@code @authz.ownsChannel}); the experiment's 403 and
 * the limit's 409 come from {@link WebhookService}. The rule sits on each handler, not on the class.
 */
@RestController
@RequestMapping(ApiPaths.USER + "/webhooks")
@RequiredArgsConstructor
public class ApiChannelWebhooksController {

    private final ApiUserResolver userResolver;
    private final WebhookService webhookService;

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @GetMapping
    public WebhooksStateDto state(@PathVariable UUID userId) {
        return webhookService.state(userResolver.user(userId));
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WebhookCreatedDto create(@PathVariable UUID userId, @RequestBody WebhookRequest body) {
        return webhookService.create(userResolver.user(userId), body);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/{webhookId}")
    public WebhookDto update(@PathVariable UUID userId, @PathVariable UUID webhookId, @RequestBody WebhookRequest body) {
        return webhookService.update(userResolver.user(userId), webhookId, body);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/{webhookId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID userId, @PathVariable UUID webhookId) {
        webhookService.delete(userResolver.user(userId), webhookId);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/{webhookId}/secret")
    public WebhookSecretDto regenerateSecret(@PathVariable UUID userId, @PathVariable UUID webhookId) {
        return webhookService.regenerateSecret(userResolver.user(userId), webhookId);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/{webhookId}/test")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void test(@PathVariable UUID userId, @PathVariable UUID webhookId, @RequestBody WebhookTestRequest body) {
        webhookService.test(userResolver.user(userId), webhookId, body);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @GetMapping("/{webhookId}/deliveries")
    public List<WebhookDeliveryDto> deliveries(@PathVariable UUID userId, @PathVariable UUID webhookId) {
        return webhookService.deliveries(userResolver.user(userId), webhookId);
    }
}
