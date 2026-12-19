package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.binding.CustomBindingDto;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingsStateDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelPageData;
import fr.enimaloc.catapult.common.dto.channel.ChannelUserDto;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingStatusDto;
import fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto;
import fr.enimaloc.catapult.common.dto.channel.PagedBindings;
import fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto;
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
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto;

/** The webhooks card of the Integrations tab: for the owner while the experiment is open, nowhere else. */
@WebMvcTest(controllers = {IndexController.class, SpaFragmentController.class})
@Import({ModelFiller.class, WebSecurityConfig.class, TwitchatCatalogConfig.class})
class ChannelWebhooksRenderingTest {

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

    private String integrations(boolean owner, WebhooksStateDto webhooks) throws Exception {
        when(apiService.channelPage(any(), anyInt(), any(), any())).thenReturn(new ChannelPageData(
                new ChannelUserDto("id-1", "twitch-1", "enimaloc", "https://example.test/avatar.png"),
                "enimaloc", owner, true, true, null,
                new PagedBindings(0, 1, 0, List.of()),
                List.of(), Set.of(), List.of(), Set.of(),
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, webhooks));
        String html = mvc.perform(get("/spa/channel/enimaloc").locale(Locale.ENGLISH))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int start = html.indexOf("<mdui-tab-panel slot=\"panel\" value=\"integrations\"");
        if (start < 0) return "";
        return html.substring(start, html.indexOf("</mdui-tab-panel>", start));
    }

    @Test
    void ownerWithTheExperimentOpen_getsTheCard() throws Exception {
        String panel = integrations(true, new WebhooksStateDto(List.of(), 2, true,
                List.of("stream.started", "raid.received_from_member")));

        assertThat(panel).contains("id=\"channel-webhooks\"", "id=\"webhook-form\"", "Webhooks", "0/2",
                "Stream started", "Raid from a Catapult member", "value=\"raid.received_from_member\"",
                "data-label-limit-reached=\"You&#39;ve reached the 2-webhook limit", "X-Catapult-Signature", "name=\"enabled\"", "tick to turn it back on");
    }

    @Test
    void theCardCarriesTheTextsOfARefusedDeletion() throws Exception {
        String panel = integrations(true, new WebhooksStateDto(List.of(), 2, true, List.of("stream.started")));

        assertThat(panel).contains("data-label-in-use=\"Used by {0}. Remove it from those cards first.\"",
                "data-label-and=\"and\"", "data-label-scope-all-games=\"Default events — All games\"",
                "data-label-scope-incomplete=\"Default events — Incomplete game\"",
                "data-label-line-match-ended=\"Match ended\"", "data-label-line-achievements=",
                "data-label-line-notable-stats=");
    }

    @Test
    void withoutTheLimitShown_theCountIsHidden() throws Exception {
        String panel = integrations(true, new WebhooksStateDto(List.of(), null, false, List.of("stream.started")));

        assertThat(panel).contains("id=\"webhooks-count\" class=\"webhooks-count hidden\"");
    }

    @Test
    void closedExperiment_hasNoCard() throws Exception {
        assertThat(integrations(true, null)).doesNotContain("channel-webhooks");
    }

    /**
     * The Discord message's help lists what it may use from the catalogue: every game event's variables (a card may
     * route them to it) and the subscribable events', each event's scope on its box for the page to narrow the check
     * to the subscription, as catapult-api does. The member's closed experiments leave their variables out.
     */
    @Test
    void discordMessage_helpAndScopes_comeFromTheCatalogue() throws Exception {
        String panel = integrations(true, new WebhooksStateDto(List.of(), 2, true,
                List.of("stream.started", "raid.received_from_member")));

        int field = panel.indexOf("name=\"discordContent\"");
        String textarea = panel.substring(panel.lastIndexOf('<', field), panel.indexOf('>', field));
        assertThat(textarea).contains("data-template-scope=\"", "data-template-scope-base=\"",
                "&quot;ACHIEVEMENT_NAME&quot;", "&quot;RAIDER&quot;").doesNotContain("GUEST_STARS", "NOTIFICATION_");
        String help = panel.substring(panel.indexOf("class=\"template-help", field),
                panel.indexOf("</details>", field));
        assertThat(help).contains("{{ACHIEVEMENT_NAME}}", "{{RAIDER}}", "{{CHANNEL}}", "{{BASE_URL}}",
                "data-template-name=\"PREVIOUS_GAME_NAME\"", "data-template-name=\"HAS_GAME\"",
                "The achievement&#39;s name")
                .doesNotContain("GUEST_STARS", "DROP_NAME", "NOTIFICATION_TITLE");
        assertThat(panel).doesNotContain("Variables: {{GAME_NAME}}, {{PREVIOUS_GAME_NAME}}");
        // each subscribable event's own scope, on its box
        int box = panel.indexOf("value=\"raid.received_from_member\"");
        String raid = panel.substring(panel.lastIndexOf('<', box), panel.indexOf('>', box));
        assertThat(raid).contains("data-template-scope=\"", "&quot;RAIDER&quot;").doesNotContain("ACHIEVEMENT_NAME");
    }
}
