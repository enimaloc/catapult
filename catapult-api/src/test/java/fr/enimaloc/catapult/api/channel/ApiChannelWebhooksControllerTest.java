package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhookSecretDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.security.Authz;
import fr.enimaloc.catapult.security.MethodSecurityConfig;
import fr.enimaloc.catapult.service.account.ChannelAccessService;
import fr.enimaloc.catapult.service.webhook.WebhookService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.thymeleaf.autoconfigure.ThymeleafAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = ApiChannelWebhooksController.class,
        excludeAutoConfiguration = ThymeleafAutoConfiguration.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = "fr\\.enimaloc\\.catapult\\.experiment\\.thymeleaf\\..*"))
@Import({ApiUserResolver.class, MethodSecurityConfig.class, Authz.class})
class ApiChannelWebhooksControllerTest {

    private static final String BODY = """
            {"name":"Discord","url":"https://discord.com/api/webhooks/1/abc","format":"DISCORD","events":["*"],
             "discordContent":null,"enabled":true}""";
    private static final WebhookRequest REQUEST = new WebhookRequest("Discord", "https://discord.com/api/webhooks/1/abc",
            "DISCORD", List.of("*"), null, true);

    @Autowired MockMvc mvc;
    @MockitoBean UserAccountRepository accounts;
    @MockitoBean ChannelAccessService channelAccess;
    @MockitoBean WebhookService service;

    private UserAccount owner;
    private UserAccount other;
    private final UUID id = UUID.randomUUID();
    private final WebhookDto dto = new WebhookDto(id, "Discord", "discord.com", "DISCORD", List.of("*"), null, true,
            null, 0, null, null);

    @BeforeEach
    void setUp() {
        owner = registered("enimaloc");
        other = registered("someone");
        when(channelAccess.canAccess(any(UserAccount.class), any(UserAccount.class))).thenReturn(true);
    }

    private UserAccount registered(String username) {
        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setTwitchUsername(username);
        when(accounts.findById(user.getId())).thenReturn(Optional.of(user));
        when(accounts.findByTwitchUsername(username)).thenReturn(Optional.of(user));
        return user;
    }

    private static RequestPostProcessor as(UserAccount user) {
        return jwt().jwt(j -> j.subject(user.getId().toString()).claim("twitchId", "123"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private String base() {
        return "/api/internal/users/" + owner.getId() + "/webhooks";
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body, UserAccount as) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body).with(as(as)).with(csrf());
    }

    @Test
    void everyRoute_rejectsAnotherMember() throws Exception {
        mvc.perform(get(base()).with(as(other))).andExpect(status().isForbidden());
        mvc.perform(json(post(base()), BODY, other)).andExpect(status().isForbidden());
        mvc.perform(json(put(base() + "/" + id), BODY, other)).andExpect(status().isForbidden());
        mvc.perform(delete(base() + "/" + id).with(as(other)).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(base() + "/" + id + "/secret").with(as(other)).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(json(post(base() + "/" + id + "/test"), "{\"event\":\"stream.started\"}", other))
                .andExpect(status().isForbidden());
        mvc.perform(get(base() + "/" + id + "/deliveries").with(as(other))).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void anonymous_is401() throws Exception {
        mvc.perform(get(base())).andExpect(status().isUnauthorized());
    }

    @Test
    void state_neverShowsAUrlOrSecret() throws Exception {
        when(service.state(owner)).thenReturn(new WebhooksStateDto(List.of(dto), 2, true, List.of("stream.started")));

        mvc.perform(get(base()).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.webhooks[0].urlHost").value("discord.com"))
                .andExpect(jsonPath("$.webhooks[0].url").doesNotExist())
                .andExpect(jsonPath("$.webhooks[0].secret").doesNotExist())
                .andExpect(jsonPath("$.limit").value(2));
    }

    @Test
    void create_answersTheSecretOnce() throws Exception {
        when(service.create(owner, REQUEST)).thenReturn(new WebhookCreatedDto(dto, "whsec_x"));

        mvc.perform(json(post(base()), BODY, owner))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.secret").value("whsec_x"))
                .andExpect(jsonPath("$.webhook.id").value(id.toString()));
    }

    @Test
    void create_overTheLimit_is409WithItsCode() throws Exception {
        when(service.create(owner, REQUEST)).thenThrow(new ApiProblem(ErrorCode.LIMIT_REACHED, "At most 2"));

        mvc.perform(json(post(base()), BODY, owner))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("limit_reached"));
    }

    @Test
    void create_withABadUrl_is400WithItsCode() throws Exception {
        when(service.create(owner, REQUEST)).thenThrow(new ApiProblem(ErrorCode.WEBHOOK_URL_INVALID, "https only"));

        mvc.perform(json(post(base()), BODY, owner))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("webhook_url_invalid"));
    }

    @Test
    void create_withAnUnknownDiscordVariable_is400TemplateInvalidWithItsProblems() throws Exception {
        when(service.create(owner, REQUEST)).thenThrow(fr.enimaloc.catapult.api.error.TemplateInvalidException.of(
                List.of(new fr.enimaloc.catapult.common.template.TemplateProblem(
                        fr.enimaloc.catapult.common.template.TemplateProblem.Code.UNKNOWN_VARIABLE, 6, 9, "FOO_BAR"))));

        mvc.perform(json(post(base()), BODY, owner))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("template_invalid"))
                .andExpect(jsonPath("$.problems[0].name").value("FOO_BAR"))
                .andExpect(jsonPath("$.problems[0].start").value(6))
                .andExpect(jsonPath("$.problems[0].path").doesNotExist());
    }

    @Test
    void deletingAUsedWebhookAnswers409WithItsUsages() throws Exception {
        org.mockito.Mockito.doThrow(new fr.enimaloc.catapult.api.error.ApiProblem(
                fr.enimaloc.catapult.common.error.ErrorCode.WEBHOOK_IN_USE, "In use", java.util.Map.of("usages",
                List.of(new fr.enimaloc.catapult.common.dto.webhook.WebhookUsageDto("BINDING", id,
                        "League of Legends", "MATCH_ENDED", null))))).when(service).delete(owner, id);

        mvc.perform(delete(base() + "/" + id).with(as(owner)).with(csrf())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("webhook_in_use"))
                .andExpect(jsonPath("$.usages[0].scope").value("BINDING"))
                .andExpect(jsonPath("$.usages[0].gameName").value("League of Legends"))
                .andExpect(jsonPath("$.usages[0].line").value("MATCH_ENDED"));
    }

    @Test
    void update_delete_secret_test_deliveries() throws Exception {
        when(service.update(owner, id, REQUEST)).thenReturn(dto);
        when(service.regenerateSecret(owner, id)).thenReturn(new WebhookSecretDto("whsec_y"));
        when(service.deliveries(owner, id)).thenReturn(List.of(new WebhookDeliveryDto(UUID.randomUUID(),
                "stream.started", true, "SUCCEEDED", 1, 204, null, 12, Instant.parse("2026-11-30T20:00:00Z"), null)));

        mvc.perform(json(put(base() + "/" + id), BODY, owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Discord"));
        mvc.perform(delete(base() + "/" + id).with(as(owner)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post(base() + "/" + id + "/secret").with(as(owner)).with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.secret").value("whsec_y"));
        mvc.perform(json(post(base() + "/" + id + "/test"), "{\"event\":\"stream.started\"}", owner))
                .andExpect(status().isAccepted());
        mvc.perform(get(base() + "/" + id + "/deliveries").with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].statusCode").value(204));

        verify(service).delete(owner, id);
        verify(service).test(owner, id, new WebhookTestRequest("stream.started"));
    }
}
