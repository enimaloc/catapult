package fr.enimaloc.catapult.common.dto.webhook;

/** Sends a fake {@code event} (a public event name) to a webhook, marked as a test. */
public record WebhookTestRequest(String event) {
}
