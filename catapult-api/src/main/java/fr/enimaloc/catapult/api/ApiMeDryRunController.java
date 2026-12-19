package fr.enimaloc.catapult.api;

import fr.enimaloc.catapult.common.dto.DryRunStateDto;
import fr.enimaloc.catapult.service.dryrun.DryRunService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Whether the caller's own account is in dry run, their way out of it, and their way back in after switching off the
 * one an admin had put them in (only an admin can put them in a first time).
 */
@RestController
@RequiredArgsConstructor
public class ApiMeDryRunController {

    private final DryRunService dryRunService;

    @PreAuthorize("@authz.isSelf(#userId)")
    @GetMapping(ApiPaths.USER + "/dry-run")
    public DryRunStateDto state(@PathVariable UUID userId) {
        return dryRunService.state(userId)
                .map(row -> new DryRunStateDto(true, row.getEnabledAt()))
                .orElseGet(() -> dryRunService.canReenable(userId) ? DryRunStateDto.reenableableOff()
                    : DryRunStateDto.OFF);
    }

    /** No-op when not in dry run. */
    @PreAuthorize("@authz.isSelf(#userId)")
    @PostMapping(ApiPaths.USER + "/dry-run/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(@PathVariable UUID userId) {
        dryRunService.disableByMember(userId);
    }

    /**
     * 409 when already on, or unless the caller switched off the dry run an admin had put them in (a state, not an
     * access, refusal: the access matrix tells a 403 apart only as a refused caller).
     */
    @PreAuthorize("@authz.isSelf(#userId)")
    @PostMapping(ApiPaths.USER + "/dry-run/enable")
    public DryRunStateDto enable(@PathVariable UUID userId) {
        return new DryRunStateDto(true, dryRunService.reenable(userId).getEnabledAt());
    }
}
