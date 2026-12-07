package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.EventDestination;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.domain.gameevents.EventScope;
import fr.enimaloc.catapult.domain.gameevents.GameEventRule;
import fr.enimaloc.catapult.domain.twitchat.TwitchatEventAction;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import fr.enimaloc.catapult.repository.gameevents.GameEventRuleRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookRepository;
import fr.enimaloc.catapult.security.Authz;
import fr.enimaloc.catapult.security.MethodSecurityConfig;
import fr.enimaloc.catapult.service.account.ChannelAccessService;
import fr.enimaloc.catapult.service.gameevents.GameEventRouteService;
import fr.enimaloc.catapult.service.gameevents.GameEventRoutesPanel;
import fr.enimaloc.catapult.service.gameevents.GameEventSources;
import fr.enimaloc.catapult.service.gameevents.GameEventsGate;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import fr.enimaloc.catapult.service.notification.TwitchatEventActionService;
import fr.enimaloc.catapult.service.notification.TwitchatWidgetSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.thymeleaf.autoconfigure.ThymeleafAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The routes of a card and of the defaults, over the real panel and the real sources: a Riot reader that covers
 * "LoL" and produces matches, a Steam reader that covers nothing and produces achievements.
 */
@WebMvcTest(
        controllers = ApiChannelEventRoutesController.class,
        excludeAutoConfiguration = ThymeleafAutoConfiguration.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = "fr\\.enimaloc\\.catapult\\.experiment\\.thymeleaf\\..*"))
@Import({ApiUserResolver.class, MethodSecurityConfig.class, Authz.class, GameEventRoutesPanel.class,
        ApiChannelEventRoutesControllerTest.Sources.class})
class ApiChannelEventRoutesControllerTest {

    @TestConfiguration
    static class Sources {
        @Bean
        GameEventSources gameEventSources() {
            StatsReader riot = mock(StatsReader.class);
            when(riot.provider()).thenReturn(ProviderKey.RIOT);
            when(riot.covers(any(), any())).thenAnswer(call -> "LoL".equals(call.<DetectedGame>getArgument(0)
                    .getSourceName()));
            when(riot.producesMatches()).thenReturn(true);
            StatsReader steam = mock(StatsReader.class);
            when(steam.provider()).thenReturn(ProviderKey.STEAM);
            when(steam.producesAchievements()).thenReturn(true);
            IgdbService igdb = mock(IgdbService.class);
            when(igdb.resolveDetected(any(), any(), any())).thenReturn(Optional.empty());
            GameMappingRepository mappings = mock(GameMappingRepository.class);
            when(mappings.findBySourceTypeAndSourceId(any(), any())).thenReturn(Optional.empty());
            return new GameEventSources(List.of(riot, steam), igdb, mappings);
        }
    }

    @Autowired MockMvc mvc;
    @MockitoBean UserAccountRepository accounts;
    @MockitoBean ChannelAccessService channelAccess;
    @MockitoBean GameEventsGate gate;
    @MockitoBean GameEventRouteService routes;
    @MockitoBean GameBindingRepository bindings;
    @MockitoBean GameEventRuleRepository rules;
    @MockitoBean WebhookRepository webhooks;
    @MockitoBean TwitchatWidgetSettingsService twitchat;
    @MockitoBean TwitchatEventActionService twitchatActions;

    private UserAccount owner;
    private UserAccount other;
    private GameBinding lol;
    private Webhook discord;

