package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.connect.LinkStateResponse;
import fr.enimaloc.catapult.event.binding.GameChangedEvent;
import fr.enimaloc.catapult.security.WebSecurityConfig;
import fr.enimaloc.catapult.service.ApiService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ChannelActionsController.class)
@Import({WebSecurityConfig.class, TemplateTexts.class})
@RecordApplicationEvents
class ChannelActionsControllerTest {

    @Autowired MockMvc mvc;
    @Autowired ApplicationEvents events;
    @MockitoBean ApiService apiService;

    @org.junit.jupiter.api.BeforeEach
    void catapultApiTakesTheActions() {
        ApiServiceStubs.actionsAnswer(apiService, 204);
    }

    @Test
    void anAction_answersCatapultApisRefusalOrFailure() throws Exception {
        when(apiService.cclToggle("enimaloc", "b1", true)).thenReturn(403);
        mvc.perform(post("/channel/enimaloc/bindings/b1/ccl-toggle").with(csrf())
                        .contentType("application/json").content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());

        when(apiService.toggleBot("enimaloc")).thenReturn(502);
        mvc.perform(post("/channel/enimaloc/settings/bot").with(csrf())).andExpect(status().isBadGateway());

        when(apiService.toggleBot("enimaloc")).thenReturn(200);
        mvc.perform(post("/channel/enimaloc/settings/bot").with(csrf())).andExpect(status().isNoContent());
    }

