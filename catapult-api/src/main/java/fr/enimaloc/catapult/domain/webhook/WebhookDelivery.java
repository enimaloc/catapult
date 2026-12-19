package fr.enimaloc.catapult.domain.webhook;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** One event sent, or to send, to a webhook, with the outcome of its last attempt (see V139). */
@Entity
@Table(name = "webhook_delivery")
@Getter
@Setter
public class WebhookDelivery {

    /** Set by the code before the body is rendered: the body carries it. */
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "webhook_id", nullable = false)
    private Webhook webhook;

    /** The event's public name. */
    @Column(nullable = false, length = 64)
    private String event;

    /** The body as rendered when the event happened, identical between attempts. */
    @Column(nullable = false, columnDefinition = "text")
    private String body;

    /** Sent by the member's Test button: never counted against the webhook. */
    @Column(nullable = false)
    private boolean test;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private WebhookDeliveryStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_status_code")
    private Integer lastStatusCode;

    @Column(name = "last_error", length = 300)
    private String lastError;

    @Column(name = "duration_ms")
    private Integer durationMs;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "finished_at")
    private Instant finishedAt;
}
