package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventStatOptionDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.security.Authz;
import fr.enimaloc.catapult.security.MethodSecurityConfig;
import fr.enimaloc.catapult.service.account.ChannelAccessService;
import fr.enimaloc.catapult.service.gameevents.GameEventRuleService;
import fr.enimaloc.catapult.service.gameevents.GameEventsGate;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = ApiChannelGameEventsController.class,
        excludeAutoConfiguration = ThymeleafAutoConfiguration.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = "fr\\.enimaloc\\.catapult\\.experiment\\.thymeleaf\\..*"))
@Import({ApiUserResolver.class, MethodSecurityConfig.class, Authz.class})
class ApiChannelGameEventsControllerTest {

    private static final String BODY = "{\"provider\":\"faceit\",\"statKey\":\"elo\",\"threshold\":2000,\"direction\":\"UP\"}";

    @Autowired MockMvc mvc;
    @MockitoBean UserAccountRepository accounts;
    @MockitoBean ChannelAccessService channelAccess;
    @MockitoBean GameEventRuleService rules;
    @MockitoBean GameEventsGate gate;

    private UserAccount owner;
    private UserAccount other;
    private final UUID binding = UUID.randomUUID();
    private final UUID rule = UUID.randomUUID();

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
        return "/api/internal/users/" + owner.getId() + "/bindings/" + binding + "/event-rules";
    }

    @Test
    void getReturnsState() throws Exception {
        when(rules.state(owner, binding)).thenReturn(new GameEventRulesStateDto(
                List.of(new GameEventRuleDto(rule, "faceit", "elo", "Elo", null, null)),
                List.of(new GameEventStatOptionDto("faceit", "elo", "Elo", true)), 10));

        mvc.perform(get(base()).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rules[0].statName").value("Elo"))
                .andExpect(jsonPath("$.options[0].numeric").value(true))
                .andExpect(jsonPath("$.limit").value(10));
    }

    @Test
    void postCreates201() throws Exception {
        when(rules.add(owner, binding, new GameEventRuleRequest("faceit", "elo", new BigDecimal("2000"), "UP")))
                .thenReturn(new GameEventRuleDto(rule, "faceit", "elo", "Elo", new BigDecimal("2000"), "UP"));

        mvc.perform(post(base()).contentType(MediaType.APPLICATION_JSON).content(BODY).with(as(owner)).with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.direction").value("UP"));
    }

    @Test
    void deleteIs204() throws Exception {
        mvc.perform(delete(base() + "/" + rule).with(as(owner)).with(csrf())).andExpect(status().isNoContent());
        verify(rules).delete(owner, binding, rule);
    }

    @Test
    void closedExperimentIs403() throws Exception {
        doThrow(new ApiProblem(ErrorCode.FEATURE_DISABLED, "off")).when(gate).requireEnabled(owner);

        mvc.perform(get(base()).with(as(owner))).andExpect(status().isForbidden());
        verifyNoInteractions(rules);
    }

    @Test
    void notOwnerIs403() throws Exception {
        mvc.perform(get(base()).with(as(other))).andExpect(status().isForbidden());
        mvc.perform(post(base()).contentType(MediaType.APPLICATION_JSON).content(BODY).with(as(other)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete(base() + "/" + rule).with(as(other)).with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(rules);
    }
}