    @Test
    void toggleBot_callsApiServiceAndReturns204() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/bot").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).toggleBot("enimaloc");
    }

    @Test
    void recheckGame_callsApiServiceAndReturns204() throws Exception {
        mvc.perform(post("/channel/enimaloc/game/recheck").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).recheckGame("enimaloc");
    }

    @Test
    void recheckGame_publishesNothingItself() throws Exception {
        mvc.perform(post("/channel/enimaloc/game/recheck").with(csrf()));

        assertThat(events.stream(GameChangedEvent.class)).isEmpty();
    }

    @Test
    void toggleBot_withoutCsrf_isRejected() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/bot"))
                .andExpect(status().isForbidden());
    }

    @Test
    void cclToggle_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/bindings/abc-123/ccl-toggle").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isNoContent());

        verify(apiService).cclToggle("enimaloc", "abc-123", true);
    }

    @Test
    void ignoredToggle_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/bindings/abc-123/ignored-toggle").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"ignored\":true}"))
                .andExpect(status().isNoContent());

        verify(apiService).ignoredToggle("enimaloc", "abc-123", true);
    }

    @Test
    void steamPrivateAck_callsApiService() throws Exception {
        mvc.perform(post("/channel/enimaloc/bindings/abc-123/steam-private-ack").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).steamPrivateAck("enimaloc", "abc-123");
    }

    @Test
    void deleteBinding_callsApiService() throws Exception {
        mvc.perform(post("/channel/enimaloc/bindings/abc-123/delete").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).deleteBinding("enimaloc", "abc-123");
    }

    @Test
    void updateBinding_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/bindings/abc-123").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"twitchGameId\":\"509658\",\"twitchGameName\":\"Celeste\",\"ccls\":[\"violent-graphic\"]}"))
                .andExpect(status().isNoContent());

        verify(apiService).updateBinding("enimaloc", "abc-123", "509658", "Celeste",
                java.util.Set.of("violent-graphic"));
    }

    private static final java.util.List<fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto> SLOTS = java.util.List.of(
            new fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto(
                    fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto.Type.PANEL, 1, "ext-1", "Guide"));
    private static final String SLOTS_JSON = "[{\"type\":\"PANEL\",\"slot\":1,\"extensionId\":\"ext-1\",\"extensionName\":\"Guide\"}]";

    @Test
    void saveBindingExtensions_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/bindings/abc-123/extensions").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(SLOTS_JSON))
                .andExpect(status().isNoContent());

        verify(apiService).saveBindingExtensions("enimaloc", "abc-123", SLOTS);
    }

    @Test
    void saveNoGameExtensions_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/no-game/extensions").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(SLOTS_JSON))
                .andExpect(status().isNoContent());

        verify(apiService).saveNoGameExtensions("enimaloc", SLOTS);
    }

    @Test
    void saveIncompleteFallbackExtensions_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/incomplete-fallback/extensions").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(SLOTS_JSON))
                .andExpect(status().isNoContent());

        verify(apiService).saveIncompleteFallbackExtensions("enimaloc", SLOTS);
    }

    @Test
    void twitchExtensions_returnsTheInstalledAndActiveExtensions() throws Exception {
        org.mockito.Mockito.when(apiService.twitchExtensions("enimaloc")).thenReturn(
                new fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto(java.util.List.of(
                        new fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto.Installed("e1", "Guide", "1",
                                java.util.List.of(fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto.Type.PANEL), true)),
                        java.util.List.of()));

        mvc.perform(get("/channel/enimaloc/twitch/extensions"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.installed[0].id").value("e1"));
    }

    @Test
    void saveTws_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/bindings/abc-123/tws").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"tws\":[\"jumpscares\"]}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveTws("abc-123", java.util.Set.of("jumpscares"));
    }

    @Test
    void resetBinding_callsApiService() throws Exception {
        mvc.perform(post("/channel/bindings/abc-123/reset").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).resetBinding("abc-123");
    }

    @Test
    void resetTws_callsApiService() throws Exception {
        mvc.perform(post("/channel/bindings/abc-123/tws/reset").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).resetTws("abc-123");
    }

    @Test
    void toggleTwEnabled_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/bindings/abc-123/tw-enabled").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isNoContent());

        verify(apiService).toggleTwEnabled("abc-123", true);
    }

    @Test
    void saveSteamToken_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/steam-personal-token").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"secret-token\",\"shared\":true}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveSteamToken("enimaloc", "secret-token", true);
    }

    @Test
    void steamTokenSharing_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/steam-personal-token/sharing").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"shared\":false}"))
                .andExpect(status().isNoContent());

        verify(apiService).steamTokenSharing("enimaloc", false);
    }

    @Test
    void deleteSteamToken_callsApiService() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/steam-personal-token/delete").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).deleteSteamToken("enimaloc");
    }

    @Test
    void speedrunUsername_isSavedAndRemovedThroughTheApi() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/speedrun/username").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Linkus7\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/settings/speedrun/username/delete").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).saveSpeedrunUsername("enimaloc", "Linkus7");
        verify(apiService).deleteSpeedrunUsername("enimaloc");
    }

    @Test
    void speedrunApiKey_isSavedAndDeletedThroughTheApi() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/speedrun/api-key").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"apiKey\":\"abc123\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/settings/speedrun/api-key/delete").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).saveSpeedrunApiKey("enimaloc", "abc123");
        verify(apiService).deleteSpeedrunApiKey("enimaloc");
    }

    @Test
    void speedrun_refusalsKeepTheirStatus() throws Exception {
        when(apiService.saveSpeedrunUsername("enimaloc", "nobody")).thenReturn(400);
        when(apiService.saveSpeedrunApiKey("enimaloc", "bad")).thenReturn(503);

        mvc.perform(post("/channel/enimaloc/settings/speedrun/username").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/channel/enimaloc/settings/speedrun/api-key").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"apiKey\":\"bad\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void retroAchievementsUsername_isSavedAndRemovedThroughTheApi() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/retroachievements/username").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Bob\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/settings/retroachievements/username/delete").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).saveRetroAchievementsUsername("enimaloc", "Bob");
        verify(apiService).deleteRetroAchievementsUsername("enimaloc");
    }

    @Test
    void retroAchievementsApiKey_isSavedAndDeletedThroughTheApi() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/retroachievements/api-key").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"apiKey\":\"abc123\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/settings/retroachievements/api-key/delete").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).saveRetroAchievementsApiKey("enimaloc", "abc123");
        verify(apiService).deleteRetroAchievementsApiKey("enimaloc");
    }

    @Test
    void retroAchievements_refusalsKeepTheirStatus() throws Exception {
        when(apiService.saveRetroAchievementsUsername("enimaloc", "nobody")).thenReturn(400);
        when(apiService.saveRetroAchievementsApiKey("enimaloc", "bad")).thenReturn(503);

        mvc.perform(post("/channel/enimaloc/settings/retroachievements/username").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/channel/enimaloc/settings/retroachievements/api-key").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"apiKey\":\"bad\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void chessNames_areSavedAndRemovedThroughTheApi_andRefusalsKeepTheirStatus() throws Exception {
        when(apiService.saveChessUsername("enimaloc", "lichess", "nobody")).thenReturn(400);
        for (String site : List.of("chesscom", "lichess")) {
            mvc.perform(post("/channel/enimaloc/settings/chess/" + site).with(csrf())
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"hikaru\"}"))
                    .andExpect(status().isNoContent());
            mvc.perform(post("/channel/enimaloc/settings/chess/" + site + "/delete").with(csrf()))
                    .andExpect(status().isNoContent());
            verify(apiService).saveChessUsername("enimaloc", site, "hikaru");
            verify(apiService).deleteChessUsername("enimaloc", site);
        }
        mvc.perform(post("/channel/enimaloc/settings/chess/lichess").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\"}"))
                .andExpect(status().isBadRequest());
        // only the two sites are relayed
        mvc.perform(post("/channel/enimaloc/settings/chess/other").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"hikaru\"}"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void blizzardSettings_areSavedAndForgottenThroughTheApi() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/blizzard/region").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"region\":\"us\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/settings/blizzard/wow-main").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"region\":\"eu\",\"characterId\":1001}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/settings/blizzard/wow-characters/delete").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).saveBlizzardRegion("enimaloc", "us");
        verify(apiService).saveBlizzardWowMain("enimaloc", "eu", 1001L);
        verify(apiService).deleteBlizzardWowCharacters("enimaloc");
    }

    @Test
    void osuLink_isUnlinkedThroughTheApi() throws Exception {
        org.mockito.Mockito.when(apiService.deleteOsuLink("enimaloc")).thenReturn(204);

        mvc.perform(post("/channel/enimaloc/settings/osu/delete").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).deleteOsuLink("enimaloc");
    }

    @Test
    void bungieLink_isUnlinkedThroughTheApi() throws Exception {
        org.mockito.Mockito.when(apiService.deleteBungieLink("enimaloc")).thenReturn(204);

        mvc.perform(post("/channel/enimaloc/settings/bungie/delete").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).deleteBungieLink("enimaloc");
    }

    @Test
    void blizzardSettings_refusalsKeepTheirStatus() throws Exception {
        when(apiService.saveBlizzardRegion("enimaloc", "xx")).thenReturn(400);
        when(apiService.saveBlizzardWowMain("enimaloc", "eu", 9L)).thenReturn(404);

        mvc.perform(post("/channel/enimaloc/settings/blizzard/region").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"region\":\"xx\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/channel/enimaloc/settings/blizzard/wow-main").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"region\":\"eu\",\"characterId\":9}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void refreshSteamProfileCache_callsApiService() throws Exception {
        mvc.perform(post("/channel/enimaloc/steam/refresh-profile-cache").with(csrf()))
                .andExpect(status().isNoContent());

        verify(apiService).refreshSteamProfileCache("enimaloc");
    }

    /** A session logged in as {@code login}, its JWT naming it (unsigned: catapult-web only reads it). */
    private static org.springframework.mock.web.MockHttpSession as(String login) {
        java.util.Base64.Encoder base64 = java.util.Base64.getUrlEncoder().withoutPadding();
        String payload = base64.encodeToString(("{\"username\":\"" + login + "\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
        session.setAttribute(fr.enimaloc.catapult.service.http.ApiClient.SESSION_JWT_KEY, "e30." + payload + ".sig");
        return session;
    }

    @Test
    void minecraftStatus_returnsApiServiceResult() throws Exception {
        when(apiService.minecraftStatus("enimaloc"))
                .thenReturn(new LinkStateResponse("ACCEPTED", "Steve", "bot-account-1"));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/channel/enimaloc/minecraft")
                        .session(as("Enimaloc")))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.status").value("ACCEPTED"));
    }

    @Test
    void minecraftEnroll_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/minecraft/enroll").with(csrf()).session(as("enimaloc"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"name\":\" Steve \"}"))
                .andExpect(status().isNoContent());

        verify(apiService).minecraftEnroll("enimaloc", "Steve");
    }

    @Test
    void minecraftEnroll_withoutAName_isABadRequest_notSentOn() throws Exception {
        for (String body : new String[]{"{}", "{\"name\":\"  \"}"}) {
            mvc.perform(post("/channel/enimaloc/minecraft/enroll").with(csrf()).session(as("enimaloc"))
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }

        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).minecraftEnroll(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    /** The link is the member's own: never reached through another channel, nor logged out. */
    @Test
    void minecraft_onAnotherChannel_isForbidden() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/channel/someone/minecraft")
                .session(as("enimaloc"))).andExpect(status().isForbidden());
        mvc.perform(post("/channel/someone/minecraft/enroll").with(csrf()).session(as("enimaloc"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"name\":\"Steve\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/channel/someone/minecraft/sync").with(csrf()).session(as("enimaloc"))).andExpect(status().isForbidden());
        mvc.perform(post("/channel/enimaloc/minecraft/disconnect").with(csrf())).andExpect(status().isForbidden());

        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).minecraftStatus(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).minecraftEnroll(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).minecraftSync(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).minecraftDisconnect(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void minecraftSync_callsApiService() throws Exception {
        mvc.perform(post("/channel/enimaloc/minecraft/sync").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isNoContent());

        verify(apiService).minecraftSync("enimaloc");
    }

    @Test
    void disconnectCallsTheApi() throws Exception {
        mvc.perform(post("/channel/enimaloc/battlenet/disconnect").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/someone/battlenet/disconnect").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isForbidden());

        verify(apiService).battleNetDisconnect("enimaloc");
        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).battleNetDisconnect("someone");
    }

    @Test
    void ankamaStatus_isTheMembersOwn() throws Exception {
        when(apiService.ankamaStatus("enimaloc")).thenReturn(
                new fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse("PENDING", "Me#1", "Bot#2"));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/channel/enimaloc/ankama")
                        .session(as("enimaloc")))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.status").value("PENDING"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/channel/someone/ankama")
                .session(as("enimaloc"))).andExpect(status().isForbidden());
    }

    @Test
    void ankamaEnroll_relaysTheTrimmedNameTag() throws Exception {
        when(apiService.ankamaEnroll("enimaloc", "Me#1234")).thenReturn(new fr.enimaloc.catapult.service.http.ApiClient.Result<>(200,
                new fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse("PENDING", "Me#1234", "Bot#2")));

        mvc.perform(post("/channel/enimaloc/ankama/enroll").with(csrf()).session(as("enimaloc"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"nameTag\":\" Me#1234 \"}"))
                .andExpect(status().isNoContent());

        verify(apiService).ankamaEnroll("enimaloc", "Me#1234");
    }

    @Test
    void ankamaEnroll_withoutANameTag_isABadRequest_notSentOn() throws Exception {
        for (String body : new String[]{"{}", "{\"nameTag\":\"  \"}"}) {
            mvc.perform(post("/channel/enimaloc/ankama/enroll").with(csrf()).session(as("enimaloc"))
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }

        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never())
                .ankamaEnroll(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    /** A refusal carries its status, and for a 409 its reason, so that the card tells a full bot from a taken account. */
    @Test
    void ankamaEnroll_aConflict_relaysItsReason() throws Exception {
        when(apiService.ankamaEnroll("enimaloc", "Me#1")).thenReturn(new fr.enimaloc.catapult.service.http.ApiClient.Result<>(
                409, null, new fr.enimaloc.catapult.service.http.ApiError(null, null, tools.jackson.databind.json.JsonMapper.builder().build()
                        .readTree("{\"code\":\"conflict\",\"reason\":\"ALREADY_LINKED\"}"))));

        mvc.perform(post("/channel/enimaloc/ankama/enroll").with(csrf()).session(as("enimaloc"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"nameTag\":\"Me#1\"}"))
                .andExpect(status().isConflict())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.reason")
                        .value("ALREADY_LINKED"));
    }

    @Test
    void ankamaEnroll_otherRefusals_keepTheirStatus() throws Exception {
        when(apiService.ankamaEnroll("enimaloc", "Me#1")).thenReturn(
                new fr.enimaloc.catapult.service.http.ApiClient.Result<>(400, null));

        mvc.perform(post("/channel/enimaloc/ankama/enroll").with(csrf()).session(as("enimaloc"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"nameTag\":\"Me#1\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ankamaResendAndDisconnect_callTheApi() throws Exception {
        mvc.perform(post("/channel/enimaloc/ankama/resend").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/ankama/disconnect").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isNoContent());

        verify(apiService).ankamaResend("enimaloc");
        verify(apiService).ankamaDisconnect("enimaloc");
    }

    @Test
    void epicStatus_isTheMembersOwn() throws Exception {
        when(apiService.epicStatus("enimaloc")).thenReturn(
                new fr.enimaloc.catapult.common.dto.connect.EpicLinkStateResponse("PENDING", "Me", "Bot"));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/channel/enimaloc/epic")
                        .session(as("enimaloc")))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.status").value("PENDING"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.serviceAccountName")
                        .value("Bot"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/channel/someone/epic")
                .session(as("enimaloc"))).andExpect(status().isForbidden());
    }

    @Test
    void epicResendAndDisconnect_callTheApi() throws Exception {
        when(apiService.epicResend("enimaloc")).thenReturn(200);
        when(apiService.epicDisconnect("enimaloc")).thenReturn(204);

        mvc.perform(post("/channel/enimaloc/epic/resend").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/epic/disconnect").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isNoContent());

        verify(apiService).epicResend("enimaloc");
        verify(apiService).epicDisconnect("enimaloc");
    }

    @Test
    void epic_refusalsKeepTheirStatus() throws Exception {
        when(apiService.epicResend("enimaloc")).thenReturn(403);
        when(apiService.epicDisconnect("enimaloc")).thenReturn(502);

        mvc.perform(post("/channel/enimaloc/epic/resend").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/channel/enimaloc/epic/disconnect").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isBadGateway());
    }

    @Test
    void epic_onAnotherChannel_isForbidden() throws Exception {
        mvc.perform(post("/channel/someone/epic/resend").with(csrf()).session(as("enimaloc"))).andExpect(status().isForbidden());
        mvc.perform(post("/channel/someone/epic/disconnect").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isForbidden());

        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).epicResend(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).epicDisconnect(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void ankama_onAnotherChannel_isForbidden() throws Exception {
        mvc.perform(post("/channel/someone/ankama/enroll").with(csrf()).session(as("enimaloc"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"nameTag\":\"Me#1\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/channel/someone/ankama/resend").with(csrf()).session(as("enimaloc"))).andExpect(status().isForbidden());
        mvc.perform(post("/channel/someone/ankama/disconnect").with(csrf()).session(as("enimaloc"))).andExpect(status().isForbidden());

        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never())
                .ankamaEnroll(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).ankamaResend(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).ankamaDisconnect(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void minecraftDisconnect_callsApiService() throws Exception {
        mvc.perform(post("/channel/enimaloc/minecraft/disconnect").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isNoContent());

        verify(apiService).minecraftDisconnect("enimaloc");
    }

    @Test
    void xboxDisconnect_callsApiService() throws Exception {
        mvc.perform(post("/channel/enimaloc/xbox/disconnect").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isNoContent());

        verify(apiService).xboxDisconnect("enimaloc");
    }

    @Test
    void xboxDisconnect_onAnotherChannel_isForbidden() throws Exception {
        mvc.perform(post("/channel/someone/xbox/disconnect").with(csrf()).session(as("enimaloc")))
                .andExpect(status().isForbidden());

        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).xboxDisconnect(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void saveObsSettings_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/obs").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"host\":\"10.0.0.2\",\"port\":4456,\"password\":null}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveObsSettings("enimaloc", true, "10.0.0.2", 4456, null);
    }

    @Test
    void saveTwitchatBranch_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/twitchat/branch").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"branch\":\"beta\"}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveTwitchatBranch("enimaloc", "beta");
    }

    @Test
    void regenerateTwitchatWidget_answersTheNewLinks() throws Exception {
        when(apiService.regenerateTwitchatWidget("enimaloc")).thenReturn(new fr.enimaloc.catapult.service.http.ApiClient.Result<>(200,
                new fr.enimaloc.catapult.common.dto.twitchat.TwitchatSettingsResponse(true, "h", 4455, true, "11111111-2222-3333-4444-555555555555")));

        mvc.perform(post("/channel/enimaloc/settings/twitchat/regenerate").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"widgetUrl\":\"http://localhost/widget/obs/11111111-2222-3333-4444-555555555555\"}",
                        org.springframework.test.json.JsonCompareMode.STRICT));

        verify(apiService).regenerateTwitchatWidget("enimaloc");
    }

    @Test
    void regenerateTwitchatWidget_withoutAToken_answersNoContent() throws Exception {
        when(apiService.regenerateTwitchatWidget("enimaloc")).thenReturn(new fr.enimaloc.catapult.service.http.ApiClient.Result<>(200,
                new fr.enimaloc.catapult.common.dto.twitchat.TwitchatSettingsResponse(true, "h", 4455, true, null)));

        mvc.perform(post("/channel/enimaloc/settings/twitchat/regenerate").with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void regenerateTwitchatWidget_relaysCatapultApisStatus() throws Exception {
        when(apiService.regenerateTwitchatWidget("enimaloc")).thenReturn(new fr.enimaloc.catapult.service.http.ApiClient.Result<>(403, null));
        mvc.perform(post("/channel/enimaloc/settings/twitchat/regenerate").with(csrf()))
                .andExpect(status().isForbidden());

        when(apiService.regenerateTwitchatWidget("enimaloc")).thenReturn(new fr.enimaloc.catapult.service.http.ApiClient.Result<>(502, null));
        mvc.perform(post("/channel/enimaloc/settings/twitchat/regenerate").with(csrf()))
                .andExpect(status().isBadGateway());
    }

    @Test
    void regenerateTwitchatWidget_withoutCsrf_isRejectedAndNotRelayed() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/twitchat/regenerate"))
                .andExpect(status().isForbidden());

        org.mockito.Mockito.verifyNoInteractions(apiService);
    }

    @Test
    void saveCclSettings_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/ccl").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"cclEnabled\":true,\"blockedCcls\":[\"violent-graphic\"]}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveCclSettings("enimaloc", true, java.util.Set.of("violent-graphic"));
    }

    @Test
    void saveTwSettings_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/tws").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"blockedTws\":[\"jumpscares\"]}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveTwSettings("enimaloc", true, java.util.Set.of("jumpscares"));
    }

    @Test
    void saveNoGameSettings_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/no-game").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"twitchGameId\":\"509658\",\"twitchGameName\":\"Celeste\",\"ccls\":[\"violent-graphic\"],\"applyOnStreamStart\":true,\"applyOnNoGame\":false,\"applyOnStreamEnd\":true}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveNoGameSettings("enimaloc", "509658", "Celeste",
                java.util.Set.of("violent-graphic"), true, false, true, null);
    }

    @Test
    void saveRaidSettings_callsApiServiceWithParsedBody() throws Exception {
        when(apiService.saveRaidSettings("enimaloc", 20)).thenReturn(204);

        mvc.perform(post("/channel/enimaloc/settings/raid").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"restoreGameMinutes\":20}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveRaidSettings("enimaloc", 20);
    }

    @Test
    void previewTitle_relaysTheText_andAnswersTheTitle() throws Exception {
        var request = new fr.enimaloc.catapult.common.dto.channel.TitlePreviewRequest("Live {{GAME}}", "TEMPLATE", null, null);
        when(apiService.previewTitle("enimaloc", request))
                .thenReturn(new fr.enimaloc.catapult.common.dto.channel.TitlePreviewDto("Live Doom"));

        mvc.perform(post("/channel/enimaloc/title/preview").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"template\":\"Live {{GAME}}\",\"kind\":\"TEMPLATE\"}"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.title").value("Live Doom"));
    }

    @Test
    void previewTitle_unavailable_isA502() throws Exception {
        mvc.perform(post("/channel/enimaloc/title/preview").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"template\":\"x\",\"kind\":\"TEMPLATE\"}"))
                .andExpect(status().isBadGateway());
    }

    @Test
    void saveTitleSettings_callsApiServiceWithParsedBody() throws Exception {
        when(apiService.saveTitleSettings("enimaloc", true, "Playing {{GAME}}"))
                .thenReturn(new fr.enimaloc.catapult.service.http.ApiClient.Result<>(204, null));

        mvc.perform(post("/channel/enimaloc/settings/title").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"template\":\"Playing {{GAME}}\"}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveTitleSettings("enimaloc", true, "Playing {{GAME}}");
    }

    @Test
    void bindingTitle_passesCatapultApisGateOn() throws Exception {
        when(apiService.bindingTitle("enimaloc", "b1", "{{GAME}} blind"))
                .thenReturn(new fr.enimaloc.catapult.service.http.ApiClient.Result<>(403, null));

        mvc.perform(post("/channel/enimaloc/bindings/b1/title").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"{{GAME}} blind\"}"))
                .andExpect(status().isForbidden());
    }

    /** A title catapult-api refuses for its language: each problem told in the member's language, with its position. */
    @Test
    void titles_refusedForTheirTemplate_tellEachProblemTranslated() throws Exception {
        var refused = new fr.enimaloc.catapult.service.http.ApiClient.Result<Void>(400, null, TemplateTexts.unknownNope());
        when(apiService.saveTitleSettings("enimaloc", true, "{{NOPE}}")).thenReturn(refused);
        when(apiService.bindingTitle("enimaloc", "b1", "{{NOPE}}")).thenReturn(refused);
        when(apiService.saveNoGameSettings(org.mockito.ArgumentMatchers.eq("enimaloc"), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.eq("{{NOPE}}"))).thenReturn(refused);
        when(apiService.saveIncompleteFallbackSettings(org.mockito.ArgumentMatchers.eq("enimaloc"), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq("{{NOPE}}"))).thenReturn(refused);

        for (String[] call : List.of(
                new String[]{"/channel/enimaloc/settings/title", "{\"enabled\":true,\"template\":\"{{NOPE}}\"}"},
                new String[]{"/channel/enimaloc/bindings/b1/title", "{\"title\":\"{{NOPE}}\"}"},
                new String[]{"/channel/enimaloc/settings/no-game", "{\"ccls\":[],\"applyOnStreamStart\":false,"
                        + "\"applyOnNoGame\":false,\"applyOnStreamEnd\":false,\"title\":\"{{NOPE}}\"}"},
                new String[]{"/channel/enimaloc/settings/incomplete-fallback", "{\"ccls\":[],\"title\":\"{{NOPE}}\"}"})) {
            mvc.perform(post(call[0]).with(csrf()).locale(java.util.Locale.ENGLISH)
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(call[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code")
                            .value("template_invalid"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.messages[0]")
                            .value("Unknown variable NOPE (position 1)"));
        }
        mvc.perform(post("/channel/enimaloc/settings/title").with(csrf()).locale(java.util.Locale.FRENCH)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"template\":\"{{NOPE}}\"}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.messages[0]")
                        .value("Variable inconnue NOPE (position 1)"));
    }

    @Test
    void saveRaidSettings_passesCatapultApisRefusalOn() throws Exception {
        when(apiService.saveRaidSettings("enimaloc", 500)).thenReturn(400);

        mvc.perform(post("/channel/enimaloc/settings/raid").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"restoreGameMinutes\":500}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void saveIncompleteFallbackSettings_passesItsTitleOn() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/incomplete-fallback").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"twitchGameId\":\"1\",\"twitchGameName\":\"Art\",\"ccls\":[],\"title\":\"{{GAME}}, soon\"}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveIncompleteFallbackSettings("enimaloc", "1", "Art", java.util.Set.of(), "{{GAME}}, soon");
    }

    @Test
    void saveIncompleteFallbackSettings_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/incomplete-fallback").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"twitchGameId\":\"509658\",\"twitchGameName\":\"Celeste\",\"ccls\":[\"violent-graphic\"]}"))
                .andExpect(status().isNoContent());

        verify(apiService).saveIncompleteFallbackSettings("enimaloc", "509658", "Celeste",
                java.util.Set.of("violent-graphic"), null);
    }

    @Test
    void dtddSearch_returnsApiServiceResult() throws Exception {
        when(apiService.dtddSearch("celeste")).thenReturn(new fr.enimaloc.catapult.common.dto.channel.SearchResponse(
                List.of(new fr.enimaloc.catapult.common.dto.channel.SearchResultDto(4521L, "Celeste", "Video Game", null))));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/channel/dtdd-mapping/search").param("q", "celeste"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.results[0].name").value("Celeste"));
    }

    @Test
    void dtddValidate_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/dtdd-mapping/validate").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"igdbId\":\"100\"}"))
                .andExpect(status().isNoContent());

        verify(apiService).dtddValidate("100");
    }

    @Test
    void dtddPropose_callsApiServiceWithParsedBody() throws Exception {
        mvc.perform(post("/channel/dtdd-mapping/propose").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"igdbId\":\"100\",\"dtddId\":4521,\"reason\":\"wrong game\"}"))
                .andExpect(status().isNoContent());

        verify(apiService).dtddPropose("100", 4521L, "wrong game");
    }

    @Test
    void deleteAccount_relaysTheStatus_andNeedsCsrf() throws Exception {
        when(apiService.deleteAccount("me", "Me")).thenReturn(204);

        mvc.perform(post("/channel/me/settings/delete-account").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"confirmUsername\":\"Me\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/me/settings/delete-account")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"confirmUsername\":\"Me\"}"))
                .andExpect(status().isForbidden());

        verify(apiService, org.mockito.Mockito.times(1)).deleteAccount("me", "Me");
    }

    @Test
    void deleteAccount_relaysARefusal() throws Exception {
        when(apiService.deleteAccount("other", "x")).thenReturn(403);

        mvc.perform(post("/channel/other/settings/delete-account").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"confirmUsername\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void cancelDeletion_relaysTheStatus_andNeedsCsrf() throws Exception {
        when(apiService.cancelAccountDeletion("me")).thenReturn(204);

        mvc.perform(post("/channel/me/settings/cancel-deletion").with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/me/settings/cancel-deletion"))
                .andExpect(status().isForbidden());

        verify(apiService, org.mockito.Mockito.times(1)).cancelAccountDeletion("me");
    }

    @Test
    void riotSettings_areSavedAndForgottenThroughTheApi_andRefusalsKeepTheirStatus() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/riot/account").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"riotId\":\"Catapult#EUW\",\"platform\":\"euw1\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/settings/riot/account/delete").with(csrf()))
                .andExpect(status().isNoContent());
        verify(apiService).saveRiotAccount("enimaloc", "Catapult#EUW", "euw1");
        verify(apiService).deleteRiotAccount("enimaloc");

        when(apiService.saveRiotAccount("enimaloc", "Ghost#0000", "euw1")).thenReturn(400);
        when(apiService.saveRiotAccount("enimaloc", "Down#EUW", "euw1")).thenReturn(503);
        mvc.perform(post("/channel/enimaloc/settings/riot/account").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"riotId\":\"Ghost#0000\",\"platform\":\"euw1\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/channel/enimaloc/settings/riot/account").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"riotId\":\"Down#EUW\",\"platform\":\"euw1\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void supercellTag_isSavedAndForgottenThroughTheApi_andRefusalsKeepTheirStatus() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/supercell/clash-of-clans").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"tag\":\"#2PP\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/settings/supercell/clash-of-clans/delete").with(csrf()))
                .andExpect(status().isNoContent());
        verify(apiService).saveSupercellAccount("enimaloc", "clash-of-clans", "#2PP");
        verify(apiService).deleteSupercellAccount("enimaloc", "clash-of-clans");

        when(apiService.saveSupercellAccount("enimaloc", "brawl-stars", "#000")).thenReturn(400);
        when(apiService.saveSupercellAccount("enimaloc", "brawl-stars", "#9YY")).thenReturn(429);
        mvc.perform(post("/channel/enimaloc/settings/supercell/brawl-stars").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"tag\":\"#000\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/channel/enimaloc/settings/supercell/brawl-stars").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"tag\":\"#9YY\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void faceitNickname_isSavedAndForgottenThroughTheApi_andRefusalsKeepTheirStatus() throws Exception {
        mvc.perform(post("/channel/enimaloc/settings/faceit/nickname").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Catapult\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/settings/faceit/nickname/delete").with(csrf()))
                .andExpect(status().isNoContent());
        verify(apiService).saveFaceitNickname("enimaloc", "Catapult");
        verify(apiService).deleteFaceitNickname("enimaloc");

        when(apiService.saveFaceitNickname("enimaloc", "Ghost")).thenReturn(400);
        when(apiService.saveFaceitNickname("enimaloc", "Down")).thenReturn(503);
        mvc.perform(post("/channel/enimaloc/settings/faceit/nickname").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Ghost\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/channel/enimaloc/settings/faceit/nickname").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"Down\"}"))
                .andExpect(status().isServiceUnavailable());
    }
}
