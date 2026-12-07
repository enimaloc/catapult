package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.security.Authz;
import fr.enimaloc.catapult.security.MethodSecurityConfig;
import fr.enimaloc.catapult.service.account.ChannelAccessService;
import fr.enimaloc.catapult.service.gameevents.GameEventsGate;
import fr.enimaloc.catapult.service.gsi.GsiGame;
import fr.enimaloc.catapult.service.gsi.GsiStateStore;
import fr.enimaloc.catapult.service.gsi.GsiTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.thymeleaf.autoconfigure.ThymeleafAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = ApiChannelGsiController.class,
        excludeAutoConfiguration = ThymeleafAutoConfiguration.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = "fr\\.enimaloc\\.catapult\\.experiment\\.thymeleaf\\..*"))
@Import({ApiUserResolver.class, MethodSecurityConfig.class, Authz.class})
@TestPropertySource(properties = "app.base-url=https://catapult.example/")
class ApiChannelGsiControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean UserAccountRepository accounts;
    @MockitoBean ChannelAccessService channelAccess;
    @MockitoBean GameEventsGate gate;
    @MockitoBean GsiTokenService tokens;
    @MockitoBean GsiStateStore store;

    private UserAccount owner;
    private UserAccount other;

    @BeforeEach
    void setUp() {
        owner = registered("enimaloc");
        other = registered("someone");
        when(channelAccess.canAccess(any(UserAccount.class), any(UserAccount.class))).thenReturn(true);
        when(store.lastAccepted(any(), any())).thenReturn(Optional.empty());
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
        return "/api/internal/users/" + owner.getId() + "/gsi";
    }

    @Test
    void statusTellsTheTokenAndWhenEachGameLastReported() throws Exception {
        Instant at = Instant.parse("2026-12-07T10:00:00Z");
        when(tokens.current(owner)).thenReturn(Optional.of("cat_tok"));
        when(store.lastAccepted(owner.getId(), GsiGame.CS2)).thenReturn(Optional.of(at));

        mvc.perform(get(base()).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenExists").value(true))
                .andExpect(jsonPath("$.games.cs2.lastReceivedAt").value("2026-12-07T10:00:00Z"))
                .andExpect(jsonPath("$.games.dota2.lastReceivedAt").doesNotExist());
    }

    @Test
    void statusWithoutATokenSaysSo() throws Exception {
        when(tokens.current(owner)).thenReturn(Optional.empty());

        mvc.perform(get(base()).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenExists").value(false));
    }

    @Test
    void downloadCreatesATokenWhenMissing() throws Exception {
        when(tokens.current(owner)).thenReturn(Optional.empty());
        when(tokens.regenerate(owner)).thenReturn("cat_new");

        mvc.perform(get(base() + "/cs2.cfg").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"gamestate_integration_catapult.cfg\""))
                .andExpect(content().contentTypeCompatibleWith("text/plain"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"token\" \"cat_new\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "\"uri\" \"https://catapult.example/api/gsi\"")));

        verify(tokens).regenerate(owner);
    }

    @Test
    void downloadKeepsTheCurrentToken() throws Exception {
        when(tokens.current(owner)).thenReturn(Optional.of("cat_old"));

        mvc.perform(get(base() + "/dota2.cfg").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"token\" \"cat_old\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"neutralitems\" \"1\"")));

        verify(tokens, never()).regenerate(any());
    }

    @Test
    void anUnknownGameIs404() throws Exception {
        mvc.perform(get(base() + "/quake.cfg").with(as(owner)))
                .andExpect(status().isNotFound());
    }

    @Test
    void regenerateChangesTheFile() throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> stored = new java.util.concurrent.atomic.AtomicReference<>("cat_old");
        when(tokens.current(owner)).thenAnswer(call -> Optional.of(stored.get()));
        when(tokens.regenerate(owner)).thenAnswer(call -> {
            stored.set("cat_new");
            return "cat_new";
        });

        mvc.perform(post(base() + "/token").with(as(owner)).with(csrf()))
                .andExpect(status().isNoContent());
        verify(tokens).regenerate(owner);

        mvc.perform(get(base() + "/cs2.cfg").with(as(owner)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"token\" \"cat_new\"")));
    }

    @Test
    void notOwnerIs403() throws Exception {
        mvc.perform(get(base()).with(as(other))).andExpect(status().isForbidden());
        mvc.perform(get(base() + "/cs2.cfg").with(as(other))).andExpect(status().isForbidden());
        mvc.perform(post(base() + "/token").with(as(other)).with(csrf())).andExpect(status().isForbidden());

        verify(tokens, never()).regenerate(any());
    }

    @Test
    void experimentClosedIs403() throws Exception {
        doThrow(new ApiProblem(ErrorCode.FEATURE_DISABLED, "Feature not enabled")).when(gate).requireEnabled(owner);

        mvc.perform(get(base()).with(as(owner))).andExpect(status().isForbidden());
        mvc.perform(get(base() + "/cs2.cfg").with(as(owner))).andExpect(status().isForbidden());
        mvc.perform(post(base() + "/token").with(as(owner)).with(csrf())).andExpect(status().isForbidden());

        verify(tokens, never()).regenerate(any());
    }
}
