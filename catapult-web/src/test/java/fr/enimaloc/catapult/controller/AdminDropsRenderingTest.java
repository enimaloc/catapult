package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.admin.AdminDropCampaignDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import fr.enimaloc.catapult.config.I18nConfiguration;
import fr.enimaloc.catapult.config.TwitchatCatalogConfig;
import fr.enimaloc.catapult.security.WebSecurityConfig;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.http.ApiClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The admin drops tab: the campaigns, the list's age and last failure, and its refresh button. */
@WebMvcTest(controllers = AdminTabsFragmentController.class)
@Import({ModelFiller.class, WebSecurityConfig.class, TwitchatCatalogConfig.class, I18nConfiguration.class})
class AdminDropsRenderingTest {

    private static final Instant NOW = Instant.now();

    @Autowired MockMvc mvc;
    @MockitoBean ApiService apiService;
    @MockitoBean BroadcastState broadcastState;

    @BeforeEach
    void anAdmin() {
        when(apiService.isAdmin()).thenReturn(true);
    }

    private String render() throws Exception {
        return mvc.perform(get("/spa/admin/drops").locale(Locale.FRENCH).sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static AdminDropCampaignDto campaign(String name, boolean restricted, int channels, String... members) {
        return new AdminDropCampaignDto("id-" + name.hashCode(), name, "27471", "Minecraft", NOW.minusSeconds(3600),
                NOW.plusSeconds(3600), "https://ttvdrops.example/c/1", null, restricted, channels, List.of(members));
    }

    private void drops(Instant fetchedAt, boolean stale, String error, AdminDropCampaignDto... campaigns) {
        when(apiService.adminDrops()).thenReturn(new AdminDropsDto(List.of(campaigns), fetchedAt, stale, error,
                error == null ? null : NOW));
    }

    @Test
    void aMember_isRefused() throws Exception {
        when(apiService.isAdmin()).thenReturn(false);

        mvc.perform(get("/spa/admin/drops").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isForbidden());
        verify(apiService, never()).adminDrops();
    }

    @Test
    void listsCampaigns() throws Exception {
        drops(NOW.minusSeconds(60), false, null, campaign("Winter Rewards", false, 0),
                campaign("Partner Drops", true, 2, "alice"));

        String html = render();

        assertThat(html).contains("Winter Rewards", "Partner Drops", "Minecraft", "alice", "2 chaînes",
                "https://ttvdrops.example/c/1", "admin-drops-refresh", "admin-drops-filter");
        assertThat(html).doesNotContain("admin-drops-stale", "admin-drops-error");
    }

    @Test
    void restrictedWithoutMember_saysSo() throws Exception {
        drops(NOW.minusSeconds(60), false, null, campaign("Partner Drops", true, 3));

        assertThat(render()).contains("3 chaînes", "aucun membre Catapult");
    }

    @Test
    void restrictedWithNoChannel_saysZero() throws Exception {
        drops(NOW.minusSeconds(60), false, null, campaign("Partner Drops", true, 0));

        String html = render();

        assertThat(html).contains("0 chaîne").doesNotContain("1 chaîne");
    }

    @Test
    void staleBadge() throws Exception {
        drops(NOW.minus(Duration.ofHours(3)), true, null, campaign("Winter Rewards", false, 0));

        String html = render();

        assertThat(html).contains("admin-drops-stale", "Winter Rewards");
    }

    @Test
    void lastErrorShown() throws Exception {
        drops(NOW.minusSeconds(60), false, "ttvdrops: no campaigns page", campaign("Winter Rewards", false, 0));

        assertThat(render()).contains("admin-drops-error", "ttvdrops: no campaigns page");
    }

    @Test
    void neverRead() throws Exception {
        drops(null, true, null);

        String html = render();

        assertThat(html).contains("Jamais lue", "admin-drops-refresh");
    }

    @Test
    void unavailable() throws Exception {
        when(apiService.adminDrops()).thenReturn(null);

        assertThat(render()).contains("data-admin-retry");
    }

    @Test
    void escapesCampaignText() throws Exception {
        drops(NOW.minusSeconds(60), false, "<b>boom</b>", campaign("<script>x</script>", false, 0));

        String html = render();

        assertThat(html).doesNotContain("<script>x</script>", "<b>boom</b>");
        assertThat(html).contains("&lt;script&gt;x&lt;/script&gt;");
    }
}
