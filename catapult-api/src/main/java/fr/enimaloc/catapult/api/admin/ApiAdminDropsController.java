package fr.enimaloc.catapult.api.admin;

import fr.enimaloc.catapult.api.ApiPaths;
import fr.enimaloc.catapult.common.dto.admin.AdminDropCampaignDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsRefreshDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.drops.DropCampaign;
import fr.enimaloc.catapult.service.drops.DropsCatalog;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The Twitch drops campaigns this instance keeps in memory ({@link DropsCatalog}), and their refresh on demand: only
 * this instance's list is read and refreshed.
 */
@RestController
@RequestMapping(ApiPaths.ADMIN + "/drops")
@RequiredArgsConstructor
public class ApiAdminDropsController {

    private final DropsCatalog catalog;
    private final UserAccountRepository accounts;

    @GetMapping
    public AdminDropsDto list() {
        DropsCatalog.AdminView view = catalog.adminView();
        Set<String> allowed = view.campaigns().stream().filter(DropCampaign::restricted)
                .flatMap(c -> c.allowedChannelIds().stream()).collect(Collectors.toSet());
        // One query for every restricted campaign: twitch id → login of the Catapult members among the allowed
        Map<String, String> members = allowed.isEmpty() ? Map.of() : accounts.findByTwitchIdIn(allowed).stream()
                .filter(u -> u.getTwitchId() != null && u.getTwitchUsername() != null)
                .collect(Collectors.toMap(UserAccount::getTwitchId, UserAccount::getTwitchUsername, (a, b) -> a));
        List<AdminDropCampaignDto> campaigns = view.campaigns().stream().map(c -> new AdminDropCampaignDto(
                c.id(), c.name(), c.gameId(), c.gameName(), c.startAt(), c.endAt(), c.detailsUrl(), c.imageUrl(),
                c.restricted(), c.allowedChannelIds().size(),
                c.allowedChannelIds().stream().map(members::get).filter(Objects::nonNull).sorted().toList())).toList();
        return new AdminDropsDto(campaigns, view.fetchedAt(), view.stale(), view.lastError(), view.lastErrorAt());
    }

    /** 200 with the outcome (a failure too: the admin reads its message), 409 while another refresh runs. */
    @PostMapping("/refresh")
    public ResponseEntity<AdminDropsRefreshDto> refresh() {
        return switch (catalog.refreshNow()) {
            case DropsCatalog.RefreshOutcome.Refreshed r ->
                    ResponseEntity.ok(new AdminDropsRefreshDto(true, r.count(), null, list()));
            case DropsCatalog.RefreshOutcome.Failed f ->
                    ResponseEntity.ok(new AdminDropsRefreshDto(false, 0, f.message(), list()));
            case DropsCatalog.RefreshOutcome.Busy b -> ResponseEntity.status(HttpStatus.CONFLICT).build();
        };
    }
}
