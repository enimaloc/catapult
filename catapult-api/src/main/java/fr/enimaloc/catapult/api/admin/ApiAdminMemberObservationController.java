package fr.enimaloc.catapult.api.admin;

import fr.enimaloc.catapult.api.ApiPaths;
import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.experiment.observation.ExperimentObservationService;
import fr.enimaloc.catapult.service.experiment.observation.MemberObservationAdmin;
import fr.enimaloc.catapult.service.experiment.observation.ObservationRefusedException;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The experiments observed on a member in debug mode: which variants run beside the effective one, the effective
 * one itself, and their comparison. A refused observation answers 409 with {@code {"reason": "<i18n key>"}}.
 */
@RestController
@RequestMapping(ApiPaths.ADMIN + "/members/{id}/debug")
@RequiredArgsConstructor
public class ApiAdminMemberObservationController {

    private final ExperimentObservationService service;
    private final MemberObservationAdmin admin;

    /** {@code from} and {@code to} bound the comparison; by default from the oldest running observation to now. */
    @GetMapping("/observations")
    public MemberObservationsDto observations(
            @PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return admin.observations(id, from, to);
    }

    /** Observes the variant beside the effective one; observing it again keeps the running observation. */
    @PutMapping("/observations/{experimentKey}/{variantKey}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void observe(@PathVariable UUID id, @PathVariable String experimentKey, @PathVariable String variantKey) {
        service.add(id, experimentKey, variantKey);
    }

    @DeleteMapping("/observations/{experimentKey}/{variantKey}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stop(@PathVariable UUID id, @PathVariable String experimentKey, @PathVariable String variantKey) {
        service.remove(id, experimentKey, variantKey);
    }

    /** Lifts a suspension the provider caused; the observation starts again at the next reconcile. */
    @PostMapping("/observations/{experimentKey}/{variantKey}/resume")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resume(@PathVariable UUID id, @PathVariable String experimentKey, @PathVariable String variantKey) {
        service.resume(id, experimentKey, variantKey);
    }

    /** Makes the variant the member's effective one (a forced variant for this member only). */
    @PutMapping("/effective-variants/{experimentKey}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void effective(@PathVariable UUID id, @PathVariable String experimentKey,
                          @RequestBody MemberObservationsDto.EffectiveVariantRequest body) {
        if (body == null || body.variantId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing variantId");
        }
        service.setEffective(id, experimentKey, body.variantId());
    }

    /** A refusal is a 409 problem whose {@code reason} is the message key the admin page shows. */
    @ExceptionHandler(ObservationRefusedException.class)
    public ProblemDetail refused(ObservationRefusedException e) {
        return new ApiProblem(ErrorCode.CONFLICT, "Observation refused", Map.of("reason", e.reason())).getBody();
    }
}
