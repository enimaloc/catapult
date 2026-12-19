package fr.enimaloc.catapult.service;

import fr.enimaloc.catapult.common.dto.webhook.WebhookUsageDto;

import java.util.List;

/**
 * How catapult-api answered a webhook's deletion: its {@code status}, and when it refused because game event cards
 * still send to the webhook (409), where, in {@code usages}.
 */
public record WebhookDeletion(int status, List<WebhookUsageDto> usages) {

    public WebhookDeletion {
        usages = usages == null ? List.of() : List.copyOf(usages);
    }

    public WebhookDeletion(int status) {
        this(status, List.of());
    }
}
