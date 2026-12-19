package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.binding.CustomBindingDto;
import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingCurrentDto;
import fr.enimaloc.catapult.common.event.ChannelEvents;
import fr.enimaloc.catapult.event.BotStateChangedEvent;
import fr.enimaloc.catapult.event.ChannelConnectionChangedEvent;
import fr.enimaloc.catapult.event.ChannelLiveStateEvent;
import fr.enimaloc.catapult.event.ChannelSettingsUpdatedEvent;
import fr.enimaloc.catapult.event.DtddMappingChangedEvent;
import fr.enimaloc.catapult.event.binding.BindingDeletedEvent;
import fr.enimaloc.catapult.event.binding.BindingIgnoredStateEvent;
import fr.enimaloc.catapult.event.binding.BindingTitleEvent;
import fr.enimaloc.catapult.event.binding.BindingUpdatedEvent;
import fr.enimaloc.catapult.event.binding.CclStateEvent;
import fr.enimaloc.catapult.event.binding.CustomBindingChangedEvent;
import fr.enimaloc.catapult.event.binding.CustomBindingsUpdatedEvent;
import fr.enimaloc.catapult.event.binding.GameChangedEvent;
import fr.enimaloc.catapult.event.battlenet.BattleNetLinkEvent;
import fr.enimaloc.catapult.event.minecraft.MinecraftDisconnectedEvent;
import fr.enimaloc.catapult.event.minecraft.MinecraftSyncEvent;
import fr.enimaloc.catapult.event.steam.SteamConnectionStateEvent;
import fr.enimaloc.catapult.event.steam.SteamTokenDeletedEvent;
import fr.enimaloc.catapult.event.steam.SteamTokenSavedEvent;
import fr.enimaloc.catapult.event.tw.TwEnabledStateEvent;
import fr.enimaloc.catapult.event.tw.TwResetEvent;
import fr.enimaloc.catapult.event.tw.TwUpdatedEvent;
import fr.enimaloc.catapult.TestRedis;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** catapult-api's channel events, as catapult-api writes them, become the pages' own events. */
class ChannelEventRedisBridgeTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final UUID owner = UUID.randomUUID();
    private final String channel = ChannelEvents.REDIS_PREFIX + owner;

    /** The envelope RedisEventPublisher writes around {@code data}. */
    private String envelope(String name, Object data) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("name", name);
        envelope.put("data", data);
        envelope.put("ts", 1L);
        return JSON.writeValueAsString(envelope);
    }

    @Test
    void forwardsTheEvents_toThisInstancesListeners_byLowerCaseLogin() {
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);

        ChannelEventRedisBridge.forward(publisher, channel, envelope(ChannelEvents.BOT_TOGGLED,
                new ChannelEvents.BotToggled(owner.toString(), "Streamer", true)));

        verify(publisher).publishEvent(new BotStateChangedEvent("streamer", true));
    }

    @Test
    void raidRecap_reachesThePagesWithItsLines() {
        var lines = java.util.List.of(new ChannelEvents.RecapLine("Grand Theft Auto VI", "Grand Theft Auto VI", "2h"),
                new ChannelEvents.RecapLine("Just Chatting", null, "45min"));

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.RAID_RECAP_RECEIVED,
                new ChannelEvents.RaidRecapReceived(owner.toString(), "Streamer", "RaiderName", true, lines, "2h45",
                        true))))
                .containsExactly(new fr.enimaloc.catapult.event.RaidRecapEvent("streamer", "RaiderName", true, lines,
                        "2h45", true));
    }

    @Test
    void customBindings_theActiveOneChanged_andTheListUpdated() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.CUSTOM_BINDING_CHANGED,
                new ChannelEvents.CustomBindingChanged(owner.toString(), "Streamer", "b-1"))))
                .containsExactly(new CustomBindingChangedEvent("streamer", "b-1", 1L));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.CUSTOM_BINDING_CHANGED,
                new ChannelEvents.CustomBindingChanged(owner.toString(), "Streamer", null))))
                .containsExactly(new CustomBindingChangedEvent("streamer", null, 1L));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.CUSTOM_BINDINGS_UPDATED,
                new ChannelEvents.CustomBindingsUpdated(owner.toString(), "Streamer", null, null))))
                .containsExactly(new CustomBindingsUpdatedEvent("streamer", null, null, 1L));
    }

    @Test
    void customBindings_withoutTheEnvelopesTime_atNoKnownTime() {
        String body = JSON.writeValueAsString(Map.of("name", ChannelEvents.CUSTOM_BINDING_CHANGED,
                "data", new ChannelEvents.CustomBindingChanged(owner.toString(), "Streamer", "b-1")));

        assertThat(ChannelEventRedisBridge.events(channel, body))
                .containsExactly(new CustomBindingChangedEvent("streamer", "b-1", null));
    }

    @Test
    void customBindings_theListCarriesEveryBindingAndTheActiveOne() {
        CustomBindingDto art = new CustomBindingDto(UUID.randomUUID(), "Art", "509660", "Art", List.of("Violence"),
                List.of(), true);

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.CUSTOM_BINDINGS_UPDATED,
                new ChannelEvents.CustomBindingsUpdated(owner.toString(), "Streamer", List.of(art), art.id().toString()))))
                .containsExactly(new CustomBindingsUpdatedEvent("streamer", List.of(art), art.id().toString(), 1L));
    }

    /** Their schedule slots too, when they changed: the dashboard shows them in place. */
    @Test
    void customBindings_theListCarriesTheSchedulesWhenTheyChanged() {
        CustomBindingDto art = new CustomBindingDto(UUID.randomUUID(), "Art", "509660", "Art", List.of(), List.of(),
                false);
        var slot = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto(UUID.randomUUID(),
                java.time.LocalDateTime.parse("2026-11-10T20:00:00"), java.time.LocalDateTime.parse("2026-11-10T22:00:00"),
                "NONE", List.of(), null, "Europe/Paris", false, false, java.time.Instant.parse("2026-11-10T19:00:00Z"));

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.CUSTOM_BINDINGS_UPDATED,
                new ChannelEvents.CustomBindingsUpdated(owner.toString(), "Streamer", List.of(art), null,
                        Map.of(art.id(), List.of(slot))))))
                .containsExactly(new CustomBindingsUpdatedEvent("streamer", List.of(art), null, 1L,
                        Map.of(art.id(), List.of(slot))));
    }

    @Test
    void dtddMapping_theMappingAndWhetherAProposalIsPending() {
        DtddMappingCurrentDto current = new DtddMappingCurrentDto(7L, "Valheim", 0.8, false);

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.DTDD_MAPPING_CHANGED,
                new ChannelEvents.DtddMappingChanged(owner.toString(), "streamer", "42", current, true))))
                .containsExactly(new DtddMappingChangedEvent("streamer", "42", current, true, null, null));
    }

    @Test
    void liveState_gameAndGameCleared() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.STREAM_STATE_CHANGED,
                new ChannelEvents.StreamStateChanged(owner.toString(), "streamer", true))))
                .containsExactly(new ChannelLiveStateEvent("streamer", true));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.GAME_DETECTED,
                new ChannelEvents.GameDetected(owner.toString(), "streamer", "b1", "Halo", "XBOX"))))
                .containsExactly(new GameChangedEvent("streamer", "b1", "XBOX", "Halo"));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.GAME_CLEARED,
                new ChannelEvents.GameCleared(owner.toString(), "streamer"))))
                .containsExactly(new GameChangedEvent("streamer", null, null, null));
    }

    @Test
    void aBinding_becomesEachOfItsEvents() {
        BindingDto binding = new BindingDto("b1", "AUTO", "STEAM", "Doom", "7", "DOOM", true, false,
                Set.of("ccl1"), true, true, Set.of("tw1"));

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.BINDING_UPSERTED,
                new ChannelEvents.BindingUpserted(owner.toString(), "streamer", binding)))).containsExactly(
                new BindingUpdatedEvent("streamer", "b1", "7", "DOOM", Set.of("ccl1")),
                new CclStateEvent("streamer", "b1", false),
                new BindingIgnoredStateEvent("streamer", "b1", true),
                new BindingTitleEvent("streamer", "b1", ""),
                new TwEnabledStateEvent("streamer", "b1", true),
                new TwUpdatedEvent("streamer", "b1", Set.of("tw1")));
    }

    @Test
    void aBindingsOwnTitle_isItsTitleEvent() {
        BindingDto binding = new BindingDto("b1", "AUTO", "STEAM", "Doom", "7", "DOOM", false, true,
                Set.of(), true, false, Set.of(), null, List.of(), "{{GAME}} nightmare");

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.BINDING_UPSERTED,
                new ChannelEvents.BindingUpserted(owner.toString(), "streamer", binding))))
                .contains(new BindingTitleEvent("streamer", "b1", "{{GAME}} nightmare"));
    }

    @Test
    void aBindingWithoutTwOverride_isReset() {
        BindingDto binding = new BindingDto("b1", "AUTO", "STEAM", "Doom", "7", "DOOM", false, true,
                Set.of(), false, false, Set.of("auto"));

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.BINDING_UPSERTED,
                new ChannelEvents.BindingUpserted(owner.toString(), "streamer", binding))))
                .contains(new TwResetEvent("streamer", "b1", Set.of("auto")), new TwEnabledStateEvent("streamer", "b1", false));
    }

    @Test
    void deletionSettingsAndDtdd() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.BINDING_DELETED,
                new ChannelEvents.BindingDeleted(owner.toString(), "streamer", "b1"))))
                .containsExactly(new BindingDeletedEvent("streamer", "b1"));
        ChannelEvents.Settings settings = new ChannelEvents.Settings(new ChannelEvents.Settings.Ccl(true, Set.of()),
                new ChannelEvents.Settings.Tw(false, Set.of()), null, null, null, null);
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.SETTINGS_UPDATED,
                new ChannelEvents.SettingsUpdated(owner.toString(), "streamer", settings))))
                .containsExactly(new ChannelSettingsUpdatedEvent("streamer", settings));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.DTDD_MAPPING_CHANGED,
                new ChannelEvents.DtddMappingChanged(owner.toString(), "streamer", null, null, null))))
                .containsExactly(new DtddMappingChangedEvent("streamer"));
    }

    @Test
    void steamProfile_andConnections() {
        ChannelEvents.SteamProfile profile = new ChannelEvents.SteamProfile(true, true, false, true, null, true, true);
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.STEAM_PROFILE_CHANGED,
                new ChannelEvents.SteamProfileChanged(owner.toString(), "streamer", profile)))).containsExactly(
                new SteamConnectionStateEvent("streamer", true, true, false, true),
                new SteamTokenSavedEvent("streamer", true));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.CONNECTION_CHANGED,
                new ChannelEvents.ConnectionChanged(owner.toString(), "streamer", "STEAM", false, null)))).containsExactly(
                new ChannelConnectionChangedEvent("streamer", "STEAM", false),
                new SteamConnectionStateEvent("streamer", false, false, false, false));
        ChannelEvents.SteamProfile noToken = new ChannelEvents.SteamProfile(true, false, false, false, null, false, false);
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.STEAM_PROFILE_CHANGED,
                new ChannelEvents.SteamProfileChanged(owner.toString(), "streamer", noToken))))
                .contains(new SteamTokenDeletedEvent("streamer"));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.CONNECTION_CHANGED,
                new ChannelEvents.ConnectionChanged(owner.toString(), "streamer", "STEAM", true, noToken)))).containsExactly(
                new ChannelConnectionChangedEvent("streamer", "STEAM", true),
                new SteamConnectionStateEvent("streamer", true, false, false, false),
                new SteamTokenDeletedEvent("streamer"));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.CONNECTION_CHANGED,
                new ChannelEvents.ConnectionChanged(owner.toString(), "streamer", "DISCORD", false, null))))
                .containsExactly(new ChannelConnectionChangedEvent("streamer", "DISCORD", false));
    }

    @Test
    void minecraftLink() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.MINECRAFT_LINK_CHANGED,
                new ChannelEvents.MinecraftLinkChanged(owner.toString(), "streamer", "LINKED", "jeb_"))))
                .containsExactly(new MinecraftSyncEvent("streamer", "LINKED", "jeb_"));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.MINECRAFT_LINK_CHANGED,
                new ChannelEvents.MinecraftLinkChanged(owner.toString(), "streamer", "NONE", null))))
                .containsExactly(new MinecraftDisconnectedEvent("streamer"));
    }

    @Test
    void bridgeRelaysSpeedrunAccountChanged() {
        var account = new fr.enimaloc.catapult.common.dto.channel.SpeedrunData("n1", true, false, "KeyOwner", "KeyOwner",
                "https://www.speedrun.com/users/KeyOwner", "api_key");

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.SPEEDRUN_ACCOUNT_CHANGED,
                new ChannelEvents.SpeedrunAccountChanged(owner.toString(), "streamer", account))))
                .containsExactly(new fr.enimaloc.catapult.event.speedrun.SpeedrunAccountChangedEvent("streamer", "n1",
                        true, false, "KeyOwner", "KeyOwner", "https://www.speedrun.com/users/KeyOwner", "api_key"));
    }

    @Test
    void bridgeRelaysRetroAchievementsAccountChanged() {
        var account = new fr.enimaloc.catapult.common.dto.channel.RetroAchievementsData("Bob", "https://retroachievements.org/user/Bob",
                true, false, true);

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.RETROACHIEVEMENTS_ACCOUNT_CHANGED,
                new ChannelEvents.RetroAchievementsAccountChanged(owner.toString(), "streamer", account))))
                .containsExactly(new fr.enimaloc.catapult.event.retroachievements.RetroAchievementsAccountChangedEvent("streamer", "Bob",
                        "https://retroachievements.org/user/Bob", true, false, true));
    }

    @Test
    void bridgeRelaysOsuAccountChanged() {
        var account = fr.enimaloc.catapult.common.dto.channel.OsuAccountData.unlinked(true);

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.OSU_ACCOUNT_CHANGED,
                new ChannelEvents.OsuAccountChanged(owner.toString(), "streamer", account))))
                .containsExactly(new fr.enimaloc.catapult.event.osu.OsuAccountChangedEvent("streamer", false,
                        false, "", false, true, true));
    }

    @Test
    void bridgeRelaysBungieAccountChanged() {
        var account = fr.enimaloc.catapult.common.dto.channel.BungieAccountData.unlinked(true);

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.BUNGIE_ACCOUNT_CHANGED,
                new ChannelEvents.BungieAccountChanged(owner.toString(), "streamer", account))))
                .containsExactly(new fr.enimaloc.catapult.event.bungie.BungieAccountChangedEvent("streamer", false,
                        false, "", false, false, true, true));
    }

    @Test
    void bridgeRelaysBlizzardAccountChanged() {
        var account = new fr.enimaloc.catapult.common.dto.channel.BlizzardStatsData(true, "eu", false, List.of(), null, true);

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.BLIZZARD_ACCOUNT_CHANGED,
                new ChannelEvents.BlizzardAccountChanged(owner.toString(), "streamer", account))))
                .containsExactly(new fr.enimaloc.catapult.event.blizzard.BlizzardAccountChangedEvent("streamer", true, "eu", false, false, null, "", true));
    }

    @Test
    void bridgeRelaysChessAccountChanged() {
        var account = new fr.enimaloc.catapult.common.dto.channel.ChessData("hikaru", "DrNykterstein");

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.CHESS_ACCOUNT_CHANGED,
                new ChannelEvents.ChessAccountChanged(owner.toString(), "streamer", account))))
                .containsExactly(new fr.enimaloc.catapult.event.chess.ChessAccountChangedEvent("streamer", "hikaru", "DrNykterstein"));
    }

    @Test
    void bridgeDropsAChessEventWithoutItsData() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.CHESS_ACCOUNT_CHANGED,
                new ChannelEvents.ChessAccountChanged(owner.toString(), "streamer", null)))).isEmpty();
    }

    @Test
    void bridgeDropsABlizzardEventWithoutItsData() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.BLIZZARD_ACCOUNT_CHANGED,
                new ChannelEvents.BlizzardAccountChanged(owner.toString(), "streamer", null)))).isEmpty();
    }

    @Test
    void bridgeDropsARetroAchievementsEventWithoutItsData() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.RETROACHIEVEMENTS_ACCOUNT_CHANGED,
                new ChannelEvents.RetroAchievementsAccountChanged(owner.toString(), "streamer", null)))).isEmpty();
    }

    @Test
    void bridgeDropsASpeedrunEventWithoutItsData() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.SPEEDRUN_ACCOUNT_CHANGED,
                new ChannelEvents.SpeedrunAccountChanged(owner.toString(), "streamer", null)))).isEmpty();
    }

    @Test
    void bridgeRelaysEpicLinkChanged() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.EPIC_LINK_CHANGED,
                new ChannelEvents.EpicLinkChanged(owner.toString(), "streamer", "PENDING", "Me", "Bot"))))
                .containsExactly(new fr.enimaloc.catapult.event.epic.EpicLinkEvent("streamer", "PENDING", "Me", "Bot"));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.EPIC_LINK_CHANGED,
                new ChannelEvents.EpicLinkChanged(owner.toString(), "streamer", "NONE", null, null))))
                .containsExactly(new fr.enimaloc.catapult.event.epic.EpicLinkEvent("streamer", "NONE", null, null));
    }

    @Test
    void bridgeRelaysAnkamaLinkChanged() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.ANKAMA_LINK_CHANGED,
                new ChannelEvents.AnkamaLinkChanged(owner.toString(), "streamer", "PENDING", "Me#1", "Bot#2"))))
                .containsExactly(new fr.enimaloc.catapult.event.ankama.AnkamaLinkEvent("streamer", "PENDING", "Me#1", "Bot#2"));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.ANKAMA_LINK_CHANGED,
                new ChannelEvents.AnkamaLinkChanged(owner.toString(), "streamer", "NONE", null, null))))
                .containsExactly(new fr.enimaloc.catapult.event.ankama.AnkamaLinkEvent("streamer", "NONE", null, null));
    }

    @Test
    void bridgeRelaysBattleNetLinkChanged() {
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.BATTLENET_LINK_CHANGED,
                new ChannelEvents.BattleNetLinkChanged(owner.toString(), "streamer", "ACCEPTED", "Me#1", "Bot#2"))))
                .containsExactly(new BattleNetLinkEvent("streamer", "ACCEPTED", "Me#1", "Bot#2"));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.BATTLENET_LINK_CHANGED,
                new ChannelEvents.BattleNetLinkChanged(owner.toString(), "streamer", "NONE", null, null))))
                .containsExactly(new BattleNetLinkEvent("streamer", "NONE", null, null));
    }

    @Test
    void ignoresUnknownEvents_otherChannels_andGarbage() {
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        ChannelEventRedisBridge.forward(publisher, channel, "{\"name\":\"something.else\",\"data\":{\"channelLogin\":\"s\"}}");
        ChannelEventRedisBridge.forward(publisher, "catapult:events:twitchat:" + owner,
                "{\"name\":\"bot.toggled\",\"data\":{\"channelLogin\":\"s\",\"enabled\":true}}");
        ChannelEventRedisBridge.forward(publisher, ChannelEvents.REDIS_PREFIX + "not-a-uuid",
                "{\"name\":\"bot.toggled\",\"data\":{\"channelLogin\":\"s\",\"enabled\":true}}");
        ChannelEventRedisBridge.forward(publisher, channel, "{oops");
        ChannelEventRedisBridge.forward(publisher, channel, "{\"name\":\"bot.toggled\"}");
        // No login to route it by: catapult-web keys its streams by login.
        ChannelEventRedisBridge.forward(publisher, channel, "{\"name\":\"bot.toggled\",\"data\":{\"enabled\":true}}");
        ChannelEventRedisBridge.forward(publisher, channel,
                "{\"name\":\"binding.upserted\",\"data\":{\"channelLogin\":\"s\"}}");
        verifyNoInteractions(publisher);
    }

    private final ChannelEventRedisBridge bridge = new ChannelEventRedisBridge();
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private LettuceConnectionFactory redis;
    private RedisMessageListenerContainer listener;

    /** This instance's listener on {@code redis}, started the way its context would start it. */
    private void listen(LettuceConnectionFactory redis) throws Exception {
        this.redis = redis;
        listener = TestRedis.prepared(bridge.channelEventListener(redis, events));
        bridge.startChannelEventListener(listener).run(new DefaultApplicationArguments());
    }

    @AfterEach
    void stopListening() throws Exception {
        if (listener != null) listener.destroy();
        if (redis != null) redis.destroy();
    }

    @Test
    void throughRedis_anOwnersChannelEvent_reachesThisInstancesPages() throws Exception {
        listen(TestRedis.up());

        new StringRedisTemplate(redis).convertAndSend(channel, envelope(ChannelEvents.STREAM_STATE_CHANGED,
                new ChannelEvents.StreamStateChanged(owner.toString(), "Streamer", true)));

        verify(events, timeout(5_000)).publishEvent(new ChannelLiveStateEvent("streamer", true));
    }

    @Test
    void throughRedis_garbage_andTheOtherEventChannels_reachNoPage() throws Exception {
        listen(TestRedis.up());
        StringRedisTemplate publisher = new StringRedisTemplate(redis);
        String toggled = envelope(ChannelEvents.BOT_TOGGLED, new ChannelEvents.BotToggled(owner.toString(), "s", true));

        publisher.convertAndSend(channel, "{oops");
        publisher.convertAndSend(ChannelEvents.REDIS_PREFIX + "not-a-uuid", toggled);
        publisher.convertAndSend("catapult:events:user:" + owner, toggled);
        publisher.convertAndSend(channel, toggled);

        verify(events, timeout(5_000)).publishEvent(new BotStateChangedEvent("s", true));
        verify(events, after(300).times(1)).publishEvent(any(Object.class));
    }

    @Test
    void aRedisDownAtBoot_costsTheLiveEvents_notTheBoot() {
        redis = TestRedis.down();
        listener = TestRedis.prepared(bridge.channelEventListener(redis, events));

        assertThatCode(() -> bridge.startChannelEventListener(listener).run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void bridgeRelaysSupercellAccountChanged_andRefusesOneWithoutAccount() {
        var account = new fr.enimaloc.catapult.common.dto.channel.SupercellData(new fr.enimaloc.catapult.common.dto.channel.SupercellData.Game("#2PP", "Chief", true), null, null);

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.SUPERCELL_ACCOUNT_CHANGED,
                new ChannelEvents.SupercellAccountChanged(owner.toString(), "streamer", account))))
                .containsExactly(fr.enimaloc.catapult.event.supercell.SupercellAccountChangedEvent.of("streamer", account));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.SUPERCELL_ACCOUNT_CHANGED,
                new ChannelEvents.SupercellAccountChanged(owner.toString(), "streamer", null)))).isEmpty();
    }

    @Test
    void bridgeRelaysRiotAccountChanged() {
        var account = new fr.enimaloc.catapult.common.dto.channel.RiotData("Catapult#EUW", "euw1", true);

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.RIOT_ACCOUNT_CHANGED,
                new ChannelEvents.RiotAccountChanged(owner.toString(), "streamer", account))))
                .containsExactly(new fr.enimaloc.catapult.event.riot.RiotAccountChangedEvent("streamer",
                        "Catapult#EUW", "euw1", true));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.RIOT_ACCOUNT_CHANGED,
                new ChannelEvents.RiotAccountChanged(owner.toString(), "streamer",
                        new fr.enimaloc.catapult.common.dto.channel.RiotData(null, null, false)))))
                .containsExactly(new fr.enimaloc.catapult.event.riot.RiotAccountChangedEvent("streamer", "", "",
                        false));
    }

    @Test
    void bridgeRelaysFaceitAccountChanged_andDropsItWithoutItsData() {
        var account = new fr.enimaloc.catapult.common.dto.channel.FaceitData("Catapult",
                "https://www.faceit.com/en/players/Catapult", true);

        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.FACEIT_ACCOUNT_CHANGED,
                new ChannelEvents.FaceitAccountChanged(owner.toString(), "streamer", account))))
                .containsExactly(new fr.enimaloc.catapult.event.faceit.FaceitAccountChangedEvent("streamer",
                        "Catapult", "https://www.faceit.com/en/players/Catapult", true));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.FACEIT_ACCOUNT_CHANGED,
                new ChannelEvents.FaceitAccountChanged(owner.toString(), "streamer",
                        new fr.enimaloc.catapult.common.dto.channel.FaceitData(null, null, false)))))
                .containsExactly(new fr.enimaloc.catapult.event.faceit.FaceitAccountChangedEvent("streamer", "", "",
                        false));
        assertThat(ChannelEventRedisBridge.events(channel, envelope(ChannelEvents.FACEIT_ACCOUNT_CHANGED,
                new ChannelEvents.FaceitAccountChanged(owner.toString(), "streamer", null)))).isEmpty();
    }
}
