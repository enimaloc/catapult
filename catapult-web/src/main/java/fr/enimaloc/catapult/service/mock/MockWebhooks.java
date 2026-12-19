package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhookSecretDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.CustomBindingSave;
import fr.enimaloc.catapult.service.WebhookDeletion;
import fr.enimaloc.catapult.service.http.ApiError;
import fr.enimaloc.catapult.common.dto.webhook.WebhookUsageDto;

import java.net.URI;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The mock member's webhooks: catapult-api's rules that the page shows (free limit, https only, the secret given
 * once, the URL never shown again); a test delivery always succeeds, nothing is ever sent.
 */
class MockWebhooks {

    static final int FREE_LIMIT = 2;
    /** What a webhook can subscribe to: channel events only, game events are routed by their rules. */
    static final List<String> EVENT_TYPES = List.of("category.changed_by_catapult", "category.changed_manually",
            "stream.started", "bot.enabled", "bot.disabled", "game.none_detected", "raid.received_from_member");
    /** What the Test button can send: every event, game events included. */
    private static final List<String> TESTABLE_EVENT_TYPES = Stream.concat(EVENT_TYPES.stream(),
            Stream.of("achievement.unlocked", "stats.changed", "stats.threshold_crossed", "match.ended")).toList();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<UUID, WebhookDto> webhooks = new LinkedHashMap<>();
    private final Map<UUID, List<WebhookDeliveryDto>> deliveries = new HashMap<>();
    /** Where the member's game events go: a webhook routed there cannot be deleted. */
    private final MockGameEvents gameEvents;

    MockWebhooks(MockGameEvents gameEvents) {
        this.gameEvents = gameEvents;
    }

    synchronized WebhooksStateDto state(boolean premium, boolean premiumUi) {
        return new WebhooksStateDto(List.copyOf(webhooks.values()), premiumUi && !premium ? FREE_LIMIT : null,
                premiumUi, EVENT_TYPES);
    }

    synchronized CustomBindingSave<WebhookCreatedDto> create(WebhookRequest request, boolean premium) {
        if (!premium && webhooks.size() >= FREE_LIMIT) {
            return new CustomBindingSave<>(409, null, ErrorCode.LIMIT_REACHED);
        }
        String host = host(request.url());
        if (host == null) {
            return new CustomBindingSave<>(400, null, ErrorCode.WEBHOOK_URL_INVALID);
        }
        if (invalid(request)) {
            return new CustomBindingSave<>(400, null, ErrorCode.INVALID);
        }
        CustomBindingSave<WebhookCreatedDto> refused = templateRefusal(request);
        if (refused != null) {
            return refused;
        }
        UUID id = UUID.randomUUID();
        WebhookDto dto = dto(id, request, host, request.enabled() == null || request.enabled(), null);
        webhooks.put(id, dto);
        return new CustomBindingSave<>(201, new WebhookCreatedDto(dto, secret()), null);
    }

    synchronized CustomBindingSave<WebhookDto> update(UUID id, WebhookRequest request) {
        WebhookDto current = webhooks.get(id);
        if (current == null) {
            return new CustomBindingSave<>(404, null, ErrorCode.NOT_FOUND);
        }
        String host = request.url() == null ? current.urlHost() : host(request.url());
        if (host == null) {
            return new CustomBindingSave<>(400, null, ErrorCode.WEBHOOK_URL_INVALID);
        }
        if (invalid(request)) {
            return new CustomBindingSave<>(400, null, ErrorCode.INVALID);
        }
        CustomBindingSave<WebhookDto> refused = templateRefusal(request);
        if (refused != null) {
            return refused;
        }
        WebhookDto dto = dto(id, request, host, request.enabled() == null ? current.enabled() : request.enabled(),
                current.lastDeliveryAt());
        webhooks.put(id, dto);
        return new CustomBindingSave<>(200, dto, null);
    }

    /** Refused (409, with where) while a card or a default sends game events to it, as catapult-api does. */
    synchronized WebhookDeletion delete(UUID id) {
        if (!webhooks.containsKey(id)) {
            return new WebhookDeletion(404);
        }
        List<WebhookUsageDto> usages = gameEvents.usagesOf(id);
        if (!usages.isEmpty()) {
            return new WebhookDeletion(409, usages);
        }
        deliveries.remove(id);
        webhooks.remove(id);
        return new WebhookDeletion(204);
    }

    synchronized CustomBindingSave<WebhookSecretDto> regenerateSecret(UUID id) {
        return webhooks.containsKey(id) ? new CustomBindingSave<>(200, new WebhookSecretDto(secret()), null)
                : new CustomBindingSave<>(404, null, ErrorCode.NOT_FOUND);
    }

    synchronized int test(UUID id, WebhookTestRequest request) {
        WebhookDto webhook = webhooks.get(id);
        if (webhook == null) {
            return 404;
        }
        if (request == null || !TESTABLE_EVENT_TYPES.contains(request.event())) {
            return 400;
        }
        Instant now = Instant.now();
        deliveries.computeIfAbsent(id, key -> new ArrayList<>()).addFirst(new WebhookDeliveryDto(UUID.randomUUID(),
                request.event(), true, "SUCCEEDED", 1, 204, null, 42, now, now));
        webhooks.put(id, new WebhookDto(id, webhook.name(), webhook.urlHost(), webhook.format(), webhook.events(),
                webhook.discordContent(), webhook.enabled(), webhook.disabledReason(), webhook.consecutiveFailures(),
                now, "SUCCEEDED"));
        return 202;
    }

    synchronized List<WebhookDeliveryDto> deliveries(UUID id) {
        return webhooks.containsKey(id) ? List.copyOf(deliveries.getOrDefault(id, List.of())) : null;
    }

    /** A Discord message its subscription may not write, refused as catapult-api does ({@link MockTemplates#discord}). */
    private static <T> CustomBindingSave<T> templateRefusal(WebhookRequest request) {
        if (!"DISCORD".equals(request.format())) return null;
        ApiError refused = MockTemplates.discord(request.discordContent(), request.events(), EVENT_TYPES);
        return refused == null ? null : new CustomBindingSave<>(400, null, ErrorCode.TEMPLATE_INVALID, refused);
    }

    private static boolean invalid(WebhookRequest request) {
        return request.name() == null || request.name().isBlank() || request.name().length() > 80
                || request.events() == null || request.events().isEmpty()
                || !List.of("GENERIC", "DISCORD").contains(String.valueOf(request.format()));
    }

    private static WebhookDto dto(UUID id, WebhookRequest request, String host, boolean enabled, Instant last) {
        String content = "DISCORD".equals(request.format()) ? request.discordContent() : null;
        return new WebhookDto(id, request.name().strip(), host, request.format(), List.copyOf(request.events()),
                content == null || content.isBlank() ? null : content, enabled, null, 0, last,
                last == null ? null : "SUCCEEDED");
    }

    /** The https URL's host, null when it is not one. */
    private static String host(String url) {
        try {
            URI uri = new URI(url);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    ? uri.getHost().toLowerCase(Locale.ROOT) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String secret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "whsec_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
