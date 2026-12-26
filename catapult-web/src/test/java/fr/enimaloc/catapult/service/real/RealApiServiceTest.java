package fr.enimaloc.catapult.service.real;

import java.util.Map;
import fr.enimaloc.catapult.common.dto.admin.MemberTargetingDto;
import fr.enimaloc.catapult.common.dto.admin.RepoSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.CacheSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.CacheEntryDto;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import java.util.List;
import org.springframework.http.HttpStatus;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatValidationError;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.dto.TokenResponse;
import fr.enimaloc.catapult.common.dto.channel.ChannelDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelListResponse;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingStatusDto;
import fr.enimaloc.catapult.common.dto.channel.SearchResponse;
import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
import fr.enimaloc.catapult.common.dto.connect.LinkStateResponse;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetConfig;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetAccessResponse;
import fr.enimaloc.catapult.service.http.ApiClient;
import fr.enimaloc.catapult.service.http.ApiErrorText;
import java.util.Locale;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Each ApiService call must reach the matching catapult-api endpoint with the right body. */
class RealApiServiceTest {

    private static final String API = "http://api.test";

    /** The member the tests are signed in as: a member's own routes sit under their id. */
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final String OWN = "/api/internal/users/" + ME;

    private MockRestServiceServer api;
    private RealApiService service;
    /** The channels catapult-web has looked up in this test: it keeps their ids, so it asks once. */
    private final Set<String> lookedUp = new java.util.HashSet<>();

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        api = MockRestServiceServer.bindTo(builder).build();
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("api.error.twitchat_widget_disabled", Locale.FRENCH, "Widget desactive");
        messages.addMessage("template.problem.UNKNOWN_VARIABLE", Locale.FRENCH, "Variable inconnue {0} (position {1})");
        ApiClient client = new ApiClient(API, builder);
        service = new RealApiService(client, new ApiErrorText(messages), new ChannelIds(client));
        signIn(jwtFor(ME));
    }

    @AfterEach
    void verifyEveryExpectedCallWasMade() {
        org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        api.verify();
    }

    /** A session token whose subject is {@code subject}; ApiClient only reads it. */
    private static String jwtFor(UUID subject) {
        String payload = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("{\"sub\":\"" + subject + "\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return "header." + payload + ".signature";
    }

    /** The calling request now holds {@code jwt} as its session's catapult-api token. */
    private static void signIn(String jwt) {
        org.springframework.mock.web.MockHttpServletRequest request = new org.springframework.mock.web.MockHttpServletRequest();
        request.getSession(true).setAttribute(ApiClient.SESSION_JWT_KEY, jwt);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));
    }

    @Test
    void selfRoutesUseTheSessionSubject() {
        // The page's channel is someone else's: a member's own routes still take the session's account.
        respond(HttpMethod.GET, OWN + "/links/minecraft", "{\"status\":\"NONE\"}");

        service.minecraftStatus("someone-else");
    }

    @Test
    void selfRoutesFollowImpersonation() {
        UUID target = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
        signIn(jwtFor(target));
        respond(HttpMethod.GET, "/api/internal/users/" + target + "/links/minecraft", "{\"status\":\"NONE\"}");

        service.minecraftStatus("someone-else");
    }

    @Test
    void selfRoutesWithoutASessionDoNotCall() {
        org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();

        assertThat(service.myDebug()).isNull();
        assertThat(service.myDryRun()).isNull();
        assertThat(service.disableMyDryRun()).isEqualTo(401);
        assertThat(service.obsConnection()).isNull();
        assertThat(service.minecraftDisconnect("someone-else")).isEqualTo(401);
        assertThat(service.regenerateApiToken().status()).isEqualTo(401);
        assertThat(service.readApiTokenStatus()).isNull();
        assertThat(service.regenerateReadApiToken().status()).isEqualTo(401);
        assertThat(service.revokeReadApiToken()).isEqualTo(401);
        assertThat(service.enabledChatCommands()).isEmpty();
        // The TW overrides are the member's own too.
        assertThat(service.saveTws("b1", Set.of("spiders"))).isEqualTo(401);
        assertThat(service.twDetails("b1")).isNull();
        // api.verify() in the teardown, and the mock server refusing any request it did not expect: none was sent.
    }

    // As a catapult-api that predates the stream title answers it: still read, the title off and not offered.
    private static final String SETTINGS_JSON = """
            {"cclFeatureEnabled":true,"blockedCcls":[],"noGameCcls":[],"applyDefaultOnStreamStart":false,
             "applyDefaultOnNoGame":false,"applyDefaultOnStreamEnd":false,"incompleteFallbackCcls":[],
             "availableCcls":[],"twFeatureEnabled":false,"blockedTws":[],"availableTws":[],
             "raidRestoreGameMinutes":15,"raidRestoreGameAvailable":true}""";

    @Test
    void channelRoutesUseTheChannelsId() {
        // Signed in as ME, on someone else's channel: the channel's routes take the channel's account id.
        respond(HttpMethod.GET, "/api/internal/users?twitchUsername=owner",
                "{\"id\":\"" + idOf("owner") + "\",\"twitchUsername\":\"owner\"}");
        respond(HttpMethod.GET, "/api/internal/users/" + idOf("owner") + "/settings", SETTINGS_JSON);

        assertThat(service.channelSettings("owner")).extracting(UserSettingsDto::cclFeatureEnabled).isEqualTo(true);
    }

    @Test
    void unknownChannel_answers404WithoutCallingTheRoute() {
        for (int i = 0; i < 2; i++) {
            // Not kept: each call asks again.
            expect(HttpMethod.GET, "/api/internal/users?twitchUsername=nobody-here")
                    .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                            .body("{\"status\":404,\"code\":\"not_found\"}"));
        }

        assertThat(service.toggleBot("nobody-here")).isEqualTo(404);
        assertThat(service.channelSettings("nobody-here")).isNull();
        // api.verify() in the teardown, and the mock server refusing any request it did not expect: no route was called.
    }

    @Test
    void lookupRefused401_answers401() {
        for (int i = 0; i < 2; i++) {
            // Not kept either: the second call asks again.
            expect(HttpMethod.GET, "/api/internal/users?twitchUsername=enimaloc").andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        }

        assertThat(service.toggleBot("enimaloc")).isEqualTo(401);
        assertThat(service.channelSettings("enimaloc")).isNull();
    }

    @Test
    void channel404_forgetsTheId() {
        String route = channel("enimaloc") + "/settings/bot/toggle";
        expect(HttpMethod.POST, route).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(service.toggleBot("enimaloc")).isEqualTo(404);

        api.reset();
        // The id is no longer kept: the next call looks the channel up again, and finds its new id.
        UUID recreated = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
        respond(HttpMethod.GET, "/api/internal/users?twitchUsername=enimaloc",
                "{\"id\":\"" + recreated + "\",\"twitchUsername\":\"enimaloc\"}");
        expect(HttpMethod.POST, "/api/internal/users/" + recreated + "/settings/bot/toggle").andRespond(withNoContent());
        assertThat(service.toggleBot("enimaloc")).isEqualTo(204);
    }

    @Test
    void channelReadAnswering404_forgetsTheIdToo() {
        expect(HttpMethod.GET, channel("enimaloc") + "/settings").andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(service.channelSettings("enimaloc")).isNull();

        api.reset();
        respond(HttpMethod.GET, "/api/internal/users?twitchUsername=enimaloc",
                "{\"id\":\"" + idOf("enimaloc") + "\",\"twitchUsername\":\"enimaloc\"}");
        respond(HttpMethod.GET, channel("enimaloc") + "/settings", SETTINGS_JSON);
        assertThat(service.channelSettings("enimaloc")).isNotNull();
    }

    @Test
    void xboxDisconnect_deletesTheChannelsXboxToken() {
        expectDelete(channel("enimaloc") + "/oauth-tokens/xbox");

        assertThat(service.xboxDisconnect("enimaloc")).isEqualTo(204);
    }

    private ResponseActions expect(HttpMethod httpMethod, String path) {
        return api.expect(requestTo(API + path)).andExpect(method(httpMethod));
    }

    private void expectPost(String path) {
        expect(HttpMethod.POST, path).andExpect(content().string("")).andRespond(withNoContent());
    }

    private void expectPost(String path, String json) {
        expect(HttpMethod.POST, path).andExpect(content().json(json, org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withNoContent());
    }

    private void respond(HttpMethod httpMethod, String path, String json) {
        expect(httpMethod, path).andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
    }

    private void expectPut(String path, String json) {
        expect(HttpMethod.PUT, path).andExpect(content().json(json, org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withNoContent());
    }

    private void expectPatch(String path, String json) {
        expect(HttpMethod.PATCH, path).andExpect(content().json(json, org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withNoContent());
    }

    private void expectDelete(String path) {
        expect(HttpMethod.DELETE, path).andExpect(content().string("")).andRespond(withNoContent());
    }

    /** The account id catapult-api knows {@code username}'s channel by, in these tests. */
    private static UUID idOf(String username) {
        return UUID.nameUUIDFromBytes(username.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** {@code username}'s channel routes; catapult-web looks its id up first, the first time only. */
    private String channel(String username) {
        if (lookedUp.add(username)) {
            respond(HttpMethod.GET, "/api/internal/users?twitchUsername=" + username,
                    "{\"id\":\"" + idOf(username) + "\",\"twitchUsername\":\"" + username + "\"}");
        }
        return "/api/internal/users/" + idOf(username);
    }

    @Test
    void steamConnectUrl_isWhereCatapultApiSendsTheMember_andNeverAskedLoggedOut() {
        org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        assertThat(service.steamConnectUrl()).isNull();

        signIn(jwtFor(ME));
        respond(HttpMethod.GET, OWN + "/links/steam/start", "{\"redirectUrl\":\"https://steamcommunity.com/openid/login?x\"}");
        assertThat(service.steamConnectUrl()).isEqualTo("https://steamcommunity.com/openid/login?x");
    }

    @Test
    void steamDisconnect_deletesAndRelaysTheStatus() {
        expect(HttpMethod.DELETE, OWN + "/links/steam").andRespond(withNoContent());
        assertThat(service.steamDisconnect()).isEqualTo(204);
    }

    @Test
    void changelog_readsTheVersions_orNullWhenItFails() {
        respond(HttpMethod.GET, "/api/internal/changelog", "[{\"version\":\"0.3.7\",\"entries\":[]}]");
        expect(HttpMethod.GET, "/api/internal/changelog").andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThat(service.changelog()).singleElement().satisfies(s -> assertThat(s.version()).isEqualTo("0.3.7"));
        assertThat(service.changelog()).isNull();
    }

    @Test
    void apiAvailable_onlyWhenItsHealthIsUp() {
        respond(HttpMethod.GET, "/api/internal/health", "{\"status\":\"UP\"}");
        respond(HttpMethod.GET, "/api/internal/health", "{\"status\":\"DOWN\"}");
        expect(HttpMethod.GET, "/api/internal/health").andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(service.apiAvailable()).isTrue();
        assertThat(service.apiAvailable()).isFalse();
        assertThat(service.apiAvailable()).isFalse();
    }

    @Test
    void invitePage_readsTheCodeLinkAndRedemptions() {
        respond(HttpMethod.GET, OWN + "/invite", """
                {"canInvite":true,"inviteId":"00000000-0000-0000-0000-000000000001","code":"ABC234",
                 "inviteUrl":"https://catapult.test/join?invite=ABC234","regeneratedAt":"2026-10-01T10:00:00Z",
                 "redemptions":[{"inviteeTwitchId":"42","redeemedAt":"2026-10-02T10:00:00Z"}]}""");

        var page = service.invitePage();

        assertThat(page.canInvite()).isTrue();
        assertThat(page.code()).isEqualTo("ABC234");
        assertThat(page.inviteUrl()).isEqualTo("https://catapult.test/join?invite=ABC234");
        assertThat(page.redemptions()).singleElement().satisfies(r -> assertThat(r.inviteeTwitchId()).isEqualTo("42"));
    }

    @Test
    void invitePage_isNullWhenItFails() {
        expect(HttpMethod.GET, OWN + "/invite").andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThat(service.invitePage()).isNull();
    }

    @Test
    void regenerateInvite_posts() {
        expectPost(OWN + "/invite/regenerate");

        assertThat(service.regenerateInvite().status()).isEqualTo(204);
    }

    @Test
    void regenerateInvite_readsTheNewCode() {
        expect(HttpMethod.POST, OWN + "/invite/regenerate").andExpect(content().string(""))
                .andRespond(withSuccess("{\"canInvite\":true,\"code\":\"NEWCODE2\","
                        + "\"inviteUrl\":\"/join?invite=NEWCODE2\",\"redemptions\":[]}", MediaType.APPLICATION_JSON));

        var result = service.regenerateInvite();

        assertThat(result.status()).isEqualTo(200);
        assertThat(result.body().code()).isEqualTo("NEWCODE2");
        assertThat(result.body().inviteUrl()).isEqualTo("/join?invite=NEWCODE2");
    }

    @Test
    void deleteAccount_postsTheConfirmation() {
        expectPost(channel("me") + "/deletion", "{\"confirmUsername\":\"Me\"}");

        assertThat(service.deleteAccount("me", "Me")).isEqualTo(204);
    }

    @Test
    void cancelAccountDeletion_deletesTheDeletion() {
        expectDelete(channel("me") + "/deletion");

        assertThat(service.cancelAccountDeletion("me")).isEqualTo(204);
    }

    @Test
    void accountInfo_readsTheValidatedAccount() {
        respond(HttpMethod.GET, "/api/internal/auth/validate", """
                {"id":"00000000-0000-0000-0000-000000000001","twitchId":"1","username":"me","status":"PENDING_DELETION",
                 "roles":[],"deletionRequestedAt":"2026-10-01T10:00:00Z"}""");

        var info = service.accountInfo();

        assertThat(info.status()).isEqualTo("PENDING_DELETION");
        assertThat(info.deletionRequestedAt()).isEqualTo("2026-10-01T10:00:00Z");
    }

    @Test
    void accountInfo_isNullWhenItFails() {
        expect(HttpMethod.GET, "/api/internal/auth/validate").andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThat(service.accountInfo()).isNull();
    }

    @Test
    void accountDeletionDelayDays_readsTheConfig() {
        respond(HttpMethod.GET, "/api/internal/config/app", "{\"name\":\"Catapult\",\"deletionDelayDays\":14,\"gettersName\":[]}");

        assertThat(service.accountDeletionDelayDays()).isEqualTo(14);
    }

    @Test
    void accountDeletionDelayDays_fallsBackTo7() {
        expect(HttpMethod.GET, "/api/internal/config/app").andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThat(service.accountDeletionDelayDays()).isEqualTo(7);
    }

    // --- reads ---------------------------------------------------------------------------------

    @Test
    void exchangeCode() {
        respond(HttpMethod.POST, "/api/internal/auth/exchange?code=abc", "{\"token\":\"jwt\"}");

        assertThat(service.exchangeCode("abc")).isEqualTo(new TokenResponse("jwt"));
    }

    @Test
    void channelList() {
        respond(HttpMethod.GET, OWN + "/channels", """
                {"viewerTwitchId":"1","channels":[{"id":"00000000-0000-0000-0000-000000000001","twitchId":"1",
                 "twitchUsername":"enimaloc","profileImageUrl":"img","live":true}]}""");

        assertThat(service.channelList()).isEqualTo(new ChannelListResponse("1", List.of(new ChannelDto(
                UUID.fromString("00000000-0000-0000-0000-000000000001"), "1", "enimaloc", "img", true))));
    }

    @Test
    void channelPage_withoutFilter() {
        respond(HttpMethod.GET, channel("enimaloc") + "/dashboard?page=2", "{}");

        service.channelPage("enimaloc", 2, null, null);
    }

    @Test
    void channelPage_statusFilterWinsOverSource() {
        respond(HttpMethod.GET, channel("enimaloc") + "/dashboard?page=0&status=AUTO", "{}");

        service.channelPage("enimaloc", 0, "AUTO", "STEAM");
    }

    @Test
    void channelPage_sourceFilter() {
        respond(HttpMethod.GET, channel("enimaloc") + "/dashboard?page=0&source=STEAM", "{}");

        service.channelPage("enimaloc", 0, " ", "STEAM");
    }

    @Test
    void channelPage_blankFiltersAreDropped() {
        respond(HttpMethod.GET, channel("enimaloc") + "/dashboard?page=0", "{}");

        service.channelPage("enimaloc", 0, "", " ");
    }

    @Test
    void searchGames() {
        respond(HttpMethod.GET, channel("enimaloc") + "/games?q=doom%20eternal", "[{\"id\":\"1\"}]");

        assertThat(service.searchGames("enimaloc", "doom eternal")).asInstanceOf(InstanceOfAssertFactories.LIST).hasSize(1);
    }

    @Test
    void minecraftStatus() {
        respond(HttpMethod.GET, OWN + "/links/minecraft", "{\"status\":\"PENDING\",\"minecraftName\":\"Steve\"}");

        assertThat(service.minecraftStatus("enimaloc")).isEqualTo(new LinkStateResponse("PENDING", "Steve", null));
    }

    @Test
    void obsConnection() {
        respond(HttpMethod.GET, OWN + "/obs", "{\"obsHost\":\"10.0.0.2\",\"obsPort\":4456,\"obsPassword\":\"pw\",\"twitchatBranch\":\"auto\"}");

        assertThat(service.obsConnection()).isEqualTo(new TwitchatWidgetConfig("10.0.0.2", 4456, "pw", "auto"));
    }

    @Test
    void obsConnection_noContentIsNull() {
        expect(HttpMethod.GET, OWN + "/obs").andRespond(withNoContent());

        assertThat(service.obsConnection()).isNull();
    }

    @Test
    void widgetObsConfig_isTheWidgetsObsConnection_onBranchAuto_askedAnonymously() {
        UUID token = UUID.fromString("11111111-2222-3333-4444-555555555555");
        expect(HttpMethod.GET, "/api/twitchat/widget/" + token)
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist("Authorization"))
                .andRespond(withSuccess("{\"obsHost\":\"10.0.0.2\",\"obsPort\":4456,\"obsPassword\":\"pw\"}", MediaType.APPLICATION_JSON));

        assertThat(service.widgetObsConfig(token)).isEqualTo(new TwitchatWidgetConfig("10.0.0.2", 4456, "pw", "auto"));
    }

    @Test
    void widgetObsConfig_isOnTheOwnersTwitchatBranch() {
        UUID token = UUID.fromString("11111111-2222-3333-4444-555555555555");
        expect(HttpMethod.GET, "/api/twitchat/widget/" + token)
                .andRespond(withSuccess("{\"obsHost\":\"10.0.0.2\",\"obsPort\":4456,\"obsPassword\":\"pw\",\"twitchatBranch\":\"beta\"}", MediaType.APPLICATION_JSON));

        assertThat(service.widgetObsConfig(token)).isEqualTo(new TwitchatWidgetConfig("10.0.0.2", 4456, "pw", "beta"));
    }

    @Test
    void widgetObsConfig_carriesTheOwnersDebugCapture() {
        UUID token = UUID.fromString("11111111-2222-3333-4444-555555555555");
        respond(HttpMethod.GET, "/api/twitchat/widget/" + token,
                "{\"obsHost\":\"10.0.0.2\",\"obsPort\":4456,\"obsPassword\":\"pw\",\"debugCapture\":true}");

        assertThat(service.widgetObsConfig(token)).isEqualTo(new TwitchatWidgetConfig("10.0.0.2", 4456, "pw", "auto", true));
    }

    private static final fr.enimaloc.catapult.common.dto.debug.ClientExchangeBatch DEBUG_BATCH =
            new fr.enimaloc.catapult.common.dto.debug.ClientExchangeBatch("page", java.time.Instant.parse("2026-11-20T12:00:00Z"),
                    List.of(new fr.enimaloc.catapult.common.dto.debug.ClientExchangeEntry("obs", "IN", "CurrentProgramSceneChanged",
                            java.time.Instant.parse("2026-11-20T11:59:59Z"), null, null, java.util.Map.of("sceneName", "Game"), null, null)));

    @Test
    void postClientDebugExchanges_relaysTheBatchForTheMember_andTheirStatus() {
        expect(HttpMethod.POST, OWN + "/debug/client-exchanges")
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header("Authorization", "Bearer " + jwtFor(ME)))
                .andExpect(content().json("{\"source\":\"page\",\"sentAt\":\"2026-11-20T12:00:00Z\",\"entries\":[{\"service\":\"obs\","
                        + "\"direction\":\"IN\",\"operation\":\"CurrentProgramSceneChanged\",\"request\":{\"sceneName\":\"Game\"}}]}"))
                .andRespond(withStatus(org.springframework.http.HttpStatus.CONFLICT));

        assertThat(service.postClientDebugExchanges(ME, DEBUG_BATCH).status()).isEqualTo(409);
    }

    @Test
    void postClientDebugExchanges_withoutAMemberDoesNotCall() {
        assertThat(service.postClientDebugExchanges(null, DEBUG_BATCH).status()).isEqualTo(401);
    }

    @Test
    void postWidgetClientDebugExchanges_relaysAnonymouslyByTheWidgetsToken() {
        UUID token = UUID.fromString("11111111-2222-3333-4444-555555555555");
        expect(HttpMethod.POST, "/api/internal/twitchat-widgets/" + token + "/debug/client-exchanges")
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist("Authorization"))
                .andExpect(content().json("{\"source\":\"page\",\"entries\":[{\"operation\":\"CurrentProgramSceneChanged\"}]}"))
                .andRespond(withNoContent());

        assertThat(service.postWidgetClientDebugExchanges(token, DEBUG_BATCH).status()).isEqualTo(204);
    }

    @Test
    void help_forwardsTheLocale() {
        expect(HttpMethod.GET, "/api/internal/help-cards/status")
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header("Accept-Language", "fr-FR"))
                .andRespond(withSuccess("{\"title\":\"Statut\",\"body\":\"<p>x</p>\"}", MediaType.APPLICATION_JSON));

        assertThat(service.help("status", java.util.Locale.FRANCE))
                .isEqualTo(new fr.enimaloc.catapult.common.dto.HelpContent("Statut", "<p>x</p>"));
    }

    @Test
    void help_isNullWhenUnreachable() {
        expect(HttpMethod.GET, "/api/internal/help-cards/status").andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThat(service.help("status", java.util.Locale.ENGLISH)).isNull();
    }

    @Test
    void widgetObsConfig_isNullWhenUnknownDisabledOrUnreachable() {
        UUID token = UUID.randomUUID();
        expect(HttpMethod.GET, "/api/twitchat/widget/" + token).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(service.widgetObsConfig(token)).isNull();

        api.reset();
        expect(HttpMethod.GET, "/api/twitchat/widget/" + token).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThat(service.widgetObsConfig(token)).isNull();
    }

    @Test
    void widgetAccess_readsTheOwnerAndWhetherItIsOn() {
        UUID token = UUID.fromString("11111111-2222-3333-4444-555555555555");
        expect(HttpMethod.GET, "/api/twitchat/widget/" + token + "/access")
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist("Authorization"))
                .andRespond(withSuccess("{\"ownerId\":\"99999999-8888-7777-6666-555555555555\",\"enabled\":true}", MediaType.APPLICATION_JSON));

        assertThat(service.widgetAccess(token)).isEqualTo(new ApiClient.Result<>(200, new TwitchatWidgetAccessResponse(
                "99999999-8888-7777-6666-555555555555", true)));
    }

    @Test
    void widgetAccess_tellsUnknownFromUnreachable() {
        UUID token = UUID.randomUUID();
        expect(HttpMethod.GET, "/api/twitchat/widget/" + token + "/access").andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(service.widgetAccess(token)).isEqualTo(new ApiClient.Result<>(404, null));

        api.reset();
        expect(HttpMethod.GET, "/api/twitchat/widget/" + token + "/access").andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThat(service.widgetAccess(token)).isEqualTo(new ApiClient.Result<>(502, null));
    }

    @Test
    void channelSettings() {
        respond(HttpMethod.GET, channel("enimaloc") + "/settings", """
                {"cclFeatureEnabled":true,"blockedCcls":[],"noGameCcls":[],"applyDefaultOnStreamStart":false,
                 "applyDefaultOnNoGame":false,"applyDefaultOnStreamEnd":false,"incompleteFallbackCcls":[],
                 "availableCcls":[],"twFeatureEnabled":false,"blockedTws":[],"availableTws":[],
                 "raidRestoreGameMinutes":15,"raidRestoreGameAvailable":true}""");

        assertThat(service.channelSettings("enimaloc")).isInstanceOf(UserSettingsDto.class)
                .extracting(UserSettingsDto::cclFeatureEnabled, UserSettingsDto::raidRestoreGameMinutes,
                        UserSettingsDto::raidRestoreGameAvailable)
                .containsExactly(true, 15, true);
    }

    @Test
    void channelSettings_carryTheStreamTitle_andReadWithoutIt() {
        respond(HttpMethod.GET, channel("enimaloc") + "/settings", SETTINGS_JSON.replace("}",
                ",\"titleFeatureEnabled\":true,\"titleTemplate\":\"Playing {{GAME}}\",\"titleAvailable\":true}"));
        assertThat(service.channelSettings("enimaloc"))
                .extracting(UserSettingsDto::titleFeatureEnabled, UserSettingsDto::titleTemplate, UserSettingsDto::titleAvailable)
                .containsExactly(true, "Playing {{GAME}}", true);

        api.reset();
        respond(HttpMethod.GET, channel("enimaloc") + "/settings", SETTINGS_JSON);
        assertThat(service.channelSettings("enimaloc"))
                .extracting(UserSettingsDto::titleFeatureEnabled, UserSettingsDto::titleAvailable)
                .containsExactly(null, null);
    }

    @Test
    void currentBinding_isTheGamePlayedNows_nullOnNoContent() {
        respond(HttpMethod.GET, channel("enimaloc") + "/bindings/current", """
                {"id":"b1","status":"AUTO","sourceType":"STEAM","sourceName":"Valheim","twitchGameId":"508455",
                 "twitchGameName":"Valheim","ignored":false,"cclEnabled":true,"ccls":["a"],"twEnabled":false,
                 "twOverride":false,"tws":[]}""");
        assertThat(service.currentBinding("enimaloc")).extracting(BindingDto::id).isEqualTo("b1");

        api.reset();
        expect(HttpMethod.GET, channel("enimaloc") + "/bindings/current").andRespond(withNoContent());
        assertThat(service.currentBinding("enimaloc")).isNull();
    }

    @Test
    void dtddMappingStatus() {
        respond(HttpMethod.GET, channel("enimaloc") + "/dtdd-mapping", "{\"igdbId\":\"42\",\"canValidateDirectly\":false}");

        assertThat(service.dtddMappingStatus("enimaloc")).extracting(DtddMappingStatusDto::igdbId).isEqualTo("42");
    }

    @Test
    void dtddSearch() {
        respond(HttpMethod.GET, "/api/internal/dtdd-games?q=doom", "{\"results\":[]}");

        assertThat(service.dtddSearch("doom")).isEqualTo(new SearchResponse(java.util.List.of()));
    }

    // --- mutations -----------------------------------------------------------------------------

    @Test
    void toggleBot() {
        expectPost(channel("enimaloc") + "/settings/bot/toggle");
        service.toggleBot("enimaloc");
    }

    @Test
    void emergencyStatus_readsThePublicStatus() {
        respond(HttpMethod.GET, "/api/internal/emergency/status",
                "{\"globalStops\":[{\"id\":\"6f0c8f0e-0000-4000-8000-000000000001\",\"provider\":\"XBOX\","
                        + "\"scope\":\"GLOBAL\",\"origin\":\"THRESHOLD\",\"expiresAt\":\"2026-11-20T10:00:00Z\"}]}");

        var status = service.emergencyStatus();

        assertThat(status.globalStops()).extracting(s -> s.provider()).containsExactly("XBOX");
    }

    @Test
    void emergencyStatus_isNullWhenTheApiFails() {
        expect(HttpMethod.GET, "/api/internal/emergency/status").andRespond(withStatus(
                org.springframework.http.HttpStatus.BAD_GATEWAY));

        assertThat(service.emergencyStatus()).isNull();
    }

    @Test
    void channelEmergency_readsTheChannelsView() {
        respond(HttpMethod.GET, channel("enimaloc") + "/emergency",
                "{\"botEnabled\":false,\"channelStops\":[],\"globalStopsOnUsedProviders\":[]}");

        var view = service.channelEmergency("enimaloc");

        assertThat(view.botEnabled()).isFalse();
    }

    @Test
    void resumeChannelEmergency_postsTheResume() {
        expect(HttpMethod.POST, channel("enimaloc") + "/emergency/resume").andExpect(content().string(""))
                .andRespond(withSuccess("{\"resumed\":true}", MediaType.APPLICATION_JSON));

        assertThat(service.resumeChannelEmergency("enimaloc")).isEqualTo(200);
    }

    @Test
    void adminEmergency_readsTheStopsAndTheReports() {
        respond(HttpMethod.GET, "/api/internal/admin/emergency/stops?active=false",
                "[{\"id\":\"6f0c8f0e-0000-4000-8000-000000000001\",\"provider\":\"EPIC\",\"scope\":\"GLOBAL\","
                        + "\"origin\":\"OWNER\",\"liftedBy\":\"enimaloc\"}]");
        respond(HttpMethod.GET, "/api/internal/admin/emergency/reports?page=2",
                "[{\"id\":\"6f0c8f0e-0000-4000-8000-000000000002\",\"channelLogin\":\"a\",\"provider\":\"XBOX\","
                        + "\"reportedByLogin\":\"b\",\"withdrawn\":false,\"vodUrl\":null,\"contextJson\":\"{}\"}]");

        assertThat(service.adminEmergencyStops(false)).extracting(s -> s.provider()).containsExactly("EPIC");
        assertThat(service.adminEmergencyReports(2)).extracting(r -> r.channelLogin()).containsExactly("a");
    }

    @Test
    void adminEmergency_isNullWhenTheApiFails() {
        expect(HttpMethod.GET, "/api/internal/admin/emergency/stops?active=true").andRespond(withStatus(
                org.springframework.http.HttpStatus.BAD_GATEWAY));

        assertThat(service.adminEmergencyStops(true)).isNull();
    }

    @Test
    void adminEmergencyStop_postsTheProvider_andResumeDeletesIt() {
        expect(HttpMethod.POST, "/api/internal/admin/emergency/stops").andExpect(content().json("{\"provider\":\"XBOX\"}"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.DELETE, "/api/internal/admin/emergency/stops?provider=ALL")
                .andRespond(withSuccess("{\"lifted\":2}", MediaType.APPLICATION_JSON));

        assertThat(service.adminEmergencyStop("XBOX")).isEqualTo(200);
        assertThat(service.adminEmergencyResume("ALL")).isEqualTo(200);
    }

    @Test
    void recheckGame() {
        expectPost(channel("enimaloc") + "/game/recheck");
        service.recheckGame("enimaloc");
    }

    @Test
    void cclToggle() {
        expectPut(channel("enimaloc") + "/bindings/b1/ccl-enabled", "{\"enabled\":true}");
        service.cclToggle("enimaloc", "b1", true);
    }

    @Test
    void ignoredToggle() {
        expectPut(channel("enimaloc") + "/bindings/b1/ignored", "{\"ignored\":false}");
        service.ignoredToggle("enimaloc", "b1", false);
    }

    @Test
    void steamPrivateAck() {
        expectPost(channel("enimaloc") + "/bindings/b1/steam-private-ack");
        service.steamPrivateAck("enimaloc", "b1");
    }

    @Test
    void deleteBinding() {
        expectDelete(channel("enimaloc") + "/bindings/b1");
        service.deleteBinding("enimaloc", "b1");
    }

    @Test
    void updateBinding() {
        expectPatch(channel("enimaloc") + "/bindings/b1",
                "{\"twitchGameId\":\"7\",\"twitchGameName\":\"Doom\",\"ccls\":[\"Gore\"]}");
        service.updateBinding("enimaloc", "b1", "7", "Doom", Set.of("Gore"));
    }

    @Test
    void saveTws() {
        expectPut(OWN + "/bindings/b1/tws", "{\"tws\":[\"spiders\"]}");
        service.saveTws("b1", Set.of("spiders"));
    }

    @Test
    void resetBinding() {
        expectPost(OWN + "/bindings/b1/reset");
        service.resetBinding("b1");
    }

    @Test
    void twDetails_readWhyTheBindingHasItsTws() {
        respond(HttpMethod.GET, OWN + "/bindings/b1/tws/details",
                "{\"streamerChose\":false,\"tws\":[{\"id\":\"gore\",\"label\":\"Gore\",\"active\":true,"
                        + "\"origin\":\"DETECTED\",\"sources\":[{\"twId\":\"gore\",\"twLabel\":\"Gore\","
                        + "\"type\":\"STEAM_KEYWORD\",\"value\":\"blood\"}]}],\"keptOff\":[]}");

        var details = service.twDetails("b1");

        assertThat(details.tws()).singleElement().satisfies(t -> {
            assertThat(t.origin()).isEqualTo("DETECTED");
            assertThat(t.sources().getFirst().value()).isEqualTo("blood");
        });
    }

    @Test
    void adminTwDtddTopics_readThem_andReplaceThemWithTheirThresholds() {
        respond(HttpMethod.GET, "/api/internal/admin/tws/gore/dtdd-topics",
                "[{\"topic\":\"there's blood/gore\",\"minSeverity\":\"Depicted\",\"knownLevels\":[\"Minor\",\"Depicted\"]}]");
        expectPut("/api/internal/admin/tws/gore/dtdd-topics",
                "{\"topics\":[\"there's blood/gore\",\"someone dies\"],\"minSeverities\":{\"there's blood/gore\":\"Depicted\"}}");

        assertThat(service.adminTwDtddTopics("gore")).singleElement()
                .satisfies(t -> assertThat(t.knownLevels()).containsExactly("Minor", "Depicted"));
        java.util.Map<String, String> topics = new java.util.LinkedHashMap<>();
        topics.put("there's blood/gore", "Depicted");
        topics.put("someone dies", null);
        assertThat(service.adminSetTwDtddTopics("gore", topics)).isEqualTo(204);
    }

    @Test
    void resetTws() {
        expectDelete(OWN + "/bindings/b1/tws");
        service.resetTws("b1");
    }

    @Test
    void toggleTwEnabled() {
        expectPut(OWN + "/bindings/b1/tw-enabled", "{\"enabled\":true}");
        service.toggleTwEnabled("b1", true);
    }

    @Test
    void saveSteamToken() {
        expectPut(channel("enimaloc") + "/settings/steam-personal-token", "{\"token\":\"KEY\",\"shared\":true}");
        service.saveSteamToken("enimaloc", "KEY", true);
    }

    @Test
    void steamTokenSharing() {
        expectPut(channel("enimaloc") + "/settings/steam-personal-token/sharing", "{\"shared\":false}");
        service.steamTokenSharing("enimaloc", false);
    }

    @Test
    void deleteSteamToken() {
        expectDelete(channel("enimaloc") + "/settings/steam-personal-token");
        service.deleteSteamToken("enimaloc");
    }

    @Test
    void speedrunUsername_isSavedAndRemovedOnTheChannel() {
        expectPut(channel("enimaloc") + "/settings/speedrun/username", "{\"username\":\"Linkus7\"}");
        expectDelete(channel("enimaloc") + "/settings/speedrun/username");

        assertThat(service.saveSpeedrunUsername("enimaloc", "Linkus7")).isEqualTo(204);
        assertThat(service.deleteSpeedrunUsername("enimaloc")).isEqualTo(204);
    }

    @Test
    void speedrunApiKey_isSavedAndRemovedOnTheChannel() {
        expectPut(channel("enimaloc") + "/settings/speedrun/api-key", "{\"apiKey\":\"abc123\"}");
        expectDelete(channel("enimaloc") + "/settings/speedrun/api-key");

        assertThat(service.saveSpeedrunApiKey("enimaloc", "abc123")).isEqualTo(204);
        assertThat(service.deleteSpeedrunApiKey("enimaloc")).isEqualTo(204);
    }

    @Test
    void retroAchievementsUsername_isSavedAndRemovedOnTheChannel() {
        expectPut(channel("enimaloc") + "/settings/retroachievements/username", "{\"username\":\"Bob\"}");
        expectDelete(channel("enimaloc") + "/settings/retroachievements/username");

        assertThat(service.saveRetroAchievementsUsername("enimaloc", "Bob")).isEqualTo(204);
        assertThat(service.deleteRetroAchievementsUsername("enimaloc")).isEqualTo(204);
    }

    @Test
    void retroAchievementsApiKey_isSavedAndRemovedOnTheChannel() {
        expectPut(channel("enimaloc") + "/settings/retroachievements/api-key", "{\"apiKey\":\"abc123\"}");
        expectDelete(channel("enimaloc") + "/settings/retroachievements/api-key");

        assertThat(service.saveRetroAchievementsApiKey("enimaloc", "abc123")).isEqualTo(204);
        assertThat(service.deleteRetroAchievementsApiKey("enimaloc")).isEqualTo(204);
    }

    @Test
    void chessNames_areSavedAndRemovedOnTheChannel() {
        expectPut(channel("enimaloc") + "/settings/chess/lichess", "{\"username\":\"DrNykterstein\"}");
        expectDelete(channel("enimaloc") + "/settings/chess/chesscom");

        assertThat(service.saveChessUsername("enimaloc", "lichess", "DrNykterstein")).isEqualTo(204);
        assertThat(service.deleteChessUsername("enimaloc", "chesscom")).isEqualTo(204);
    }

    @Test
    void supercellTag_isSavedAndForgottenOnTheChannel() {
        expectPut(channel("enimaloc") + "/settings/supercell/clash-royale", "{\"tag\":\"#2PP\"}");
        expectDelete(channel("enimaloc") + "/settings/supercell/clash-royale");

        assertThat(service.saveSupercellAccount("enimaloc", "clash-royale", "#2PP")).isEqualTo(204);
        assertThat(service.deleteSupercellAccount("enimaloc", "clash-royale")).isEqualTo(204);
    }

    @Test
    void hypixelAccount_isSavedAndForgottenOnTheChannel() {
        expectPut(channel("enimaloc") + "/settings/hypixel/account", "{\"player\":\"Notch\"}");
        expectDelete(channel("enimaloc") + "/settings/hypixel/account");

        assertThat(service.saveHypixelAccount("enimaloc", "Notch")).isEqualTo(204);
        assertThat(service.deleteHypixelAccount("enimaloc")).isEqualTo(204);
    }

    @Test
    void blizzardSettings_areSavedAndForgottenOnTheChannel() {
        expectPut(channel("enimaloc") + "/settings/blizzard/region", "{\"region\":\"us\"}");
        expectPut(channel("enimaloc") + "/settings/blizzard/wow-main", "{\"region\":\"eu\",\"characterId\":1001}");
        expectDelete(channel("enimaloc") + "/settings/blizzard/wow-characters");

        assertThat(service.saveBlizzardRegion("enimaloc", "us")).isEqualTo(204);
        assertThat(service.saveBlizzardWowMain("enimaloc", "eu", 1001L)).isEqualTo(204);
        assertThat(service.deleteBlizzardWowCharacters("enimaloc")).isEqualTo(204);
    }

    @Test
    void osuLink_isDeletedOnTheChannel() {
        expectDelete(channel("enimaloc") + "/settings/osu");

        assertThat(service.deleteOsuLink("enimaloc")).isEqualTo(204);
    }

    @Test
    void bungieLink_isDeletedOnTheChannel() {
        expectDelete(channel("enimaloc") + "/settings/bungie");

        assertThat(service.deleteBungieLink("enimaloc")).isEqualTo(204);
    }

    @Test
    void blizzardRefusals_keepTheirStatus() {
        expect(HttpMethod.PUT, channel("enimaloc") + "/settings/blizzard/region")
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.BAD_REQUEST));
        expect(HttpMethod.PUT, channel("enimaloc") + "/settings/blizzard/wow-main")
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.NOT_FOUND));

        assertThat(service.saveBlizzardRegion("enimaloc", "xx")).isEqualTo(400);
        assertThat(service.saveBlizzardWowMain("enimaloc", "eu", 9L)).isEqualTo(404);
    }

    @Test
    void retroAchievementsRefusals_keepTheirStatus() {
        expect(HttpMethod.PUT, channel("enimaloc") + "/settings/retroachievements/api-key")
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.BAD_REQUEST));
        expect(HttpMethod.PUT, channel("enimaloc") + "/settings/retroachievements/username")
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(service.saveRetroAchievementsApiKey("enimaloc", "bad")).isEqualTo(400);
        assertThat(service.saveRetroAchievementsUsername("enimaloc", "n1")).isEqualTo(503);
    }

    @Test
    void speedrunRefusals_keepTheirStatus() {
        expect(HttpMethod.PUT, channel("enimaloc") + "/settings/speedrun/api-key")
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.BAD_REQUEST));
        expect(HttpMethod.PUT, channel("enimaloc") + "/settings/speedrun/username")
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(service.saveSpeedrunApiKey("enimaloc", "bad")).isEqualTo(400);
        assertThat(service.saveSpeedrunUsername("enimaloc", "n1")).isEqualTo(503);
    }

    @Test
    void refreshSteamProfileCache() {
        expectPost(channel("enimaloc") + "/steam-profile/refresh");
        service.refreshSteamProfileCache("enimaloc");
    }

    @Test
    void minecraftEnroll() {
        expect(HttpMethod.PUT, OWN + "/links/minecraft")
                .andExpect(content().json("{\"name\":\"Steve\"}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withNoContent());
        service.minecraftEnroll("enimaloc", "Steve");
    }

    @Test
    void saveObsSettings() {
        expectPut(channel("enimaloc") + "/settings/obs",
                "{\"enabled\":true,\"host\":\"10.0.0.2\",\"port\":4456,\"password\":\"pw\"}");
        service.saveObsSettings("enimaloc", true, "10.0.0.2", 4456, "pw");
    }

    @Test
    void twitchatSettings_readsTheWidgetToken() {
        respond(HttpMethod.GET, channel("enimaloc") + "/settings/twitchat",
                "{\"enabled\":true,\"obsHost\":\"h\",\"obsPort\":4455,\"hasPassword\":true,\"widgetToken\":\"11111111-2222-3333-4444-555555555555\"}");

        assertThat(service.twitchatSettings("enimaloc")).isEqualTo(new fr.enimaloc.catapult.common.dto.twitchat.TwitchatSettingsResponse(
                true, "h", 4455, true, "11111111-2222-3333-4444-555555555555"));
    }

    @Test
    void regenerateTwitchatWidget_postsAndReadsTheNewSettings() {
        expect(HttpMethod.POST, channel("enimaloc") + "/settings/twitchat/regenerate").andExpect(content().string(""))
                .andRespond(withSuccess("{\"enabled\":true,\"obsHost\":\"h\",\"obsPort\":4455,\"hasPassword\":true,\"widgetToken\":\"aaaaaaaa-2222-3333-4444-555555555555\"}",
                        MediaType.APPLICATION_JSON));

        var result = service.regenerateTwitchatWidget("enimaloc");
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.body().widgetToken()).isEqualTo("aaaaaaaa-2222-3333-4444-555555555555");
    }

    @Test
    void regenerateTwitchatWidget_relaysTheRefusalsStatus_and502WhenUnreachable() {
        expect(HttpMethod.POST, channel("enimaloc") + "/settings/twitchat/regenerate").andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertThat(service.regenerateTwitchatWidget("enimaloc")).isEqualTo(new fr.enimaloc.catapult.service.http.ApiClient.Result<>(403, null));

        api.reset();
        expect(HttpMethod.POST, channel("enimaloc") + "/settings/twitchat/regenerate").andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThat(service.regenerateTwitchatWidget("enimaloc").status()).isEqualTo(502);
    }

    @Test
    void saveTwitchatBranch() {
        expectPut(channel("enimaloc") + "/settings/twitchat/branch", "{\"branch\":\"beta\"}");
        service.saveTwitchatBranch("enimaloc", "beta");
    }

    @Test
    void minecraftSync() {
        expectPost(OWN + "/links/minecraft/sync");
        service.minecraftSync("enimaloc");
    }

    @Test
    void battleNetStatusAndDisconnect() {
        respond(HttpMethod.GET, OWN + "/links/battlenet",
                "{\"status\":\"PENDING\",\"battleTag\":\"Me#1\",\"serviceAccountBattleTag\":\"Bot#2\"}");
        expect(HttpMethod.DELETE, OWN + "/links/battlenet").andRespond(withNoContent());

        assertThat(service.battleNetStatus("enimaloc")).isEqualTo(
                new fr.enimaloc.catapult.common.dto.connect.BattleNetLinkStateResponse("PENDING", "Me#1", "Bot#2"));
        assertThat(service.battleNetDisconnect("enimaloc")).isEqualTo(204);
    }

    @Test
    void ankamaStatusEnrollResendAndDisconnect() {
        respond(HttpMethod.GET, OWN + "/links/ankama",
                "{\"status\":\"PENDING\",\"nameTag\":\"Me#1\",\"serviceAccountTag\":\"Bot#2\"}");
        expect(HttpMethod.PUT, OWN + "/links/ankama")
                .andExpect(content().json("{\"nameTag\":\"Me#1\"}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        "{\"status\":\"PENDING\",\"nameTag\":\"Me#1\",\"serviceAccountTag\":\"Bot#2\"}",
                        org.springframework.http.MediaType.APPLICATION_JSON));
        respond(HttpMethod.POST, OWN + "/links/ankama/resend", "{\"status\":\"PENDING\"}");
        expect(HttpMethod.DELETE, OWN + "/links/ankama").andRespond(withNoContent());

        assertThat(service.ankamaStatus("enimaloc")).isEqualTo(
                new fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse("PENDING", "Me#1", "Bot#2"));
        var enrolled = service.ankamaEnroll("enimaloc", "Me#1");
        assertThat(enrolled.status()).isEqualTo(200);
        assertThat(enrolled.body().serviceAccountTag()).isEqualTo("Bot#2");
        assertThat(service.ankamaResend("enimaloc")).isEqualTo(200);
        assertThat(service.ankamaDisconnect("enimaloc")).isEqualTo(204);
    }

    @Test
    void epicStatusResendAndDisconnect() {
        respond(HttpMethod.GET, OWN + "/links/epic",
                "{\"status\":\"PENDING\",\"displayName\":\"Me\",\"serviceAccountName\":\"Bot\"}");
        respond(HttpMethod.POST, OWN + "/links/epic/resend", "{\"status\":\"PENDING\"}");
        expect(HttpMethod.DELETE, OWN + "/links/epic").andRespond(withNoContent());

        assertThat(service.epicStatus("enimaloc")).isEqualTo(
                new fr.enimaloc.catapult.common.dto.connect.EpicLinkStateResponse("PENDING", "Me", "Bot"));
        assertThat(service.epicResend("enimaloc")).isEqualTo(200);
        assertThat(service.epicDisconnect("enimaloc")).isEqualTo(204);
    }

    @Test
    void ankamaEnroll_aConflictKeepsItsReason() {
        expect(HttpMethod.PUT, OWN + "/links/ankama")
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(HttpStatus.CONFLICT)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .body("{\"status\":409,\"code\":\"conflict\",\"detail\":\"x\",\"reason\":\"FULL\"}"));

        var result = service.ankamaEnroll("enimaloc", "Me#1");

        assertThat(result.status()).isEqualTo(409);
        assertThat(result.error().property("reason", String.class)).isEqualTo("FULL");
    }

    @Test
    void minecraftDisconnect() {
        expect(HttpMethod.DELETE, OWN + "/links/minecraft").andRespond(withNoContent());
        service.minecraftDisconnect("enimaloc");
    }

    @Test
    void saveCclSettings() {
        expectPut(channel("enimaloc") + "/settings/ccl", "{\"cclEnabled\":true,\"blockedCcls\":[\"Gore\"]}");
        service.saveCclSettings("enimaloc", true, Set.of("Gore"));
    }

    @Test
    void saveTwSettings() {
        expectPut(channel("enimaloc") + "/settings/tws", "{\"enabled\":false,\"blockedTws\":[]}");
        service.saveTwSettings("enimaloc", false, Set.of());
    }

    @Test
    void saveNoGameSettings() {
        expectPut(channel("enimaloc") + "/settings/no-game", """
                {"twitchGameId":"1","twitchGameName":"Just Chatting","ccls":[],
                 "applyOnStreamStart":true,"applyOnNoGame":false,"applyOnStreamEnd":true,"title":"Chatting"}""");
        service.saveNoGameSettings("enimaloc", "1", "Just Chatting", Set.of(), true, false, true, "Chatting");
    }

    private static final List<fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto> SLOTS = List.of(
            new fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto(
                    fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto.Type.PANEL, 1, "ext-1", "Guide"));
    private static final String SLOTS_JSON = "[{\"type\":\"PANEL\",\"slot\":1,\"extensionId\":\"ext-1\",\"extensionName\":\"Guide\"}]";

    @Test
    void twitchExtensions() {
        respond(HttpMethod.GET, channel("enimaloc") + "/twitch/extensions", """
                {"installed":[{"id":"e1","name":"Guide","version":"1","types":["PANEL"],"canActivate":true}],"active":[]}""");

        assertThat(service.twitchExtensions("enimaloc").installed()).extracting("id").containsExactly("e1");
    }

    @Test
    void twitchExtensions_emptyWhenCatapultApiFails() {
        expect(HttpMethod.GET, channel("enimaloc") + "/twitch/extensions").andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        var result = service.twitchExtensions("enimaloc");

        assertThat(result.installed()).isEmpty();
        assertThat(result.active()).isEmpty();
    }

    @Test
    void saveBindingExtensions() {
        expectPut(channel("enimaloc") + "/bindings/b1/extensions", SLOTS_JSON);
        service.saveBindingExtensions("enimaloc", "b1", SLOTS);
    }

    @Test
    void saveCustomBindingExtensions() {
        UUID id = UUID.randomUUID();
        expectPut(channel("enimaloc") + "/custom-bindings/" + id + "/extensions", SLOTS_JSON);
        service.saveCustomBindingExtensions("enimaloc", id, SLOTS);
    }

    @Test
    void saveNoGameExtensions() {
        expectPut(channel("enimaloc") + "/settings/no-game/extensions", SLOTS_JSON);
        service.saveNoGameExtensions("enimaloc", SLOTS);
    }

    @Test
    void saveIncompleteFallbackExtensions() {
        expectPut(channel("enimaloc") + "/settings/incomplete-fallback/extensions", SLOTS_JSON);
        service.saveIncompleteFallbackExtensions("enimaloc", SLOTS);
    }

    @Test
    void saveRaidSettings() {
        expectPut(channel("enimaloc") + "/settings/raid", "{\"restoreGameMinutes\":15}");
        service.saveRaidSettings("enimaloc", 15);
        api.reset();
        expectPut(channel("enimaloc") + "/settings/raid", "{\"restoreGameMinutes\":null}");
        service.saveRaidSettings("enimaloc", null);
    }

    @Test
    void previewTitle_postsTheText_andReadsTheTitle() {
        expect(HttpMethod.POST, channel("enimaloc") + "/title/preview")
                .andExpect(content().json("{\"template\":\"Live {{GAME}}\",\"kind\":\"TEMPLATE\",\"bindingId\":null,\"customBindingId\":null}",
                        org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{\"title\":\"Live Doom\"}", MediaType.APPLICATION_JSON));

        assertThat(service.previewTitle("enimaloc", new fr.enimaloc.catapult.common.dto.channel.TitlePreviewRequest(
                "Live {{GAME}}", "TEMPLATE", null, null)))
                .isEqualTo(new fr.enimaloc.catapult.common.dto.channel.TitlePreviewDto("Live Doom"));
    }

    @Test
    void saveTitleSettings() {
        expectPut(channel("enimaloc") + "/settings/title", "{\"enabled\":true,\"template\":\"Playing {{GAME}}\"}");
        service.saveTitleSettings("enimaloc", true, "Playing {{GAME}}");
    }

    @Test
    void bindingTitle() {
        expectPut(channel("enimaloc") + "/bindings/b1/title", "{\"title\":\"{{GAME}} blind\"}");
        service.bindingTitle("enimaloc", "b1", "{{GAME}} blind");
    }

    @Test
    void saveIncompleteFallbackSettings() {
        expectPut(channel("enimaloc") + "/settings/incomplete-fallback",
                "{\"twitchGameId\":null,\"twitchGameName\":null,\"ccls\":[\"Drugs\"],\"title\":null}");
        service.saveIncompleteFallbackSettings("enimaloc", null, null, Set.of("Drugs"), null);
    }

    @Test
    void dtddValidate() {
        expectPost("/api/internal/admin/dtdd-mappings/42/validate");
        service.dtddValidate("42");
    }

    @Test
    void dtddPropose() {
        expectPost("/api/internal/dtdd-mappings/42/proposals", "{\"dtddId\":9,\"reason\":\"correction\"}");
        service.dtddPropose("42", 9L, "correction");
    }

    @Test
    void twitchatEvents_readsTheOwnersLists() {
        expect(HttpMethod.GET, channel("streamer") + "/twitchat-events").andRespond(withSuccess(
                "{\"STREAM_STARTED\":[{\"action\":\"SEND_MESSAGE\",\"mode\":\"FORM\",\"dataJson\":\"{}\",\"enabled\":true}]}",
                MediaType.APPLICATION_JSON));

        assertThat(service.twitchatEvents("streamer").get("STREAM_STARTED")).singleElement()
                .extracting(TwitchatEventActionDto::action).isEqualTo("SEND_MESSAGE");
    }

    @Test
    void saveTwitchatEvent_putsTheList_andReturnsNoErrorOn204() {
        expect(HttpMethod.PUT, channel("streamer") + "/twitchat-events/STREAM_STARTED/actions")
                .andExpect(content().json("[{\"action\":\"SEND_MESSAGE\",\"mode\":\"RAW\",\"dataJson\":\"{}\",\"enabled\":false}]"))
                .andRespond(withNoContent());

        assertThat(service.saveTwitchatEvent("streamer", "STREAM_STARTED",
                List.of(new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{}", false)))).isEmpty();
    }

    @Test
    void saveTwitchatEvent_listsTheProblemsErrors() {
        expect(HttpMethod.PUT, channel("streamer") + "/twitchat-events/STREAM_STARTED/actions")
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"status\":400,\"code\":\"twitchat_invalid_payload\","
                                + "\"errors\":[{\"index\":0,\"field\":\"message\",\"message\":\"Required\"}]}"));

        assertThat(service.saveTwitchatEvent("streamer", "STREAM_STARTED", List.of()))
                .containsExactly(new TwitchatValidationError(0, "message", "Required"));
    }

    private static final String TEMPLATE_INVALID = "{\"status\":400,\"code\":\"template_invalid\","
            + "\"problems\":[{\"code\":\"UNKNOWN_VARIABLE\",\"start\":4,\"length\":8,\"name\":\"NOPE\","
            + "\"path\":\"$[1].actions[0].label\"},{\"code\":\"UNKNOWN_VARIABLE\",\"start\":0,\"length\":8,"
            + "\"name\":\"NOPE\",\"path\":\"$.weird\"}]}";

    /** Each problem of a refused template on its payload, at its path in the payload, told in the member's language. */
    @Test
    void saveTwitchatEvent_templateInvalid_isEachProblemOnItsPayload() {
        expect(HttpMethod.PUT, channel("streamer") + "/twitchat-events/STREAM_STARTED/actions")
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body(TEMPLATE_INVALID));
        org.springframework.context.i18n.LocaleContextHolder.setLocale(Locale.FRENCH);
        try {
            assertThat(service.saveTwitchatEvent("streamer", "STREAM_STARTED", List.of())).containsExactly(
                    new TwitchatValidationError(1, "actions[0].label", "Variable inconnue NOPE (position 5)"),
                    new TwitchatValidationError(-1, "", "$.weird: Variable inconnue NOPE (position 1)"));
        } finally {
            org.springframework.context.i18n.LocaleContextHolder.resetLocaleContext();
        }
    }

    /** A title refused for its language keeps catapult-api's problem, for the page to tell each of them. */
    @Test
    void titles_refusedForTheirTemplate_keepTheProblem() {
        String refused = "{\"status\":400,\"code\":\"template_invalid\",\"problems\":[{\"code\":\"UNKNOWN_VARIABLE\","
                + "\"start\":0,\"length\":8,\"name\":\"NOPE\",\"path\":null}]}";
        for (String route : List.of("/settings/title", "/bindings/b1/title", "/settings/no-game",
                "/settings/incomplete-fallback")) {
            expect(HttpMethod.PUT, channel("enimaloc") + route).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                    .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(refused));
        }

        List<fr.enimaloc.catapult.service.http.ApiClient.Result<Void>> results = List.of(
                service.saveTitleSettings("enimaloc", true, "{{NOPE}}"),
                service.bindingTitle("enimaloc", "b1", "{{NOPE}}"),
                service.saveNoGameSettings("enimaloc", null, null, Set.of(), false, false, false, "{{NOPE}}"),
                service.saveIncompleteFallbackSettings("enimaloc", null, null, Set.of(), "{{NOPE}}"));
        for (var result : results) {
            assertThat(result.status()).isEqualTo(400);
            assertThat(result.error().code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.TEMPLATE_INVALID);
            assertThat(result.error().problem().get("problems").get(0).get("name").asString()).isEqualTo("NOPE");
        }
    }

    @Test
    void saveTwitchatEvent_problemWithoutItsList_isTheStatus() {
        expect(HttpMethod.PUT, channel("streamer") + "/twitchat-events/STREAM_STARTED/actions")
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"status\":400,\"code\":\"twitchat_invalid_payload\"}"));

        assertThat(service.saveTwitchatEvent("streamer", "STREAM_STARTED", List.of()))
                .containsExactly(new TwitchatValidationError(-1, "", "HTTP 400"));
    }

    @Test
    void testTwitchatEvent_widgetDisabled_isTheWebsOwnText() {
        expect(HttpMethod.POST, channel("streamer") + "/twitchat-events/STREAM_STARTED/test")
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"status\":409,\"detail\":\"The Twitchat widget is disabled: enable it to test\","
                                + "\"code\":\"twitchat_widget_disabled\"}"));

        LocaleContextHolder.setLocale(Locale.FRENCH);
        try {
            assertThat(service.testTwitchatEvent("streamer", "STREAM_STARTED", List.of()))
                    .containsExactly(new TwitchatValidationError(-1, "", "Widget desactive"));
        } finally {
            LocaleContextHolder.resetLocaleContext();
        }
    }

    @Test
    void testTwitchatEvent_otherRefusal_isTheStatus() {
        expect(HttpMethod.POST, channel("streamer") + "/twitchat-events/STREAM_STARTED/test")
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThat(service.testTwitchatEvent("streamer", "STREAM_STARTED", List.of()))
                .containsExactly(new TwitchatValidationError(-1, "", "HTTP 403"));
    }

    @Test
    void executeTwitchatAction_isTrueOnlyWhenExecuted() {
        expect(HttpMethod.POST, "/api/twitchat/actions/tok").andRespond(withSuccess("{\"result\":\"EXECUTED\"}", MediaType.APPLICATION_JSON));
        assertThat(service.executeTwitchatAction("tok")).isTrue();
    }

    // --- admin: members ------------------------------------------------------------------------

    @Test
    void adminMembers_readsTheAccountsLeavingTheirSecretsOut() {
        respond(HttpMethod.GET, "/api/internal/admin/members?page=2&q=enim", """
                {"members":[{"id":"00000000-0000-0000-0000-000000000001","twitchId":"1","twitchUsername":"enimaloc",
                  "profileImageUrl":"img","steamId":"765","steamPersonalToken":"secret","systemAccount":false,
                  "botEnabled":true,"status":"ACTIVE","createdAt":"2025-03-01T12:00:00Z",
                  "premium":true,"premiumUntil":"2026-12-31"}],
                 "liveStatus":{"00000000-0000-0000-0000-000000000001":true},"isMockProfile":false,
                 "number":2,"totalPages":3,"totalElements":101}""");

        var page = service.adminMembers("enim", 2);

        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        assertThat(page.members()).containsExactly(new fr.enimaloc.catapult.common.dto.admin.AdminMemberDto(
                id, "1", "enimaloc", "img", "765", false, true, "ACTIVE", java.time.Instant.parse("2025-03-01T12:00:00Z"), null, true,
                java.time.LocalDate.of(2026, 12, 31)));
        assertThat(page.isLive(id)).isTrue();
        assertThat(page.number()).isEqualTo(2);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.totalElements()).isEqualTo(101);
    }

    @Test
    void adminMembers_fromAnOlderApiWithoutThePremiumFields_readAsFree() {
        respond(HttpMethod.GET, "/api/internal/admin/members?page=0&q=", """
                {"members":[{"id":"00000000-0000-0000-0000-000000000001","twitchId":"1","twitchUsername":"enimaloc",
                  "systemAccount":false,"botEnabled":true,"status":"ACTIVE"}],
                 "liveStatus":{},"isMockProfile":false,"number":0,"totalPages":1,"totalElements":1}""");

        var member = service.adminMembers(null, 0).members().getFirst();

        assertThat(member.premium()).isFalse();
        assertThat(member.premiumUntil()).isNull();
    }

    @Test
    void adminMembers_withoutASearch_asksForThePageAlone() {
        respond(HttpMethod.GET, "/api/internal/admin/members?page=0&q=", "{\"members\":[],\"liveStatus\":{},\"isMockProfile\":false,\"number\":0,\"totalPages\":0,\"totalElements\":0}");

        assertThat(service.adminMembers(null, 0).members()).isEmpty();
    }

    @Test
    void adminSearchMembers_readsTheMatchesAndEscapesTheQuery() {
        respond(HttpMethod.GET, "/api/internal/admin/members/search?q=a%26b%20c",
                "[{\"id\":\"00000000-0000-0000-0000-000000000001\",\"twitchId\":\"1\",\"twitchUsername\":\"enimaloc\","
                        + "\"systemAccount\":false,\"botEnabled\":true,\"status\":\"ACTIVE\"}]");

        assertThat(service.adminSearchMembers("a&b c")).extracting(m -> m.twitchUsername()).containsExactly("enimaloc");
    }

    @Test
    void adminMemberActions() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        String base = "/api/internal/admin/members/" + id;
        expectPost(base + "/bot/toggle");
        expectDelete(base + "/links/steam");
        expectDelete(base + "/links/twitch");
        expectPost(base + "/promote-to-system");
        expectDelete(base);
        expectPost(base + "/migrate", """
                {"targetId":"00000000-0000-0000-0000-000000000002","migrateSettings":true,"migrateGetters":false,"migrateBindings":true}""");

        service.adminToggleMemberBot(id);
        service.adminUnlinkMemberSteam(id);
        service.adminUnlinkMemberTwitch(id);
        service.adminPromoteMemberToSystem(id);
        service.adminDeleteMember(id);
        service.adminMigrateMember(id, UUID.fromString("00000000-0000-0000-0000-000000000002"), true, false, true);
    }

    @Test
    void adminMemberPremium() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        String path = "/api/internal/admin/members/" + id + "/premium";
        expectPost(path, "{\"until\":\"2026-12-31\"}");
        expectPost(path, "{\"until\":null}");
        expectDelete(path);

        assertThat(service.adminGrantMemberPremium(id, java.time.LocalDate.of(2026, 12, 31))).isEqualTo(204);
        assertThat(service.adminGrantMemberPremium(id, null)).isEqualTo(204);
        assertThat(service.adminRevokeMemberPremium(id)).isEqualTo(204);
    }

    // --- admin: CCL, caches, data --------------------------------------------------------------

    @Test
    void adminCcl_readsTheCclsWithTheirDescriptors() {
        respond(HttpMethod.GET, "/api/internal/admin/ccls", """
                {"ccls":[{"id":"Gambling","name":"Gambling","description":"d","mappedDescriptions":["Simulated Gambling"],
                  "igdbMappings":[{"id":6,"description":"Simulated Gambling","organizationId":1,"displayName":"ESRB — Simulated Gambling"},
                                  {"id":2,"description":"Blood","organizationId":1,"displayName":"ESRB — Blood"}]}],
                 "igdbDescriptors":[{"id":6,"description":"Simulated Gambling","organizationId":1,"displayName":"ESRB — Simulated Gambling"}]}""");

        var page = service.adminCcl();

        assertThat(page.ccls()).singleElement().satisfies(c -> {
            assertThat(c.id()).isEqualTo("Gambling");
            assertThat(c.mappedIds()).isEqualTo("2,6");
        });
        assertThat(page.igdbDescriptors()).extracting(d -> d.label()).containsExactly("ESRB — Simulated Gambling");
    }

    @Test
    void adminCclActions() {
        expectPost("/api/internal/admin/ccls/refresh");
        expect(HttpMethod.PUT, "/api/internal/admin/ccls/Gambling/mappings").andExpect(content().json("{\"igdbCategoryIds\":[6]}", org.springframework.test.json.JsonCompareMode.STRICT)).andRespond(withNoContent());

        assertThat(service.adminRefreshCcl()).isEqualTo(204);
        assertThat(service.adminSaveCclMappings("Gambling", Set.of(6L))).isEqualTo(204);
    }

    @Test
    void adminCclActions_relayAFailedStatus() {
        expect(HttpMethod.POST, "/api/internal/admin/ccls/refresh").andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        expect(HttpMethod.PUT, "/api/internal/admin/ccls/Gambling/mappings").andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThat(service.adminRefreshCcl()).isEqualTo(503);
        assertThat(service.adminSaveCclMappings("Gambling", Set.of(6L))).isEqualTo(403);
    }

    @Test
    void adminCaches_readsTheListAPageAndAnEntry() {
        respond(HttpMethod.GET, "/api/internal/admin/caches", "[{\"name\":\"igdb-game-cache\",\"size\":30,\"deletable\":true}]");
        respond(HttpMethod.GET, "/api/internal/admin/caches/igdb-game-cache?q=doom&page=1", """
                {"content":[{"key":"1001","value":"Doom"}],"number":1,"size":25,"totalPages":2,
                 "totalElements":26,"first":false,"last":true,"empty":false}""");
        respond(HttpMethod.GET, "/api/internal/admin/caches/igdb-game-cache/entry?key=a%20b",
                "{\"key\":\"a b\",\"detail\":{\"name\":\"Doom\"},\"expiresInSeconds\":60}");

        assertThat(service.adminCaches()).containsExactly(new CacheSummaryDto("igdb-game-cache", 30, true));
        var entries = service.adminCacheEntries("igdb-game-cache", "doom", 1);
        assertThat(entries.content()).containsExactly(new CacheEntryDto("1001", "Doom"));
        assertThat(entries.last()).isTrue();
        var entry = service.adminCacheEntry("igdb-game-cache", "a b");
        assertThat(entry.detail()).isEqualTo(Map.of("name", "Doom"));
        assertThat(entry.expiresInSeconds()).isEqualTo(60L);
    }

    @Test
    void adminCacheEntries_sendsABlankSearchWhenThereIsNone() {
        respond(HttpMethod.GET, "/api/internal/admin/caches/igdb-game-cache?q=&page=0",
                "{\"content\":[],\"number\":0,\"totalPages\":0,\"totalElements\":0}");

        assertThat(service.adminCacheEntries("igdb-game-cache", null, 0).content()).isEmpty();
    }

    @Test
    void adminDtddCaches_readTheSummaryAndEachCachePage() {
        respond(HttpMethod.GET, "/api/internal/admin/dtdd-caches",
                "{\"topics\":4,\"topicsStale\":1,\"games\":3,\"gamesStale\":0,\"searches\":2,\"searchesStale\":2,"
                        + "\"topicsTtlHours\":168,\"gamesTtlHours\":4320,\"searchesTtlHours\":720,\"quotas\":[],"
                        + "\"monthlyReserve\":500,\"job\":{\"state\":\"IDLE\",\"total\":0,\"done\":0,\"failed\":0}}");
        respond(HttpMethod.GET, "/api/internal/admin/dtdd-caches/topics?q=halo&page=1&size=20",
                "{\"content\":[{\"dtddId\":7,\"name\":\"Halo\",\"yesTopics\":[\"gore\"],\"noTopics\":[],"
                        + "\"mostlyTopics\":[],\"stale\":true}],\"number\":1,\"totalPages\":2,\"totalElements\":21}");
        respond(HttpMethod.GET, "/api/internal/admin/dtdd-caches/games?q=&page=0&size=20",
                "{\"content\":[{\"dtddId\":7,\"name\":\"Halo\",\"mediaType\":\"Video Game\",\"stale\":false}],"
                        + "\"number\":0,\"totalPages\":1,\"totalElements\":1}");
        respond(HttpMethod.GET, "/api/internal/admin/dtdd-caches/searches?q=&page=0&size=20",
                "{\"content\":[{\"query\":\"halo\",\"dtddIds\":[7],\"stale\":false}],"
                        + "\"number\":0,\"totalPages\":1,\"totalElements\":1}");

        assertThat(service.adminDtddCaches().topicsStale()).isEqualTo(1L);
        assertThat(service.adminDtddTopicsCache("halo", 1).content().getFirst().yesTopics()).containsExactly("gore");
        assertThat(service.adminDtddGamesCache(null, 0).content().getFirst().mediaType()).isEqualTo("Video Game");
        assertThat(service.adminDtddSearchesCache(null, 0).content().getFirst().dtddIds()).containsExactly(7L);
    }

    @Test
    void adminDtddCaches_refetchAnEntry_andStartOrStopTheFullRefetch() {
        expect(HttpMethod.POST, "/api/internal/admin/dtdd-caches/searches/refetch?key=halo%20infinite")
                .andRespond(withStatus(HttpStatus.OK));
        expect(HttpMethod.POST, "/api/internal/admin/dtdd-caches/refetch-all")
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"state\":\"RUNNING\",\"total\":9,\"done\":0,\"failed\":0}"));
        expect(HttpMethod.DELETE, "/api/internal/admin/dtdd-caches/refetch-all")
                .andRespond(withSuccess("{\"state\":\"CANCELLED\",\"total\":9,\"done\":2,\"failed\":0}",
                        MediaType.APPLICATION_JSON));
        respond(HttpMethod.GET, "/api/internal/admin/dtdd-caches/topics/entry?key=7",
                "{\"dtddId\":7,\"searches\":[],\"titles\":[]}");

        assertThat(service.adminRefetchDtddCache("searches", "halo infinite")).isEqualTo(200);
        var started = service.adminStartDtddRefetch();
        assertThat(started.status()).isEqualTo(202);
        assertThat(started.body().total()).isEqualTo(9);
        assertThat(service.adminCancelDtddRefetch().body().state()).isEqualTo("CANCELLED");
        assertThat(service.adminDtddCacheEntry("topics", "7").dtddId()).isEqualTo(7L);
    }

    @Test
    void adminRateLimits_areListedCorrectedAndReset() {
        respond(HttpMethod.GET, "/api/internal/admin/rate-limits",
                "[{\"id\":\"HOST store.steampowered.com\",\"host\":\"store.steampowered.com\",\"scopePinned\":false,"
                        + "\"limitCalls\":20,\"limitWindowSeconds\":60,\"limitCorrected\":false,\"resumeMs\":60000,"
                        + "\"resumeCorrected\":false,\"rateLimitedCount\":1,\"usedCalls\":3}]");
        expect(HttpMethod.PUT, "/api/internal/admin/rate-limits/entry?id=HOST%20store.steampowered.com")
                .andRespond(withSuccess("{\"id\":\"HOST store.steampowered.com\",\"host\":\"store.steampowered.com\"}",
                        MediaType.APPLICATION_JSON));
        expect(HttpMethod.DELETE, "/api/internal/admin/rate-limits/entry?id=HOST%20store.steampowered.com")
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        var limits = service.adminRateLimits();
        assertThat(limits).hasSize(1);
        assertThat(limits.getFirst().limitCalls()).isEqualTo(20);
        assertThat(limits.getFirst().hostScope()).isTrue();
        assertThat(service.adminCorrectRateLimit("HOST store.steampowered.com",
                new fr.enimaloc.catapult.common.dto.admin.LearnedRateLimitCorrectionDto(20, 60, null, null))).isEqualTo(200);
        assertThat(service.adminResetRateLimit("HOST store.steampowered.com")).isEqualTo(404);
    }

    @Test
    void adminDeleteCacheEntry_relaysTheStatus() {
        expect(HttpMethod.DELETE, "/api/internal/admin/caches/igdb-game-cache?key=1001").andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/caches/tw-known-paths?key=x").andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThat(service.adminDeleteCacheEntry("igdb-game-cache", "1001")).isEqualTo(204);
        assertThat(service.adminDeleteCacheEntry("tw-known-paths", "x")).isEqualTo(400);
    }

    @Test
    void adminData_readsAndWritesRows_relayingTheStatuses() {
        respond(HttpMethod.GET, "/api/internal/admin/data", "[{\"name\":\"chat-command\",\"size\":3}]");
        respond(HttpMethod.GET, "/api/internal/admin/data/chat-command?q=&page=0",
                "{\"content\":[{\"id\":\"1\",\"name\":\"!lurk\"}],\"number\":0,\"totalPages\":1,\"totalElements\":1}");
        respond(HttpMethod.GET, "/api/internal/admin/data/chat-command/1", "{\"id\":\"1\",\"name\":\"!lurk\",\"aliases\":[]}");
        expect(HttpMethod.POST, "/api/internal/admin/data/chat-command").andExpect(content().json("{\"name\":\"!hi\"}"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{\"id\":\"4\"}"));
        expect(HttpMethod.PUT, "/api/internal/admin/data/chat-command/1").andExpect(content().json("{\"name\":\"!hey\"}"))
                .andRespond(withSuccess("{\"id\":\"1\"}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.DELETE, "/api/internal/admin/data/chat-command/1").andRespond(withStatus(HttpStatus.CONFLICT));

        assertThat(service.adminDataRepos()).containsExactly(new RepoSummaryDto("chat-command", 3));
        assertThat(service.adminDataRows("chat-command", null, 0).content()).containsExactly(Map.of("id", "1", "name", "!lurk"));
        assertThat(service.adminDataRow("chat-command", "1")).containsEntry("aliases", List.of());
        assertThat(service.adminCreateDataRow("chat-command", Map.of("name", "!hi"))).isEqualTo(201);
        assertThat(service.adminUpdateDataRow("chat-command", "1", Map.of("name", "!hey"))).isEqualTo(200);
        assertThat(service.adminDeleteDataRow("chat-command", "1")).isEqualTo(409);
    }

    @Test
    void adminDataRow_keepsAnEncodedIdAsOnePathSegment() {
        // IdCodec ids are already percent-encoded: catapult-api decodes the segment once, IdCodec once more.
        respond(HttpMethod.GET, "/api/internal/admin/data/twitch-ccl/a~b%2520c", "{\"id\":\"a~b%20c\"}");

        assertThat(service.adminDataRow("twitch-ccl", "a~b%20c")).containsEntry("id", "a~b%20c");
    }

    @Test
    void wellKnown_mapsTheEnvelope_withoutTheBearer() {
        expect(HttpMethod.GET, "/api/internal/well-known-files?location=WELL_KNOWN&path=change-password")
                .andRespond(withSuccess("{\"status\":302,\"contentType\":\"text/plain\",\"headers\":"
                        + "[{\"name\":\"Location\",\"value\":\"/x\"}],\"content\":\"\"}", MediaType.APPLICATION_JSON));

        var content = service.wellKnown(fr.enimaloc.catapult.common.dto.admin.WellKnownLocation.WELL_KNOWN, "change-password");

        assertThat(content).isEqualTo(new fr.enimaloc.catapult.service.WellKnownContent(200,
                new fr.enimaloc.catapult.common.dto.admin.WellKnownResponseDto(302, "text/plain",
                        java.util.List.of(new fr.enimaloc.catapult.common.dto.admin.WellKnownHeader("Location", "/x")), "")));
    }

    @Test
    void adminWellKnownSchema_readsTheSchemaText() {
        respond(HttpMethod.GET, "/api/internal/admin/well-known-files/schema?path=gpc.json", "{\"type\":\"object\"}");

        assertThat(service.adminWellKnownSchema("gpc.json")).isEqualTo("{\"type\":\"object\"}");
    }

    @Test
    void metaTags_areReadWithoutTheBearerEvenWithASessionJwt_andNullWhenCatapultApiFails() {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        var session = new org.springframework.mock.web.MockHttpSession();
        session.setAttribute(ApiClient.SESSION_JWT_KEY, "expired.jwt.token");
        request.setSession(session);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));
        try {
            expect(HttpMethod.GET, "/api/internal/meta-tags")
                    .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist("Authorization"))
                    .andRespond(withSuccess("[{\"id\":1,\"attribute\":\"PROPERTY\",\"key\":\"og:image\",\"content\":\"https://x/y.png\","
                            + "\"updatedAt\":\"2026-10-19T10:00:00Z\"}]", MediaType.APPLICATION_JSON));
            expect(HttpMethod.GET, "/api/internal/meta-tags").andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            assertThat(service.metaTags()).containsExactly(new fr.enimaloc.catapult.common.dto.admin.MetaTagDto(1,
                    fr.enimaloc.catapult.common.dto.admin.MetaTagAttribute.PROPERTY, "og:image", "https://x/y.png",
                    java.time.Instant.parse("2026-10-19T10:00:00Z")));
            assertThat(service.metaTags()).isNull();
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void adminMetaTags_areWrittenWithTheirStatus() {
        var request = new fr.enimaloc.catapult.common.dto.admin.MetaTagRequest(
                fr.enimaloc.catapult.common.dto.admin.MetaTagAttribute.NAME, "theme-color", "#000");
        String json = "{\"attribute\":\"NAME\",\"key\":\"theme-color\",\"content\":\"#000\"}";
        expect(HttpMethod.POST, "/api/internal/admin/meta-tags").andExpect(content().json(json)).andRespond(withStatus(HttpStatus.CREATED));
        expect(HttpMethod.PUT, "/api/internal/admin/meta-tags/3").andExpect(content().json(json)).andRespond(withStatus(HttpStatus.CONFLICT));
        expect(HttpMethod.DELETE, "/api/internal/admin/meta-tags/3").andRespond(withNoContent());

        assertThat(service.adminCreateMetaTag(request)).isEqualTo(201);
        assertThat(service.adminUpdateMetaTag(3, request)).isEqualTo(409);
        assertThat(service.adminDeleteMetaTag(3)).isEqualTo(204);
    }

    @Test
    void socialLinks_areReadWithoutTheBearer_andNullWhenCatapultApiFails() {
        expect(HttpMethod.GET, "/api/internal/social-links")
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist("Authorization"))
                .andRespond(withSuccess("[{\"id\":1,\"platform\":\"GITHUB\",\"label\":null,"
                        + "\"url\":\"https://github.com/x\",\"visible\":true,\"position\":0}]", MediaType.APPLICATION_JSON));
        expect(HttpMethod.GET, "/api/internal/social-links").andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThat(service.socialLinks()).containsExactly(new fr.enimaloc.catapult.common.dto.admin.SocialLinkDto(1,
                fr.enimaloc.catapult.common.dto.admin.SocialPlatform.GITHUB, null, "https://github.com/x", true, 0));
        assertThat(service.socialLinks()).isNull();
    }

    @Test
    void adminSocialLinks_areReadAndWrittenWithTheirStatus() {
        var request = new fr.enimaloc.catapult.common.dto.admin.SocialLinkRequest(
                fr.enimaloc.catapult.common.dto.admin.SocialPlatform.X, "Us", "https://x.com/a", true);
        String json = "{\"platform\":\"X\",\"label\":\"Us\",\"url\":\"https://x.com/a\",\"visible\":true}";
        expect(HttpMethod.GET, "/api/internal/admin/social-links").andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        expect(HttpMethod.GET, "/api/internal/admin/social-links").andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        expect(HttpMethod.POST, "/api/internal/admin/social-links").andExpect(content().json(json)).andRespond(withStatus(HttpStatus.CREATED));
        expect(HttpMethod.PUT, "/api/internal/admin/social-links/3").andExpect(content().json(json)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        expect(HttpMethod.DELETE, "/api/internal/admin/social-links/3").andRespond(withNoContent());
        expect(HttpMethod.PUT, "/api/internal/admin/social-links/order").andExpect(content().json("{\"ids\":[2,1]}"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(service.adminSocialLinks()).isEmpty();
        assertThat(service.adminSocialLinks()).isNull();
        assertThat(service.adminCreateSocialLink(request)).isEqualTo(201);
        assertThat(service.adminUpdateSocialLink(3, request)).isEqualTo(404);
        assertThat(service.adminDeleteSocialLink(3)).isEqualTo(204);
        assertThat(service.adminOrderSocialLinks(java.util.List.of(2L, 1L))).isEqualTo(200);
    }

    @Test
    void wellKnown_relaysA404() {
        expect(HttpMethod.GET, "/api/internal/well-known-files?location=ROOT&path=nope.txt").andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(service.wellKnown(fr.enimaloc.catapult.common.dto.admin.WellKnownLocation.ROOT, "nope.txt").status())
                .isEqualTo(404);
    }

    @Test
    void adminWellKnown_writesAndReads() {
        var request = new fr.enimaloc.catapult.common.dto.admin.WellKnownFileRequest(
                fr.enimaloc.catapult.common.dto.admin.WellKnownLocation.ROOT, "riot.txt", 200, java.util.List.of(), "text/plain", "code");
        String json = "{\"location\":\"ROOT\",\"path\":\"riot.txt\",\"status\":200,\"headers\":[],\"contentType\":\"text/plain\",\"content\":\"code\"}";
        expect(HttpMethod.POST, "/api/internal/admin/well-known-files").andExpect(content().json(json))
                .andRespond(withStatus(HttpStatus.CREATED));
        expect(HttpMethod.PUT, "/api/internal/admin/well-known-files/3").andExpect(content().json(json)).andRespond(withSuccess());
        expect(HttpMethod.DELETE, "/api/internal/admin/well-known-files/3").andRespond(withNoContent());
        respond(HttpMethod.GET, "/api/internal/admin/well-known-files", "[{\"id\":3,\"location\":\"ROOT\",\"path\":\"riot.txt\","
                + "\"status\":200,\"contentType\":\"text/plain\",\"size\":4,\"updatedAt\":\"2026-10-16T00:00:00Z\"}]");
        respond(HttpMethod.GET, "/api/internal/admin/well-known-files/3", "{\"id\":3,\"location\":\"ROOT\",\"path\":\"riot.txt\","
                + "\"status\":200,\"headers\":[],\"contentType\":\"text/plain\",\"content\":\"code\",\"updatedAt\":\"2026-10-16T00:00:00Z\"}");
        respond(HttpMethod.GET, "/api/internal/admin/well-known-files/iana", "{\"entries\":[{\"suffix\":\"security.txt\","
                + "\"reference\":\"RFC 9116\",\"status\":\"permanent\",\"changeController\":\"IETF\"}],\"source\":\"LIVE\"}");

        assertThat(service.adminCreateWellKnownFile(request)).isEqualTo(201);
        assertThat(service.adminUpdateWellKnownFile(3, request)).isEqualTo(200);
        assertThat(service.adminDeleteWellKnownFile(3)).isEqualTo(204);
        assertThat(service.adminWellKnownFiles()).extracting("path").containsExactly("riot.txt");
        assertThat(service.adminWellKnownFile(3).content()).isEqualTo("code");
        assertThat(service.adminIanaRegistry().entries()).hasSize(1);
    }

    @Test
    void wellKnown_sendsNoAuthorizationEvenWithASessionJwt() {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        var session = new org.springframework.mock.web.MockHttpSession();
        session.setAttribute(ApiClient.SESSION_JWT_KEY, "expired.jwt.token");
        request.setSession(session);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));
        try {
            expect(HttpMethod.GET, "/api/internal/well-known-files?location=WELL_KNOWN&path=a.txt")
                    .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                            .headerDoesNotExist("Authorization"))
                    .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                            .headerDoesNotExist("X-Catapult-Anonymous"))
                    .andRespond(withSuccess("{\"status\":200,\"contentType\":\"text/plain\",\"headers\":[],\"content\":\"x\"}", MediaType.APPLICATION_JSON));
            service.wellKnown(fr.enimaloc.catapult.common.dto.admin.WellKnownLocation.WELL_KNOWN, "a.txt");
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void premiumStatus_readsTheMembersStatus() {
        respond(HttpMethod.GET, OWN + "/premium", "{\"premium\":true,\"until\":\"2026-12-31\",\"customBindingCount\":7,"
                + "\"customBindingLimit\":null,\"offer\":{\"freeIntervalSeconds\":60,\"premiumIntervalSeconds\":30,"
                + "\"degradedFreeIntervalSeconds\":90,\"degradedPremiumIntervalSeconds\":60,\"freeCustomBindingLimit\":5}}");

        var status = service.premiumStatus();

        assertThat(status.premium()).isTrue();
        assertThat(status.until()).isEqualTo(java.time.LocalDate.of(2026, 12, 31));
        assertThat(status.customBindingLimit()).isNull();
        assertThat(status.offer().degradedFreeIntervalSeconds()).isEqualTo(90);
    }

    // --- notifications and broadcasts ---------------------------------------------------------

    private static final String NOTIF = "{\"id\":\"00000000-0000-0000-0000-000000000009\",\"title\":\"t\",\"bodyHtml\":\"<p>b</p>\","
            + "\"severity\":\"INFO\",\"ctaUrl\":null,\"ctaLabel\":null,\"expiresAt\":null,"
            + "\"createdAt\":\"2026-10-18T10:00:00Z\",\"read\":false}";
    private static final UUID NOTIF_ID = UUID.fromString("00000000-0000-0000-0000-000000000009");
    private static final UUID GROUP_ID = UUID.fromString("00000000-0000-0000-0000-000000000042");

    @Test
    void notificationSnapshot_readsTheSnapshot() {
        respond(HttpMethod.GET, OWN + "/notifications/snapshot", "{\"items\":[" + NOTIF + "],\"unreadCount\":4}");

        var snapshot = service.notificationSnapshot();

        assertThat(snapshot.unreadCount()).isEqualTo(4);
        assertThat(snapshot.items()).extracting("id").containsExactly(NOTIF_ID);
    }

    @Test
    void notifications_mapsASpringPage() {
        // No sort parameter: catapult-api's repository already orders newest first and would reject
        // a Pageable sort on a property NotificationRecipient does not have.
        respond(HttpMethod.GET, OWN + "/notifications?page=2&size=20", "{\"content\":[" + NOTIF + "],"
                + "\"number\":2,\"totalPages\":3,\"totalElements\":41,\"size\":20,\"pageable\":{\"pageNumber\":2,\"paged\":true},"
                + "\"first\":false,\"last\":true}");

        var page = service.notifications(2);

        assertThat(page.number()).isEqualTo(2);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.totalElements()).isEqualTo(41);
        assertThat(page.content()).hasSize(1);
    }

    @Test
    void markNotificationRead_andReadAll_returnTheStatus() {
        expect(HttpMethod.POST, OWN + "/notifications/" + NOTIF_ID + "/read").andRespond(withNoContent());
        expect(HttpMethod.POST, OWN + "/notifications/read-all").andRespond(withNoContent());

        assertThat(service.markNotificationRead(NOTIF_ID)).isEqualTo(204);
        assertThat(service.markAllNotificationsRead()).isEqualTo(204);
    }

    @Test
    void adminNotifications_readsAPageOfAdminDtos() {
        respond(HttpMethod.GET, "/api/internal/admin/notifications?page=0&size=20", "{\"content\":[{\"id\":\"" + NOTIF_ID
                + "\",\"title\":\"t\",\"body\":\"b\",\"bodyHtml\":\"<p>b</p>\",\"severity\":\"WARNING\",\"audience\":\"TARGETED\","
                + "\"targetUserId\":\"" + NOTIF_ID + "\",\"targetLogin\":\"alice\",\"recipientCount\":1,"
                + "\"createdAt\":\"2026-10-18T10:00:00Z\"}],\"number\":0,\"totalPages\":1,\"totalElements\":1}");

        var page = service.adminNotifications(0);

        assertThat(page.content()).extracting("body").containsExactly("b");
        assertThat(page.content().get(0).audience()).isEqualTo("TARGETED");
        assertThat(page.content().get(0).targetLogin()).isEqualTo("alice");
        assertThat(page.content().get(0).recipientCount()).isEqualTo(1);
    }

    @Test
    void adminCreateNotification_postsTheBody() {
        var body = new fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody("t", "b",
                fr.enimaloc.catapult.common.dto.notification.Severity.INFO, null, null, null, null);
        expect(HttpMethod.POST, "/api/internal/admin/notifications").andExpect(content().json("{\"title\":\"t\",\"body\":\"b\",\"severity\":\"INFO\"}"))
                .andRespond(withStatus(HttpStatus.CREATED));

        assertThat(service.adminCreateNotification(body)).isEqualTo(201);
    }

    @Test
    void adminSendNotification_readsHowManyWereTold_andPassesTheExperimentIds() {
        UUID experiment = UUID.randomUUID();
        UUID variant = UUID.randomUUID();
        var body = new fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody("t", "b",
                fr.enimaloc.catapult.common.dto.notification.Severity.INFO, null, null, null, null, "EXPERIMENT", experiment, variant);
        expect(HttpMethod.POST, "/api/internal/admin/notifications")
                .andExpect(content().json("{\"audience\":\"EXPERIMENT\",\"experimentId\":\"" + experiment + "\",\"variantId\":\"" + variant + "\"}"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{\"sent\":7}"));

        var result = service.adminSendNotification(body);

        assertThat(result.status()).isEqualTo(201);
        assertThat(result.body()).isEqualTo(7);
    }

    @Test
    void adminSendNotification_ofASingleNotification_hasNoCount() {
        var body = new fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody("t", "b",
                fr.enimaloc.catapult.common.dto.notification.Severity.INFO, null, null, null, null);
        expect(HttpMethod.POST, "/api/internal/admin/notifications").andRespond(withStatus(HttpStatus.CREATED)
                .contentType(MediaType.APPLICATION_JSON).body("{\"id\":\"" + NOTIF_ID + "\",\"title\":\"t\"}"));

        var result = service.adminSendNotification(body);

        assertThat(result.status()).isEqualTo(201);
        assertThat(result.body()).isNull();
    }

    @Test
    void adminNotificationAudienceCount_postsTheIds_andIsNullOnFailure() {
        UUID experiment = UUID.randomUUID();
        UUID variant = UUID.randomUUID();
        expect(HttpMethod.POST, "/api/internal/admin/notifications/audience-count")
                .andExpect(content().json("{\"audience\":\"EXPERIMENT\",\"experimentId\":\"" + experiment + "\",\"variantId\":\"" + variant + "\"}"))
                .andRespond(withSuccess("{\"count\":12}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/notifications/audience-count").andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(service.adminNotificationAudienceCount(experiment, variant)).isEqualTo(12L);
        assertThat(service.adminNotificationAudienceCount(experiment, null)).isNull();
    }

    @Test
    void adminDtddProposals_readsTheListOfTheStatus() {
        respond(HttpMethod.GET, "/api/internal/admin/dtdd-mapping-proposals?status=APPROVED", "[{\"id\":\"" + NOTIF_ID
                + "\",\"createdAt\":\"2026-10-18T10:00:00Z\",\"igdbId\":\"100\",\"proposedDtddId\":4521,"
                + "\"proposer\":{\"id\":\"" + NOTIF_ID + "\",\"twitchUsername\":\"alice\"},\"reason\":\"r\",\"status\":\"APPROVED\"}]");

        var proposals = service.adminDtddProposals("APPROVED");

        assertThat(proposals).hasSize(1);
        assertThat(proposals.getFirst().igdbId()).isEqualTo("100");
        assertThat(proposals.getFirst().proposedDtddId()).isEqualTo(4521L);
        assertThat(proposals.getFirst().proposer().twitchUsername()).isEqualTo("alice");
    }

    @Test
    void adminApproveDtddProposal_postsAndReturnsTheStatus() {
        expect(HttpMethod.POST, "/api/internal/admin/dtdd-mapping-proposals/" + NOTIF_ID + "/approve")
                .andRespond(withStatus(HttpStatus.CONFLICT));

        assertThat(service.adminApproveDtddProposal(NOTIF_ID)).isEqualTo(409);
    }

    @Test
    void adminRejectDtddProposal_sendsTheReasonOnlyWhenGiven() {
        expect(HttpMethod.POST, "/api/internal/admin/dtdd-mapping-proposals/" + NOTIF_ID + "/reject")
                .andExpect(content().json("{}", true)).andRespond(withNoContent());
        expect(HttpMethod.POST, "/api/internal/admin/dtdd-mapping-proposals/" + NOTIF_ID + "/reject")
                .andExpect(content().json("{}", true)).andRespond(withNoContent());
        expect(HttpMethod.POST, "/api/internal/admin/dtdd-mapping-proposals/" + NOTIF_ID + "/reject")
                .andExpect(content().json("{\"reason\":\"dup\"}", true)).andRespond(withNoContent());

        assertThat(service.adminRejectDtddProposal(NOTIF_ID, "")).isEqualTo(204);
        assertThat(service.adminRejectDtddProposal(NOTIF_ID, "  ")).isEqualTo(204);
        assertThat(service.adminRejectDtddProposal(NOTIF_ID, "dup")).isEqualTo(204);
    }

    @Test
    void adminGroups_readsTheList() {
        respond(HttpMethod.GET, "/api/internal/admin/groups", "[{\"id\":\"" + NOTIF_ID
                + "\",\"key\":\"beta\",\"name\":\"Beta\",\"description\":null,\"memberCount\":3}]");

        var groups = service.adminGroups();

        assertThat(groups).hasSize(1);
        assertThat(groups.getFirst().key()).isEqualTo("beta");
        assertThat(groups.getFirst().memberCount()).isEqualTo(3);
    }

    @Test
    void adminGroupActions_postTheirShapes_andReturnTheStatus() {
        expect(HttpMethod.POST, "/api/internal/admin/groups")
                .andExpect(content().json("{\"key\":\"beta\",\"name\":\"Beta\",\"description\":\"d\"}", true))
                .andRespond(withStatus(HttpStatus.CREATED));
        expect(HttpMethod.PATCH, "/api/internal/admin/groups/" + NOTIF_ID)
                .andExpect(content().json("{\"name\":\"N\",\"description\":\"D\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.POST, "/api/internal/admin/groups/" + NOTIF_ID + "/members")
                .andExpect(content().json("{\"twitchUsername\":\"alice\"}", true)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        expect(HttpMethod.DELETE, "/api/internal/admin/groups/" + NOTIF_ID).andRespond(withNoContent());

        assertThat(service.adminCreateGroup("beta", "Beta", "d")).isEqualTo(201);
        assertThat(service.adminRenameGroup(NOTIF_ID, "N", "D")).isEqualTo(204);
        assertThat(service.adminAddGroupMember(NOTIF_ID, "alice")).isEqualTo(404);
        assertThat(service.adminDeleteGroup(NOTIF_ID)).isEqualTo(204);
    }

    @Test
    void adminExperimentReads_hitTheirEndpoints() {
        respond(HttpMethod.GET, "/api/internal/admin/experiments", "[]");
        respond(HttpMethod.GET, "/api/internal/admin/flags", "[{\"key\":\"beta\",\"values\":[\"true\"]}]");
        respond(HttpMethod.GET, "/api/internal/admin/experiments/" + NOTIF_ID + "/settings",
                "{\"id\":\"" + NOTIF_ID + "\",\"key\":\"exp\"}");

        assertThat(service.adminExperiments()).isEmpty();
        assertThat(service.adminFlagKeys()).singleElement().satisfies(k -> {
            assertThat(k.key()).isEqualTo("beta");
            assertThat(k.values()).containsExactly("true");
        });
        assertThat(service.adminExperiment(NOTIF_ID).key()).isEqualTo("exp");
    }

    @Test
    void adminExperimentWrites_postTheirShapes_andReturnTheStatus() {
        expect(HttpMethod.POST, "/api/internal/admin/experiments/" + NOTIF_ID + "/activate").andRespond(withNoContent());
        expect(HttpMethod.PUT, "/api/internal/admin/experiments/" + NOTIF_ID + "/variants/weights")
                .andExpect(content().json("{\"" + GROUP_ID + "\":40}", true)).andRespond(withNoContent());
        expect(HttpMethod.POST, "/api/internal/admin/experiments/" + NOTIF_ID + "/rules")
                .andExpect(content().json("{\"ruleType\":\"RANDOM\",\"priority\":1,\"percentage\":50,"
                        + "\"attributeKey\":null,\"attributeOperator\":null,\"attributeValue\":null}", true))
                .andRespond(withStatus(HttpStatus.CONFLICT));
        expect(HttpMethod.DELETE, "/api/internal/admin/experiments/" + NOTIF_ID + "/rules/" + GROUP_ID)
                .andRespond(withNoContent());
        expect(HttpMethod.POST, "/api/internal/admin/experiments/" + NOTIF_ID + "/overrides")
                .andExpect(content().json("{\"overrideType\":\"USER\",\"action\":\"EXCLUDE\",\"priority\":2,"
                        + "\"twitchUsername\":\"alice\",\"attributeKey\":null,\"attributeOp\":null,"
                        + "\"attributeVal\":null,\"targetVariantId\":null}", true))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        expect(HttpMethod.DELETE, "/api/internal/admin/experiments/" + NOTIF_ID + "/overrides/" + GROUP_ID)
                .andRespond(withNoContent());
        expect(HttpMethod.PUT, "/api/internal/admin/experiments/" + NOTIF_ID + "/assignments/" + GROUP_ID + "/variant")
                .andExpect(content().json("{\"variantId\":\"" + NOTIF_ID + "\"}", true)).andRespond(withNoContent());

        assertThat(service.adminExperimentAction(NOTIF_ID, "activate")).isEqualTo(204);
        assertThat(service.adminExperimentWeights(NOTIF_ID, Map.of(GROUP_ID, 40))).isEqualTo(204);
        assertThat(service.adminAddExperimentRule(NOTIF_ID,
                new fr.enimaloc.catapult.common.dto.experiment.ExperimentRuleRequest("RANDOM", 1, 50, null, null, null)))
                .isEqualTo(409);
        assertThat(service.adminDeleteExperimentRule(NOTIF_ID, GROUP_ID)).isEqualTo(204);
        assertThat(service.adminAddExperimentOverride(NOTIF_ID,
                new fr.enimaloc.catapult.common.dto.experiment.ExperimentOverrideRequest("USER", "EXCLUDE", 2, "alice",
                        null, null, null, null))).isEqualTo(404);
        assertThat(service.adminDeleteExperimentOverride(NOTIF_ID, GROUP_ID)).isEqualTo(204);
        assertThat(service.adminMoveExperimentAssignment(NOTIF_ID, GROUP_ID, NOTIF_ID)).isEqualTo(204);
    }

    @Test
    void adminExperimentWeightsPreview_returnsTheRebalance_orNullWhenRefused() {
        expect(HttpMethod.POST, "/api/internal/admin/experiments/" + NOTIF_ID + "/variants/weights/preview")
                .andExpect(content().json("{\"" + GROUP_ID + "\":40}", true))
                .andRespond(withSuccess("{\"moves\":[]}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/experiments/" + NOTIF_ID + "/variants/weights/preview")
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(service.adminExperimentWeightsPreview(NOTIF_ID, Map.of(GROUP_ID, 40))).isNotNull();
        assertThat(service.adminExperimentWeightsPreview(NOTIF_ID, Map.of())).isNull();
    }

    @Test
    void adminExperimentAssignments_passTheFilters_andDefaultNullOnesToEmpty() {
        respond(HttpMethod.GET, "/api/internal/admin/experiments/" + NOTIF_ID + "/assignments?variant=" + GROUP_ID + "&q=ali&page=2",
                "{\"counts\":{\"" + GROUP_ID + "\":7}}");
        respond(HttpMethod.GET, "/api/internal/admin/experiments/" + NOTIF_ID + "/assignments?variant=&q=&page=0", "{\"counts\":{}}");

        assertThat(service.adminExperimentAssignments(NOTIF_ID, GROUP_ID, "ali", 2).counts()).containsEntry(GROUP_ID, 7L);
        assertThat(service.adminExperimentAssignments(NOTIF_ID, null, null, 0).counts()).isEmpty();
    }

    @Test
    void adminWhitelist_readsThePage() {
        respond(HttpMethod.GET, "/api/internal/admin/whitelist", "{\"entries\":[{\"twitchId\":\"123\"}],\"resolvedUsernames\":{\"123\":\"alice\"},"
                + "\"whitelistEnabled\":true,\"inviteEnabled\":true,\"globalMaxMembers\":null,\"defaultMaxUses\":3,"
                + "\"defaultCanReinvite\":false,\"globalCapReached\":false,\"invites\":[{\"id\":\"" + NOTIF_ID
                + "\",\"ownerId\":\"" + GROUP_ID + "\",\"ownerUsername\":\"bob\",\"code\":\"ABC234\",\"maxUses\":null,"
                + "\"useCount\":2,\"canReinvite\":null,\"createdAt\":\"2026-10-01T10:00:00Z\",\"redemptions\":[]}]}");

        var page = service.adminWhitelist();

        assertThat(page.entries()).extracting("twitchId").containsExactly("123");
        assertThat(page.resolvedUsernames()).containsEntry("123", "alice");
        assertThat(page.globalMaxMembers()).isNull();
        assertThat(page.defaultMaxUses()).isEqualTo(3);
        assertThat(page.invites().getFirst().ownerUsername()).isEqualTo("bob");
        assertThat(page.invites().getFirst().maxUses()).isNull();
        assertThat(page.invites().getFirst().useCount()).isEqualTo(2);
    }

    @Test
    void whitelistActions_postTheirShapes_andReturnTheStatus() {
        expect(HttpMethod.POST, "/api/internal/admin/whitelist/toggle").andRespond(withNoContent());
        expect(HttpMethod.POST, "/api/internal/admin/whitelist/entries")
                .andExpect(content().json("{\"twitchId\":\"123\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/whitelist/entries/123").andRespond(withStatus(HttpStatus.NOT_FOUND));
        expect(HttpMethod.POST, "/api/internal/admin/whitelist/invite/toggle").andRespond(withNoContent());

        assertThat(service.adminToggleWhitelist()).isEqualTo(204);
        assertThat(service.adminAddWhitelist("123")).isEqualTo(204);
        assertThat(service.adminDeleteWhitelist("123")).isEqualTo(404);
        assertThat(service.adminToggleInvites()).isEqualTo(204);
    }

    @Test
    void deleteWhitelist_encodesALegacyId() {
        expect(HttpMethod.DELETE, "/api/internal/admin/whitelist/entries/old%20user%2F1").andRespond(withNoContent());

        assertThat(service.adminDeleteWhitelist("old user/1")).isEqualTo(204);
    }

    @Test
    void settings_sendNullsForEmptyNumbers() {
        expect(HttpMethod.PUT, "/api/internal/admin/whitelist/invite/settings")
                .andExpect(content().json("{\"globalMaxMembers\":null,\"defaultMaxUses\":3,\"defaultCanReinvite\":false}", true))
                .andRespond(withNoContent());

        assertThat(service.adminSaveInviteSettings(null, 3, false)).isEqualTo(204);
    }

    @Test
    void quota_sendsNullsForTheDefault() {
        expect(HttpMethod.PUT, "/api/internal/admin/whitelist/invite/" + NOTIF_ID + "/quota")
                .andExpect(content().json("{\"maxUses\":null,\"canReinvite\":true}", true)).andRespond(withNoContent());

        assertThat(service.adminSaveInviteQuota(NOTIF_ID, null, true)).isEqualTo(204);
    }

    @Test
    void adminMember_andTargeting_readTheirEndpoints() {
        respond(HttpMethod.GET, "/api/internal/admin/members/" + NOTIF_ID, "{\"id\":\"" + NOTIF_ID + "\",\"twitchUsername\":\"alice\"}");
        respond(HttpMethod.GET, "/api/internal/admin/members/" + NOTIF_ID + "/targeting",
                "{\"flags\":[{\"key\":\"beta\",\"value\":null},{\"key\":\"tier\",\"value\":\"2\"}],\"groupKeys\":[\"staff\"]}");

        assertThat(service.adminMember(NOTIF_ID).twitchUsername()).isEqualTo("alice");
        var targeting = service.adminMemberTargeting(NOTIF_ID);
        assertThat(targeting.flags()).containsExactly(new MemberTargetingDto.Flag("beta", null), new MemberTargetingDto.Flag("tier", "2"));
        assertThat(targeting.groupKeys()).containsExactly("staff");
    }

    @Test
    void adminMemberTargetingActions_postTheirShapes_andReturnTheStatus() {
        expect(HttpMethod.POST, "/api/internal/admin/members/" + NOTIF_ID + "/flags")
                .andExpect(content().json("{\"key\":\"tier\",\"value\":\"2\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/members/" + NOTIF_ID + "/flags/tier").andRespond(withNoContent());
        expect(HttpMethod.POST, "/api/internal/admin/members/" + NOTIF_ID + "/groups")
                .andExpect(content().json("{\"groupKey\":\"staff\"}", true)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        expect(HttpMethod.DELETE, "/api/internal/admin/members/" + NOTIF_ID + "/groups/" + GROUP_ID).andRespond(withNoContent());

        assertThat(service.adminSetMemberFlag(NOTIF_ID, "tier", "2")).isEqualTo(204);
        assertThat(service.adminDeleteMemberFlag(NOTIF_ID, "tier")).isEqualTo(204);
        assertThat(service.adminAddMemberToGroup(NOTIF_ID, "staff")).isEqualTo(404);
        assertThat(service.adminRemoveMemberFromGroup(NOTIF_ID, GROUP_ID)).isEqualTo(204);
    }

    @Test
    void deleteFlag_encodesTheKey() {
        expect(HttpMethod.DELETE, "/api/internal/admin/members/" + NOTIF_ID + "/flags/a%2Fb%20%25%C3%A9").andRespond(withNoContent());

        assertThat(service.adminDeleteMemberFlag(NOTIF_ID, "a/b %é")).isEqualTo(204);
    }

    @Test
    void adminSetMemberFlag_withoutAValue_sendsANullOne() {
        expect(HttpMethod.POST, "/api/internal/admin/members/" + NOTIF_ID + "/flags")
                .andExpect(content().json("{\"key\":\"beta\",\"value\":null}", true)).andRespond(withNoContent());

        assertThat(service.adminSetMemberFlag(NOTIF_ID, "beta", null)).isEqualTo(204);
    }

    @Test
    void adminDeleteNotification_returnsTheStatus() {
        expect(HttpMethod.DELETE, "/api/internal/admin/notifications/" + NOTIF_ID).andRespond(withNoContent());

        assertThat(service.adminDeleteNotification(NOTIF_ID)).isEqualTo(204);
    }

    @Test
    void adminImpersonate_postsTheUsername_andReadsTheToken_keepingARefusalsStatus() {
        expect(HttpMethod.POST, "/api/internal/admin/impersonations")
                .andExpect(content().json("{\"username\":\"alice\"}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{\"token\":\"target-token\"}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/impersonations").andRespond(withStatus(HttpStatus.FORBIDDEN));
        expect(HttpMethod.POST, "/api/internal/admin/impersonations").andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(service.adminImpersonate("alice")).isEqualTo(new ApiClient.Result<>(200, "target-token"));
        assertThat(service.adminImpersonate("alice")).isEqualTo(new ApiClient.Result<>(403, null));
        assertThat(service.adminImpersonate("ghost")).isEqualTo(new ApiClient.Result<>(404, null));
    }

    @Test
    void adminImpersonate_isBadGateway_withoutAToken() {
        expect(HttpMethod.POST, "/api/internal/admin/impersonations").andRespond(withSuccess("{\"token\":\" \"}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/impersonations").andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(service.adminImpersonate("alice")).isEqualTo(new ApiClient.Result<>(502, null));
        assertThat(service.adminImpersonate("alice")).isEqualTo(new ApiClient.Result<>(502, null));
    }

    @Test
    void adminImpersonate_unreachable_is502() {
        expect(HttpMethod.POST, "/api/internal/admin/impersonations").andRespond(request -> {
            throw new java.io.IOException("connection refused");
        });

        assertThat(service.adminImpersonate("alice")).isEqualTo(new ApiClient.Result<>(502, null));
    }

    @Test
    void adminPreviewNotification_returnsTheBodyHtml() {
        expect(HttpMethod.POST, "/api/internal/admin/notifications/preview").andExpect(content().json("{\"body\":\"**a**\"}"))
                .andRespond(withSuccess("{\"bodyHtml\":\"<p><strong>a</strong></p>\"}", MediaType.APPLICATION_JSON));

        assertThat(service.adminPreviewNotification("**a**"))
                .isEqualTo(new ApiClient.Result<>(200, "<p><strong>a</strong></p>"));
    }

    @Test
    void adminPreviewNotification_keepsTheRefusalsStatus() {
        expect(HttpMethod.POST, "/api/internal/admin/notifications/preview").andRespond(withStatus(HttpStatus.BAD_REQUEST));
        expect(HttpMethod.POST, "/api/internal/admin/notifications/preview").andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(service.adminPreviewNotification("")).isEqualTo(new ApiClient.Result<>(400, null));
        assertThat(service.adminPreviewNotification("x")).isEqualTo(new ApiClient.Result<>(404, null));
    }

    @Test
    void adminPreviewNotification_isBadGatewayWithoutHtml() {
        expect(HttpMethod.POST, "/api/internal/admin/notifications/preview").andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(service.adminPreviewNotification("x")).isEqualTo(new ApiClient.Result<>(502, null));
    }

    @Test
    void adminBroadcast_sendsTheNameDiscriminator_andRelaysA429() {
        expect(HttpMethod.POST, "/api/internal/admin/broadcasts")
                .andExpect(content().json("{\"name\":\"alert.info\",\"title\":\"t\",\"body\":\"b\",\"ttlSeconds\":0}"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThat(service.adminBroadcast(new fr.enimaloc.catapult.common.dto.notification.BroadcastRequestDto.AlertInfo("t", "b", 0)))
                .isEqualTo(429);
    }

    @Test
    void adminApiKeys_readEachProvidersPage() {
        respond(HttpMethod.GET, "/api/internal/admin/steam-keys", "{\"keys\":[{\"id\":\"k1\",\"masked\":\"abcd…wxyz\",\"owner\":null,"
                + "\"blocked\":true,\"blockedForSeconds\":30}],\"steamEnabled\":true}");
        respond(HttpMethod.GET, "/api/internal/admin/dtdd-keys", "{\"keys\":[],\"dtddEnabled\":false}");

        var steam = service.adminApiKeys(fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.STEAM);
        var dtdd = service.adminApiKeys(fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.DTDD);

        assertThat(steam.enabled()).isTrue();
        assertThat(steam.keys()).singleElement().satisfies(k -> {
            assertThat(k.id()).isEqualTo("k1");
            assertThat(k.masked()).isEqualTo("abcd…wxyz");
            assertThat(k.owner()).isNull();
            assertThat(k.blocked()).isTrue();
            assertThat(k.blockedForSeconds()).isEqualTo(30);
        });
        assertThat(dtdd.enabled()).isFalse();
        assertThat(dtdd.keys()).isEmpty();
    }

    @Test
    void apiKeyActions_postTheirShapes_andReturnTheStatus() {
        expect(HttpMethod.POST, "/api/internal/admin/steam-keys")
                .andExpect(content().json("{\"apiKey\":\"abc\"}", true)).andRespond(withStatus(HttpStatus.BAD_REQUEST));
        expect(HttpMethod.DELETE, "/api/internal/admin/dtdd-keys/id%2F1%20%C3%A9").andRespond(withNoContent());
        expect(HttpMethod.POST, "/api/internal/admin/dtdd-keys/refresh").andRespond(withNoContent());

        var steam = fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.STEAM;
        var dtdd = fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.DTDD;
        assertThat(service.adminAddApiKey(steam, "abc")).isEqualTo(400);
        assertThat(service.adminDeleteApiKey(dtdd, "id/1 é")).isEqualTo(204);
        assertThat(service.adminRefreshApiKeys(dtdd)).isEqualTo(204);
    }

    @Test
    void bungieCredentials_readSetAndRemove() {
        respond(HttpMethod.GET, "/api/internal/admin/bungie-credentials",
                "{\"configured\":true,\"clientId\":\"12345\",\"apiKeyMasked\":\"abcd…wxyz\",\"updatedAt\":null}");
        expect(HttpMethod.PUT, "/api/internal/admin/bungie-credentials")
                .andExpect(content().json("{\"clientId\":\"12345\",\"clientSecret\":\"s\",\"apiKey\":\"\"}", true))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));
        expect(HttpMethod.DELETE, "/api/internal/admin/bungie-credentials").andRespond(withNoContent());

        var page = service.adminBungieCredentials();
        assertThat(page.configured()).isTrue();
        assertThat(page.clientId()).isEqualTo("12345");
        assertThat(page.apiKeyMasked()).isEqualTo("abcd…wxyz");
        assertThat(service.adminSaveBungieCredentials("12345", "s", "")).isEqualTo(400);
        assertThat(service.adminDeleteBungieCredentials()).isEqualTo(204);
    }

    @Test
    void osuCredentials_readSetAndRemove() {
        respond(HttpMethod.GET, "/api/internal/admin/osu-credentials",
                "{\"configured\":true,\"clientId\":\"12345\",\"updatedAt\":null}");
        expect(HttpMethod.PUT, "/api/internal/admin/osu-credentials")
                .andExpect(content().json("{\"clientId\":\"12345\",\"clientSecret\":\"s\"}", true))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));
        expect(HttpMethod.DELETE, "/api/internal/admin/osu-credentials").andRespond(withNoContent());

        var page = service.adminOsuCredentials();
        assertThat(page.configured()).isTrue();
        assertThat(page.clientId()).isEqualTo("12345");
        assertThat(service.adminSaveOsuCredentials("12345", "s")).isEqualTo(400);
        assertThat(service.adminDeleteOsuCredentials()).isEqualTo(204);
    }

    @Test
    void apiKeyActions_reachEachProvidersRoute() {
        expect(HttpMethod.POST, "/api/internal/admin/dtdd-keys")
                .andExpect(content().json("{\"apiKey\":\"k\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/steam-keys/k1").andRespond(withNoContent());
        expectPost("/api/internal/admin/steam-keys/refresh");

        assertThat(service.adminAddApiKey(fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.DTDD, "k")).isEqualTo(204);
        assertThat(service.adminDeleteApiKey(fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.STEAM, "k1")).isEqualTo(204);
        assertThat(service.adminRefreshApiKeys(fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.STEAM)).isEqualTo(204);
    }

    @Test
    void supercellKeys_areReadAndManagedThroughTheirGamesRoutes() {
        var provider = fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.CLASHROYALE;
        respond(HttpMethod.GET, "/api/internal/admin/supercell-keys/clash-royale/keys",
                "{\"keys\":[],\"supercellEnabled\":true}");
        expect(HttpMethod.POST, "/api/internal/admin/supercell-keys/clash-royale/keys")
                .andExpect(content().json("{\"apiKey\":\"k\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/supercell-keys/clash-royale/keys/k1").andRespond(withNoContent());
        expectPost("/api/internal/admin/supercell-keys/clash-royale/keys/refresh");

        assertThat(service.adminApiKeys(provider).enabled()).isTrue();
        assertThat(service.adminAddApiKey(provider, "k")).isEqualTo(204);
        assertThat(service.adminDeleteApiKey(provider, "k1")).isEqualTo(204);
        assertThat(service.adminRefreshApiKeys(provider)).isEqualTo(204);
    }

    @Test
    void supercellGame_isTheGameSegmentOfItsPool() {
        assertThat(RealApiService.supercellGame(fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.CLASHOFCLANS))
                .isEqualTo("clash-of-clans");
        assertThat(RealApiService.supercellGame(fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.BRAWLSTARS))
                .isEqualTo("brawl-stars");
    }

    @Test
    void itadKeys_areReadAndManagedThroughTheirRoutes() {
        var provider = fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.ITAD;
        respond(HttpMethod.GET, "/api/internal/admin/itad-keys", "{\"keys\":[],\"itadEnabled\":true}");
        expect(HttpMethod.POST, "/api/internal/admin/itad-keys")
                .andExpect(content().json("{\"apiKey\":\"k\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/itad-keys/k1").andRespond(withNoContent());
        expectPost("/api/internal/admin/itad-keys/refresh");

        assertThat(service.adminApiKeys(provider).enabled()).isTrue();
        assertThat(service.adminAddApiKey(provider, "k")).isEqualTo(204);
        assertThat(service.adminDeleteApiKey(provider, "k1")).isEqualTo(204);
        assertThat(service.adminRefreshApiKeys(provider)).isEqualTo(204);
    }

    @Test
    void openCriticKeys_areReadAndManagedThroughTheirRoutes() {
        var provider = fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.OPENCRITIC;
        respond(HttpMethod.GET, "/api/internal/admin/opencritic-keys", "{\"keys\":[],\"opencriticEnabled\":true}");
        expect(HttpMethod.POST, "/api/internal/admin/opencritic-keys")
                .andExpect(content().json("{\"apiKey\":\"k\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/opencritic-keys/k1").andRespond(withNoContent());
        expectPost("/api/internal/admin/opencritic-keys/refresh");

        assertThat(service.adminApiKeys(provider).enabled()).isTrue();
        assertThat(service.adminAddApiKey(provider, "k")).isEqualTo(204);
        assertThat(service.adminDeleteApiKey(provider, "k1")).isEqualTo(204);
        assertThat(service.adminRefreshApiKeys(provider)).isEqualTo(204);
    }

    @Test
    void retroAchievementsKeys_areReadAndManagedThroughTheirRoutes() {
        var provider = fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.RETROACHIEVEMENTS;
        respond(HttpMethod.GET, "/api/internal/admin/retroachievements-keys", "{\"keys\":[],\"retroachievementsEnabled\":true}");
        expect(HttpMethod.POST, "/api/internal/admin/retroachievements-keys")
                .andExpect(content().json("{\"apiKey\":\"k\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/retroachievements-keys/k1").andRespond(withNoContent());
        expectPost("/api/internal/admin/retroachievements-keys/refresh");

        assertThat(service.adminApiKeys(provider).enabled()).isTrue();
        assertThat(service.adminAddApiKey(provider, "k")).isEqualTo(204);
        assertThat(service.adminDeleteApiKey(provider, "k1")).isEqualTo(204);
        assertThat(service.adminRefreshApiKeys(provider)).isEqualTo(204);
    }

    @Test
    void steamGridDbKeys_areReadAndManagedThroughTheirRoutes() {
        var provider = fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.STEAMGRIDDB;
        respond(HttpMethod.GET, "/api/internal/admin/steamgriddb-keys", "{\"keys\":[],\"steamgriddbEnabled\":true}");
        expect(HttpMethod.POST, "/api/internal/admin/steamgriddb-keys")
                .andExpect(content().json("{\"apiKey\":\"k\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/steamgriddb-keys/k1").andRespond(withNoContent());
        expectPost("/api/internal/admin/steamgriddb-keys/refresh");

        assertThat(service.adminApiKeys(provider).enabled()).isTrue();
        assertThat(service.adminAddApiKey(provider, "k")).isEqualTo(204);
        assertThat(service.adminDeleteApiKey(provider, "k1")).isEqualTo(204);
        assertThat(service.adminRefreshApiKeys(provider)).isEqualTo(204);
    }

    @Test
    void adminExperimentAction_reachesEachActionsRoute_andNoneForAnUnknownOne() {
        for (String action : List.of("pause", "end", "assign", "reassign")) {
            expectPost("/api/internal/admin/experiments/" + NOTIF_ID + "/" + action);
        }

        for (String action : List.of("pause", "end", "assign", "reassign")) {
            assertThat(service.adminExperimentAction(NOTIF_ID, action)).as(action).isEqualTo(204);
        }
        assertThat(service.adminExperimentAction(NOTIF_ID, "explode")).isEqualTo(404);
    }

    @Test
    void adminMinecraftAccounts_readCatapultApisAccountDto() {
        respond(HttpMethod.GET, "/api/internal/admin/minecraft-accounts", "[{\"id\":\"00000000-0000-0000-0000-00000000000a\","
                + "\"displayName\":\"CatapultBot1\",\"minecraftUsername\":\"CatapultBot1\",\"fillOrder\":2,\"friendLimitReached\":true,"
                + "\"enabled\":false,\"linkCount\":7}]");

        assertThat(service.adminMinecraftAccounts()).singleElement().satisfies(a -> {
            assertThat(a.id()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-00000000000a"));
            assertThat(a.displayName()).isEqualTo("CatapultBot1");
            assertThat(a.minecraftUsername()).isEqualTo("CatapultBot1");
            assertThat(a.fillOrder()).isEqualTo(2);
            assertThat(a.linkCount()).isEqualTo(7);
            assertThat(a.enabled()).isFalse();
            assertThat(a.friendLimitReached()).isTrue();
        });
    }

    @Test
    void adminMinecraftAccounts_isNullWhenTheApiFails() {
        expect(HttpMethod.GET, "/api/internal/admin/minecraft-accounts").andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(service.adminMinecraftAccounts()).isNull();
    }

    @Test
    void minecraftAccountActions_sendTheirShapes_andReturnTheStatus() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        expect(HttpMethod.PATCH, "/api/internal/admin/minecraft-accounts/" + id)
                .andExpect(content().json("{\"friendLimitReached\":false}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.DELETE, "/api/internal/admin/minecraft-accounts/" + id)
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"linked\"}"));

        assertThat(service.adminPatchMinecraftAccount(id, Map.of("friendLimitReached", false))).isEqualTo(200);
        assertThat(service.adminDeleteMinecraftAccount(id)).isEqualTo(409);
    }

    @Test
    void adminBattleNetAccounts_readCatapultApisDto() {
        respond(HttpMethod.GET, "/api/internal/admin/battlenet-accounts", "[{\"id\":\"00000000-0000-0000-0000-00000000000a\","
                + "\"displayName\":\"Bot#1\",\"battleTag\":\"Bot#1\",\"authState\":\"CODE_REQUIRED\",\"sessionState\":\"STOPPED_CODE_REQUIRED\","
                + "\"fillOrder\":2,\"friendLimitReached\":true,\"enabled\":false,\"friendCount\":7,\"waitingForCode\":true}]");
        assertThat(service.adminBattleNetAccounts()).singleElement().satisfies(a -> {
            assertThat(a.displayName()).isEqualTo("Bot#1");
            assertThat(a.battleTag()).isEqualTo("Bot#1");
            assertThat(a.authState()).isEqualTo("CODE_REQUIRED");
            assertThat(a.sessionState()).isEqualTo("STOPPED_CODE_REQUIRED");
            assertThat(a.friendCount()).isEqualTo(7);
            assertThat(a.friendLimitReached()).isTrue();
            assertThat(a.waitingForCode()).isTrue();
        });
    }

    @Test
    void adminBattleNetAccounts_isNullWhenTheApiFails() {
        expect(HttpMethod.GET, "/api/internal/admin/battlenet-accounts").andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(service.adminBattleNetAccounts()).isNull();
    }

    @Test
    void battleNetAccountActions_sendTheirShapes_andReturnTheStatus() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        expect(HttpMethod.POST, "/api/internal/admin/battlenet-accounts")
                .andExpect(content().json("{\"email\":\"b@x.y\",\"password\":\"pw\"}",
                        org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON).body("{}"));
        expect(HttpMethod.POST, "/api/internal/admin/battlenet-accounts/" + id + "/code")
                .andExpect(content().json("{\"code\":\"123456\"}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withStatus(HttpStatus.ACCEPTED));
        expect(HttpMethod.POST, "/api/internal/admin/battlenet-accounts/" + id + "/reauth")
                .andRespond(withStatus(HttpStatus.CONFLICT));
        expect(HttpMethod.PATCH, "/api/internal/admin/battlenet-accounts/" + id)
                .andExpect(content().json("{\"friendLimitReached\":false}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.DELETE, "/api/internal/admin/battlenet-accounts/" + id).andRespond(withNoContent());

        assertThat(service.adminCreateBattleNetAccount("b@x.y", "pw")).isEqualTo(202);
        assertThat(service.adminSubmitBattleNetCode(id, "123456")).isEqualTo(202);
        assertThat(service.adminReauthBattleNetAccount(id)).isEqualTo(409);
        assertThat(service.adminPatchBattleNetAccount(id, Map.of("friendLimitReached", false))).isEqualTo(200);
        assertThat(service.adminDeleteBattleNetAccount(id)).isEqualTo(204);
    }

    @Test
    void adminAnkamaAccounts_readCatapultApisDto() {
        respond(HttpMethod.GET, "/api/internal/admin/ankama-accounts", "[{\"id\":\"00000000-0000-0000-0000-00000000000a\","
                + "\"displayTag\":\"Bot#1\",\"authState\":\"CODE_REQUIRED\",\"sessionState\":\"STOPPED\",\"fillOrder\":2,"
                + "\"friendLimitReached\":true,\"enabled\":false,\"friendCount\":7,\"shieldCodeDomain\":\"example.com\"}]");
        assertThat(service.adminAnkamaAccounts()).singleElement().satisfies(a -> {
            assertThat(a.displayTag()).isEqualTo("Bot#1");
            assertThat(a.shieldCodeDomain()).isEqualTo("example.com");
            assertThat(a.friendCount()).isEqualTo(7);
        });
    }

    @Test
    void adminAnkamaAccounts_isNullWhenTheApiFails() {
        expect(HttpMethod.GET, "/api/internal/admin/ankama-accounts").andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(service.adminAnkamaAccounts()).isNull();
    }

    @Test
    void adminEpicAccounts_readCatapultApisPoolAndCodeUrl() {
        respond(HttpMethod.GET, "/api/internal/admin/epic-accounts", "{\"accounts\":[{\"id\":\"00000000-0000-0000-0000-00000000000a\","
                + "\"displayName\":\"Bot\",\"authState\":\"REAUTH_REQUIRED\",\"sessionState\":\"DISABLED\",\"fillOrder\":2,"
                + "\"friendLimitReached\":true,\"enabled\":false,\"friendCount\":7,"
                + "\"refreshExpiresAt\":\"2027-01-15T00:00:00Z\",\"refreshExpiresSoon\":true}],\"codeUrl\":\"https://epic.example/code\"}");

        var pool = service.adminEpicAccounts();

        assertThat(pool.codeUrl()).isEqualTo("https://epic.example/code");
        assertThat(pool.accounts()).singleElement().satisfies(a -> {
            assertThat(a.displayName()).isEqualTo("Bot");
            assertThat(a.friendCount()).isEqualTo(7);
            assertThat(a.refreshExpiresAt()).isEqualTo(java.time.Instant.parse("2027-01-15T00:00:00Z"));
            assertThat(a.refreshExpiresSoon()).isTrue();
        });
    }

    @Test
    void adminEpicAccounts_isNullWhenTheApiFails() {
        expect(HttpMethod.GET, "/api/internal/admin/epic-accounts").andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(service.adminEpicAccounts()).isNull();
    }

    @Test
    void epicAccountActions_sendTheirShapes_keepTheAnswerAndTheApisMessage() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        expect(HttpMethod.POST, "/api/internal/admin/epic-accounts")
                .andExpect(content().json("{\"code\":\"abc\"}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{\"id\":\"" + id + "\",\"displayName\":\"Bot\",\"authState\":\"READY\",\"sessionState\":\"READY\","
                        + "\"fillOrder\":0,\"friendLimitReached\":false,\"enabled\":true,\"friendCount\":0,"
                        + "\"refreshExpiresAt\":\"2027-01-15T00:00:00Z\",\"refreshExpiresSoon\":false}",
                        MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/epic-accounts")
                .andExpect(content().json("{\"code\":\"abc\",\"accountId\":\"" + id + "\"}",
                        org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"this is not the same Epic account\"}"));
        expect(HttpMethod.PATCH, "/api/internal/admin/epic-accounts/" + id)
                .andExpect(content().json("{\"friendLimitReached\":false}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{\"id\":\"" + id + "\"}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.DELETE, "/api/internal/admin/epic-accounts/" + id).andRespond(withNoContent());

        var added = service.adminAddEpicAccount("abc", null);
        assertThat(added.status()).isEqualTo(200);
        assertThat(added.body().displayName()).isEqualTo("Bot");
        var refused = service.adminAddEpicAccount("abc", id);
        assertThat(refused.status()).isEqualTo(400);
        assertThat(refused.error()).isEqualTo("this is not the same Epic account");
        assertThat(service.adminPatchEpicAccount(id, Map.of("friendLimitReached", false)).status()).isEqualTo(200);
        assertThat(service.adminDeleteEpicAccount(id)).isEqualTo(204);
    }

    @Test
    void ankamaLogin_sendsItsShapes_keepsTheAnswerAndTheApisMessage() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        UUID login = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
        expect(HttpMethod.POST, "/api/internal/admin/ankama-accounts/login")
                .andExpect(content().json("{}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{\"loginId\":\"" + login + "\",\"authorizeUrl\":\"https://auth.ankama.com/x\"}",
                        MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/ankama-accounts/login")
                .andExpect(content().json("{\"accountId\":\"" + id + "\"}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        expect(HttpMethod.POST, "/api/internal/admin/ankama-accounts/login/" + login + "/complete")
                .andExpect(content().json("{\"redirectUrl\":\"http://127.0.0.1:9001/a?code=1\"}",
                        org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{\"id\":\"" + id + "\",\"displayTag\":\"Bot#1\",\"authState\":\"CODE_REQUIRED\","
                        + "\"sessionState\":\"DISABLED\",\"fillOrder\":0,\"friendLimitReached\":false,\"enabled\":true,"
                        + "\"friendCount\":0,\"shieldCodeDomain\":\"example.com\"}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/ankama-accounts/login/" + login + "/complete")
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"Ankama refused the login\"}"));

        var started = service.adminStartAnkamaLogin(null);
        assertThat(started.status()).isEqualTo(200);
        assertThat(started.body().loginId()).isEqualTo(login);
        assertThat(started.body().authorizeUrl()).isEqualTo("https://auth.ankama.com/x");
        assertThat(service.adminStartAnkamaLogin(id).status()).isEqualTo(404);
        var done = service.adminCompleteAnkamaLogin(login, "http://127.0.0.1:9001/a?code=1");
        assertThat(done.body().shieldCodeDomain()).isEqualTo("example.com");
        var refused = service.adminCompleteAnkamaLogin(login, "http://127.0.0.1:9001/a?code=1");
        assertThat(refused.status()).isEqualTo(400);
        assertThat(refused.body()).isNull();
        assertThat(refused.error()).isEqualTo("Ankama refused the login");
    }

    @Test
    void ankamaAccountActions_sendTheirShapes_andReturnTheStatus() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        expect(HttpMethod.POST, "/api/internal/admin/ankama-accounts/" + id + "/code")
                .andExpect(content().json("{\"code\":\"257146\"}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withStatus(HttpStatus.ACCEPTED));
        expect(HttpMethod.POST, "/api/internal/admin/ankama-accounts/" + id + "/code")
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"Wrong code\"}"));
        expect(HttpMethod.POST, "/api/internal/admin/ankama-accounts/" + id + "/code/resend")
                .andRespond(withStatus(HttpStatus.ACCEPTED));
        expect(HttpMethod.PATCH, "/api/internal/admin/ankama-accounts/" + id)
                .andExpect(content().json("{\"friendLimitReached\":false}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{\"id\":\"" + id + "\",\"displayTag\":\"Bot#1\",\"authState\":\"READY\","
                        + "\"sessionState\":\"READY\",\"fillOrder\":0,\"friendLimitReached\":false,\"enabled\":true,"
                        + "\"friendCount\":0}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.DELETE, "/api/internal/admin/ankama-accounts/" + id).andRespond(withNoContent());

        assertThat(service.adminSubmitAnkamaCode(id, "257146").status()).isEqualTo(202);
        var wrong = service.adminSubmitAnkamaCode(id, "1");
        assertThat(wrong.status()).isEqualTo(400);
        assertThat(wrong.error()).isEqualTo("Wrong code");
        assertThat(service.adminResendAnkamaCode(id)).isEqualTo(202);
        assertThat(service.adminPatchAnkamaAccount(id, Map.of("friendLimitReached", false)).status()).isEqualTo(200);
        assertThat(service.adminDeleteAnkamaAccount(id)).isEqualTo(204);
    }

    @Test
    void adminMinecraftDeviceCode_readsTheSnakeCaseAnswer_andKeepsARefusalsStatusAndProblem() {
        expect(HttpMethod.POST, "/api/internal/admin/minecraft-accounts/device-code").andRespond(withSuccess(
                "{\"device_code\":\"dc-1\",\"user_code\":\"ABCD-1234\",\"verification_uri\":\"https://www.microsoft.com/link\","
                        + "\"interval\":5,\"expires_in\":900}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/minecraft-accounts/device-code")
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"status\":502,\"code\":\"minecraft_device_code_refused\",\"upstream\":\"AADSTS70002\"}"));
        expect(HttpMethod.POST, "/api/internal/admin/minecraft-accounts/device-code").andRespond(withStatus(HttpStatus.NOT_FOUND));
        expect(HttpMethod.POST, "/api/internal/admin/minecraft-accounts/device-code").andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(service.adminMinecraftDeviceCode()).isEqualTo(new fr.enimaloc.catapult.service.ApiService.MinecraftDeviceCodeStart(200,
                new fr.enimaloc.catapult.common.dto.admin.MinecraftDeviceCodeDto("dc-1", "ABCD-1234", "https://www.microsoft.com/link", 5, 900), null));
        var refused = service.adminMinecraftDeviceCode();
        assertThat(refused.status()).isEqualTo(502);
        assertThat(refused.code()).isNull();
        assertThat(refused.error().code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.MINECRAFT_DEVICE_CODE_REFUSED);
        assertThat(refused.error().property("upstream", String.class)).isEqualTo("AADSTS70002");
        assertThat(service.adminMinecraftDeviceCode()).isEqualTo(new fr.enimaloc.catapult.service.ApiService.MinecraftDeviceCodeStart(404, null, null));
        // a 200 without a device code is no code at all
        assertThat(service.adminMinecraftDeviceCode().status()).isEqualTo(502);
    }

    @Test
    void createAndReauth_postTheDeviceCode_andKeepTheStatusAndBody() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        expect(HttpMethod.POST, "/api/internal/admin/minecraft-accounts")
                .andExpect(content().json("{\"deviceCode\":\"dc-1\"}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON).body("{\"status\":\"PENDING\"}"));
        expect(HttpMethod.POST, "/api/internal/admin/minecraft-accounts")
                .andExpect(content().json("{\"deviceCode\":\"dc-1\"}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{\"displayName\":\"CatapultBot1\",\"minecraftUsername\":\"CatapultBot1\"}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/minecraft-accounts/" + id + "/reauth")
                .andExpect(content().json("{\"deviceCode\":\"dc-2\"}", org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"chain failed\"}"));

        assertThat(service.adminCreateMinecraftAccount("dc-1").status()).isEqualTo(202);
        var created = service.adminCreateMinecraftAccount("dc-1");
        assertThat(created.status()).isEqualTo(200);
        assertThat(created.body()).containsEntry("minecraftUsername", "CatapultBot1");
        var failed = service.adminReauthMinecraftAccount(id, "dc-2");
        assertThat(failed.status()).isEqualTo(502);
        assertThat(failed.body()).containsEntry("message", "chain failed");
    }

    @Test
    void adminTws_readTheListAndOneDefinition_withTheIdAsAUriVariable() {
        respond(HttpMethod.GET, "/api/internal/admin/tws", "[{\"id\":\"gore\",\"label\":\"Gore\",\"description\":null,"
                + "\"enabled\":false,\"sortOrder\":7}]");
        respond(HttpMethod.GET, "/api/internal/admin/tws/a%2Fb%20%C3%A9", "{\"id\":\"a/b é\",\"label\":\"L\","
                + "\"description\":\"d\",\"enabled\":true,\"sortOrder\":0}");

        assertThat(service.adminTws()).singleElement().satisfies(d -> {
            assertThat(d.id()).isEqualTo("gore");
            assertThat(d.label()).isEqualTo("Gore");
            assertThat(d.description()).isNull();
            assertThat(d.enabled()).isFalse();
            assertThat(d.sortOrder()).isEqualTo(7);
        });
        assertThat(service.adminTw("a/b é").description()).isEqualTo("d");
    }

    @Test
    void adminBattleNetGameVariants_listCreateUpdateAndDelete() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
        String variant = "{\"id\":\"" + id + "\",\"fourcc\":\"WoW\",\"variantKey\":\"Forever\","
                + "\"sourceId\":\"WoW:Forever\",\"matchType\":\"PREFIX\",\"patterns\":[\"Forever - \"],"
                + "\"displayName\":\"World of Warcraft: Forever\",\"enabled\":true,\"updatedAt\":null,"
                + "\"updatedBy\":\"alice\"}";
        String body = "{\"fourcc\":\"WoW\",\"variantKey\":\"Forever\",\"matchType\":\"PREFIX\","
                + "\"patterns\":[\"Forever - \"],\"displayName\":\"World of Warcraft: Forever\",\"enabled\":true}";
        var request = new fr.enimaloc.catapult.common.dto.admin.BattleNetGameVariantRequest("WoW", "Forever", "PREFIX",
                java.util.List.of("Forever - "), "World of Warcraft: Forever", true);
        respond(HttpMethod.GET, "/api/internal/admin/battlenet-game-variants", "[" + variant + "]");
        expect(HttpMethod.POST, "/api/internal/admin/battlenet-game-variants")
                .andExpect(content().json(body, org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(variant));
        expect(HttpMethod.PUT, "/api/internal/admin/battlenet-game-variants/" + id)
                .andExpect(content().json(body, org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess(variant, MediaType.APPLICATION_JSON));
        expect(HttpMethod.DELETE, "/api/internal/admin/battlenet-game-variants/" + id).andRespond(withNoContent());

        assertThat(service.adminBattleNetGameVariants()).singleElement()
                .satisfies(v -> assertThat(v.patterns()).containsExactly("Forever - "));
        var created = service.adminCreateBattleNetGameVariant(request);
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().sourceId()).isEqualTo("WoW:Forever");
        assertThat(service.adminUpdateBattleNetGameVariant(id, request).status()).isEqualTo(200);
        assertThat(service.adminDeleteBattleNetGameVariant(id).status()).isEqualTo(204);
    }

    @Test
    void adminCreateTw_postsTheDefinition_andReturnsTheStatus() {
        expect(HttpMethod.POST, "/api/internal/admin/tws")
                .andExpect(content().json("{\"id\":\"gore\",\"label\":\"Gore\",\"sortOrder\":3}"))
                .andRespond(withStatus(HttpStatus.CREATED));

        assertThat(service.adminCreateTw("gore", "Gore", 3)).isEqualTo(201);
    }

    @Test
    void rebuild_mapsEachModeToItsRoute() {
        expectPost("/api/internal/admin/tws/rebuild");
        expectPost("/api/internal/admin/tws/rebuild/force");
        expect(HttpMethod.POST, "/api/internal/admin/tws/rebuild/force-pinned").andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(service.adminRebuildTws(fr.enimaloc.catapult.common.dto.admin.TwRebuild.NON_OVERRIDDEN)).isEqualTo(204);
        assertThat(service.adminRebuildTws(fr.enimaloc.catapult.common.dto.admin.TwRebuild.UNTOUCHED)).isEqualTo(204);
        assertThat(service.adminRebuildTws(fr.enimaloc.catapult.common.dto.admin.TwRebuild.FORCE_PINNED)).isEqualTo(503);
    }

    @Test
    void twKeywords_listAddAndTest_useTheSteamKeywordRoutes() {
        respond(HttpMethod.GET, "/api/internal/admin/tws/violence/steam-keywords", "[\"blood\",\"gore\"]");
        expect(HttpMethod.POST, "/api/internal/admin/tws/violence/steam-keywords")
                .andExpect(content().json("{\"keyword\":\"blood\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.POST, "/api/internal/admin/tws/violence/steam-keywords/test")
                .andExpect(content().json("{\"appId\":\"730\",\"draftKeyword\":\"gor\"}", true))
                .andRespond(withSuccess("{\"notes\":\"gore\",\"matchedKeywords\":[\"gore\"],"
                        + "\"draftKeywordMatch\":null,\"matchedContentDescriptorIds\":[1,5]}", MediaType.APPLICATION_JSON));

        assertThat(service.adminTwKeywords("violence")).containsExactly("blood", "gore");
        assertThat(service.adminAddTwKeyword("violence", "blood")).isEqualTo(204);
        var test = service.adminTestTwKeyword("violence", "730", "gor");
        assertThat(test.matchedKeywords()).containsExactly("gore");
        assertThat(test.matchedContentDescriptorIds()).containsExactly(1, 5);
        assertThat(test.draftKeywordMatch()).isNull();
        assertThat(test.notes()).isEqualTo("gore");
    }

    @Test
    void twTest_whenTheApiRefuses_isNull() {
        expect(HttpMethod.POST, "/api/internal/admin/tws/violence/steam-keywords/test").andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThat(service.adminTestTwKeyword("violence", "730", null)).isNull();
    }

    @Test
    void removeKeyword_encodesIt() {
        expect(HttpMethod.DELETE, "/api/internal/admin/tws/violence/steam-keywords/gore%2Fblood%20%C3%A9").andRespond(withNoContent());

        assertThat(service.adminRemoveTwKeyword("violence", "gore/blood é")).isEqualTo(204);
    }

    @Test
    void memberDebug_readsTheState() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        respond(HttpMethod.GET, "/api/internal/admin/members/" + id + "/debug",
                "{\"active\":true,\"revealSecrets\":false,\"replayRate\":0.25,\"enabledAt\":\"2026-10-24T10:00:00Z\",\"exchangeCount\":4}");

        var state = service.memberDebug(id);

        assertThat(state.active()).isTrue();
        assertThat(state.revealSecrets()).isFalse();
        assertThat(state.replayRate()).isEqualTo(0.25);
        assertThat(state.exchangeCount()).isEqualTo(4);
    }

    @Test
    void memberDebugActions_postToTheMemberAndRelayTheStatus() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        String base = "/api/internal/admin/members/" + id + "/debug";
        expectPost(base + "/enable", "{\"revealSecrets\":true,\"replayRate\":0.25}");
        expectPost(base + "/disable");
        expectDelete(base + "/exchanges");

        assertThat(service.enableMemberDebug(id, true, 0.25)).isEqualTo(204);
        assertThat(service.disableMemberDebug(id)).isEqualTo(204);
        assertThat(service.clearMemberDebug(id)).isEqualTo(204);
    }

    @Test
    void memberDryRunActions_postToTheMemberAndRelayTheStatus() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        String base = "/api/internal/admin/members/" + id + "/dry-run";
        expect(HttpMethod.POST, base + "/enable").andExpect(content().string(""))
                .andRespond(withSuccess("{\"active\":true,\"since\":\"2026-11-20T10:00:00Z\"}", MediaType.APPLICATION_JSON));
        expectPost(base + "/disable");
        expect(HttpMethod.POST, base + "/enable").andRespond(withStatus(HttpStatus.CONFLICT));

        assertThat(service.enableMemberDryRun(id)).isEqualTo(200);
        assertThat(service.disableMemberDryRun(id)).isEqualTo(204);
        assertThat(service.enableMemberDryRun(id)).isEqualTo(409);
    }

    @Test
    void myDryRun_readsTheCallersState_orNullWhenTheApiCouldNotTell_andTurnsItOff() {
        respond(HttpMethod.GET, OWN + "/dry-run", "{\"active\":true,\"since\":\"2026-11-20T10:00:00Z\"}");
        expect(HttpMethod.GET, OWN + "/dry-run").andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        expectPost(OWN + "/dry-run/disable");

        assertThat(service.myDryRun()).isEqualTo(new fr.enimaloc.catapult.common.dto.DryRunStateDto(true,
                java.time.Instant.parse("2026-11-20T10:00:00Z")));
        assertThat(service.myDryRun()).isNull();
        assertThat(service.disableMyDryRun()).isEqualTo(204);
    }

    @Test
    void memberDebugExchanges_sendsEveryFilter_unsetOnesAsEmpty() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        String page = "{\"content\":[{\"id\":\"00000000-0000-0000-0000-0000000000e1\",\"direction\":\"OUT\",\"service\":\"steam\","
                + "\"error\":true,\"durationMs\":12,\"filtered\":false}],\"number\":1,\"totalPages\":2,\"totalElements\":6}";
        String base = "/api/internal/admin/members/" + id + "/debug/exchanges?";
        respond(HttpMethod.GET, base + "service=steam&direction=OUT&outcome=error&from=2026-10-24T08%3A00%3A00Z&to=2026-10-24T09%3A00%3A00Z"
                + "&status=4xx&minDurationMs=100&maxDurationMs=900&method=GET&q=a%20b&filtered=false&page=1&size=50", page);
        respond(HttpMethod.GET, base + "service=&direction=&outcome=&from=&to=&status=&minDurationMs=&maxDurationMs=&method=&q=&filtered=&page=0&size=50", page);

        var full = service.memberDebugExchanges(id, new fr.enimaloc.catapult.service.DebugExchangeFilter("steam", "OUT", "error",
                java.time.Instant.parse("2026-10-24T08:00:00Z"), java.time.Instant.parse("2026-10-24T09:00:00Z"),
                "4xx", 100L, 900L, "GET", "a b", false), 1);
        var unset = service.memberDebugExchanges(id, new fr.enimaloc.catapult.service.DebugExchangeFilter(null, null, null, null, null), 0);

        assertThat(full.content()).singleElement().satisfies(e -> assertThat(e.service()).isEqualTo("steam"));
        assertThat(full.totalElements()).isEqualTo(6);
        assertThat(unset.totalPages()).isEqualTo(2);
    }

    @Test
    void memberDebugExchange_readsOneExchangeInFull() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID exchange = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
        respond(HttpMethod.GET, "/api/internal/admin/members/" + id + "/debug/exchanges/" + exchange,
                "{\"id\":\"" + exchange + "\",\"occurredAt\":\"2026-10-24T10:00:00Z\",\"direction\":\"OUT\",\"service\":\"steam\","
                        + "\"operation\":\"getOwnedGames\",\"method\":\"GET\",\"url\":\"https://x\",\"status\":500,\"error\":true,"
                        + "\"durationMs\":12,\"filtered\":false,\"responseBody\":\"<html/>\",\"traceId\":\"abc\"}");

        var e = service.memberDebugExchange(id, exchange);

        assertThat(e.id()).isEqualTo(exchange);
        assertThat(e.responseBody()).isEqualTo("<html/>");
        assertThat(e.traceId()).isEqualTo("abc");
    }

    @Test
    void memberDebugServices_listsThem_orNothingWhenTheApiCouldNotAnswer() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        respond(HttpMethod.GET, "/api/internal/admin/members/" + id + "/debug/services", "[\"steam\",\"twitch\"]");
        expect(HttpMethod.GET, "/api/internal/admin/members/" + id + "/debug/services").andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThat(service.memberDebugServices(id)).containsExactly("steam", "twitch");
        assertThat(service.memberDebugServices(id)).isEmpty();
    }

    @Test
    void myDebug_readsTheCallersModeAndReplayRate_orNullWhenTheApiCouldNotTell() {
        respond(HttpMethod.GET, OWN + "/debug", "{\"active\":true,\"replayRate\":0.25}");
        expect(HttpMethod.GET, OWN + "/debug").andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThat(service.myDebug()).isEqualTo(new fr.enimaloc.catapult.common.dto.MyDebugDto(true, 0.25));
        assertThat(service.myDebug()).isNull();
    }

    private static final UUID CB_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String CB_JSON = "{\"id\":\"" + CB_ID + "\",\"name\":\"Art\",\"twitchGameId\":\"1\","
            + "\"twitchGameName\":\"Art\",\"ccls\":[],\"tws\":[],\"uninterruptible\":false}";
    private static final fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest CB_REQUEST =
            new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest("Art", "1", "Art", Set.of(), Set.of(), false);

    private void activationAnswers(HttpStatus status, String body, fr.enimaloc.catapult.service.ActivationOutcome expected) {
        var answer = withStatus(status);
        expect(HttpMethod.POST, channel("streamer") + "/custom-bindings/" + CB_ID + "/activate")
                .andRespond(body == null ? answer : answer.contentType(MediaType.APPLICATION_PROBLEM_JSON).body(body));
        assertThat(service.activateCustomBinding("streamer", CB_ID)).isEqualTo(expected);
    }

    @Test
    void customBindings_areReadFromTheOwnerRoute() {
        respond(HttpMethod.GET, channel("streamer") + "/custom-bindings",
                "{\"enabled\":true,\"bindings\":[" + CB_JSON + "],\"activeId\":\"" + CB_ID + "\",\"activatedAt\":null}");

        assertThat(service.customBindings("streamer").activeId()).isEqualTo(CB_ID);
    }

    @Test
    void createCustomBinding_sendsTheRequest_andKeepsTheStatusAndBody() {
        expect(HttpMethod.POST, channel("streamer") + "/custom-bindings")
                .andExpect(content().json("{\"name\":\"Art\",\"twitchGameId\":\"1\",\"uninterruptible\":false}"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(CB_JSON));

        var created = service.createCustomBinding("streamer", CB_REQUEST);

        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().id()).isEqualTo(CB_ID);
    }

    @Test
    void createCustomBinding_aRefusalKeepsItsStatus() {
        expect(HttpMethod.POST, channel("streamer") + "/custom-bindings").andRespond(withStatus(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body("{\"status\":409,\"detail\":\"taken\",\"code\":\"name_taken\"}"));

        var refused = service.createCustomBinding("streamer", CB_REQUEST);
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.NAME_TAKEN);
    }

    @Test
    void updateCustomBinding_readsHowReapplyingWent() {
        respond(HttpMethod.PUT, channel("streamer") + "/custom-bindings/" + CB_ID,
                "{\"binding\":" + CB_JSON + ",\"reapplyOutcome\":\"applied\"}");

        assertThat(service.updateCustomBinding("streamer", CB_ID, CB_REQUEST).body().reapplyOutcome()).isEqualTo("applied");
    }

    @Test
    void savesSchedulesThroughTheInternalRoute() {
        var slot = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null,
                java.time.LocalDateTime.of(2026, 11, 7, 20, 0), java.time.LocalDateTime.of(2026, 11, 7, 22, 0),
                "NONE", null, null, "America/New_York", false);
        expect(HttpMethod.PUT, channel("streamer") + "/custom-bindings/" + CB_ID + "/schedules")
                .andExpect(content().json("{\"known\":[\"" + CB_ID + "\"],\"slots\":[{\"startsAt\":\"2026-11-07T20:00:00\","
                        + "\"endsAt\":\"2026-11-07T22:00:00\",\"repeat\":\"NONE\",\"timeZone\":\"America/New_York\","
                        + "\"paused\":false}]}"))
                .andRespond(withSuccess("[{\"startsAt\":\"2026-11-07T20:00:00\",\"endsAt\":\"2026-11-07T22:00:00\","
                        + "\"repeat\":\"NONE\",\"days\":[],\"paused\":false,\"suspended\":false}]", MediaType.APPLICATION_JSON));

        var saved = service.saveCustomBindingSchedules("streamer", CB_ID,
                new fr.enimaloc.catapult.common.dto.binding.CustomBindingSchedulesRequest(List.of(CB_ID), List.of(slot)));

        assertThat(saved.status()).isEqualTo(200);
        assertThat(saved.body()).hasSize(1);
    }

    @Test
    void savingSchedules_relaysTheRefusalCode() {
        expect(HttpMethod.PUT, channel("streamer") + "/custom-bindings/" + CB_ID + "/schedules")
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"status\":403,\"code\":\"premium_required\"}"));

        var refused = service.saveCustomBindingSchedules("streamer", CB_ID, List.of());

        assertThat(refused.status()).isEqualTo(403);
        assertThat(refused.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.PREMIUM_REQUIRED);
    }

    @Test
    void savingSchedules_relaysAStaleList() {
        expect(HttpMethod.PUT, channel("streamer") + "/custom-bindings/" + CB_ID + "/schedules")
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"status\":409,\"code\":\"stale\"}"));

        var refused = service.saveCustomBindingSchedules("streamer", CB_ID, List.of());

        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.STALE);
    }

    @Test
    void deleteCustomBinding_deletesIt() {
        expectDelete(channel("streamer") + "/custom-bindings/" + CB_ID);
        assertThat(service.deleteCustomBinding("streamer", CB_ID)).isEqualTo(204);
    }

    @Test
    void deactivateCustomBinding_postsWithoutABody() {
        expectPost(channel("streamer") + "/custom-bindings/deactivate");
        assertThat(service.deactivateCustomBinding("streamer")).isEqualTo(204);
    }

    @Test
    void activation_appliedIsA2xx() {
        activationAnswers(HttpStatus.NO_CONTENT, null, fr.enimaloc.catapult.service.ActivationOutcome.APPLIED);
    }

    @Test
    void activation_a409CarriesWhyInItsCode() {
        activationAnswers(HttpStatus.CONFLICT, "{\"detail\":\"x\",\"code\":\"twitch_unavailable\"}",
                fr.enimaloc.catapult.service.ActivationOutcome.TWITCH_UNAVAILABLE);
    }

    @Test
    void activation_aPausedBotIsTold() {
        activationAnswers(HttpStatus.CONFLICT, "{\"detail\":\"x\",\"code\":\"bot_disabled\"}",
                fr.enimaloc.catapult.service.ActivationOutcome.BOT_DISABLED);
    }

    @Test
    void activation_twitchFailingIsAFailure() {
        activationAnswers(HttpStatus.BAD_GATEWAY, "{\"detail\":\"x\",\"code\":\"twitch_failed\"}",
                fr.enimaloc.catapult.service.ActivationOutcome.FAILED);
    }

    @Test
    void activation_anUnknownBindingIsNotFound() {
        activationAnswers(HttpStatus.NOT_FOUND, null, fr.enimaloc.catapult.service.ActivationOutcome.NOT_FOUND);
    }

    @Test
    void apiTokenStatus_isReadFromTheMeRoute() {
        respond(HttpMethod.GET, OWN + "/api-token", "{\"exists\":true,\"createdAt\":\"2026-01-01T00:00:00Z\"}");

        assertThat(service.apiTokenStatus().exists()).isTrue();
    }

    @Test
    void regenerateApiToken_givesTheNewTokenToTheCaller() {
        respond(HttpMethod.POST, OWN + "/api-token", "{\"token\":\"cat_abc\",\"createdAt\":\"2026-01-01T00:00:00Z\"}");

        var created = service.regenerateApiToken();

        assertThat(created.status()).isEqualTo(200);
        assertThat(created.body().token()).isEqualTo("cat_abc");
    }

    @Test
    void regenerateApiToken_aRefusalHasNoBody() {
        expect(HttpMethod.POST, OWN + "/api-token").andRespond(withStatus(HttpStatus.FORBIDDEN));

        var refused = service.regenerateApiToken();

        assertThat(refused.status()).isEqualTo(403);
        assertThat(refused.body()).isNull();
    }

    @Test
    void revokeApiToken_deletesTheToken() {
        expect(HttpMethod.DELETE, OWN + "/api-token").andRespond(withNoContent());

        assertThat(service.revokeApiToken()).isEqualTo(204);
    }

    @Test
    void readApiTokenStatus_isReadFromTheReadRoute() {
        respond(HttpMethod.GET, OWN + "/api-token/read", "{\"exists\":true,\"createdAt\":\"2026-01-01T00:00:00Z\"}");

        assertThat(service.readApiTokenStatus().exists()).isTrue();
    }

    @Test
    void regenerateReadApiToken_givesTheNewTokenToTheCaller() {
        respond(HttpMethod.POST, OWN + "/api-token/read", "{\"token\":\"catr_abc\",\"createdAt\":\"2026-01-01T00:00:00Z\"}");

        var created = service.regenerateReadApiToken();

        assertThat(created.status()).isEqualTo(200);
        assertThat(created.body().token()).isEqualTo("catr_abc");
    }

    @Test
    void regenerateReadApiToken_aRefusalHasNoBody() {
        expect(HttpMethod.POST, OWN + "/api-token/read").andRespond(withStatus(HttpStatus.FORBIDDEN));

        var refused = service.regenerateReadApiToken();

        assertThat(refused.status()).isEqualTo(403);
        assertThat(refused.body()).isNull();
    }

    @Test
    void revokeReadApiToken_postsToItsDeleteRoute() {
        expect(HttpMethod.DELETE, OWN + "/api-token/read").andRespond(withNoContent());

        assertThat(service.revokeReadApiToken()).isEqualTo(204);
    }

    @Test
    void adminBgsMethods_readCatapultApisCatalogue_andIsNullWhenItFails() {
        respond(HttpMethod.GET, "/api/internal/admin/battlenet-accounts/bgs-methods", "[{\"name\":\"svc\",\"hash\":\"0x00000001\","
                + "\"methods\":[{\"name\":\"Update\",\"id\":6,\"inputType\":\"in\",\"outputType\":\"out\",\"noResponse\":false}]}]");
        assertThat(service.adminBgsMethods()).singleElement().satisfies(s -> {
            assertThat(s.name()).isEqualTo("svc");
            assertThat(s.methods()).singleElement().satisfies(m -> assertThat(m.id()).isEqualTo(6));
        });

        api.reset();
        expect(HttpMethod.GET, "/api/internal/admin/battlenet-accounts/bgs-methods").andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(service.adminBgsMethods()).isNull();
    }

    @Test
    void adminBgsCall_returnsTheResult_orTheProblemsDetailOnARefusal() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        var request = new fr.enimaloc.catapult.common.dto.admin.BgsCallRequest("svc", "Update", "x: 1", null, null, null, null);
        expect(HttpMethod.POST, "/api/internal/admin/battlenet-accounts/" + id + "/bgs-call")
                .andExpect(content().json("{\"service\":\"svc\",\"method\":\"Update\",\"text\":\"x: 1\"}"))
                .andRespond(withSuccess("{\"status\":7,\"durationMs\":12,\"replyText\":null,\"replyHex\":\"\",\"pushes\":[],\"error\":null}",
                        MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/battlenet-accounts/" + id + "/bgs-call")
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"status\":409,\"title\":\"Conflict\",\"code\":\"conflict\",\"detail\":\"A call is already running on this bot\"}"));

        var ok = service.adminBgsCall(id, request);
        assertThat(ok.status()).isEqualTo(200);
        assertThat(ok.body().status()).isEqualTo(7);
        var refused = service.adminBgsCall(id, request);
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body()).isNull();
        assertThat(refused.error()).isEqualTo("A call is already running on this bot");
    }

    @Test
    void adminDrops_readsTheState_andRefreshKeepsTheBusyStatus() {
        respond(HttpMethod.GET, "/api/internal/admin/drops", """
                {"campaigns":[{"id":"c1","name":"Winter","gameId":"1","gameName":"G","startAt":"2026-12-20T10:00:00Z",
                 "endAt":"2026-12-30T10:00:00Z","detailsUrl":null,"imageUrl":null,"restricted":true,
                 "allowedChannelCount":2,"memberLogins":["alice"]}],
                 "fetchedAt":"2026-12-26T10:00:00Z","stale":false,"lastError":null,"lastErrorAt":null}""");
        expect(HttpMethod.POST, "/api/internal/admin/drops/refresh").andRespond(withSuccess("""
                {"ok":false,"count":0,"error":"boom","state":{"campaigns":[],"fetchedAt":null,"stale":true,
                 "lastError":"boom","lastErrorAt":"2026-12-26T10:00:00Z"}}""", MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, "/api/internal/admin/drops/refresh")
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"status\":409,\"title\":\"Conflict\",\"code\":\"conflict\",\"detail\":\"A drops refresh is already running\"}"));

        var drops = service.adminDrops();
        assertThat(drops.campaigns()).singleElement().satisfies(c -> {
            assertThat(c.memberLogins()).containsExactly("alice");
            assertThat(c.allowedChannelCount()).isEqualTo(2);
        });
        assertThat(drops.fetchedAt()).isEqualTo(java.time.Instant.parse("2026-12-26T10:00:00Z"));
        var failed = service.adminRefreshDrops();
        assertThat(failed.status()).isEqualTo(200);
        assertThat(failed.body().error()).isEqualTo("boom");
        var busy = service.adminRefreshDrops();
        assertThat(busy.status()).isEqualTo(409);
        assertThat(busy.body()).isNull();
        assertThat(busy.error()).isEqualTo("A drops refresh is already running");
    }

    @Test
    void riotKeys_areReadAndManagedThroughTheirRoutes() {
        var provider = fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.RIOT;
        respond(HttpMethod.GET, "/api/internal/admin/riot-keys", "{\"keys\":[],\"riotEnabled\":true}");
        expect(HttpMethod.POST, "/api/internal/admin/riot-keys")
                .andExpect(content().json("{\"apiKey\":\"k\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/riot-keys/k1").andRespond(withNoContent());
        expectPost("/api/internal/admin/riot-keys/refresh");

        assertThat(service.adminApiKeys(provider).enabled()).isTrue();
        assertThat(service.adminAddApiKey(provider, "k")).isEqualTo(204);
        assertThat(service.adminDeleteApiKey(provider, "k1")).isEqualTo(204);
        assertThat(service.adminRefreshApiKeys(provider)).isEqualTo(204);
    }

    @Test
    void riotAccount_isSavedAndRemovedOnTheChannel_andRefusalsKeepTheirStatus() {
        expectPut(channel("enimaloc") + "/settings/riot/account",
                "{\"riotId\":\"Catapult#EUW\",\"platform\":\"euw1\"}");
        expectDelete(channel("enimaloc") + "/settings/riot/account");
        expect(HttpMethod.PUT, channel("enimaloc") + "/settings/riot/account")
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(service.saveRiotAccount("enimaloc", "Catapult#EUW", "euw1")).isEqualTo(204);
        assertThat(service.deleteRiotAccount("enimaloc")).isEqualTo(204);
        assertThat(service.saveRiotAccount("enimaloc", "Down#EUW", "euw1")).isEqualTo(503);
    }

    @Test
    void faceitKeys_areReadAndManagedThroughTheirRoutes() {
        var provider = fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider.FACEIT;
        respond(HttpMethod.GET, "/api/internal/admin/faceit-keys", "{\"keys\":[],\"faceitEnabled\":true}");
        expect(HttpMethod.POST, "/api/internal/admin/faceit-keys")
                .andExpect(content().json("{\"apiKey\":\"k\"}", true)).andRespond(withNoContent());
        expect(HttpMethod.DELETE, "/api/internal/admin/faceit-keys/k1").andRespond(withNoContent());
        expectPost("/api/internal/admin/faceit-keys/refresh");

        assertThat(service.adminApiKeys(provider).enabled()).isTrue();
        assertThat(service.adminAddApiKey(provider, "k")).isEqualTo(204);
        assertThat(service.adminDeleteApiKey(provider, "k1")).isEqualTo(204);
        assertThat(service.adminRefreshApiKeys(provider)).isEqualTo(204);
    }

    @Test
    void faceitNickname_isSavedAndRemovedOnTheChannel_andRefusalsKeepTheirStatus() {
        expectPut(channel("enimaloc") + "/settings/faceit/nickname", "{\"nickname\":\"Catapult\"}");
        expectDelete(channel("enimaloc") + "/settings/faceit/nickname");
        expect(HttpMethod.PUT, channel("enimaloc") + "/settings/faceit/nickname")
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(service.saveFaceitNickname("enimaloc", "Catapult")).isEqualTo(204);
        assertThat(service.deleteFaceitNickname("enimaloc")).isEqualTo(204);
        assertThat(service.saveFaceitNickname("enimaloc", "Down")).isEqualTo(503);
    }

    private static final UUID WH_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final String WH_JSON = "{\"id\":\"" + WH_ID + "\",\"name\":\"Discord\",\"urlHost\":\"discord.com\","
            + "\"format\":\"DISCORD\",\"events\":[\"*\"],\"enabled\":true,\"consecutiveFailures\":0}";
    private static final fr.enimaloc.catapult.common.dto.webhook.WebhookRequest WH_REQUEST = new fr.enimaloc.catapult.common.dto.webhook.WebhookRequest("Discord",
            "https://discord.com/api/webhooks/1/a", "DISCORD", java.util.List.of("*"), null, true);

    @Test
    void webhooks_readsTheState() {
        respond(HttpMethod.GET, channel("streamer") + "/webhooks",
                "{\"webhooks\":[" + WH_JSON + "],\"limit\":2,\"premiumUi\":true,\"eventTypes\":[\"stream.started\"]}");

        var state = service.webhooks("streamer");

        assertThat(state.limit()).isEqualTo(2);
        assertThat(state.webhooks().getFirst().urlHost()).isEqualTo("discord.com");
    }

    @Test
    void createWebhook_keepsTheSecret_andARefusalItsCode() {
        String path = channel("streamer") + "/webhooks";
        expect(HttpMethod.POST, path)
                .andExpect(content().json("{\"name\":\"Discord\",\"format\":\"DISCORD\",\"events\":[\"*\"]}"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"webhook\":" + WH_JSON + ",\"secret\":\"whsec_x\"}"));
        expect(HttpMethod.POST, path).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body("{\"status\":400,\"detail\":\"https\",\"code\":\"webhook_url_invalid\"}"));

        assertThat(service.createWebhook("streamer", WH_REQUEST).body().secret()).isEqualTo("whsec_x");
        var refused = service.createWebhook("streamer", WH_REQUEST);
        assertThat(refused.status()).isEqualTo(400);
        assertThat(refused.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.WEBHOOK_URL_INVALID);
        assertThat(refused.error().code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.WEBHOOK_URL_INVALID);
    }

    @Test
    void deleteWebhook_keepsTheUsagesOfAUsedOne() {
        expect(HttpMethod.DELETE, channel("streamer") + "/webhooks/" + WH_ID).andRespond(withStatus(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body("{\"status\":409,\"detail\":\"used\",\"code\":\"webhook_in_use\",\"usages\":["
                        + "{\"scope\":\"BINDING\",\"bindingId\":null,\"gameName\":\"League of Legends\","
                        + "\"line\":\"MATCH_ENDED\",\"ruleLabel\":null}]}"));

        var deletion = service.deleteWebhook("streamer", WH_ID);

        assertThat(deletion.status()).isEqualTo(409);
        assertThat(deletion.usages()).singleElement().satisfies(usage -> {
            assertThat(usage.gameName()).isEqualTo("League of Legends");
            assertThat(usage.line()).isEqualTo("MATCH_ENDED");
        });
    }

    @Test
    void updateDeleteSecretTestAndDeliveries_goToTheInternalRoutes() {
        String base = channel("streamer") + "/webhooks/" + WH_ID;
        respond(HttpMethod.PUT, base, WH_JSON);
        expectDelete(base);
        respond(HttpMethod.POST, base + "/secret", "{\"secret\":\"whsec_y\"}");
        expect(HttpMethod.POST, base + "/test").andExpect(content().json("{\"event\":\"stream.started\"}"))
                .andRespond(withStatus(HttpStatus.ACCEPTED));
        respond(HttpMethod.GET, base + "/deliveries", "[{\"id\":\"" + WH_ID + "\",\"event\":\"stream.started\","
                + "\"test\":true,\"status\":\"SUCCEEDED\",\"attempts\":1,\"statusCode\":204,"
                + "\"createdAt\":\"2026-11-30T20:00:00Z\"}]");

        assertThat(service.updateWebhook("streamer", WH_ID, WH_REQUEST).body().name()).isEqualTo("Discord");
        assertThat(service.deleteWebhook("streamer", WH_ID).status()).isEqualTo(204);
        assertThat(service.regenerateWebhookSecret("streamer", WH_ID).body().secret()).isEqualTo("whsec_y");
        assertThat(service.testWebhook("streamer", WH_ID, new fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest("stream.started"))).isEqualTo(202);
        assertThat(service.webhookDeliveries("streamer", WH_ID)).singleElement()
                .satisfies(d -> assertThat(d.statusCode()).isEqualTo(204));
    }

    @Test
    void webhookDeliveries_refusedIsNull() {
        expect(HttpMethod.GET, channel("streamer") + "/webhooks/" + WH_ID + "/deliveries")
                .andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertThat(service.webhookDeliveries("streamer", WH_ID)).isNull();
    }

    @Test
    void gameEventRules_goToTheInternalRoutes_andKeepARefusalsCode() {
        java.util.UUID binding = java.util.UUID.fromString("00000000-0000-0000-0000-00000000b001");
        java.util.UUID rule = java.util.UUID.fromString("00000000-0000-0000-0000-00000000e001");
        String base = channel("streamer") + "/bindings/" + binding + "/event-rules";
        respond(HttpMethod.GET, base, "{\"rules\":[],\"options\":[{\"provider\":\"faceit\",\"statKey\":\"elo\","
                + "\"label\":\"Elo\",\"numeric\":true}],\"limit\":10}");
        expect(HttpMethod.POST, base)
                .andExpect(content().json("{\"provider\":\"faceit\",\"statKey\":\"elo\",\"threshold\":2000,"
                        + "\"direction\":\"UP\"}"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"id\":\"" + rule + "\",\"provider\":\"faceit\",\"statKey\":\"elo\","
                                + "\"statName\":\"Elo\",\"threshold\":2000,\"direction\":\"UP\"}"));
        expect(HttpMethod.POST, base).andRespond(withStatus(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body("{\"status\":409,\"detail\":\"max\",\"code\":\"limit_reached\"}"));
        expectDelete(base + "/" + rule);

        var request = new fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest("faceit", "elo",
                new java.math.BigDecimal("2000"), "UP");
        assertThat(service.gameEventRules("streamer", binding).body().options()).hasSize(1);
        assertThat(service.addGameEventRule("streamer", binding, request).body().statName()).isEqualTo("Elo");
        var refused = service.addGameEventRule("streamer", binding, request);
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.LIMIT_REACHED);
        assertThat(service.deleteGameEventRule("streamer", binding, rule)).isEqualTo(204);
    }

    @Test
    void gameEventRoutes_goToTheInternalRoutes_andKeepARefusalsCode() {
        java.util.UUID binding = java.util.UUID.fromString("00000000-0000-0000-0000-00000000b001");
        java.util.UUID hook = java.util.UUID.fromString("00000000-0000-0000-0000-00000000a001");
        String card = channel("streamer") + "/bindings/" + binding + "/event-routes";
        String defaults = channel("streamer") + "/event-routes/defaults";
        String state = "{\"destinations\":[{\"kind\":\"WEBHOOK\",\"webhookId\":\"" + hook + "\",\"name\":"
                + "\"Discord\",\"enabled\":true}],\"lines\":[{\"scope\":\"BINDING\",\"kind\":\"MATCH_ENDED\","
                + "\"ruleId\":null,\"label\":null,\"available\":true,\"customized\":true,\"followsDefault\":[],"
                + "\"routes\":[{\"kind\":\"WEBHOOK\",\"webhookId\":\"" + hook + "\"}],"
                + "\"twitchatActionEnabled\":false}]}";
        respond(HttpMethod.GET, card, state);
        expect(HttpMethod.PUT, card)
                .andExpect(content().json("{\"kind\":\"MATCH_ENDED\",\"destination\":\"WEBHOOK\",\"webhookId\":\""
                        + hook + "\",\"on\":true}"))
                .andRespond(withSuccess(state, MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, card + "/reset").andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body("{\"status\":400,\"detail\":\"no\",\"code\":\"invalid\"}"));
        respond(HttpMethod.GET, defaults, "{\"destinations\":[],\"lines\":[]}");
        expect(HttpMethod.PUT, defaults).andExpect(content().json("{\"scope\":\"ALL_GAMES\"}"))
                .andRespond(withSuccess("{\"destinations\":[],\"lines\":[]}", MediaType.APPLICATION_JSON));
        expect(HttpMethod.POST, defaults + "/reset").andExpect(content().json("{\"scope\":\"INCOMPLETE\"}"))
                .andRespond(withSuccess("{\"destinations\":[],\"lines\":[]}", MediaType.APPLICATION_JSON));

        var read = service.gameEventRoutes("streamer", binding).body();
        assertThat(read.lines().getFirst().routes().getFirst().webhookId()).isEqualTo(hook);
        assertThat(read.destinations().getFirst().name()).isEqualTo("Discord");
        var tick = new fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest(null, "MATCH_ENDED", null,
                "WEBHOOK", hook, true);
        assertThat(service.setGameEventRoute("streamer", binding, tick).status()).isEqualTo(200);
        var refused = service.resetGameEventRoute("streamer", binding,
                new fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest(null, "RULE"));
        assertThat(refused.status()).isEqualTo(400);
        assertThat(refused.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.INVALID);
        assertThat(service.defaultEventRoutes("streamer").body().lines()).isEmpty();
        assertThat(service.setDefaultEventRoute("streamer", new fr.enimaloc.catapult.common.dto.gameevents
                .EventRouteRequest("ALL_GAMES", "ACHIEVEMENTS", null, "TWITCHAT", null, true)).status()).isEqualTo(200);
        assertThat(service.resetDefaultEventRoute("streamer", new fr.enimaloc.catapult.common.dto.gameevents
                .EventLineResetRequest("INCOMPLETE", "ACHIEVEMENTS")).status()).isEqualTo(200);
    }

    @Test
    void gsiSetup_goesToTheInternalRoutes_andKeepsARefusalsCode() {
        String gsi = channel("streamer") + "/gsi";
        respond(HttpMethod.GET, gsi, "{\"tokenExists\":true,\"games\":{\"cs2\":{\"lastReceivedAt\":"
                + "\"2026-12-07T10:00:00Z\"},\"dota2\":{\"lastReceivedAt\":null}}}");
        expect(HttpMethod.POST, gsi + "/token").andRespond(withStatus(HttpStatus.NO_CONTENT));
        expect(HttpMethod.GET, gsi + "/cs2.cfg").andRespond(withSuccess("\"auth\" {}", MediaType.TEXT_PLAIN));
        expect(HttpMethod.GET, gsi + "/dota2.cfg").andRespond(withStatus(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body("{\"status\":403,\"code\":\"feature_disabled\"}"));

        var setup = service.gsiSetup("streamer").body();
        assertThat(setup.tokenExists()).isTrue();
        assertThat(setup.games().get("cs2").lastReceivedAt()).isEqualTo(java.time.Instant.parse("2026-12-07T10:00:00Z"));
        assertThat(setup.games().get("dota2").lastReceivedAt()).isNull();
        assertThat(service.regenerateGsiToken("streamer")).isEqualTo(204);
        assertThat(service.gsiConfigFile("streamer", "cs2").body()).isEqualTo("\"auth\" {}");
        var refused = service.gsiConfigFile("streamer", "dota2");
        assertThat(refused.status()).isEqualTo(403);
        assertThat(refused.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.FEATURE_DISABLED);
    }
}
