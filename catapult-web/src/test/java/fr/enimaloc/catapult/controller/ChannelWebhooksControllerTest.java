package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhookSecretDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.security.WebSecurityConfig;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.CustomBindingSave;
import fr.enimaloc.catapult.service.WebhookDeletion;
import fr.enimaloc.catapult.common.dto.webhook.WebhookUsageDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ChannelWebhooksController.class)
@Import({WebSecurityConfig.class, TemplateTexts.class})
class ChannelWebhooksControllerTest {

    private static final UUID ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final String BODY = "{\"name\":\"Discord\",\"url\":\"https://discord.com/api/webhooks/1/a\","
            + "\"format\":\"DISCORD\",\"events\":[\"*\"],\"discordContent\":null,\"enabled\":true}";
    private static final WebhookRequest REQUEST = new WebhookRequest("Discord", "https://discord.com/api/webhooks/1/a",
            "DISCORD", List.of("*"), null, true);
    private static final WebhookDto DTO = new WebhookDto(ID, "Discord", "discord.com", "DISCORD", List.of("*"), null,
            true, null, 0, null, null);

    @Autowired MockMvc mvc;
    @MockitoBean ApiService apiService;

    @Test
    void state_isRelayed_orBadGateway() throws Exception {
        when(apiService.webhooks("enimaloc")).thenReturn(new WebhooksStateDto(List.of(DTO), 2, true, List.of()));
        mvc.perform(get("/channel/enimaloc/webhooks")).andExpect(status().isOk())
                .andExpect(jsonPath("$.webhooks[0].urlHost").value("discord.com"));

        when(apiService.webhooks("other")).thenReturn(null);
        mvc.perform(get("/channel/other/webhooks")).andExpect(status().isBadGateway());
    }

    @Test
    void create_relaysTheSecretUncached_andTheRefusalCodes() throws Exception {
        when(apiService.createWebhook("enimaloc", REQUEST))
                .thenReturn(new CustomBindingSave<>(201, new WebhookCreatedDto(DTO, "whsec_x"), null));
        mvc.perform(post("/channel/enimaloc/webhooks").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.secret").value("whsec_x"));

        when(apiService.createWebhook(any(), any())).thenReturn(new CustomBindingSave<>(409, null, ErrorCode.LIMIT_REACHED));
        mvc.perform(post("/channel/enimaloc/webhooks").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("limit_reached"));

        when(apiService.createWebhook(any(), any()))
                .thenReturn(new CustomBindingSave<>(400, null, ErrorCode.WEBHOOK_URL_INVALID));
        mvc.perform(post("/channel/enimaloc/webhooks").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("webhook_url_invalid"));
    }

    @Test
    void update_delete_secret_test_deliveries() throws Exception {
        when(apiService.updateWebhook("enimaloc", ID, REQUEST)).thenReturn(new CustomBindingSave<>(200, DTO, null));
        when(apiService.deleteWebhook("enimaloc", ID)).thenReturn(new WebhookDeletion(204));
        when(apiService.regenerateWebhookSecret("enimaloc", ID))
                .thenReturn(new CustomBindingSave<>(200, new WebhookSecretDto("whsec_y"), null));
        when(apiService.testWebhook("enimaloc", ID, new WebhookTestRequest("stream.started"))).thenReturn(202);
        when(apiService.webhookDeliveries("enimaloc", ID)).thenReturn(List.of(new WebhookDeliveryDto(UUID.randomUUID(),
                "stream.started", true, "SUCCEEDED", 1, 204, null, 9, Instant.parse("2026-11-30T20:00:00Z"), null)));

        mvc.perform(post("/channel/enimaloc/webhooks/" + ID).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(BODY)).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Discord"));
        mvc.perform(post("/channel/enimaloc/webhooks/" + ID + "/delete").with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post("/channel/enimaloc/webhooks/" + ID + "/secret").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.secret").value("whsec_y"));
        mvc.perform(post("/channel/enimaloc/webhooks/" + ID + "/test").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"event\":\"stream.started\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/channel/enimaloc/webhooks/" + ID + "/deliveries")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].statusCode").value(204));
    }

    @Test
    void refusedDeletionShowsWhereTheWebhookIsUsed() throws Exception {
        when(apiService.deleteWebhook("enimaloc", ID)).thenReturn(new WebhookDeletion(409, List.of(
                new WebhookUsageDto("BINDING", ID, "League of Legends", "MATCH_ENDED", null),
                new WebhookUsageDto("ALL_GAMES", null, null, "ACHIEVEMENTS", null))));

        mvc.perform(post("/channel/enimaloc/webhooks/" + ID + "/delete").with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("webhook_in_use"))
                .andExpect(jsonPath("$.usages[0].scope").value("BINDING"))
                .andExpect(jsonPath("$.usages[0].gameName").value("League of Legends"))
                .andExpect(jsonPath("$.usages[0].line").value("MATCH_ENDED"))
                .andExpect(jsonPath("$.usages[1].scope").value("ALL_GAMES"))
                .andExpect(jsonPath("$.usages[1].line").value("ACHIEVEMENTS"));
    }

    @Test
    void writesNeedCsrf() throws Exception {
        mvc.perform(post("/channel/enimaloc/webhooks").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    /** A message catapult-api refuses for its language: each problem told in the member's language. */
    @Test
    void create_refusedForItsTemplate_tellsEachProblemTranslated() throws Exception {
        when(apiService.createWebhook(any(), any())).thenReturn(new CustomBindingSave<>(400, null, ErrorCode.TEMPLATE_INVALID,
                TemplateTexts.unknownNope()));
        mvc.perform(post("/channel/enimaloc/webhooks").with(csrf()).locale(java.util.Locale.ENGLISH)
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("template_invalid"))
                .andExpect(jsonPath("$.messages[0]").value("Unknown variable NOPE (position 1)"));

        // any other refusal lists none
        when(apiService.createWebhook(any(), any())).thenReturn(new CustomBindingSave<>(400, null, ErrorCode.INVALID));
        mvc.perform(post("/channel/enimaloc/webhooks").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(jsonPath("$.code").value("invalid"))
                .andExpect(jsonPath("$.messages").doesNotExist());
    }
}
