package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.WebhookDeletion;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.http.ApiErrorText;
import fr.enimaloc.catapult.service.CustomBindingSave;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Browser-facing relay of the channel owner's webhooks to catapult-api (the session JWT never reaches the browser).
 * Each answers catapult-api's own outcome, 502 when unreachable, with the refusal's {@code code} for the page to
 * translate (403 experiment closed, 404 unknown, 409 limit reached, 400 invalid or a refused URL). An answer holding
 * a secret is never cached.
 */
@RestController
@RequiredArgsConstructor
public class ChannelWebhooksController {
    private final ApiService apiService;
    private final ApiErrorText errorText;

    @GetMapping("/channel/{username}/webhooks")
    public ResponseEntity<WebhooksStateDto> state(@PathVariable String username) {
        return answer(apiService.webhooks(username));
    }

    @PostMapping("/channel/{username}/webhooks")
    public ResponseEntity<?> create(@PathVariable String username, @RequestBody WebhookRequest body) {
        return relay(apiService.createWebhook(username, body), true);
    }

    @PostMapping("/channel/{username}/webhooks/{id}")
    public ResponseEntity<?> update(@PathVariable String username, @PathVariable UUID id,
                                    @RequestBody WebhookRequest body) {
        return relay(apiService.updateWebhook(username, id, body), false);
    }

    @PostMapping("/channel/{username}/webhooks/{id}/delete")
    public ResponseEntity<?> delete(@PathVariable String username, @PathVariable UUID id) {
        WebhookDeletion deletion = apiService.deleteWebhook(username, id);
        if (deletion.status() == 409 && !deletion.usages().isEmpty()) {
            // a webhook still routed to cards: the page shows where
            ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.CONFLICT);
            problem.setProperty(ErrorCode.PROPERTY, ErrorCode.WEBHOOK_IN_USE.code());
            problem.setProperty("usages", deletion.usages());
            return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
        }
        return ApiStatus.answer(deletion.status());
    }

    @PostMapping("/channel/{username}/webhooks/{id}/secret")
    public ResponseEntity<?> regenerateSecret(@PathVariable String username, @PathVariable UUID id) {
        return relay(apiService.regenerateWebhookSecret(username, id), true);
    }

    @PostMapping("/channel/{username}/webhooks/{id}/test")
    public ResponseEntity<Void> test(@PathVariable String username, @PathVariable UUID id,
                                     @RequestBody WebhookTestRequest body) {
        return ApiStatus.answer(apiService.testWebhook(username, id, body));
    }

    @GetMapping("/channel/{username}/webhooks/{id}/deliveries")
    public ResponseEntity<List<WebhookDeliveryDto>> deliveries(@PathVariable String username, @PathVariable UUID id) {
        return answer(apiService.webhookDeliveries(username, id));
    }

    private static <T> ResponseEntity<T> answer(T body) {
        return body == null ? ResponseEntity.status(HttpStatus.BAD_GATEWAY).build() : ResponseEntity.ok(body);
    }

    private ResponseEntity<?> relay(CustomBindingSave<?> result, boolean secret) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(status(result.status()));
        if (secret) {
            response.cacheControl(CacheControl.noStore());
        }
        if (result.ok()) return result.body() != null ? response.body(result.body()) : response.build();
        ProblemDetail refused = ApiStatus.templateRefusal(result.status(), result.error(), errorText);
        if (refused != null) return response.body(refused);
        return result.code() == null ? response.build() : response.body(problem(result.status(), result.code()));
    }

    private static ProblemDetail problem(int status, ErrorCode code) {
        ProblemDetail problem = ProblemDetail.forStatus(status(status));
        problem.setProperty(ErrorCode.PROPERTY, code.code());
        return problem;
    }

    private static int status(int status) {
        return status >= 200 && status < 600 ? status : HttpStatus.BAD_GATEWAY.value();
    }
}
