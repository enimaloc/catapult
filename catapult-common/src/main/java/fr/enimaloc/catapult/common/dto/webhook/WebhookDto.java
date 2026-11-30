package fr.enimaloc.catapult.common.dto.webhook;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A member's webhook as shown to them: never its URL (only {@code urlHost}) nor its secret. {@code events} is
 * {@code ["*"]} for every event or public event names; {@code disabledReason} {@code FAILURES} when Catapult disabled
 * it; {@code lastDelivery*} its latest delivery, null when none.
 */
public record WebhookDto(
        UUID id,
        String name,
        String urlHost,
        String format,
        List<String> events,
        @JsonInclude(JsonInclude.Include.NON_NULL) String discordContent,
        boolean enabled,
        @JsonInclude(JsonInclude.Include.NON_NULL) String disabledReason,
        int consecutiveFailures,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant lastDeliveryAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) String lastDeliveryStatus
) {
}
