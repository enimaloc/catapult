package fr.enimaloc.catapult.api.admin;

import fr.enimaloc.catapult.common.dto.admin.AdminDropCampaignDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsRefreshDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.drops.DropCampaign;
import fr.enimaloc.catapult.service.drops.DropsCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The admin drops endpoints called directly: the listing with the members concerned, and the refresh outcomes. */
class ApiAdminDropsControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-26T12:00:00Z");
    private final DropsCatalog catalog = mock(DropsCatalog.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final ApiAdminDropsController controller = new ApiAdminDropsController(catalog, accounts);

    private static DropCampaign campaign(String id, boolean restricted, String... allowed) {
        return new DropCampaign(id, "Campaign " + id, "509658", "Just Chatting", NOW.minusSeconds(60),
                NOW.plusSeconds(3600), "https://example.test/" + id, null, restricted, Set.of(allowed));
    }

    private static UserAccount account(String twitchId, String login) {
        UserAccount user = new UserAccount();
        user.setTwitchId(twitchId);
        user.setTwitchUsername(login);
        return user;
    }

    private void viewOf(DropCampaign... campaigns) {
        when(catalog.adminView()).thenReturn(new DropsCatalog.AdminView(List.of(campaigns), NOW, false, null, null));
    }

    @Test
    void get_listsCampaignsWithMembers() {
        viewOf(campaign("open", false), campaign("r", true, "42", "43"));
        when(accounts.findByTwitchIdIn(anyCollection())).thenReturn(List.of(account("42", "alice")));

        AdminDropsDto dto = controller.list();

        assertThat(dto.fetchedAt()).isEqualTo(NOW);
        assertThat(dto.stale()).isFalse();
        assertThat(dto.campaigns()).extracting(AdminDropCampaignDto::id).containsExactly("open", "r");
        AdminDropCampaignDto restricted = dto.campaigns().get(1);
        assertThat(restricted.restricted()).isTrue();
        assertThat(restricted.allowedChannelCount()).isEqualTo(2);
        assertThat(restricted.memberLogins()).containsExactly("alice");
        assertThat(dto.campaigns().getFirst().memberLogins()).isEmpty();
    }

    @Test
    void get_restrictedWithoutMember() {
        viewOf(campaign("r", true, "42"));
        when(accounts.findByTwitchIdIn(anyCollection())).thenReturn(List.of());

        AdminDropCampaignDto restricted = controller.list().campaigns().getFirst();

        assertThat(restricted.allowedChannelCount()).isEqualTo(1);
        assertThat(restricted.memberLogins()).isEmpty();
    }

    @Test
    void get_noRestricted_neverQueriesAccounts() {
        viewOf(campaign("open", false));

        controller.list();

        verify(accounts, never()).findByTwitchIdIn(anyCollection());
    }

    @Test
    void get_neverRead() {
        when(catalog.adminView()).thenReturn(new DropsCatalog.AdminView(List.of(), null, true, "down", NOW));

        AdminDropsDto dto = controller.list();

        assertThat(dto.fetchedAt()).isNull();
        assertThat(dto.stale()).isTrue();
        assertThat(dto.lastError()).isEqualTo("down");
        assertThat(dto.lastErrorAt()).isEqualTo(NOW);
        assertThat(dto.campaigns()).isEmpty();
    }

    @Test
    void refresh_ok() {
        when(catalog.refreshNow()).thenReturn(new DropsCatalog.RefreshOutcome.Refreshed(1, NOW));
        viewOf(campaign("open", false));

        ResponseEntity<AdminDropsRefreshDto> response = controller.refresh();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().ok()).isTrue();
        assertThat(response.getBody().count()).isEqualTo(1);
        assertThat(response.getBody().error()).isNull();
        assertThat(response.getBody().state().campaigns()).hasSize(1);
    }

    @Test
    void refresh_failed_returns200WithError() {
        when(catalog.refreshNow()).thenReturn(new DropsCatalog.RefreshOutcome.Failed("boom", NOW));
        viewOf(campaign("open", false));

        ResponseEntity<AdminDropsRefreshDto> response = controller.refresh();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().ok()).isFalse();
        assertThat(response.getBody().error()).isEqualTo("boom");
        assertThat(response.getBody().state().campaigns()).hasSize(1);
    }

    @Test
    void refresh_busy_returns409() {
        when(catalog.refreshNow()).thenReturn(new DropsCatalog.RefreshOutcome.Busy());

        ResponseEntity<AdminDropsRefreshDto> response = controller.refresh();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNull();
    }
}
