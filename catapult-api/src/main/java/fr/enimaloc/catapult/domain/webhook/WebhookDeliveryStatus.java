package fr.enimaloc.catapult.domain.webhook;

/** Where a delivery stands: waiting (first try or retry), being sent by one instance, or finished. */
public enum WebhookDeliveryStatus {
    PENDING,
    SENDING,
    SUCCEEDED,
    FAILED,
    /** Never sent: its webhook was disabled or deleted, or the member left the experiment, before it was due. */
    CANCELLED
}
