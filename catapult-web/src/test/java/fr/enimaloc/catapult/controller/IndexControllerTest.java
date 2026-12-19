package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.admin.AdminPage;
import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.CclDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelPageData;
import fr.enimaloc.catapult.common.dto.channel.ChannelUserDto;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingCurrentDto;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingStatusDto;
import fr.enimaloc.catapult.common.dto.channel.GameDto;
import fr.enimaloc.catapult.common.dto.channel.PagedBindings;
import fr.enimaloc.catapult.common.dto.channel.TwDto;
import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
import fr.enimaloc.catapult.common.dto.notification.NotificationDto;
import fr.enimaloc.catapult.common.dto.notification.Severity;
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

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Regression coverage for the /channel/{username} route: it was previously broken two
 * ways — the SPA fragment endpoint pointed at the wrong template (pages/channels instead
 * of pages/channel, silently rendering empty content since Thymeleaf's fragment selector
 * doesn't throw on a zero-match selection), and the username path variable was discarded
 * entirely instead of being threaded into the model.
 */
@WebMvcTest(controllers = {IndexController.class, SpaFragmentController.class})
// I18nConfiguration: titles like "{0} - #{app.brand}" need its message source, as in production.
@Import({ModelFiller.class, SiteMetaTags.class, LocalInstanceBusConfig.class, WebSecurityConfig.class, TwitchatCatalogConfig.class, I18nConfiguration.class})
class IndexControllerTest {

    @Autowired MockMvc mvc;
    @Autowired org.springframework.context.MessageSource messages;
    @MockitoBean ApiService apiService;
    @MockitoBean NavEventStreamController navEvents;
    @MockitoBean fr.enimaloc.catapult.service.debug.DebugMembers debugMembers;

    /**
     * The channel template now dereferences {@code channelPage} on the model, so every
     * test that renders it (even ones not asserting on channelPage itself) needs a
     * non-null stub. lenient() avoids UnnecessaryStubbingException on the test below that
     * overrides this stub with its own value.
     */
    @BeforeEach
    void stubDefaultChannelPage() {
        ChannelPageData data = new ChannelPageData(
                new ChannelUserDto("id-1", "twitch-1", "enimaloc", "https://example.test/avatar.png"),
                "enimaloc", true, true, true, null,
                new PagedBindings(0, 1, 0, List.of()),
                List.of(), java.util.Set.of(), List.of(), java.util.Set.of(),
                null, null, null, null, null, null, null, null);
        lenient().when(apiService.channelPage(any(), anyInt(), any(), any())).thenReturn(data);
        lenient().when(apiService.channelSettings(any())).thenReturn(new UserSettingsDto(
                false, java.util.Set.of(), null, null, java.util.Set.of(), false, false, false,
                null, null, java.util.Set.of(), List.of(), false, java.util.Set.of(), List.of(), null, false));
        lenient().when(apiService.dtddMappingStatus(any())).thenReturn(new DtddMappingStatusDto(null, null, false, null));
    }

    @Test
    void spaChannelFragment_rendersChannelTemplate_notChannelsTemplate() throws Exception {
        mvc.perform(get("/spa/channel/enimaloc"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/channel :: channel"))
                .andExpect(model().attribute("username", "enimaloc"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyString())));
    }

    @Test
    void channelFullPage_threadsUsernameIntoModel() throws Exception {
        mvc.perform(get("/channel/enimaloc"))
                .andExpect(status().isOk())
                .andExpect(view().name("index"))
                .andExpect(model().attribute("username", "enimaloc"))
                .andExpect(model().attribute("page", "channel"));
    }

    /** The page tells each problem of the template language in the member's language, for every field's live check. */
    @Test
    void channelFullPage_carriesTheTemplateProblemsLabels() throws Exception {
        String english = mvc.perform(get("/channel/enimaloc").locale(java.util.Locale.ENGLISH)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String french = mvc.perform(get("/channel/enimaloc").locale(java.util.Locale.FRENCH)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(english).contains("data-template-problem-unknown-variable=\"Unknown variable {0} (position {1})\"",
                "data-template-problem-unknown-condition=", "data-template-problem-bad-condition=",
                "data-template-problem-text-ordering=", "data-template-problem-unclosed=",
                "data-template-problem-conditions-disabled=");
        assertThat(french).contains("data-template-problem-unknown-variable=\"Variable inconnue {0} (position {1})\"");
    }

    /** Why catapult-api refused an Epic login: channel-connections.js tells it from these, in the page's language. */
    @Test
    void channelFullPage_carriesTheEpicLinkErrors() throws Exception {
        String html = mvc.perform(get("/channel/enimaloc").locale(java.util.Locale.ENGLISH))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("data-label-epic-full=\"Every Catapult Epic Games account is full for now: linking will be possible"
                        + " again soon.\"")
                .contains("data-label-epic-already-linked=\"This Epic Games account is already linked to another Catapult"
                        + " channel\"")
                .contains("data-label-epic-unavailable=\"Epic Games linking is not available for now: try again"
                        + " later.\"");
    }

    /** catapult-api answers nothing for a visitor, an unknown channel or one the member may not see. */
    @Test
    void channelPage_withoutData_showsTheErrorPage_insteadOfFailing() throws Exception {
        when(apiService.channelPage(any(), anyInt(), any(), any())).thenReturn(null);
        String key = ApiClient.SESSION_JWT_KEY;

        mvc.perform(get("/channel/ghost")).andExpect(status().isUnauthorized())
                .andExpect(view().name("index")).andExpect(model().attribute("error", true));
        mvc.perform(get("/spa/channel/ghost")).andExpect(status().isUnauthorized())
                .andExpect(view().name("pages/error :: error"));
        mvc.perform(get("/channel/ghost").sessionAttr(key, "jwt")).andExpect(status().isNotFound())
                .andExpect(view().name("index")).andExpect(model().attribute("error", true));
        mvc.perform(get("/spa/channel/ghost").sessionAttr(key, "jwt")).andExpect(status().isNotFound())
                .andExpect(view().name("pages/error :: error"));
        verify(apiService, never()).channelSettings(any());
    }

    @Test
    void channelFullPage_putsChannelPageDataInModel() throws Exception {
        ChannelPageData data = new ChannelPageData(
                new ChannelUserDto("id-1", "twitch-1", "enimaloc", "https://example.test/avatar.png"),
                "enimaloc", true, true, true, null,
                new PagedBindings(0, 1, 0, List.of()),
                List.of(), java.util.Set.of(), List.of(), java.util.Set.of(),
                null, null, null, null, null, null, null, null);
        when(apiService.channelPage(org.mockito.ArgumentMatchers.eq("enimaloc"), anyInt(), any(), any()))
                .thenReturn(data);

        mvc.perform(get("/channel/enimaloc"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("channelPage", data));
    }

    @Test
    void channelFullPage_threadsPageAndFilterParams() throws Exception {
        ChannelPageData data = new ChannelPageData(
                new ChannelUserDto("id-1", "twitch-1", "enimaloc", "https://example.test/avatar.png"),
                "enimaloc", true, true, true, null,
                new PagedBindings(2, 5, 90, List.of()),
                List.of(), java.util.Set.of(), List.of(), java.util.Set.of(),
                "AUTO", null, null, null, null, null, null, null);
        when(apiService.channelPage("enimaloc", 2, "AUTO", null)).thenReturn(data);

        mvc.perform(get("/channel/enimaloc").param("page", "2").param("status", "AUTO"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("channelPage", data));
    }

    /**
     * A moderator viewing a channel they don't own: the page renders without the owner-only
     * parts (integrations, bot), whose model ModelFiller#channel leaves out for them.
     */
    @Test
    void channelFullPage_moderatorViewer_rendersWithoutError() throws Exception {
        ChannelPageData data = new ChannelPageData(
                new ChannelUserDto("id-1", "twitch-1", "enimaloc", "https://example.test/avatar.png"),
                "enimaloc", false, true, true, null,
                new PagedBindings(0, 1, 0, List.of()),
                List.of(), java.util.Set.of(), List.of(), java.util.Set.of(),
                null, null, null, null, null, null, null, null);
        when(apiService.channelPage(org.mockito.ArgumentMatchers.eq("enimaloc"), anyInt(), any(), any()))
                .thenReturn(data);

        mvc.perform(get("/channel/enimaloc"))
                .andExpect(status().isOk());
    }

    /**
     * spa.js builds its router from this inline JSON: every SpaPage must keep the property
     * names it reads (id, templateUrl, dynamic, titleKey) whatever serializer Thymeleaf picks.
     */
    @Test
    void indexPage_inlinesTheSpaRoutesAsJsonForTheRouter() throws Exception {
        String html = mvc.perform(get("/privacy"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // Thymeleaf 3.1.4+ escapes "/" as "\/" in JavaScript inlining: still the same JS string.
        String spa = html.substring(html.indexOf("spa: ") + 5, html.indexOf("titles: "))
                .replace("\\/", "/");
        org.assertj.core.api.Assertions.assertThat(spa)
                .contains("\"id\":\"privacy\"")
                .contains("\"templateUrl\":\"/spa/channel\"")
                .contains("\"dynamic\":true")
                .contains("\"titleKey\":\"page.title.landing\"");
    }

    @Test
    void unknownPage_isARealNotFound_keptOutOfSearchEngines() throws Exception {
        mvc.perform(get("/nope"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<meta name=\"robots\" content=\"noindex\">")));
    }

    @Test
    void aDynamicPageWithoutItsSegment_isARealNotFound() throws Exception {
        mvc.perform(get("/channel")).andExpect(status().isNotFound());
    }

    @Test
    void publicPage_describesItselfWithItsCanonicalUrl() throws Exception {
        String html = mvc.perform(get("/privacy").param("utm_source", "x"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(html)
                .contains("<meta name=\"description\"")
                .contains("<link rel=\"canonical\" href=\"http://localhost/privacy\">")
                .contains("<meta property=\"og:url\" content=\"http://localhost/privacy\">")
                .doesNotContain("noindex")
                .doesNotContain("application/ld+json");
    }

    @Autowired SiteMetaTags siteMetaTags;

    @Test
    void everyPage_carriesTheAdminsMetaTags_escaped() throws Exception {
        siteMetaTags.clear(); // the context's copy may hold another test's list
        when(apiService.metaTags()).thenReturn(java.util.List.of(
                new fr.enimaloc.catapult.common.dto.admin.MetaTagDto(1, fr.enimaloc.catapult.common.dto.admin.MetaTagAttribute.NAME,
                        "google-site-verification", "abc\"><script>", null),
                new fr.enimaloc.catapult.common.dto.admin.MetaTagDto(2, fr.enimaloc.catapult.common.dto.admin.MetaTagAttribute.PROPERTY,
                        "og:image", "https://catapult.example/og.png", null)));
        try {
            for (String url : new String[]{"/", "/channel/enimaloc"}) {
                String html = mvc.perform(get(url)).andReturn().getResponse().getContentAsString();
                org.assertj.core.api.Assertions.assertThat(html)
                        .contains("<meta content=\"abc&quot;&gt;&lt;script&gt;\" name=\"google-site-verification\">")
                        .contains("<meta content=\"https://catapult.example/og.png\" property=\"og:image\">")
                        .doesNotContain("<script>\"");
            }
        } finally {
            siteMetaTags.clear();
        }
    }

    @Test
    void anSpaFragment_doesntLoadTheAdminsMetaTags() throws Exception {
        siteMetaTags.clear();
        mvc.perform(get("/spa/landing")).andExpect(status().isOk());
        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).metaTags();
    }

    @Test
    void landingPage_namesTheSiteForSearchResults() throws Exception {
        String html = mvc.perform(get("/")).andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(html)
                .contains("<link rel=\"canonical\" href=\"http://localhost/\">")
                .contains("\"@type\": \"WebSite\"");
    }

    @Test
    void channelPage_isKeptOutOfSearchEngines() throws Exception {
        String html = mvc.perform(get("/channel/enimaloc")).andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(html)
                .contains("<meta name=\"robots\" content=\"noindex\">")
                .doesNotContain("rel=\"canonical\"")
                .doesNotContain("<meta name=\"description\"");
    }

    @Test
    void login_showsTheErrorCatapultApiSent() throws Exception {
        String notWhitelisted = mvc.perform(get("/login").param("error", "not_whitelisted"))
                .andReturn().getResponse().getContentAsString();
        assertThat(notWhitelisted).contains(messages.getMessage("login.error.not_whitelisted", null, java.util.Locale.ENGLISH).replace("'", "&#39;"))
                .contains("href=\"/auth/login\"");

        String bare = mvc.perform(get("/login").param("error", "")).andReturn().getResponse().getContentAsString();
        assertThat(bare).contains(messages.getMessage("login.error.generic", null, java.util.Locale.ENGLISH))
                .doesNotContain(messages.getMessage("login.error.not_whitelisted", null, java.util.Locale.ENGLISH));

        String unknown = mvc.perform(get("/login").param("error", "<x>")).andReturn().getResponse().getContentAsString();
        assertThat(unknown).contains(messages.getMessage("login.error.generic", null, java.util.Locale.ENGLISH)).doesNotContain("<x>");

        String none = mvc.perform(get("/login")).andReturn().getResponse().getContentAsString();
        assertThat(none).doesNotContain("login-error");
    }

    @Test
    void join_linksTwitchWithAValidCodeOnly() throws Exception {
        String valid = mvc.perform(get("/join").param("invite", "ABC234")).andReturn().getResponse().getContentAsString();
        assertThat(valid).contains("href=\"/auth/login?invite=ABC234\"")
                .doesNotContain(messages.getMessage("join.no_code", null, java.util.Locale.ENGLISH));

        for (String bad : new String[]{"abc<x>", "ABC1", "ABCDEFGHJKLMN", "\"onmouseover"}) {
            String html = mvc.perform(get("/join").param("invite", bad)).andReturn().getResponse().getContentAsString();
            assertThat(html).doesNotContain("/auth/login?invite=")
                    .contains(messages.getMessage("join.no_code", null, java.util.Locale.ENGLISH));
        }
        String missing = mvc.perform(get("/join")).andReturn().getResponse().getContentAsString();
        assertThat(missing).doesNotContain("/auth/login?invite=");
    }

    @Test
    void join_showsTheErrorCatapultApiSent() throws Exception {
        for (String error : new String[]{"invalid_invite", "alpha_full"}) {
            String html = mvc.perform(get("/join").param("error", error)).andReturn().getResponse().getContentAsString();
            assertThat(html).contains(messages.getMessage("join.error." + error, null, java.util.Locale.ENGLISH).replace("'", "&#39;"));
        }
        String generic = mvc.perform(get("/join").param("error", "boom")).andReturn().getResponse().getContentAsString();
        assertThat(generic).contains(messages.getMessage("login.error.generic", null, java.util.Locale.ENGLISH));
    }

    @Test
    void loginAndJoin_sendAMemberToTheirChannel() throws Exception {
        String jwt = "x." + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"username\":\"enimaloc\"}".getBytes()) + ".y";
        String key = ApiClient.SESSION_JWT_KEY;
        mvc.perform(get("/login").sessionAttr(key, jwt)).andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/channel/enimaloc"));
        mvc.perform(get("/join").param("invite", "ABC234").sessionAttr(key, jwt)).andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/channel/enimaloc"));
        mvc.perform(get("/spa/login").sessionAttr(key, jwt))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/spa/channel/enimaloc"));
        mvc.perform(get("/spa/join").sessionAttr(key, jwt))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/spa/channel/enimaloc"));
    }

    @Test
    void loginAndJoin_renderForASessionWithoutALogin() throws Exception {
        mvc.perform(get("/login").sessionAttr(ApiClient.SESSION_JWT_KEY, "opaque")).andExpect(status().isOk());
        mvc.perform(get("/join").sessionAttr(ApiClient.SESSION_JWT_KEY, "opaque")).andExpect(status().isOk());
    }

    @Test
    void loginAndJoin_fragmentsRender() throws Exception {
        assertThat(mvc.perform(get("/spa/login").param("error", "not_whitelisted")).andReturn().getResponse().getContentAsString())
                .contains("id=\"login\"");
        assertThat(mvc.perform(get("/spa/join").param("invite", "ABC234")).andReturn().getResponse().getContentAsString())
                .contains("/auth/login?invite=ABC234");
    }

    @Test
    void loginAndJoin_areNotIndexed() throws Exception {
        for (String path : new String[]{"/login", "/join"}) {
            String html = mvc.perform(get(path)).andReturn().getResponse().getContentAsString();
            assertThat(html).contains("<meta name=\"robots\" content=\"noindex\">")
                    .doesNotContain("rel=\"canonical\"");
        }
    }

    @Test
    void navbar_leavesRoomForTheMembersChannels_withoutWaitingForThem() throws Exception {
        String html = mvc.perform(get("/").sessionAttr(fr.enimaloc.catapult.service.http.ApiClient.SESSION_JWT_KEY, "jwt"))
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(html)
                .containsPattern("<nav id=\"nav-channels\" class=\"nav-channels\" aria-label=\"[^\"]+\"></nav>");
        org.assertj.core.api.Assertions.assertThat(barEnd(html)).doesNotContain("/auth/login");
        org.mockito.Mockito.verify(apiService, org.mockito.Mockito.never()).channelList();
    }

    @Test
    void navbar_offersToLogIn_whenLoggedOut() throws Exception {
        String html = mvc.perform(get("/")).andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(html).doesNotContain("nav-channels\"");
        org.assertj.core.api.Assertions.assertThat(barEnd(html)).contains("href=\"/auth/login\"");
    }

    @Test
    void navbar_linksToTheAdminPage_forAdminsOnly() throws Exception {
        String key = fr.enimaloc.catapult.service.http.ApiClient.SESSION_JWT_KEY;
        String member = mvc.perform(get("/").sessionAttr(key, "jwt")).andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(barEnd(member)).doesNotContain("id=\"nav-admin\"");

        org.mockito.Mockito.when(apiService.isAdmin()).thenReturn(true);
        String admin = mvc.perform(get("/").sessionAttr(key, "jwt")).andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(barEnd(admin)).containsPattern("<a id=\"nav-admin\" data-link [^>]*href=\"/admin\"");
    }

    @Test
    void navbar_offersToLogOut_forMembersOnly() throws Exception {
        String key = fr.enimaloc.catapult.service.http.ApiClient.SESSION_JWT_KEY;
        String member = mvc.perform(get("/").sessionAttr(key, "jwt")).andReturn().getResponse().getContentAsString();
        assertThat(barEnd(member))
                .containsPattern("<form id=\"nav-logout\" [^>]*action=\"/logout\" method=\"post\"")
                .containsPattern("<input type=\"hidden\" name=\"_csrf\" value=\"[^\"]+\"");

        String visitor = mvc.perform(get("/")).andReturn().getResponse().getContentAsString();
        assertThat(barEnd(visitor)).doesNotContain("nav-logout");
    }

    /** debug-capture.js records the page's OBS and Twitchat exchanges only for a member in debug mode, on their own page. */
    @Test
    void indexCarriesTheDebugCaptureFlagOnlyInDebug() throws Exception {
        org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
        session.setAttribute(ApiClient.SESSION_JWT_KEY, "jwt");

        when(debugMembers.isCurrentActive()).thenReturn(false);
        assertThat(mvc.perform(get("/").session(session)).andReturn().getResponse().getContentAsString())
                .doesNotContain("data-debug-capture");

        when(debugMembers.isCurrentActive()).thenReturn(true);
        assertThat(mvc.perform(get("/").session(session)).andReturn().getResponse().getContentAsString())
                .containsPattern("<body [^>]*data-debug-capture=\"true\"")
                // Before obs.js, whose hooks it backs.
                .containsPattern("(?s)src=\"/js/debug-capture-[0-9a-f]{32}\\.js\".*src=\"/js/obs-[0-9a-f]{32}\\.js\"");
        // A visitor, or an admin looking at a member's page, is never captured
        assertThat(mvc.perform(get("/")).andReturn().getResponse().getContentAsString())
                .doesNotContain("data-debug-capture");
        session.setAttribute(ImpersonationController.ORIGINAL_JWT_KEY, "admin");
        assertThat(mvc.perform(get("/").session(session)).andReturn().getResponse().getContentAsString())
                .doesNotContain("data-debug-capture");
    }

    @Test
    void banner_showsTheLogin_whileImpersonating() throws Exception {
        String payload = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"x\",\"username\":\"alice\"}".getBytes());
        org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
        session.setAttribute(ApiClient.SESSION_JWT_KEY, "h." + payload + ".sig");

        String member = mvc.perform(get("/").session(session).locale(java.util.Locale.ENGLISH))
                .andReturn().getResponse().getContentAsString();
        assertThat(member).doesNotContain("impersonation-banner");

        session.setAttribute(ImpersonationController.ORIGINAL_JWT_KEY, "admin");
        String impersonating = mvc.perform(get("/").session(session).locale(java.util.Locale.ENGLISH))
                .andExpect(model().attribute("impersonatedLogin", "alice"))
                .andReturn().getResponse().getContentAsString();
        assertThat(impersonating)
                .contains("Logged in as")
                .contains("<strong>alice</strong>")
                .containsPattern("<form [^>]*action=\"/admin/impersonate/exit\" method=\"post\"");
        int form = impersonating.indexOf("action=\"/admin/impersonate/exit\"");
        assertThat(impersonating.substring(form, impersonating.indexOf("</form>", form)))
                .containsPattern("<input type=\"hidden\" name=\"_csrf\" value=\"[^\"]+\"");
    }

    @Test
    void logout_endsTheSession_andGoesHome() throws Exception {
        org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
        session.setAttribute(fr.enimaloc.catapult.service.http.ApiClient.SESSION_JWT_KEY, "jwt");

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/logout").session(session)
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/"));
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void logout_needsTheCsrfToken() throws Exception {
        org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
        session.setAttribute(fr.enimaloc.catapult.service.http.ApiClient.SESSION_JWT_KEY, "jwt");

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/logout").session(session))
                .andExpect(status().isForbidden());
        assertThat(session.isInvalid()).isFalse();
    }

    @Test
    void everyDescribedError_hasItsTitleAndDescription() {
        for (java.util.Locale locale : List.of(java.util.Locale.FRENCH, java.util.Locale.ENGLISH)) {
            for (int code : ModelFiller.DESCRIBED_ERRORS) {
                for (String part : List.of("title", "description")) {
                    String key = "error." + code + "." + part;
                    assertThat(messages.getMessage(key, null, null, locale)).as(key + " (" + locale + ")")
                            .isNotNull().isNotEqualTo(key);
                }
            }
        }
    }

    /** Read without arguments (admin-tabs.js fills {0} itself), so MessageFormat's '' escape would show up literally. */
    @Test
    void adminErrorMessage_keepsASingleApostrophe_inFrench() {
        org.assertj.core.api.Assertions.assertThat(
                messages.getMessage("admin.error.generic", null, java.util.Locale.FRENCH))
                .isEqualTo("L'action a échoué ({0}).");
    }

    @Test
    void adminPage_rendersItsTabs_forAnAdmin() throws Exception {
        org.mockito.Mockito.when(apiService.isAdmin()).thenReturn(true);
        String key = fr.enimaloc.catapult.service.http.ApiClient.SESSION_JWT_KEY;

        for (String url : List.of("/admin", "/spa/admin")) {
            String html = mvc.perform(get(url).sessionAttr(key, "jwt")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            org.assertj.core.api.Assertions.assertThat(html)
                    .contains("id=\"admin-tabs\"")
                    .contains("<mdui-tab value=\"members\"", "<mdui-tab value=\"ccl\"",
                            "<mdui-tab value=\"caches\"", "<mdui-tab value=\"data\"", "<mdui-tab value=\"meta\"")
                    .doesNotContain("process-rules")
                    // Attribute order is Thymeleaf's business: only check each one is on the ccl panel.
                    .containsPattern("<mdui-tab-panel(?=[^>]*value=\"ccl\")(?=[^>]*data-admin-lazy)(?=[^>]*data-unavailable=\"[^\"]+\")[^>]*>");
        }
    }

    @Test
    void adminPage_listsTheMembers_withNoDeletingOneself() throws Exception {
        org.mockito.Mockito.when(apiService.isAdmin()).thenReturn(true);
        java.util.UUID self = java.util.UUID.fromString("00000000-0000-0000-0000-000000000001");
        java.util.UUID other = java.util.UUID.fromString("00000000-0000-0000-0000-000000000002");
        org.mockito.Mockito.when(apiService.currentUserId()).thenReturn(self);
        org.mockito.Mockito.when(apiService.adminMembers("", 0)).thenReturn(new fr.enimaloc.catapult.common.dto.admin.AdminMembersPage(List.of(
                new fr.enimaloc.catapult.common.dto.admin.AdminMemberDto(self, "1", "enimaloc", "img", null, false, true, "ACTIVE",
                        java.time.Instant.parse("2025-03-01T12:00:00Z"), null, false, null),
                new fr.enimaloc.catapult.common.dto.admin.AdminMemberDto(other, "2", "viewer", "img", "765", false, false, "ACTIVE",
                        java.time.Instant.parse("2025-03-01T12:00:00Z"), null, false, null)),
                java.util.Map.of(), false, 0, 1, 2));
        String key = fr.enimaloc.catapult.service.http.ApiClient.SESSION_JWT_KEY;

        for (String url : List.of("/admin", "/spa/admin")) {
            String html = mvc.perform(get(url).sessionAttr(key, "jwt")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            org.assertj.core.api.Assertions.assertThat(html)
                    .contains("id=\"admin-members\"", "data-member-id=\"" + self + "\"", "data-member-id=\"" + other + "\"")
                    .containsPattern("data-action=\"delete\" data-confirm=\"[^\"]*\" disabled=\"disabled\"")
                    .contains(">765<");
        }
    }

    @Test
    void adminPage_saysSo_whenTheMembersCantBeLoaded() throws Exception {
        org.mockito.Mockito.when(apiService.isAdmin()).thenReturn(true);
        String key = fr.enimaloc.catapult.service.http.ApiClient.SESSION_JWT_KEY;

        String html = mvc.perform(get("/spa/admin").sessionAttr(key, "jwt")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(html).doesNotContain("id=\"admin-members\"").contains("name=\"error_outline\"");
    }

    @Test
    void adminPage_isRefused_401LoggedOut_403ToAMember() throws Exception {
        String key = fr.enimaloc.catapult.service.http.ApiClient.SESSION_JWT_KEY;
        for (String url : List.of("/admin", "/spa/admin")) {
            String loggedOut = mvc.perform(get(url)).andExpect(status().isUnauthorized())
                    .andReturn().getResponse().getContentAsString();
            org.assertj.core.api.Assertions.assertThat(loggedOut).doesNotContain("id=\"admin-tabs\"");

            String member = mvc.perform(get(url).sessionAttr(key, "jwt")).andExpect(status().isForbidden())
                    .andReturn().getResponse().getContentAsString();
            org.assertj.core.api.Assertions.assertThat(member).doesNotContain("id=\"admin-tabs\"");
        }
    }

    /** The navbar's end area, up to the bar's close (the landing page has login buttons of its own). */
    private static String barEnd(String html) {
        int start = html.indexOf("<div class=\"app-bar-end\">");
        return html.substring(start, html.indexOf("</mdui-top-app-bar>", start));
    }

    private static String switchTag(String html, String channel) {
        var matcher = java.util.regex.Pattern.compile("<mdui-switch[^>]*data-channel=\"" + channel + "\"[^>]*>").matcher(html);
        assertThat(matcher.find()).as("switch " + channel).isTrue();
        return matcher.group();
    }

    private AdminPage<NotificationDto> notificationsPage(int number, int totalPages) {
        var n = new NotificationDto(UUID.randomUUID(), "Hello <b>", "<i>body</i>",
                Severity.INFO, null, null, null, Instant.parse("2026-10-18T10:00:00Z"), false);
        return new AdminPage<>(List.of(n), number, totalPages, 41);
    }

    @Test
    void notificationsFragment_rendersThePage_forAMember() throws Exception {
        var page = notificationsPage(1, 3);
        when(apiService.notifications(1)).thenReturn(page);

        String html = mvc.perform(get("/spa/notifications").param("page", "1").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/notifications :: notifications"))
                .andExpect(model().attribute("notifications", page))
                .andExpect(model().attribute("page", 1))
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("id=\"notifications-page\"", "data-notifications-read-all", "Hello &lt;b&gt;", "<i>body</i>",
                        "href=\"/notifications?page=0\"", "href=\"/notifications?page=2\"", "2 / 3",
                        // its own template for live items, should the bell's menu not have loaded
                        "<template id=\"notification-page-item-template\">", "class=\"notification-cta\"");
    }

    @Test
    void notificationsFragment_showsTheChosenChannels_asCheckedSwitches() throws Exception {
        when(apiService.notifications(0)).thenReturn(notificationsPage(0, 1));
        when(apiService.notificationChannels()).thenReturn(new fr.enimaloc.catapult.common.dto.notification.NotificationChannelsDto(
                java.util.Set.of(fr.enimaloc.catapult.common.dto.notification.NotificationChannel.STREAM_START_CHAT)));

        String html = mvc.perform(get("/spa/notifications").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(html).contains("id=\"notification-channels\"");
        assertThat(switchTag(html, "TWITCHAT")).doesNotContain("checked");
        assertThat(switchTag(html, "STREAM_START_CHAT")).contains("checked");
    }

    @Test
    void notificationsFragment_hidesTheChannelCard_whenTheyCannotBeRead() throws Exception {
        when(apiService.notifications(0)).thenReturn(notificationsPage(0, 1));
        when(apiService.notificationChannels()).thenReturn(null);

        String html = mvc.perform(get("/spa/notifications").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(html).doesNotContain("id=\"notification-channels\"");
    }

    @Test
    void notificationsPage_isServedFullAndAsAFragment_withoutBeingSwallowedByTheCatchAlls() throws Exception {
        when(apiService.notifications(0)).thenReturn(notificationsPage(0, 1));

        String html = mvc.perform(get("/notifications").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk())
                .andExpect(view().name("index"))
                .andExpect(model().attribute("page", "notifications"))
                .andExpect(model().attribute("error", false))
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("id=\"notifications-page\"").doesNotContain("href=\"/notifications?page=");
    }

    @Test
    void notificationsPage_refusesAVisitorWhoIsLoggedOut() throws Exception {
        mvc.perform(get("/notifications"))
                .andExpect(status().isUnauthorized())
                .andExpect(view().name("index"))
                .andExpect(model().attribute("error", true));
        mvc.perform(get("/spa/notifications"))
                .andExpect(status().isUnauthorized())
                .andExpect(view().name("pages/error :: error"));
        verify(apiService, never()).notifications(anyInt());
    }

    @Test
    void notificationsPage_saysSo_whenCatapultApiFails() throws Exception {
        when(apiService.notifications(0)).thenReturn(null);

        for (String url : List.of("/notifications", "/spa/notifications")) {
            String html = mvc.perform(get(url).sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).contains("id=\"notifications-page-unavailable\"")
                    .doesNotContain("id=\"notifications-page\"");
        }
    }

    @Test
    void notificationsPage_showsItsEmptyState() throws Exception {
        when(apiService.notifications(0))
                .thenReturn(new AdminPage<>(List.of(), 0, 0, 0));
        String html = mvc.perform(get("/spa/notifications").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).containsPattern("class=\"notification-empty\"(?![^>]*hidden)");
    }

    /** Third-party files come through catapult-web's own proxy (ExternalAssetController): no Google host. */
    @Test
    void page_neverHasTheBrowserContactGoogle() throws Exception {
        String html = mvc.perform(get("/")).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("href=\"/assets/ext/fonts/material-icons.css\"")
                .doesNotContain("googleapis.com").doesNotContain("gstatic.com");
    }

    /** No build info (tests, the IDE): the footer shows no version rather than a placeholder. */
    @Test
    void footer_showsNoVersion_withoutBuildInfo() throws Exception {
        String html = mvc.perform(get("/")).andReturn().getResponse().getContentAsString();
        assertThat(html).doesNotContain("class=\"version\"").doesNotContain("TODO");
    }

    @Test
    void settingsTab_saysSo_whenTheSettingsCantBeLoaded() throws Exception {
        when(apiService.channelSettings(any())).thenReturn(null);

        for (String url : List.of("/channel/enimaloc", "/spa/channel/enimaloc")) {
            String html = mvc.perform(get(url).sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).contains("id=\"channel-settings-unavailable\"")
                    .doesNotContain("id=\"channel-ccl-settings-form\"");
        }
    }

    // --- the OBS dock (ObsDock) ------------------------------------------------------------------

    private static final String OBS_AGENT = "Mozilla/5.0 Chrome/127.0.0.0 Safari/537.36 OBS/31.0.2";

    private static ChannelPageData playingValheim() {
        return new ChannelPageData(
                new ChannelUserDto("id-1", "twitch-1", "enimaloc", "https://example.test/avatar.png"),
                "enimaloc", true, true, true, new GameDto("b1", "Valheim", "STEAM"),
                new PagedBindings(0, 1, 0, List.of()),
                List.of(new CclDto("ccl-a", "Drugs"), new CclDto("ccl-b", "Gambling")), java.util.Set.of("ccl-b"),
                List.of(new TwDto("tw-a", "Flashes")), java.util.Set.of(),
                null, null, null, null, null, null, null, null);
    }

    @Test
    void channel_inObs_isTheDock_withoutTheAppBar_unlessViewFullAsksOtherwise() throws Exception {
        String html = mvc.perform(get("/channel/enimaloc").header("User-Agent", OBS_AGENT)
                        .sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andExpect(view().name("index"))
                .andExpect(model().attribute("page", "channel-dock")).andExpect(model().attribute("dock", true))
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("id=\"obs-dock\"").contains("obs-dock-mode")
                .doesNotContain("<mdui-top-app-bar").doesNotContain("id=\"channel-bindings-list\"");

        mvc.perform(get("/channel/enimaloc").param("view", "full").header("User-Agent", OBS_AGENT))
                .andExpect(model().attribute("page", "channel"));
    }

    @Test
    void channel_isTheDock_atItsOwnAddress_orWithViewDock_inAnyBrowser() throws Exception {
        for (var request : List.of(get("/channel/enimaloc/dock"), get("/channel/enimaloc").param("view", "dock"))) {
            mvc.perform(request.sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                    .andExpect(status().isOk()).andExpect(model().attribute("page", "channel-dock"));
        }
    }

    /** CatapultChannel.refresh re-renders the dock through the channel's fragment: it must stay one. */
    @Test
    void spaChannelFragment_isTheDock_whereThePageWouldBe() throws Exception {
        mvc.perform(get("/spa/channel/enimaloc").header("User-Agent", OBS_AGENT).sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andExpect(view().name("pages/channel-dock :: dock"));
        mvc.perform(get("/spa/channel/enimaloc/dock").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andExpect(view().name("pages/channel-dock :: dock"));
        mvc.perform(get("/spa/channel/enimaloc").param("view", "full").header("User-Agent", OBS_AGENT))
                .andExpect(view().name("pages/channel :: channel"));
    }

    @Test
    void dock_offersAVisitorTheLogin_ratherThanThe401Page() throws Exception {
        for (String url : List.of("/channel/enimaloc/dock", "/spa/channel/enimaloc/dock")) {
            String html = mvc.perform(get(url)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).contains("class=\"obs-dock-login\"").contains("href=\"/auth/login\"");
        }
        verify(apiService, never()).channelPage(any(), anyInt(), any(), any());
    }

    @Test
    void dock_ofAChannelCatapultApiDoesntGive_isA404() throws Exception {
        when(apiService.channelPage(any(), anyInt(), any(), any())).thenReturn(null);

        mvc.perform(get("/channel/ghost/dock").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isNotFound()).andExpect(model().attribute("error", true));
        mvc.perform(get("/spa/channel/ghost/dock").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isNotFound()).andExpect(view().name("pages/error :: error"));
    }

    @Test
    void dock_showsTheGamePlayedNow_itsBindingsSwitches_andTheChannelWideOnes() throws Exception {
        when(apiService.channelPage(any(), anyInt(), any(), any())).thenReturn(playingValheim());
        when(apiService.currentBinding("enimaloc")).thenReturn(new BindingDto("b1", "AUTO", "STEAM", "Valheim",
                "508455", "Valheim", false, true, java.util.Set.of("ccl-a"), true, false, java.util.Set.of("tw-a")));
        when(apiService.channelSettings(any())).thenReturn(new UserSettingsDto(
                true, java.util.Set.of("ccl-b"), null, null, java.util.Set.of(), false, false, false,
                null, null, java.util.Set.of(), List.of(), true, java.util.Set.of(), List.of(), null, false));

        String html = mvc.perform(get("/spa/channel/enimaloc/dock").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(html).contains("id=\"channel-current-game\"").contains("Valheim")
                .doesNotContain("id=\"channel-recheck-game\"").contains("id=\"channel-bot-toggle\"")
                .contains("data-binding-id=\"b1\"").contains("data-game-id=\"508455\"")
                .contains("id=\"obs-dock-ccl-enabled\"").contains("data-blocked=\"ccl-b\"")
                .contains("id=\"obs-dock-binding-ccl-enabled\"").contains("id=\"obs-dock-binding-tw-enabled\"")
                .containsPattern("class=\"obs-dock-binding-ccl\" value=\"ccl-b\"[^>]*disabled")
                .containsPattern("id=\"channel-no-game\" class=\"obs-dock-muted hidden\"")
                .containsPattern("class=\"obs-dock-muted obs-dock-no-binding hidden\"")
                .contains("id=\"obs-dock-raid-slot\"")
                .containsPattern("id=\"obs-dock-raid-template\" data-title=\"Raid (de|from) \\{0\\}\"");
    }

    /** The tag of the element with that id (its opening tag alone). */
    private static String tagOf(String html, String id) {
        int at = html.indexOf("id=\"" + id + "\"");
        assertThat(at).as("element #%s", id).isNotNegative();
        return html.substring(html.lastIndexOf('<', at), html.indexOf('>', at) + 1);
    }

    /** Every outcome of the DTDD card is rendered, the others hidden, for its live event to switch between them. */
    @Test
    void dtddCard_rendersEveryOutcome_andTheValidationForAnAdmin() throws Exception {
        when(apiService.channelPage(any(), anyInt(), any(), any())).thenReturn(playingValheim());
        when(apiService.dtddMappingStatus("enimaloc")).thenReturn(new DtddMappingStatusDto(
                new DtddMappingCurrentDto(7L, "Valheim (2021)", 0.8, true), null, false, "42", true));

        String html = mvc.perform(get("/spa/channel/enimaloc").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(tagOf(html, "channel-dtdd-mapping-card")).contains("data-igdb-id=\"42\"");
        assertThat(tagOf(html, "dtdd-current")).doesNotContain("hidden");
        assertThat(html).contains(">Valheim (2021)</span>").contains(">80%</mdui-chip>");
        assertThat(tagOf(html, "dtdd-verified")).doesNotContain("hidden");
        assertThat(tagOf(html, "dtdd-no-mapping")).contains("hidden");
        // An admin's: rendered, hidden while the mapping can't be validated
        assertThat(tagOf(html, "dtdd-validate-btn")).contains("hidden");
        assertThat(tagOf(html, "dtdd-proposed")).contains("hidden");
    }

    @Test
    void dtddCard_withoutMapping_andForAMember() throws Exception {
        when(apiService.channelPage(any(), anyInt(), any(), any())).thenReturn(playingValheim());
        when(apiService.dtddMappingStatus("enimaloc")).thenReturn(new DtddMappingStatusDto(null, null, false, "42"));

        String html = mvc.perform(get("/spa/channel/enimaloc").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(tagOf(html, "dtdd-current")).contains("hidden");
        assertThat(tagOf(html, "dtdd-no-mapping")).doesNotContain("hidden");
        assertThat(tagOf(html, "dtdd-verified")).contains("hidden");
        assertThat(html).doesNotContain("id=\"dtdd-validate-btn\"");
    }

    /** Its live events patch it in place: it carries the full page's spa:* rules for them. */
    @Test
    void dock_carriesTheLiveRulesOfWhatItShows() throws Exception {
        when(apiService.channelPage(any(), anyInt(), any(), any())).thenReturn(playingValheim());
        when(apiService.currentBinding("enimaloc")).thenReturn(new BindingDto("b1", "AUTO", "STEAM", "Valheim",
                "508455", "Valheim", false, true, java.util.Set.of("ccl-a"), true, false, java.util.Set.of("tw-a")));

        String html = mvc.perform(get("/spa/channel/enimaloc/dock").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(html).contains("data-value=\"textContent:GameChangedEvent.sourceName\"")
                .contains("data-on=\"noGame:GameChangedEvent.!sourceName\"")
                .contains("data-value=\"checked:BotStateChangedEvent.state\"")
                .contains("data-value=\"checked:CclStateEvent.enabled\"")
                .contains("data-in=\"checked:BindingUpdatedEvent.ccls\"")
                .contains("data-value=\"checked:TwEnabledStateEvent.enabled\"")
                .contains("data-in=\"checked:TwUpdatedEvent.tws,checked:TwResetEvent.tws\"")
                .contains("class=\"obs-dock-row obs-dock-binding-part\"");
    }

    @Test
    void dock_withoutABinding_saysSo_butKeepsTheChannelWideSwitches() throws Exception {
        String html = mvc.perform(get("/spa/channel/enimaloc/dock").sessionAttr(ApiClient.SESSION_JWT_KEY, "jwt"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(html).contains("id=\"channel-no-game\"").contains("id=\"obs-dock-ccl-enabled\"")
                .contains("id=\"obs-dock-tw-enabled\"").doesNotContain("id=\"obs-dock-binding-ccl-enabled\"")
                .contains("class=\"obs-dock-muted obs-dock-no-binding\"")
                .containsPattern("id=\"channel-current-game\" class=\"obs-dock-game-name hidden\"");
        verify(apiService, never()).currentBinding(any());
    }
}
