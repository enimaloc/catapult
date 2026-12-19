package fr.enimaloc.catapult.common.dto.webhook;

/** A webhook just created, with its signing secret: the only time it is shown. */
public record WebhookCreatedDto(WebhookDto webhook, String secret) {
}
