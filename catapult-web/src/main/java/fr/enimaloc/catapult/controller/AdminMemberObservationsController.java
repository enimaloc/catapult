package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.http.ApiClient;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The Member debug tab's observed experiments: observe or stop a variant, lift a suspension, force the effective
 * variant. Forwarded to catapult-api with the session's JWT, refused here too to anyone but an admin. A refusal
 * (409) answers {@code {"message": ...}}: catapult-api's reason told in the admin's language.
 */
@RestController
@RequestMapping("/admin/members/{id}/debug/observations")
@RequiredArgsConstructor
public class AdminMemberObservationsController {

    /** Said when catapult-api's reason has no text in this build. */
    static final String UNKNOWN_REFUSAL = "observation.refused.unknown";

    /** {@code variantKey} for observe, stop and resume; {@code variantId} for effective. */
    public record ObservationAction(String experimentKey, String variantKey, UUID variantId) {}

    private final ApiService apiService;
    private final ModelFiller filler;
    private final MessageSource messages;

    @PostMapping("/observe")
    public ResponseEntity<?> observe(@PathVariable UUID id, @RequestBody ObservationAction body, Locale locale) {
        AdminAccess.require(filler);
        if (blank(body.experimentKey()) || blank(body.variantKey())) return ResponseEntity.badRequest().build();
        return answer(apiService.observeMemberVariant(id, body.experimentKey(), body.variantKey()), locale);
    }

    @PostMapping("/stop")
    public ResponseEntity<Void> stop(@PathVariable UUID id, @RequestBody ObservationAction body) {
        AdminAccess.require(filler);
        if (blank(body.experimentKey()) || blank(body.variantKey())) return ResponseEntity.badRequest().build();
        return ApiStatus.answer(apiService.stopMemberObservation(id, body.experimentKey(), body.variantKey()));
    }

    @PostMapping("/resume")
    public ResponseEntity<Void> resume(@PathVariable UUID id, @RequestBody ObservationAction body) {
        AdminAccess.require(filler);
        if (blank(body.experimentKey()) || blank(body.variantKey())) return ResponseEntity.badRequest().build();
        return ApiStatus.answer(apiService.resumeMemberObservation(id, body.experimentKey(), body.variantKey()));
    }

    @PostMapping("/effective")
    public ResponseEntity<?> effective(@PathVariable UUID id, @RequestBody ObservationAction body, Locale locale) {
        AdminAccess.require(filler);
        if (blank(body.experimentKey()) || body.variantId() == null) return ResponseEntity.badRequest().build();
        return answer(apiService.setMemberEffectiveVariant(id, body.experimentKey(), body.variantId()), locale);
    }

    private ResponseEntity<?> answer(ApiClient.Result<MemberObservationsDto.Refusal> result, Locale locale) {
        if (result.status() == HttpStatus.CONFLICT.value()) {
            String reason = result.body() == null ? null : result.body().reason();
            String unknown = messages.getMessage(UNKNOWN_REFUSAL, null, UNKNOWN_REFUSAL, locale);
            String message = reason == null ? unknown : messages.getMessage(reason, null, unknown, locale);
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", message));
        }
        return ApiStatus.answer(result.status());
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }
}
