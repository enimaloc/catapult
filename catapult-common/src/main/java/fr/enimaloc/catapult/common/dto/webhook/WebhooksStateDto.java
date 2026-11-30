package fr.enimaloc.catapult.common.dto.webhook;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * A member's webhooks, oldest first; {@code limit} how many they may have, null when unlimited or premium is not
 * shown to them ({@code premiumUi}); {@code eventTypes} the public names of the events they can receive.
 */
public record WebhooksStateDto(
        List<WebhookDto> webhooks,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer limit,
        Boolean premiumUi,
        List<String> eventTypes
) {
}
