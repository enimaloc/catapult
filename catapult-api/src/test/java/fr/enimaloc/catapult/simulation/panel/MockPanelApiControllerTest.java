package fr.enimaloc.catapult.simulation.panel;

import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.chat.ChatCommandEvent;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GetterConfig;
import fr.enimaloc.catapult.domain.stream.StreamCategorySegment;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.minecraft.MinecraftFriendLinkRepository;
import fr.enimaloc.catapult.repository.minecraft.MinecraftServiceAccountRepository;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.twitch.TwitchCategory;
import fr.enimaloc.catapult.service.twitch.TwitchEventSubService;
import fr.enimaloc.catapult.simulation.gsi.SimulatedGsiMatch;
import fr.enimaloc.catapult.simulation.CallSetting;
import fr.enimaloc.catapult.simulation.GameSourceResolver;
import fr.enimaloc.catapult.simulation.SimulatedCalls;
import fr.enimaloc.catapult.simulation.SimulationActions;
import fr.enimaloc.catapult.simulation.SimulationJournal;
import fr.enimaloc.catapult.simulation.SimulationProperties;
import fr.enimaloc.catapult.simulation.SimulationRegistry;
import fr.enimaloc.catapult.simulation.account.FictitiousAccountService;
import fr.enimaloc.catapult.simulation.account.FictitiousIdentity;
import fr.enimaloc.catapult.simulation.account.TwitchUserLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

/**
 * The panel's JSON API on a real {@link SimulationRegistry} and {@link SimulationJournal}: settings one call at a
 * time, the actions handed to {@link SimulationActions}, the journal; only a loopback client reaches it, and a write
 * needs the panel's header.
 */
class MockPanelApiControllerTest {

    private static final String API = "/api/internal/mock";

    @TempDir
    Path dir;

    UserAccountRepository userAccounts = mock(UserAccountRepository.class);
    OAuthTokenRepository tokens = mock(OAuthTokenRepository.class);
    FictitiousAccountService accounts = mock(FictitiousAccountService.class);
    SimulationActions actions = mock(SimulationActions.class);
    GameStateService gameState = mock(GameStateService.class);
    StreamStateService streamState = mock(StreamStateService.class);
    TwitchEventSubService eventSub = mock(TwitchEventSubService.class);
    GameSourceResolver games = mock(GameSourceResolver.class);
    TwitchUserLookup twitchUsers = mock(TwitchUserLookup.class);
    MockEnvironment env = new MockEnvironment();
    SimulationJournal journal = new SimulationJournal();
    SimulationRegistry registry;
    MockMvc mvc;

    UserAccount alice = account("mock-a1b2c3d4", "alice");
    UserAccount real = account("12345", "enimaloc");

    @BeforeEach
    void setUp() {
        when(userAccounts.findById(any(UUID.class))).thenReturn(Optional.empty());
        when(userAccounts.findById(alice.getId())).thenReturn(Optional.of(alice));
        when(userAccounts.findById(real.getId())).thenReturn(Optional.of(real));
        when(tokens.findByUserAndProvider(any(), any())).thenReturn(Optional.empty());
        when(tokens.findByUserAndProvider(real, OAuthToken.Provider.TWITCH)).thenReturn(Optional.of(new OAuthToken()));
        when(accounts.list()).thenReturn(List.of(alice, real));
        when(accounts.isAdmin(alice.getId())).thenReturn(true);
        when(accounts.account(any(UUID.class))).thenReturn(Optional.empty());
        when(accounts.account(alice.getId())).thenReturn(Optional.of(alice));
        when(accounts.account(real.getId())).thenReturn(Optional.of(real));

        SimulationProperties properties = new SimulationProperties();
        properties.setStateFile(dir.resolve("simulation.json").toString());
        registry = new SimulationRegistry(properties, userAccounts, tokens,
                mock(MinecraftFriendLinkRepository.class), mock(MinecraftServiceAccountRepository.class), env);

        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("twitchEventSubService", eventSub);
        mvc = standaloneSetup(new MockPanelApiController(accounts, registry, journal, actions, mock(SimulatedGsiMatch.class),
                gameState, streamState, beans.getBeanProvider(TwitchEventSubService.class), games, twitchUsers,
                "12345"))
                .build();
    }

