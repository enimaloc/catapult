package fr.enimaloc.catapult.domain.webhook;

/** What a webhook's deliveries look like: Catapult's signed JSON envelope, or a Discord message. */
public enum WebhookFormat {
    GENERIC,
    DISCORD
}
