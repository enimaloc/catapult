package fr.enimaloc.catapult.common.dto.webhook;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.UUID;

/** One delivery of a webhook and its last attempt: {@code statusCode} null when no answer came. */
public record WebhookDeliveryDto(
        UUID id,
        String event,
        boolean test,
        String status,
        int attempts,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer statusCode,
        @JsonInclude(JsonInclude.Include.NON_NULL) String error,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer durationMs,
        Instant createdAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant finishedAt
) {
}
