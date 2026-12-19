package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.channel.ChannelDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelListResponse;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingDto;
import fr.enimaloc.catapult.event.BotStateChangedEvent;
import fr.enimaloc.catapult.event.binding.CustomBindingsUpdatedEvent;
import fr.enimaloc.catapult.event.binding.GameChangedEvent;
import fr.enimaloc.catapult.monitoring.InteractionMetrics;
import fr.enimaloc.catapult.security.WebSecurityConfig;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.event.battlenet.BattleNetLinkEvent;
import fr.enimaloc.catapult.service.http.ApiClient;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ChannelEventStreamController.class)
@Import({WebSecurityConfig.class, InteractionMetrics.class, SimpleMeterRegistry.class, DirectSse.class})
class ChannelEventStreamControllerTest {

    @Autowired MockMvc mvc;
    @Autowired ChannelEventStreamController controller;
    @Autowired MeterRegistry registry;
    @MockitoBean ApiService apiService;

    private MvcResult subscribe(String username) throws Exception {
        return subscribe(username, loggedIn());
    }

    /** A logged-in session whose member can act on {@code usernames} (by default, every channel these tests follow). */
    private static MockHttpSession loggedIn(String... usernames) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(ApiClient.SESSION_JWT_KEY, "jwt");
        List<String> names = usernames.length > 0 ? List.of(usernames) : List.of("enimaloc", "closing");
        SessionChannels.remember(session, names.stream().map(ChannelEventStreamControllerTest::channel).toList());
        return session;
    }

    private static ChannelDto channel(String username) {
        return new ChannelDto(UUID.randomUUID(), "1", username, "img", false);
    }

    private MvcResult subscribe(String username, MockHttpSession session) throws Exception {
        return mvc.perform(get("/events/channel/{username}", username).session(session).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();
    }

    @Test
    void streamsEachChannelsEventsNamedAfterTheirType() throws Exception {
        MvcResult stream = subscribe("enimaloc");

        controller.onChannelUpdated(new GameChangedEvent("enimaloc", "b1", "STEAM", "Valheim"));
        controller.onChannelUpdated(new BotStateChangedEvent("enimaloc", false));

        String body = stream.getResponse().getContentAsString();
        assertThat(body)
                .contains("event:GameChangedEvent\ndata:{\"username\":\"enimaloc\",\"bindingId\":\"b1\",\"sourceType\":\"STEAM\",\"sourceName\":\"Valheim\"}")
                .contains("event:BotStateChangedEvent\ndata:{\"username\":\"enimaloc\",\"state\":false}");
    }

    /** A session whose JWT names its member's login, as catapult-api's do. */
    private static MockHttpSession member(String login) {
        MockHttpSession session = loggedIn("enimaloc");
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String claims = "{\"username\":\"" + login + "\"}";
        session.setAttribute(ApiClient.SESSION_JWT_KEY, encoder.encodeToString("{}".getBytes(StandardCharsets.UTF_8))
                + "." + encoder.encodeToString(claims.getBytes(StandardCharsets.UTF_8)) + ".sig");
        return session;
    }

    @Test
    void theCustomBindingsGoToTheOwnersStreams_aModeratorsGetTheEventWithoutThem() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        CustomBindingDto art = new CustomBindingDto(UUID.randomUUID(), "Art", "509660", "Art", List.of("Violence"),
                List.of(), true);

        controller.onChannelUpdated(new CustomBindingsUpdatedEvent("enimaloc", List.of(art), null, 5L));

        // with when catapult-api published it, for the page to drop one arriving after a newer one
        assertThat(owner.getResponse().getContentAsString()).contains("event:CustomBindingsUpdatedEvent")
                .contains("\"name\":\"Art\"", "\"ts\":5");
        assertThat(moderator.getResponse().getContentAsString())
                .contains("event:CustomBindingsUpdatedEvent\ndata:{\"username\":\"enimaloc\",\"bindings\":null,"
                        + "\"activeId\":null,\"ts\":null}")
                .doesNotContain("Art");
    }

    @Test
    void theBattleNetLinkGoesToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        BattleNetLinkEvent link = new BattleNetLinkEvent("enimaloc", "ACCEPTED", "Me#1", "Bot#2");

        controller.onChannelUpdated(link);

        assertThat(owner.getResponse().getContentAsString()).contains("event:BattleNetLinkEvent", "Me#1", "Bot#2");
        assertThat(moderator.getResponse().getContentAsString()).doesNotContain("BattleNetLinkEvent")
                .doesNotContain("Me#1").doesNotContain("Bot#2");
        assertThat(ChannelEventStreamController.forModerators(link)).isNull();
    }

    @Test
    void theRaidRecapGoesToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        var recap = new fr.enimaloc.catapult.event.RaidRecapEvent("enimaloc", "RaiderName", false,
                java.util.List.of(new fr.enimaloc.catapult.common.event.ChannelEvents.RecapLine("Just Chatting", null,
                        "45min")), "45min", false);

        controller.onChannelUpdated(recap);

        assertThat(owner.getResponse().getContentAsString()).contains("event:RaidRecapEvent", "RaiderName");
        assertThat(moderator.getResponse().getContentAsString()).doesNotContain("RaidRecapEvent")
                .doesNotContain("RaiderName");
        assertThat(ChannelEventStreamController.forModerators(recap)).isNull();
    }

    @Test
    void theSpeedrunAccountGoesToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        var changed = new fr.enimaloc.catapult.event.speedrun.SpeedrunAccountChangedEvent("enimaloc", "RunnerName",
                true, false, "KeyOwnerName", "KeyOwnerName", "https://www.speedrun.com/users/KeyOwnerName", "api_key");

        controller.onChannelUpdated(changed);

        assertThat(owner.getResponse().getContentAsString()).contains("event:SpeedrunAccountChangedEvent",
                "RunnerName", "KeyOwnerName");
        assertThat(moderator.getResponse().getContentAsString()).doesNotContain("SpeedrunAccountChangedEvent")
                .doesNotContain("RunnerName").doesNotContain("KeyOwnerName");
        assertThat(ChannelEventStreamController.forModerators(changed)).isNull();
    }

    @Test
    void theBlizzardSettingsGoToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        var changed = new fr.enimaloc.catapult.event.blizzard.BlizzardAccountChangedEvent("enimaloc", true, "eu", true, true, "eu:424242", "2026-11-20", true);

        controller.onChannelUpdated(changed);

        assertThat(owner.getResponse().getContentAsString()).contains("event:BlizzardAccountChangedEvent",
                "eu:424242");
        assertThat(moderator.getResponse().getContentAsString())
                .doesNotContain("BlizzardAccountChangedEvent").doesNotContain("eu:424242");
        assertThat(ChannelEventStreamController.forModerators(changed)).isNull();
    }

    @Test
    void theOsuLinkGoesToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        var changed = new fr.enimaloc.catapult.event.osu.OsuAccountChangedEvent("enimaloc", true, true,
                "Inspector4242", false, true, false);

        controller.onChannelUpdated(changed);

        assertThat(owner.getResponse().getContentAsString()).contains("event:OsuAccountChangedEvent",
                "Inspector4242");
        assertThat(moderator.getResponse().getContentAsString())
                .doesNotContain("OsuAccountChangedEvent").doesNotContain("Inspector4242");
        assertThat(ChannelEventStreamController.forModerators(changed)).isNull();
    }

    @Test
    void theBungieLinkGoesToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        var changed = new fr.enimaloc.catapult.event.bungie.BungieAccountChangedEvent("enimaloc", true, true,
                "Guardian#4242", false, false, true, false);

        controller.onChannelUpdated(changed);

        assertThat(owner.getResponse().getContentAsString()).contains("event:BungieAccountChangedEvent",
                "Guardian#4242");
        assertThat(moderator.getResponse().getContentAsString())
                .doesNotContain("BungieAccountChangedEvent").doesNotContain("Guardian#4242");
        assertThat(ChannelEventStreamController.forModerators(changed)).isNull();
    }

    @Test
    void theChessAccountsGoToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        var changed = new fr.enimaloc.catapult.event.chess.ChessAccountChangedEvent("enimaloc", "chessplayer", null);

        controller.onChannelUpdated(changed);

        assertThat(owner.getResponse().getContentAsString()).contains("event:ChessAccountChangedEvent",
                "chessplayer");
        assertThat(moderator.getResponse().getContentAsString())
                .doesNotContain("ChessAccountChangedEvent").doesNotContain("chessplayer");
        assertThat(ChannelEventStreamController.forModerators(changed)).isNull();
    }

    @Test
    void theRetroAchievementsAccountGoesToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        var changed = new fr.enimaloc.catapult.event.retroachievements.RetroAchievementsAccountChangedEvent("enimaloc", "RaPlayer",
                "https://retroachievements.org/user/RaPlayer", true, false, true);

        controller.onChannelUpdated(changed);

        assertThat(owner.getResponse().getContentAsString()).contains("event:RetroAchievementsAccountChangedEvent",
                "RaPlayer");
        assertThat(moderator.getResponse().getContentAsString())
                .doesNotContain("RetroAchievementsAccountChangedEvent").doesNotContain("RaPlayer");
        assertThat(ChannelEventStreamController.forModerators(changed)).isNull();
    }

    @Test
    void theEpicLinkGoesToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        fr.enimaloc.catapult.event.epic.EpicLinkEvent link =
                new fr.enimaloc.catapult.event.epic.EpicLinkEvent("enimaloc", "PENDING", "EpicMe", "EpicBot");

        controller.onChannelUpdated(link);

        assertThat(owner.getResponse().getContentAsString()).contains("event:EpicLinkEvent", "EpicMe", "EpicBot");
        assertThat(moderator.getResponse().getContentAsString()).doesNotContain("EpicLinkEvent")
                .doesNotContain("EpicMe").doesNotContain("EpicBot");
        assertThat(ChannelEventStreamController.forModerators(link)).isNull();
    }

    @Test
    void theAnkamaLinkGoesToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        fr.enimaloc.catapult.event.ankama.AnkamaLinkEvent link =
                new fr.enimaloc.catapult.event.ankama.AnkamaLinkEvent("enimaloc", "ACCEPTED", "Me#1", "Bot#2");

        controller.onChannelUpdated(link);

        assertThat(owner.getResponse().getContentAsString()).contains("event:AnkamaLinkEvent", "Me#1", "Bot#2");
        assertThat(moderator.getResponse().getContentAsString()).doesNotContain("AnkamaLinkEvent")
                .doesNotContain("Me#1").doesNotContain("Bot#2");
        assertThat(ChannelEventStreamController.forModerators(link)).isNull();
    }

    @Test
    void aChannelIsFollowedByItsLogin_whateverItsCase() throws Exception {
        MvcResult stream = subscribe("EnimaLoc");

        controller.onChannelUpdated(new BotStateChangedEvent("enimaloc", true));

        assertThat(stream.getResponse().getContentAsString()).contains("BotStateChangedEvent");
        assertThat(stream.getResponse().getHeader("X-Accel-Buffering")).isEqualTo("no");
    }

    @Test
    void otherChannelsEventsAreNotSent() throws Exception {
        MvcResult stream = subscribe("enimaloc");

        controller.onChannelUpdated(new BotStateChangedEvent("someone-else", true));

        assertThat(stream.getResponse().getContentAsString()).doesNotContain("BotStateChangedEvent");
    }

    @Test
    void everyOpenStreamOfTheChannelReceivesTheEvent() throws Exception {
        MvcResult first = subscribe("enimaloc");
        MvcResult second = subscribe("enimaloc");

        controller.onChannelUpdated(new BotStateChangedEvent("enimaloc", true));

        assertThat(first.getResponse().getContentAsString()).contains("BotStateChangedEvent");
        assertThat(second.getResponse().getContentAsString()).contains("BotStateChangedEvent");
    }

    @Test
    void eventsWithoutSubscribersAreDropped() {
        controller.onChannelUpdated(new BotStateChangedEvent("nobody", true));
    }

    @Test
    void shutdownCompletesTheOpenStreams() throws Exception {
        MvcResult stream = subscribe("closing");

        controller.onContextClosed(null);

        assertThat(stream.getAsyncResult(1000)).isNull();
    }

    @Test
    void aLoggedOutVisitor_cannotOpenAStream_norGetsASession() throws Exception {
        MvcResult result = mvc.perform(get("/events/channel/{username}", "enimaloc").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized()).andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
        assertThat(registry.get("catapult.web.sse.refused").tags("stream", "channel", "reason", "unauthenticated")
                .counter().count()).isPositive();
    }

    @Test
    void aSessionKeepsAtMostAFewStreams_closingItsOldest() throws Exception {
        MockHttpSession session = loggedIn();
        double evicted = evicted();
        MvcResult oldest = subscribe("enimaloc", session);
        for (int i = 1; i < SessionStreams.MAX_PER_SESSION; i++) subscribe("enimaloc", session);
        MvcResult newest = subscribe("enimaloc", session);
        assertThat(evicted()).isEqualTo(evicted + 1);

        controller.onChannelUpdated(new BotStateChangedEvent("enimaloc", true));

        assertThat(oldest.getAsyncResult(1000)).isNull();
        assertThat(oldest.getResponse().getContentAsString()).doesNotContain("BotStateChangedEvent");
        assertThat(newest.getResponse().getContentAsString()).contains("BotStateChangedEvent");
    }

    private double evicted() {
        var counter = registry.find("catapult.web.sse.evicted").tag("stream", "channel").counter();
        return counter == null ? 0 : counter.count();
    }

    @Test
    void openStreams_areGauged() throws Exception {
        double before = registry.get("catapult.web.sse.streams").tag("stream", "channel").gauge().value();
        subscribe("enimaloc", loggedIn());

        assertThat(registry.get("catapult.web.sse.streams").tag("stream", "channel").gauge().value()).isEqualTo(before + 1);
    }

    @Test
    void aChannelTheMemberNeitherOwnsNorModerates_cannotBeFollowed() throws Exception {
        when(apiService.channelList()).thenReturn(new ChannelListResponse("1", List.of(channel("enimaloc"))));

        mvc.perform(get("/events/channel/{username}", "someone-else").session(loggedIn("enimaloc"))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isForbidden());
        assertThat(registry.get("catapult.web.sse.refused").tags("stream", "channel", "reason", "forbidden")
                .counter().count()).isPositive();
    }

    @Test
    void aChannelMissingFromTheSessionsList_isCheckedWithTheApi_thenKept() throws Exception {
        MockHttpSession session = loggedIn("enimaloc");
        when(apiService.channelList()).thenReturn(new ChannelListResponse("1", List.of(channel("enimaloc"), channel("newly-moderated"))));

        subscribe("Newly-Moderated", session);
        subscribe("newly-moderated", session);

        verify(apiService, times(1)).channelList();
        assertThat(SessionChannels.of(session)).extracting(ChannelDto::twitchUsername).contains("newly-moderated");
    }

    @Test
    void anApiThatFails_grantsNothing() throws Exception {
        when(apiService.channelList()).thenReturn(null);

        mvc.perform(get("/events/channel/{username}", "someone-else").session(loggedIn("enimaloc"))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isForbidden());
    }

    @Test
    void theSupercellSettingsGoToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        var changed = fr.enimaloc.catapult.event.supercell.SupercellAccountChangedEvent.of("enimaloc", new fr.enimaloc.catapult.common.dto.channel.SupercellData(new fr.enimaloc.catapult.common.dto.channel.SupercellData.Game("#2PP", "Chief", true), null, null));

        controller.onChannelUpdated(changed);

        assertThat(owner.getResponse().getContentAsString()).contains("event:SupercellAccountChangedEvent", "#2PP");
        assertThat(moderator.getResponse().getContentAsString()).doesNotContain("#2PP");
        assertThat(ChannelEventStreamController.forModerators(changed)).isNull();
    }

    @Test
    void theRiotSettingsGoToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        var changed = new fr.enimaloc.catapult.event.riot.RiotAccountChangedEvent("enimaloc", "Catapult#EUW", "euw1",
                true);

        controller.onChannelUpdated(changed);

        assertThat(owner.getResponse().getContentAsString()).contains("event:RiotAccountChangedEvent", "Catapult#EUW");
        assertThat(moderator.getResponse().getContentAsString()).doesNotContain("Catapult#EUW");
        assertThat(ChannelEventStreamController.forModerators(changed)).isNull();
    }

    @Test
    void theFaceitSettingsGoToTheOwnersStreams_aModeratorsGetNothing() throws Exception {
        MvcResult owner = subscribe("enimaloc", member("EnimaLoc"));
        MvcResult moderator = subscribe("enimaloc", member("a-moderator"));
        var changed = new fr.enimaloc.catapult.event.faceit.FaceitAccountChangedEvent("enimaloc", "Catapult",
                "https://www.faceit.com/en/players/Catapult", true);

        controller.onChannelUpdated(changed);

        assertThat(owner.getResponse().getContentAsString()).contains("event:FaceitAccountChangedEvent", "Catapult");
        assertThat(moderator.getResponse().getContentAsString()).doesNotContain("FaceitAccountChangedEvent");
        assertThat(ChannelEventStreamController.forModerators(changed)).isNull();
    }
}
