package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelPageData;
import fr.enimaloc.catapult.common.dto.channel.ChannelUserDto;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingStatusDto;
import fr.enimaloc.catapult.common.dto.channel.PagedBindings;
import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
import fr.enimaloc.catapult.config.I18nConfiguration;
import fr.enimaloc.catapult.config.TwitchatCatalogConfig;
import fr.enimaloc.catapult.security.WebSecurityConfig;
import fr.enimaloc.catapult.service.ApiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The "Events" panel of a game card: for the owner while the game-events experiment is open, nowhere else. */
@WebMvcTest(controllers = {IndexController.class, SpaFragmentController.class})
// I18nConfiguration and the rest: the full page (index.html) renders like in IndexControllerTest.
@Import({ModelFiller.class, SiteMetaTags.class, LocalInstanceBusConfig.class, WebSecurityConfig.class,
        TwitchatCatalogConfig.class, I18nConfiguration.class})
class ChannelGameEventsRenderingTest {

    private static final BindingDto VALHEIM = new BindingDto("b1", "AUTO", "STEAM", "Valheim", "1", "Valheim", false,
            true, Set.of(), true, true, Set.of());

    @Autowired MockMvc mvc;
    @MockitoBean ApiService apiService;
    @MockitoBean NavEventStreamController navEvents;
    @MockitoBean fr.enimaloc.catapult.service.debug.DebugMembers debugMembers;

    @BeforeEach
    void stubSettingsAndDtddMapping() {
        lenient().when(apiService.channelSettings(any())).thenReturn(new UserSettingsDto(
                false, Set.of(), null, null, Set.of(), false, false, false,
                null, null, Set.of(), List.of(), false, Set.of(), List.of(), null, false));
        lenient().when(apiService.dtddMappingStatus(any())).thenReturn(new DtddMappingStatusDto(null, null, false, null));
    }

    private String page(boolean owner, Boolean gameEvents) throws Exception {
        return render("/spa/channel/enimaloc", owner, gameEvents);
    }

    private String render(String path, boolean owner, Boolean gameEvents) throws Exception {
        when(apiService.channelPage(any(), anyInt(), any(), any())).thenReturn(new ChannelPageData(
                new ChannelUserDto("id-1", "twitch-1", "enimaloc", "https://example.test/avatar.png"),
                "enimaloc", owner, true, true, null,
                new PagedBindings(0, 1, 1, List.of(VALHEIM)),
                List.of(), Set.of(), List.of(), Set.of(),
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, gameEvents));
        return mvc.perform(get(path).locale(Locale.FRENCH))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void ownerWithTheExperimentOpen_getsThePanelAndItsTexts() throws Exception {
        String html = page(true, true);

        assertThat(html).contains("class=\"binding-events-panel\"", "binding-events-open", "Événements",
                "id=\"game-events-labels\"", "data-label-up=\"monte à {0} ou plus\"",
                "data-label-limit-reached=\"10 règles maximum par jeu.\"");
    }

    @Test
    void closedExperimentOrAnotherViewer_hasNoPanel() throws Exception {
        assertThat(page(true, null)).doesNotContain("binding-events-panel", "game-events-labels");
        assertThat(page(false, true)).doesNotContain("binding-events-panel", "game-events-labels");
    }

    @Test
    void settingsShowTheDefaultEventsCardBehindTheExperiment() throws Exception {
        String html = page(true, true);

        assertThat(html).contains("id=\"channel-game-events-defaults\"", "data-game-events-defaults",
                "Événements par défaut", "data-label-all-games=\"Tous les jeux\"",
                "data-label-incomplete=\"Jeu incomplet\"");
    }

    @Test
    void defaultsCardHidesWhenTheExperimentIsClosed() throws Exception {
        assertThat(page(true, null)).doesNotContain("channel-game-events-defaults", "data-game-events-defaults");
        assertThat(page(true, false)).doesNotContain("channel-game-events-defaults", "data-game-events-defaults");
        assertThat(page(false, true)).doesNotContain("channel-game-events-defaults", "data-game-events-defaults");
    }

    @Test
    void cardPanelScriptIsLoaded() throws Exception {
        String html = render("/channel/enimaloc", true, true);

        // The script carries a content hash in its name.
        assertThat(html).contains("/js/channel-game-events-", "data-game-event-route-labels",
                "data-label-match-ended=\"Fin de partie\"", "data-label-customize=\"Personnaliser\"",
                "data-label-reset=\"Revenir au défaut\"", "data-label-follows=\"↳ par défaut : {0}\"",
                "data-label-twitchat-no-action=\"Aucune action Twitchat active pour ce type\"",
                "data-label-no-destination=\"Ajoutez un webhook ou connectez Twitchat dans les paramètres\"");
    }
}