    @BeforeEach
    void setUp() {
        owner = registered("enimaloc");
        other = registered("someone");
        when(channelAccess.canAccess(any(UserAccount.class), any(UserAccount.class))).thenReturn(true);
        lol = new GameBinding();
        lol.setId(UUID.randomUUID());
        lol.setUser(owner);
        lol.setSourceId("lol");
        lol.setSourceType(GameBinding.SourceType.MANUAL);
        lol.setSourceName("LoL");
        lol.setStatus(GameBinding.Status.AUTO);
        when(bindings.findByIdAndUser(lol.getId(), owner)).thenReturn(Optional.of(lol));
        when(bindings.findByIdAndUser(any(), eq(other))).thenReturn(Optional.empty());
        discord = new Webhook();
        discord.setId(UUID.randomUUID());
        discord.setUser(owner);
        discord.setName("Discord");
        discord.setEnabled(true);
        discord.setCreatedAt(Instant.EPOCH);
        when(webhooks.findByUserOrderByCreatedAt(owner)).thenReturn(List.of(discord));
        when(twitchat.isEnabled(owner)).thenReturn(true);
        when(routes.own(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(routes.inherited(any(), any(), any(), any())).thenReturn(Targets.NONE);
        when(routes.resolveRule(any())).thenReturn(Targets.NONE);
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

    private String card(UUID bindingId) {
        return "/api/internal/users/" + owner.getId() + "/bindings/" + bindingId + "/event-routes";
    }

    private String defaults() {
        return "/api/internal/users/" + owner.getId() + "/event-routes/defaults";
    }

    private static String body(String scope, String kind, UUID ruleId, String destination, UUID webhookId) {
        return "{\"scope\":" + quoted(scope) + ",\"kind\":" + quoted(kind) + ",\"ruleId\":" + quoted(ruleId)
                + ",\"destination\":" + quoted(destination) + ",\"webhookId\":" + quoted(webhookId) + ",\"on\":true}";
    }

    private static String quoted(Object value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    @Test
    void lineAvailabilityFollowsTheProvidersCoveringTheGame() throws Exception {
        when(routes.inherited(owner, EventScope.BINDING, lol, EventLineKind.MATCH_ENDED))
                .thenReturn(new Targets(Set.of(discord.getId()), true));
        when(routes.own(owner, EventScope.BINDING, lol, EventLineKind.NOTABLE_STATS))
                .thenReturn(Optional.of(Targets.NONE));

        mvc.perform(get(card(lol.getId())).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.destinations", hasSize(2)))
                .andExpect(jsonPath("$.destinations[0].kind").value("TWITCHAT"))
                .andExpect(jsonPath("$.destinations[0].enabled").value(true))
                .andExpect(jsonPath("$.destinations[1].kind").value("WEBHOOK"))
                .andExpect(jsonPath("$.destinations[1].name").value("Discord"))
                .andExpect(jsonPath("$.destinations[1].webhookId").value(discord.getId().toString()))
                .andExpect(jsonPath("$.lines", hasSize(3)))
                .andExpect(jsonPath("$.lines[0].kind").value("MATCH_ENDED"))
                .andExpect(jsonPath("$.lines[0].scope").value("BINDING"))
                .andExpect(jsonPath("$.lines[0].available").value(true))
                .andExpect(jsonPath("$.lines[0].customized").value(false))
                .andExpect(jsonPath("$.lines[0].followsDefault", hasSize(2)))
                .andExpect(jsonPath("$.lines[0].followsDefault[0].kind").value("TWITCHAT"))
                .andExpect(jsonPath("$.lines[0].followsDefault[1].webhookId").value(discord.getId().toString()))
                .andExpect(jsonPath("$.lines[0].routes", hasSize(0)))
                .andExpect(jsonPath("$.lines[1].kind").value("ACHIEVEMENTS"))
                .andExpect(jsonPath("$.lines[1].available").value(false))
                .andExpect(jsonPath("$.lines[2].kind").value("NOTABLE_STATS"))
                .andExpect(jsonPath("$.lines[2].available").value(true))
                .andExpect(jsonPath("$.lines[2].customized").value(true))
                .andExpect(jsonPath("$.lines[2].routes", hasSize(0)));
    }

    @Test
    void aCardListsItsRulesWithTheirOwnRoutesAndTheTwitchatWarning() throws Exception {
        GameEventRule rule = new GameEventRule();
        rule.setId(UUID.randomUUID());
        rule.setBinding(lol);
        rule.setProvider("faceit");
        rule.setStatKey("elo");
        rule.setThreshold(new java.math.BigDecimal("2000.00"));
        rule.setDirection("UP");
        when(rules.findByBindingOrderByCreatedAt(lol)).thenReturn(List.of(rule));
        when(routes.resolveRule(rule.getId())).thenReturn(new Targets(Set.of(), true));
        when(twitchatActions.enabledActions(owner, TwitchatNotificationEventType.STAT_THRESHOLD_CROSSED))
                .thenReturn(List.of(new TwitchatEventAction()));

        mvc.perform(get(card(lol.getId())).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines", hasSize(4)))
                .andExpect(jsonPath("$.lines[0].twitchatActionEnabled").value(false))
                .andExpect(jsonPath("$.lines[3].kind").value("RULE"))
                .andExpect(jsonPath("$.lines[3].ruleId").value(rule.getId().toString()))
                .andExpect(jsonPath("$.lines[3].label").value("Elo >= 2000"))
                .andExpect(jsonPath("$.lines[3].customized").value(true))
                .andExpect(jsonPath("$.lines[3].routes[0].kind").value("TWITCHAT"))
                .andExpect(jsonPath("$.lines[3].followsDefault", hasSize(0)))
                .andExpect(jsonPath("$.lines[3].twitchatActionEnabled").value(true));
    }

    @Test
    void putTicksOneDestinationAndAnswersTheNewState() throws Exception {
        mvc.perform(put(card(lol.getId())).contentType(MediaType.APPLICATION_JSON)
                        .content(body(null, "MATCH_ENDED", null, "WEBHOOK", discord.getId()))
                        .with(as(owner)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines", hasSize(3)));

        verify(routes).set(owner, EventScope.BINDING, lol.getId(), EventLineKind.MATCH_ENDED, null,
                EventDestination.WEBHOOK, discord.getId(), true);
    }

    @Test
    void putOnAnotherMembersBindingIs404() throws Exception {
        mvc.perform(put("/api/internal/users/" + other.getId() + "/bindings/" + lol.getId() + "/event-routes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("BINDING", "MATCH_ENDED", null, "TWITCHAT", null))
                        .with(as(other)).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("not_found"));

        verify(routes, never()).set(any(), any(), any(), any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void aCardRefusesAnotherScopeAndAnUnknownKind() throws Exception {
        mvc.perform(put(card(lol.getId())).contentType(MediaType.APPLICATION_JSON)
                        .content(body("ALL_GAMES", "MATCH_ENDED", null, "TWITCHAT", null))
                        .with(as(owner)).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(put(card(lol.getId())).contentType(MediaType.APPLICATION_JSON)
                        .content(body(null, "NOPE", null, "TWITCHAT", null))
                        .with(as(owner)).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(put(card(lol.getId())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"MATCH_ENDED\",\"destination\":\"TWITCHAT\"}")
                        .with(as(owner)).with(csrf()))
                .andExpect(status().isBadRequest());

        verify(routes, never()).set(any(), any(), any(), any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void resetPutsACardLineBackOnItsDefault() throws Exception {
        mvc.perform(post(card(lol.getId()) + "/reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"NOTABLE_STATS\"}").with(as(owner)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines", hasSize(3)));

        verify(routes).reset(owner, EventScope.BINDING, lol.getId(), EventLineKind.NOTABLE_STATS);
    }

    @Test
    void defaultsHaveNoRuleLines() throws Exception {
        when(routes.own(owner, EventScope.ALL_GAMES, null, EventLineKind.ACHIEVEMENTS))
                .thenReturn(Optional.of(new Targets(Set.of(discord.getId()), false)));
        when(routes.inherited(owner, EventScope.INCOMPLETE, null, EventLineKind.ACHIEVEMENTS))
                .thenReturn(new Targets(Set.of(discord.getId()), false));

        mvc.perform(get(defaults()).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines", hasSize(50)))
                .andExpect(jsonPath("$.lines[?(@.kind == 'RULE')]", hasSize(0)))
                .andExpect(jsonPath("$.lines[?(@.available == false)]", hasSize(0)))
                .andExpect(jsonPath("$.lines[1].scope").value("ALL_GAMES"))
                .andExpect(jsonPath("$.lines[1].kind").value("ACHIEVEMENTS"))
                .andExpect(jsonPath("$.lines[1].customized").value(true))
                .andExpect(jsonPath("$.lines[1].routes[0].webhookId").value(discord.getId().toString()))
                .andExpect(jsonPath("$.lines[26].scope").value("INCOMPLETE"))
                .andExpect(jsonPath("$.lines[26].customized").value(false))
                .andExpect(jsonPath("$.lines[26].followsDefault[0].kind").value("WEBHOOK"));
        verifyNoInteractions(rules);
    }

    @Test
    void defaultsTakeTheirScopeAndRefuseACardOrARule() throws Exception {
        mvc.perform(put(defaults()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("INCOMPLETE", "ACHIEVEMENTS", null, "TWITCHAT", null))
                        .with(as(owner)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines", hasSize(50)));
        verify(routes).set(owner, EventScope.INCOMPLETE, null, EventLineKind.ACHIEVEMENTS, null,
                EventDestination.TWITCHAT, null, true);

        for (String refused : List.of(body(null, "ACHIEVEMENTS", null, "TWITCHAT", null),
                body("BINDING", "ACHIEVEMENTS", null, "TWITCHAT", null),
                body("ALL_GAMES", "RULE", UUID.randomUUID(), "TWITCHAT", null))) {
            mvc.perform(put(defaults()).contentType(MediaType.APPLICATION_JSON).content(refused)
                            .with(as(owner)).with(csrf()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("invalid"));
        }
        mvc.perform(post(defaults() + "/reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scope\":\"INCOMPLETE\",\"kind\":\"ACHIEVEMENTS\"}").with(as(owner)).with(csrf()))
                .andExpect(status().isOk());
        verify(routes).reset(owner, EventScope.INCOMPLETE, null, EventLineKind.ACHIEVEMENTS);
    }

    @Test
    void closedExperimentIs403() throws Exception {
        doThrow(new ApiProblem(ErrorCode.FEATURE_DISABLED, "off")).when(gate).requireEnabled(owner);

        mvc.perform(get(card(lol.getId())).with(as(owner))).andExpect(status().isForbidden());
        mvc.perform(get(defaults()).with(as(owner))).andExpect(status().isForbidden());
        mvc.perform(put(defaults()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("ALL_GAMES", "ACHIEVEMENTS", null, "TWITCHAT", null))
                        .with(as(owner)).with(csrf()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(routes);
    }

    @Test
    void notOwnerIs403() throws Exception {
        mvc.perform(get(card(lol.getId())).with(as(other))).andExpect(status().isForbidden());
        mvc.perform(get(defaults()).with(as(other))).andExpect(status().isForbidden());
        mvc.perform(post(defaults() + "/reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scope\":\"ALL_GAMES\",\"kind\":\"ACHIEVEMENTS\"}").with(as(other)).with(csrf()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(routes);
    }
}
