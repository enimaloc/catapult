package fr.enimaloc.catapult.service.drops;

import fr.enimaloc.catapult.common.dto.admin.AdminDropCampaignDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsRefreshDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The admin drops view: the listing with the members concerned, and the refresh outcomes. */
class AdminDropsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-26T12:00:00Z");
    private final DropsCatalog catalog = mock(DropsCatalog.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final AdminDropsService service = new AdminDropsService(catalog, accounts);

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

        AdminDropsDto dto = service.view();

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

        AdminDropCampaignDto restricted = service.view().campaigns().getFirst();

        assertThat(restricted.allowedChannelCount()).isEqualTo(1);
        assertThat(restricted.memberLogins()).isEmpty();
    }

    @Test
    void get_noRestricted_neverQueriesAccounts() {
        viewOf(campaign("open", false));

        service.view();

        verify(accounts, never()).findByTwitchIdIn(anyCollection());
    }

    @Test
    void get_neverRead() {
        when(catalog.adminView()).thenReturn(new DropsCatalog.AdminView(List.of(), null, true, "down", NOW));

        AdminDropsDto dto = service.view();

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

        AdminDropsRefreshDto outcome = service.refresh();

        assertThat(outcome.ok()).isTrue();
        assertThat(outcome.count()).isEqualTo(1);
        assertThat(outcome.error()).isNull();
        assertThat(outcome.state().campaigns()).hasSize(1);
    }

    @Test
    void refresh_failed_returnsTheError() {
        when(catalog.refreshNow()).thenReturn(new DropsCatalog.RefreshOutcome.Failed("boom", NOW));
        viewOf(campaign("open", false));

        AdminDropsRefreshDto outcome = service.refresh();

        assertThat(outcome.ok()).isFalse();
        assertThat(outcome.error()).isEqualTo("boom");
        assertThat(outcome.state().campaigns()).hasSize(1);
    }

    @Test
    void refresh_busy_throws409() {
        when(catalog.refreshNow()).thenReturn(new DropsCatalog.RefreshOutcome.Busy());

        assertThatThrownBy(service::refresh).isInstanceOfSatisfying(ResponseStatusException.class, e -> {
            assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(e.getReason()).isNotBlank();
        });
    }
}
