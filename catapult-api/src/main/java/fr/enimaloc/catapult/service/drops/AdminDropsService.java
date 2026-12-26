package fr.enimaloc.catapult.service.drops;

import fr.enimaloc.catapult.common.dto.admin.AdminDropCampaignDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsRefreshDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The admin drops tab's data: the campaigns this instance holds ({@link DropsCatalog}) with the Catapult members each
 * restricted one runs for, and their refresh on demand. Only this instance's list is read and refreshed.
 */
@Service
@RequiredArgsConstructor
public class AdminDropsService {

    private final DropsCatalog catalog;
    private final UserAccountRepository accounts;

    public AdminDropsDto view() {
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

    /**
     * Refreshes now: the outcome (a ttvdrops failure too: the admin reads its message), then the state; 409 while
     * another refresh runs.
     */
    public AdminDropsRefreshDto refresh() {
        return switch (catalog.refreshNow()) {
            case DropsCatalog.RefreshOutcome.Refreshed r -> new AdminDropsRefreshDto(true, r.count(), null, view());
            case DropsCatalog.RefreshOutcome.Failed f -> new AdminDropsRefreshDto(false, 0, f.message(), view());
            case DropsCatalog.RefreshOutcome.Busy b ->
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "A drops refresh is already running");
        };
    }
}