    private static UserAccount account(String twitchId, String username) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setTwitchId(twitchId);
        account.setTwitchUsername(username);
        account.setStatus(UserAccount.Status.ACTIVE);
        account.setBotEnabled(true);
        return account;
    }

    /** A write as the panel sends it: JSON, with its header. */
    private static MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder builder, String json) {
        return builder.header(MockPanelApiController.PANEL_HEADER, "1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json);
    }

    @Test
    void api_set_setting_and_read_it_back() throws Exception {
        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", alice.getId(), "twitch.helix.update-channel"),
                        "{\"mode\":\"ERROR\",\"httpStatus\":429,\"latencyMs\":250}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("ERROR"))
                .andExpect(jsonPath("$.httpStatus").value(429));

        assertThat(registry.setting(alice.getId(), SimulatedCalls.TWITCH_HELIX_UPDATE_CHANNEL))
                .isEqualTo(CallSetting.error(429).withLatency(250));
        mvc.perform(get(API + "/accounts/{id}/settings", alice.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key=='twitch.helix.update-channel')].mode").value("ERROR"))
                .andExpect(jsonPath("$[?(@.key=='twitch.helix.update-channel')].httpStatus").value(429))
                .andExpect(jsonPath("$[?(@.key=='twitch.helix.update-channel')].latencyMs").value(250))
                .andExpect(jsonPath("$[?(@.key=='twitch.helix.update-channel')].realAllowed").value(false))
                // Only the account's own calls: the global ones are set in the global section
                .andExpect(jsonPath("$[?(@.key=='igdb.search')]").isEmpty());
    }

    @Test
    void api_refuses_real_for_fictitious_400() throws Exception {
        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", alice.getId(), "twitch.helix.update-channel"),
                        "{\"mode\":\"REAL\"}"))
                .andExpect(status().isBadRequest());

        assertThat(registry.setting(alice.getId(), SimulatedCalls.TWITCH_HELIX_UPDATE_CHANNEL))
                .isEqualTo(CallSetting.ok());
    }

    @Test
    void api_refuses_an_error_without_an_http_error_status() throws Exception {
        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", alice.getId(), "twitch.helix.update-channel"),
                        "{\"mode\":\"ERROR\",\"httpStatus\":200}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknown_keys_and_accounts_are_404_and_a_global_key_is_not_set_per_account() throws Exception {
        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", alice.getId(), "twitch.helix.nope"),
                        "{\"mode\":\"OK\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", UUID.randomUUID(),
                        "twitch.helix.update-channel"), "{\"mode\":\"OK\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", alice.getId(), "igdb.search"),
                        "{\"mode\":\"OK\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(write(put(API + "/global/settings/{key}", "twitch.helix.update-channel"), "{\"mode\":\"OK\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void global_settings_are_set_and_read_once_for_everyone() throws Exception {
        mvc.perform(write(put(API + "/global/settings/{key}", "igdb.search"),
                        "{\"mode\":\"TIMEOUT\",\"latencyMs\":1000}"))
                .andExpect(status().isOk());

        assertThat(registry.setting(null, SimulatedCalls.IGDB_SEARCH)).isEqualTo(CallSetting.timeout().withLatency(1000));
        mvc.perform(get(API + "/global/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key=='igdb.search')].mode").value("TIMEOUT"))
                .andExpect(jsonPath("$[?(@.key=='twitch.helix.update-channel')]").isEmpty());
    }

    /** The refresh the registry forces REAL shows as REAL, flagged forced, whatever it is set to. */
    @Test
    void a_forced_refresh_shows_as_real_and_forced() throws Exception {
        registry.set(real.getId(), SimulatedCalls.TWITCH_HELIX_UPDATE_CHANNEL, CallSetting.real());

        mvc.perform(get(API + "/accounts/{id}/settings", real.getId()))
                .andExpect(jsonPath("$[?(@.key=='twitch.helix.refresh-token')].mode").value("REAL"))
                .andExpect(jsonPath("$[?(@.key=='twitch.helix.refresh-token')].forced").value(true))
                .andExpect(jsonPath("$[?(@.key=='twitch.helix.update-channel')].forced").value(false));
    }

    /** The real subscriptions follow an EventSub event that turns REAL or stops being REAL. */
    @Test
    void eventsub_mode_change_reconnects() throws Exception {
        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", real.getId(), "twitch.eventsub.stream-online"),
                        "{\"mode\":\"REAL\"}"))
                .andExpect(status().isOk());
        verify(eventSub).connect(real);

        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", real.getId(), "twitch.eventsub.stream-online"),
                        "{\"mode\":\"OK\"}"))
                .andExpect(status().isOk());
        verify(eventSub, org.mockito.Mockito.times(2)).connect(real);
    }

    @Test
    void eventsub_change_that_stays_simulated_does_not_reconnect() throws Exception {
        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", real.getId(), "twitch.eventsub.stream-online"),
                        "{\"mode\":\"ERROR\",\"httpStatus\":500}"))
                .andExpect(status().isOk());
        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", real.getId(), "twitch.helix.update-channel"),
                        "{\"mode\":\"REAL\"}"))
                .andExpect(status().isOk());

        verify(eventSub, never()).connect(any());
    }

    /** A bot that is off has no connection to follow the setting: the next bot start connects as set. */
    @Test
    void eventsub_change_of_a_paused_bot_does_not_connect() throws Exception {
        real.setBotEnabled(false);

        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", real.getId(), "twitch.eventsub.stream-online"),
                        "{\"mode\":\"REAL\"}"))
                .andExpect(status().isOk());

        verify(eventSub, never()).connect(any());
    }

    @Test
    void api_play_calls_simulation_actions() throws Exception {
        mvc.perform(write(post(API + "/accounts/{id}/play", alice.getId()),
                        "{\"provider\":\"STEAM\",\"sourceId\":\"892970\",\"name\":\"Valheim\"}"))
                .andExpect(status().isNoContent());

        verify(actions).play(alice, GetterConfig.Provider.STEAM, "892970", "Valheim");
    }

    @Test
    void play_refused_by_the_actions_is_a_400() throws Exception {
        doThrow(new IllegalStateException("This account has no Steam id"))
                .when(actions).play(any(), any(), any(), any());

        mvc.perform(write(post(API + "/accounts/{id}/play", alice.getId()),
                        "{\"provider\":\"STEAM\",\"sourceId\":\"892970\",\"name\":\"Valheim\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(write(post(API + "/accounts/{id}/play", alice.getId()), "{\"provider\":\"STEAM\",\"name\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void the_other_actions_go_to_simulation_actions() throws Exception {
        mvc.perform(write(post(API + "/accounts/{id}/live", alice.getId()), "{\"live\":true}"))
                .andExpect(status().isNoContent());
        mvc.perform(write(post(API + "/accounts/{id}/bot", alice.getId()), "{\"enabled\":false}"))
                .andExpect(status().isNoContent());
        mvc.perform(write(post(API + "/accounts/{id}/stop-playing", alice.getId()), "{}"))
                .andExpect(status().isNoContent());
        mvc.perform(write(post(API + "/accounts/{id}/manual-category", alice.getId()),
                        "{\"categoryId\":\"27471\",\"categoryName\":\"Minecraft\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(write(post(API + "/accounts/{id}/raid-out", alice.getId()), "{\"toLogin\":\"bob\"}"))
                .andExpect(status().isNoContent());

        verify(actions).setLive(alice, true);
        verify(actions).setBot(alice, false);
        verify(actions).stopPlaying(alice);
        verify(actions).manualCategoryChange(alice, "27471", "Minecraft");
        verify(actions).raidOut(alice, "bob");
    }

    @Test
    void raidInGoesToSimulationActionsAndRefusesABlankLogin() throws Exception {
        mvc.perform(write(post(API + "/accounts/{id}/raid-in", alice.getId()), "{\"fromLogin\":\" foo \"}"))
                .andExpect(status().isNoContent());
        mvc.perform(write(post(API + "/accounts/{id}/raid-in", alice.getId()), "{\"fromLogin\":\" \"}"))
                .andExpect(status().isBadRequest());

        verify(actions).raidIn(alice, "foo", "", "");

        mvc.perform(write(post(API + "/accounts/{id}/raid-in", alice.getId()),
                        "{\"fromLogin\":\"bar\",\"categoryId\":\" 33214 \",\"categoryName\":\"Fortnite\"}"))
                .andExpect(status().isNoContent());
        verify(actions).raidIn(alice, "bar", "33214", "Fortnite");
    }

    @Test
    void externalLiveGoesToSimulationActionsAndRefusesABlankLogin() throws Exception {
        mvc.perform(write(post(API + "/accounts/{id}/external-live", alice.getId()),
                        "{\"fromLogin\":\" foo \",\"categoryId\":\" 33214 \",\"categoryName\":\"Fortnite\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(write(post(API + "/accounts/{id}/external-live", alice.getId()), "{\"fromLogin\":\" foo \"}"))
                .andExpect(status().isNoContent());
        mvc.perform(write(post(API + "/accounts/{id}/external-live", alice.getId()), "{\"fromLogin\":\" \"}"))
                .andExpect(status().isBadRequest());

        verify(actions).setExternalLive("foo", "33214", "Fortnite");
        verify(actions).setExternalLive("foo", "", "");
    }

    @Test
    void guestStarsEndpointsGoToSimulationActions() throws Exception {
        mvc.perform(write(post(API + "/accounts/{id}/guest-stars", alice.getId()),
                        "{\"names\":[\" Carol \",\"\",\"Dave\",\"Carol\"]}"))
                .andExpect(status().isNoContent());
        mvc.perform(write(post(API + "/accounts/{id}/guest-star-consent", alice.getId()), "{\"given\":true}"))
                .andExpect(status().isNoContent());

        verify(actions).setGuestStars(alice, java.util.List.of("Carol", "Dave"));
        verify(actions).setGuestStarConsent(alice, true);
    }

    @Test
    void guestStarsEndpointRefusesMoreThanTwitchAllows() throws Exception {
        mvc.perform(write(post(API + "/accounts/{id}/guest-stars", alice.getId()),
                        "{\"names\":[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\",\"g\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(write(post(API + "/accounts/{id}/guest-stars", alice.getId()),
                        "{\"names\":[\"" + "x".repeat(26) + "\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void pastSegmentEndpointValidates() throws Exception {
        String path = API + "/accounts/{id}/past-segment";
        mvc.perform(write(post(path, alice.getId()),
                        "{\"categoryName\":\"Factorio\",\"minutes\":150}"))
                .andExpect(status().isBadRequest());
        mvc.perform(write(post(path, alice.getId()),
                        "{\"categoryId\":\"1\",\"categoryName\":\" \",\"minutes\":150}"))
                .andExpect(status().isBadRequest());
        mvc.perform(write(post(path, alice.getId()),
                        "{\"categoryId\":\"1\",\"categoryName\":\"Factorio\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(write(post(path, alice.getId()),
                        "{\"categoryId\":\"1\",\"categoryName\":\"Factorio\",\"minutes\":0}"))
                .andExpect(status().isBadRequest());
        mvc.perform(write(post(path, alice.getId()),
                        "{\"categoryId\":\"1\",\"categoryName\":\"Factorio\",\"minutes\":1441}"))
                .andExpect(status().isBadRequest());
        verify(actions, never()).addPastSegment(any(), any(), any(), any(), any());

        mvc.perform(write(post(path, alice.getId()),
                        "{\"categoryId\":\" 1 \",\"categoryName\":\" Factorio \",\"gameName\":\" \","
                                + "\"minutes\":150}"))
                .andExpect(status().isNoContent());
        mvc.perform(write(post(path, alice.getId()),
                        "{\"categoryId\":\"66082\",\"categoryName\":\"Games + Demos\","
                                + "\"gameName\":\" MOLTYN \",\"minutes\":1440}"))
                .andExpect(status().isNoContent());

        verify(actions).addPastSegment(alice, "1", "Factorio", null, Duration.ofMinutes(150));
        verify(actions).addPastSegment(alice, "66082", "Games + Demos", "MOLTYN", Duration.ofHours(24));
    }

    @Test
    void pastSegmentRefusedOutsideALiveIsABadRequest() throws Exception {
        doThrow(new IllegalStateException("not live"))
                .when(actions).addPastSegment(any(), any(), any(), any(), any());

        mvc.perform(write(post(API + "/accounts/{id}/past-segment", alice.getId()),
                        "{\"categoryId\":\"1\",\"categoryName\":\"Factorio\",\"minutes\":10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("not live"));
    }

    @Test
    void timelineEndpointReturnsTheRecap() throws Exception {
        Instant start = Instant.parse("2026-11-20T15:00:00Z");
        StreamCategorySegment factorio = segment("1", "Factorio", "Factorio", start, start.plusSeconds(150 * 60));
        StreamCategorySegment chatting = segment("509658", "Just Chatting", null, start.plusSeconds(150 * 60),
                start.plusSeconds(210 * 60));
        StreamCategorySegment running = segment(null, null, null, Instant.now(), null);
        when(actions.sessionTimeline(alice)).thenReturn(List.of(factorio, chatting, running));

        mvc.perform(get(API + "/accounts/{id}/timeline", alice.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.segments.length()").value(3))
                .andExpect(jsonPath("$.segments[0].categoryName").value("Factorio"))
                .andExpect(jsonPath("$.segments[0].gameName").value("Factorio"))
                .andExpect(jsonPath("$.segments[0].startedAt").value("2026-11-20T15:00:00Z"))
                .andExpect(jsonPath("$.segments[0].endedAt").value("2026-11-20T17:30:00Z"))
                .andExpect(jsonPath("$.segments[0].duration").value("2h30"))
                .andExpect(jsonPath("$.segments[1].duration").value("1h"))
                .andExpect(jsonPath("$.segments[2].endedAt").doesNotExist())
                .andExpect(jsonPath("$.segments[2].duration").value("0min"))
                .andExpect(jsonPath("$.recap").value("- Factorio (Factorio) (2h30)\n- Just Chatting (1h)"));
    }

    private static StreamCategorySegment segment(String categoryId, String categoryName, String gameName,
                                                 Instant startedAt, Instant endedAt) {
        StreamCategorySegment segment = new StreamCategorySegment();
        segment.setStreamId("sim-1");
        segment.setCategoryId(categoryId);
        segment.setCategoryName(categoryName);
        segment.setGameName(gameName);
        segment.setStartedAt(startedAt);
        segment.setEndedAt(endedAt);
        return segment;
    }

    @Test
    void a_chat_message_goes_to_simulation_actions() throws Exception {
        mvc.perform(write(post(API + "/accounts/{id}/chat", alice.getId()),
                        "{\"sender\":\" viewer1 \",\"role\":\"moderator\",\"owner\":true,"
                                + "\"text\":\" @bot emergency xbox \"}"))
                .andExpect(status().isNoContent());

        verify(actions).chatMessage(alice, "viewer1", ChatCommandEvent.SenderRole.MODERATOR, true,
                "@bot emergency xbox");
    }

    @Test
    void an_invalid_chat_message_is_refused() throws Exception {
        for (String body : new String[] {
                "{\"sender\":\"v\",\"role\":\"VIEWERS\",\"text\":\" \"}",
                "{\"sender\":\"\",\"role\":\"VIEWERS\",\"text\":\"hi\"}",
                "{\"sender\":\"v\",\"role\":\"KING\",\"text\":\"hi\"}",
                "{\"sender\":\"v\",\"text\":\"hi\"}"}) {
            mvc.perform(write(post(API + "/accounts/{id}/chat", alice.getId()), body))
                    .andExpect(status().isBadRequest());
        }
        verify(actions, never()).chatMessage(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any());
    }

    @Test
    void a_real_account_other_than_the_owner_is_no_admin() throws Exception {
        real.setTwitchId("67890");

        mvc.perform(get(API + "/accounts"))
                .andExpect(jsonPath("$[1].admin").value(false));
    }

    @Test
    void a_picked_game_is_resolved_by_catapult() throws Exception {
        when(games.resolve(GetterConfig.Provider.STEAM, "Valheim"))
                .thenReturn(new GameSourceResolver.Resolution("892970", "Valheim", null));
        when(games.resolve(GetterConfig.Provider.XBOX, "Valheim"))
                .thenReturn(new GameSourceResolver.Resolution(null, "Valheim", "IGDB lists no Microsoft Store id"));

        mvc.perform(get(API + "/games/resolve").queryParam("provider", "STEAM").queryParam("name", " Valheim "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceId").value("892970"))
                .andExpect(jsonPath("$.reason").doesNotExist());
        mvc.perform(get(API + "/games/resolve").queryParam("provider", "XBOX").queryParam("name", "Valheim"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceId").doesNotExist())
                .andExpect(jsonPath("$.reason").value("IGDB lists no Microsoft Store id"));
        mvc.perform(get(API + "/games/resolve").queryParam("provider", "STEAM").queryParam("name", " "))
                .andExpect(status().isBadRequest());
    }

    @Test
    void games_are_searched_through_the_actions() throws Exception {
        when(actions.searchGames(alice, "val")).thenReturn(List.of(new TwitchCategory("1", "Valheim", "box")));

        mvc.perform(get(API + "/accounts/{id}/games", alice.getId()).queryParam("q", "val"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Valheim"));
    }

    @Test
    void state_shows_the_channel_as_catapult_and_the_simulation_see_it() throws Exception {
        registry.update(alice.getId(), data -> data.withLive(true).withCategory("27471", "Minecraft"));
        when(streamState.isLive(alice)).thenReturn(true);
        when(gameState.getLastKnownGame(alice)).thenReturn(Optional.of(
                new DetectedGame("892970", GameBinding.SourceType.STEAM, "Valheim")));

        mvc.perform(get(API + "/accounts/{id}/state", alice.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.live").value(true))
                .andExpect(jsonPath("$.botEnabled").value(true))
                .andExpect(jsonPath("$.detectedGame.name").value("Valheim"))
                .andExpect(jsonPath("$.categoryName").value("Minecraft"))
                .andExpect(jsonPath("$.data.live").value(true))
                .andExpect(jsonPath("$.data.installed[0].id").value("sim-ext-panel"));
    }

    @Test
    void accounts_are_listed_with_their_badges() throws Exception {
        registry.update(alice.getId(), data -> data.withModeratedChannelIds(List.of("12345")));

        mvc.perform(get(API + "/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].username").value("alice"))
                .andExpect(jsonPath("$[0].fictitious").value(true))
                .andExpect(jsonPath("$[0].admin").value(true))
                .andExpect(jsonPath("$[0].moderates[0]").value("enimaloc"))
                .andExpect(jsonPath("$[1].fictitious").value(false))
                // The real account app.owner-id names is the admin, as its login makes it
                .andExpect(jsonPath("$[1].admin").value(true));
    }

    @Test
    void fictitious_accounts_are_created_and_deleted() throws Exception {
        when(accounts.create(FictitiousIdentity.named("bob"), false, List.of(real.getId()), true)).thenReturn(account("mock-0000beef", "bob"));

        mvc.perform(write(post(API + "/accounts"),
                        "{\"username\":\"bob\",\"admin\":false,\"moderates\":[\"" + real.getId()
                                + "\"],\"botEnabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("bob"))
                .andExpect(jsonPath("$.fictitious").value(true));
        mvc.perform(delete(API + "/accounts/{id}", alice.getId()).header(MockPanelApiController.PANEL_HEADER, "1"))
                .andExpect(status().isNoContent());
        verify(accounts).delete(alice.getId());

        when(accounts.create(eq(FictitiousIdentity.named("alice")), any(Boolean.class), any(), any(Boolean.class)))
                .thenThrow(new IllegalArgumentException("The username alice is taken"));
        mvc.perform(write(post(API + "/accounts"), "{\"username\":\"alice\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void simulated_data_is_updated_field_by_field() throws Exception {
        mvc.perform(write(put(API + "/accounts/{id}/data", alice.getId()),
                        "{\"steamProfilePublic\":false,\"moderatedChannelIds\":[\"12345\"],"
                                + "\"installed\":[{\"can_activate\":true,\"id\":\"e1\",\"name\":\"Ext\","
                                + "\"type\":[\"panel\"],\"version\":\"2.0\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steamProfilePublic").value(false));

        var data = registry.data(alice.getId());
        assertThat(data.steamProfilePublic()).isFalse();
        assertThat(data.moderatedChannelIds()).containsExactly("12345");
        assertThat(data.installed()).singleElement().satisfies(e -> assertThat(e.id()).isEqualTo("e1"));
        // Untouched fields keep their value
        assertThat(data.currentCategoryName()).isEqualTo("Just Chatting");
    }

    @Test
    void the_catalogue_is_grouped_by_api() throws Exception {
        mvc.perform(get(API + "/calls"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].api").value("twitch.helix"))
                .andExpect(jsonPath("$[0].calls[0].key").value("twitch.helix.update-channel"))
                .andExpect(jsonPath("$[0].calls[0].scope").value("ACCOUNT"))
                .andExpect(jsonPath("$[?(@.api=='igdb')].calls[0].scope").value("GLOBAL"));
    }

    @Test
    void journal_lists_entries() throws Exception {
        journal.record(new SimulationJournal.Entry(Instant.now(), alice.getId(), "twitch.helix.update-channel",
                "PATCH /channels", "OK", "ok", 0));
        journal.record(new SimulationJournal.Entry(Instant.now(), null, "igdb.search", "search valheim", "REAL",
                "ok", 0));

        mvc.perform(get(API + "/journal"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get(API + "/journal").queryParam("account", alice.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].request").value("PATCH /channels"));
    }

    @Test
    void the_journal_streams() throws Exception {
        mvc.perform(get(API + "/journal/stream"))
                .andExpect(status().isOk())
                .andExpect(r -> assertThat(r.getRequest().isAsyncStarted()).isTrue());
    }

    @Test
    void api_is_404_for_a_remote_client() throws Exception {
        mvc.perform(get(API + "/accounts").header("X-Forwarded-For", "203.0.113.7"))
                .andExpect(status().isNotFound());
        mvc.perform(write(put(API + "/accounts/{id}/settings/{key}", alice.getId(), "twitch.helix.update-channel"),
                        "{\"mode\":\"ERROR\",\"httpStatus\":429}")
                        .with(r -> {
                            r.setRemoteAddr("203.0.113.7");
                            return r;
                        }))
                .andExpect(status().isNotFound());

        assertThat(registry.setting(alice.getId(), SimulatedCalls.TWITCH_HELIX_UPDATE_CHANNEL))
                .isEqualTo(CallSetting.ok());
    }

    /**
     * A page of another origin can post a form or a plain request to the loopback, but cannot add a header without
     * a CORS preflight, which nothing allows: a write without the panel's header is refused.
     */
    @Test
    void writes_without_the_panel_header_are_refused() throws Exception {
        mvc.perform(post(API + "/accounts/{id}/stop-playing", alice.getId()))
                .andExpect(status().isForbidden());
        mvc.perform(delete(API + "/accounts/{id}", alice.getId()))
                .andExpect(status().isForbidden());

        verify(actions, never()).stopPlaying(any());
        verify(accounts, never()).delete(any());
    }

    @Test
    void create_passes_the_typed_identity() throws Exception {
        UserAccount bob = account("m777", "bob");
        bob.setProfileImageUrl("https://cdn/b.png");
        bob.setSteamId("76561198000000003");
        when(accounts.create(new FictitiousIdentity("bob", "777", "https://cdn/b.png", "76561198000000003"), false,
                List.of(), true)).thenReturn(bob);

        mvc.perform(write(post(API + "/accounts"), "{\"username\":\"bob\",\"admin\":false,\"twitchId\":\"777\","
                        + "\"profileImageUrl\":\"https://cdn/b.png\",\"steamId\":\"76561198000000003\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.twitchId").value("m777"))
                .andExpect(jsonPath("$.profileImageUrl").value("https://cdn/b.png"))
                .andExpect(jsonPath("$.steamId").value("76561198000000003"))
                .andExpect(jsonPath("$.converted").value(false));
    }

    @Test
    void lookup_returns_the_twitch_user_or_a_404() throws Exception {
        when(twitchUsers.byLogin("alice")).thenReturn(Optional.of(
                new TwitchUserLookup.TwitchUser("123", "alice", "https://cdn/a.png")));
        when(twitchUsers.byLogin("nobody")).thenReturn(Optional.empty());

        mvc.perform(get(API + "/twitch/users").param("login", "alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("123"))
                .andExpect(jsonPath("$.profileImageUrl").value("https://cdn/a.png"));
        mvc.perform(get(API + "/twitch/users").param("login", "nobody"))
                .andExpect(status().isNotFound());
    }

    @Test
    void convert_revert_and_identity_answer_the_account_view() throws Exception {
        when(accounts.convert(real.getId())).thenAnswer(call -> {
            real.setTwitchId("m12345");
            return real;
        });
        when(accounts.isConverted(real.getId())).thenReturn(true);
        mvc.perform(write(post(API + "/accounts/{id}/convert", real.getId()), ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.twitchId").value("m12345"))
                .andExpect(jsonPath("$.fictitious").value(true))
                .andExpect(jsonPath("$.converted").value(true));

        when(accounts.revert(real.getId())).thenAnswer(call -> {
            real.setTwitchId("12345");
            return real;
        });
        when(accounts.isConverted(real.getId())).thenReturn(false);
        mvc.perform(write(post(API + "/accounts/{id}/revert", real.getId()), ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fictitious").value(false));

        when(accounts.updateIdentity(alice.getId(), new FictitiousIdentity("alicia", null, "", null)))
                .thenAnswer(call -> {
                    alice.setTwitchUsername("alicia");
                    return alice;
                });
        mvc.perform(write(put(API + "/accounts/{id}/identity", alice.getId()),
                        "{\"username\":\"alicia\",\"profileImageUrl\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alicia"));
    }

    @Test
    void the_new_writes_need_the_panel_header() throws Exception {
        mvc.perform(post(API + "/accounts/{id}/convert", real.getId())).andExpect(status().isForbidden());
        mvc.perform(post(API + "/accounts/{id}/revert", real.getId())).andExpect(status().isForbidden());
        mvc.perform(put(API + "/accounts/{id}/identity", alice.getId()).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isForbidden());
        verify(accounts, never()).convert(any());
        verify(accounts, never()).revert(any());
    }
}
