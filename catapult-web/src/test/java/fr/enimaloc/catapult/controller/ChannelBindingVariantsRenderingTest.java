package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelPageData;
import fr.enimaloc.catapult.common.dto.channel.ChannelUserDto;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingStatusDto;
import fr.enimaloc.catapult.common.dto.channel.PagedBindings;
import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A game variant's binding in the overview's list: under its parent, or under a ghost of it. */
@WebMvcTest(controllers = {IndexController.class, SpaFragmentController.class})
@Import({ModelFiller.class, WebSecurityConfig.class, TwitchatCatalogConfig.class})
class ChannelBindingVariantsRenderingTest {

    @Autowired MockMvc mvc;
    @MockitoBean ApiService apiService;
    @MockitoBean NavEventStreamController navEvents;

    @BeforeEach
    void stubSettingsAndDtddMapping() {
        lenient().when(apiService.channelSettings(any())).thenReturn(new UserSettingsDto(
                false, Set.of(), null, null, Set.of(), false, false, false,
                null, null, Set.of(), List.of(), false, Set.of(), List.of(), null, false));
        lenient().when(apiService.dtddMappingStatus(any())).thenReturn(new DtddMappingStatusDto(null, null, false, null));
    }

    private static BindingDto binding(String id, String name, String parentName, String parentBindingId) {
        return new BindingDto(id, "AUTO", "BATTLENET", name, "1", name, false, true, Set.of(), true, false,
                Set.of(), null, List.of(), null, parentName, parentBindingId);
    }

    private String overview(List<BindingDto> bindings) throws Exception {
        when(apiService.channelPage(any(), anyInt(), any(), any())).thenReturn(new ChannelPageData(
                new ChannelUserDto("id-1", "twitch-1", "enimaloc", "https://example.test/avatar.png"),
                "enimaloc", true, true, true, null,
                new PagedBindings(0, 1, bindings.size(), bindings),
                List.of(), Set.of(), List.of(), Set.of(),
                null, null, null, null, null, null, null, null));
        String html = mvc.perform(get("/spa/channel/enimaloc").locale(Locale.ENGLISH))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int start = html.indexOf("id=\"channel-bindings-list\"");
        // Up to the end of the overview: each row holds a list of its own (the category search)
        return html.substring(start, html.indexOf("</mdui-tab-panel>", start));
    }

    /** The start tag of the collapse item carrying {@code marker} in its attributes. */
    private static String itemTag(String html, String marker) {
        Matcher m = Pattern.compile("<mdui-collapse-item[^>]*" + Pattern.quote(marker) + "[^>]*>").matcher(html);
        assertThat(m.find()).as("item with %s", marker).isTrue();
        return m.group();
    }

    @Test
    void anOrphanVariant_isListedUnderAGhostOfItsGame() throws Exception {
        String list = overview(List.of(binding("f-1", "WoW: Forever", "World of Warcraft", null)));

        String ghost = itemTag(list, "binding-ghost");
        assertThat(ghost).doesNotContain("data-binding-id").contains("disabled");
        int ghostAt = list.indexOf(ghost);
        assertThat(list.indexOf("World of Warcraft", ghostAt)).isGreaterThan(ghostAt);
        assertThat(list).contains("Base game without a binding");
        assertThat(itemTag(list, "data-binding-id=\"f-1\"")).contains("binding-child");
        assertThat(list.indexOf("data-binding-id=\"f-1\"")).isGreaterThan(ghostAt);
    }

    @Test
    void aVariantWhoseParentIsOnAnotherPage_hasAGhostThatDoesNotDenyTheBinding() throws Exception {
        String list = overview(List.of(binding("f-1", "WoW: Forever", "World of Warcraft", "w-elsewhere")));

        assertThat(list).contains("binding-ghost").doesNotContain("Base game without a binding");
    }

    @Test
    void aVariantOfABoundGame_isListedUnderItsParent() throws Exception {
        String list = overview(List.of(binding("f-1", "WoW: Forever", "World of Warcraft", "w-1"),
                binding("w-1", "World of Warcraft", null, null)));

        assertThat(list).doesNotContain("binding-ghost");
        assertThat(itemTag(list, "data-binding-id=\"w-1\"")).doesNotContain("binding-child");
        assertThat(itemTag(list, "data-binding-id=\"f-1\"")).contains("binding-child");
        assertThat(list.indexOf("data-binding-id=\"f-1\"")).isGreaterThan(list.indexOf("data-binding-id=\"w-1\""));
    }
}
