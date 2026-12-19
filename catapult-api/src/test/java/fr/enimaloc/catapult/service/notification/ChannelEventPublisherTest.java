package fr.enimaloc.catapult.service.notification;

import fr.enimaloc.catapult.common.dto.channel.BlizzardStatsData;
import fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingDto;
import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingCurrentDto;
import fr.enimaloc.catapult.common.event.ChannelEvents;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.binding.CustomBinding;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.service.connections.ProviderConnectionsDto;
import fr.enimaloc.catapult.service.connections.SteamProfileDto;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChannelEventPublisherTest {

    private final RedisEventPublisher redis = mock(RedisEventPublisher.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final GameBindingRepository bindings = mock(GameBindingRepository.class);
    private final ChannelEventPublisher publisher = new ChannelEventPublisher(redis, accounts, bindings);
    private final UUID ownerId = UUID.randomUUID();
    private UserAccount owner;

    @BeforeEach
    void setUp() {
        owner = new UserAccount();
        owner.setId(ownerId);
        owner.setTwitchUsername("StreamerName");
        when(accounts.findById(ownerId)).thenReturn(Optional.of(owner));
    }

    private Object published(String name) {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(redis).publishChannel(eq(ownerId), eq(name), captor.capture());
        return captor.getValue();
    }

    @Test
    void everyPayload_namesTheChannelByIdAndLowerCaseLogin() {
        publisher.botToggled(ownerId, true);

        assertThat(published(ChannelEvents.BOT_TOGGLED))
                .isEqualTo(new ChannelEvents.BotToggled(ownerId.toString(), "streamername", true));
    }

    @Test
    void raidRecapReceived_publishesTheRecapLinesFormatted() {
        SessionRecap recap = new SessionRecap(List.of(
                new SessionRecap.Line("Just Chatting", null, Duration.ofMinutes(45)),
                new SessionRecap.Line("Grand Theft Auto VI", "Grand Theft Auto VI", Duration.ofHours(2))),
                Duration.ofMinutes(165));

        publisher.raidRecapReceived(ownerId, "RaiderA", true, recap, true);

        assertThat(published(ChannelEvents.RAID_RECAP_RECEIVED)).isEqualTo(new ChannelEvents.RaidRecapReceived(
                ownerId.toString(), "streamername", "RaiderA", true, List.of(
                new ChannelEvents.RecapLine("Just Chatting", null, "45min"),
                new ChannelEvents.RecapLine("Grand Theft Auto VI", "Grand Theft Auto VI", "2h")),
                "2h45", true));
    }

    @Test
    void unknownOwner_publishesNothing() {
        publisher.streamStateChanged(UUID.randomUUID(), true);

        verify(redis, never()).publishChannel(any(), anyString(), any());
    }

    @Test
    void bindingUpserted_publishesTheBindingsWholeState() {
        GameBinding binding = new GameBinding();
        binding.setId(UUID.randomUUID());
        binding.setSourceType(GameBinding.SourceType.STEAM);
        binding.setSourceName("Skyrim");
        binding.setTwitchGameId("42");
        binding.setTwitchGameName("Skyrim");
        binding.setStatus(GameBinding.Status.AUTO);
        binding.getCcls().add("ccl1");
        binding.setTwOverride(true);
        binding.getTws().add("tw1");

        publisher.bindingUpserted(ownerId, binding);

        assertThat(published(ChannelEvents.BINDING_UPSERTED)).isEqualTo(new ChannelEvents.BindingUpserted(
                ownerId.toString(), "streamername", new BindingDto(binding.getId().toString(), "AUTO", "STEAM",
                "Skyrim", "42", "Skyrim", false, true, Set.of("ccl1"), true, true, Set.of("tw1"))));
    }

    @Test
    void gameDetected_carriesTheBindingOfThatGame() {
        GameBinding binding = new GameBinding();
        binding.setId(UUID.randomUUID());
        DetectedGame game = new DetectedGame("570", GameBinding.SourceType.STEAM, "Dota 2");
        when(bindings.findByUserAndSourceIdAndSourceType(owner, "570", GameBinding.SourceType.STEAM))
                .thenReturn(Optional.of(binding));

        publisher.gameDetected(ownerId, game);

        assertThat(published(ChannelEvents.GAME_DETECTED)).isEqualTo(new ChannelEvents.GameDetected(
                ownerId.toString(), "streamername", binding.getId().toString(), "Dota 2", "STEAM"));
    }

    @Test
    void gameDetected_withoutAGame_clearsIt() {
        publisher.gameDetected(ownerId, null);

        assertThat(published(ChannelEvents.GAME_CLEARED))
                .isEqualTo(new ChannelEvents.GameCleared(ownerId.toString(), "streamername"));
    }

    @Test
    void settingsUpdated_publishesEachPanel() {
        UserSettings settings = new UserSettings();
        settings.setCclFeatureEnabled(true);
        settings.getBlockedCcls().clear();
        settings.getBlockedCcls().add("ccl1");
        settings.setNoGameTwitchGameName("Just Chatting");
        settings.setRaidRestoreGameMinutes(20);
        settings.setTitleFeatureEnabled(true);
        settings.setTitleTemplate("Playing {{GAME}}");

        publisher.settingsUpdated(ownerId, settings);

        ChannelEvents.SettingsUpdated payload = (ChannelEvents.SettingsUpdated) published(ChannelEvents.SETTINGS_UPDATED);
        assertThat(payload.settings().ccl()).isEqualTo(new ChannelEvents.Settings.Ccl(true, Set.of("ccl1")));
        assertThat(payload.settings().noGame().twitchGameName()).isEqualTo("Just Chatting");
        assertThat(payload.settings().raid()).isEqualTo(new ChannelEvents.Settings.Raid(20));
        assertThat(payload.settings().title()).isEqualTo(new ChannelEvents.Settings.Title(true, "Playing {{GAME}}"));
    }

    @Test
    void steamProfileChanged_publishesTheProfile() {
        publisher.steamProfileChanged(ownerId, new SteamProfileDto(true, false, true, false, 15L, true, false));

        assertThat(published(ChannelEvents.STEAM_PROFILE_CHANGED)).isEqualTo(new ChannelEvents.SteamProfileChanged(
                ownerId.toString(), "streamername", new ChannelEvents.SteamProfile(true, false, true, false, 15L, true, false)));
    }

    @Test
    void connectionChanged_publishesTheProvidersState() {
        publisher.connectionChanged(ownerId, new ProviderConnectionsDto("TWITCH", false, null));

        assertThat(published(ChannelEvents.CONNECTION_CHANGED)).isEqualTo(
                new ChannelEvents.ConnectionChanged(ownerId.toString(), "streamername", "TWITCH", false, null));
    }

    @Test
    void minecraftLinkChanged_publishesTheLinkState() {
        publisher.minecraftLinkChanged(ownerId, "PENDING", "jeb_");

        assertThat(published(ChannelEvents.MINECRAFT_LINK_CHANGED)).isEqualTo(
                new ChannelEvents.MinecraftLinkChanged(ownerId.toString(), "streamername", "PENDING", "jeb_"));
    }

    @Test
    void blizzardAccountChanged_publishesTheCardsData() {
        var account = new BlizzardStatsData(true, "eu", true,
                List.of(new BlizzardStatsData.WowCharacterOption("eu:1", "A")),
                "eu:1", true);

        publisher.blizzardAccountChanged(ownerId, account);

        assertThat(published(ChannelEvents.BLIZZARD_ACCOUNT_CHANGED)).isEqualTo(
                new ChannelEvents.BlizzardAccountChanged(ownerId.toString(), "streamername", account));
    }

    @Test
    void riotAccountChanged_publishesTheCardsData() {
        var account = new fr.enimaloc.catapult.common.dto.channel.RiotData("Catapult#EUW", "euw1", true);

        publisher.riotAccountChanged(ownerId, account);

        assertThat(published(ChannelEvents.RIOT_ACCOUNT_CHANGED)).isEqualTo(
                new ChannelEvents.RiotAccountChanged(ownerId.toString(), "streamername", account));
    }

    @Test
    void retroAchievementsAccountChanged_publishesTheCardsData() {
        var account = new fr.enimaloc.catapult.common.dto.channel.RetroAchievementsData("Scott",
                "https://retroachievements.org/user/Scott", true, false, true);

        publisher.retroAchievementsAccountChanged(ownerId, account);

        assertThat(published(ChannelEvents.RETROACHIEVEMENTS_ACCOUNT_CHANGED)).isEqualTo(
                new ChannelEvents.RetroAchievementsAccountChanged(ownerId.toString(), "streamername", account));
    }

    @Test
    void faceitAccountChanged_publishesTheCardsData() {
        var account = new fr.enimaloc.catapult.common.dto.channel.FaceitData("Catapult",
                "https://www.faceit.com/en/players/Catapult", true);

        publisher.faceitAccountChanged(ownerId, account);

        assertThat(published(ChannelEvents.FACEIT_ACCOUNT_CHANGED)).isEqualTo(
                new ChannelEvents.FaceitAccountChanged(ownerId.toString(), "streamername", account));
    }

    @Test
    void speedrunAccountChanged_publishesTheCardsData() {
        var account = new fr.enimaloc.catapult.common.dto.channel.SpeedrunData("n1", true, false, "KeyOwner",
                "KeyOwner", "https://www.speedrun.com/users/KeyOwner", "api_key");

        publisher.speedrunAccountChanged(ownerId, account);

        assertThat(published(ChannelEvents.SPEEDRUN_ACCOUNT_CHANGED)).isEqualTo(
                new ChannelEvents.SpeedrunAccountChanged(ownerId.toString(), "streamername", account));
    }

    @Test
    void battleNetLinkChanged_publishesTheLinkState() {
        publisher.battleNetLinkChanged(ownerId, "PENDING", "Streamer#2928", "CatapultBot#1234");

        assertThat(published(ChannelEvents.BATTLENET_LINK_CHANGED)).isEqualTo(
                new ChannelEvents.BattleNetLinkChanged(ownerId.toString(), "streamername", "PENDING",
                        "Streamer#2928", "CatapultBot#1234"));
    }

    @Test
    void ankamaLinkChanged_publishesTheLinkState() {
        publisher.publishAnkamaLinkChanged(ownerId, new AnkamaLinkStateResponse("PENDING", "Enimaloc#6094", "Bot#1"));

        assertThat(published(ChannelEvents.ANKAMA_LINK_CHANGED)).isEqualTo(
                new ChannelEvents.AnkamaLinkChanged(ownerId.toString(), "streamername", "PENDING", "Enimaloc#6094",
                        "Bot#1"));
    }

    @Test
    void customBindingChanged_publishesTheActiveOne() {
        UUID active = UUID.randomUUID();
        publisher.customBindingChanged(ownerId, active);
        assertThat(published(ChannelEvents.CUSTOM_BINDING_CHANGED)).isEqualTo(
                new ChannelEvents.CustomBindingChanged(ownerId.toString(), "streamername", active.toString()));
    }

    @Test
    void customBindingChanged_deactivated_publishesNull() {
        publisher.customBindingChanged(ownerId, null);
        assertThat(published(ChannelEvents.CUSTOM_BINDING_CHANGED)).isEqualTo(
                new ChannelEvents.CustomBindingChanged(ownerId.toString(), "streamername", null));
    }

    @Test
    void customBindingsUpdated_publishesTheBindingsAndTheActiveOne() {
        CustomBinding art = new CustomBinding();
        art.setId(UUID.randomUUID());
        art.setName("Art");
        art.setTwitchGameId("509660");
        art.setTwitchGameName("Art");
        art.setCcls(new HashSet<>(Set.of("ProfanityVulgarity", "DrugsIntoxication")));
        art.setTws(new HashSet<>(Set.of("chill", "calm")));
        art.setUninterruptible(true);
        art.setTitle("{{GAME}} doodles");

        publisher.customBindingsUpdated(ownerId, List.of(art), art.getId());

        assertThat(published(ChannelEvents.CUSTOM_BINDINGS_UPDATED)).isEqualTo(
                new ChannelEvents.CustomBindingsUpdated(ownerId.toString(), "streamername", List.of(
                        new CustomBindingDto(art.getId(), "Art", "509660", "Art",
                                List.of("DrugsIntoxication", "ProfanityVulgarity"), List.of("calm", "chill"), true,
                                "{{GAME}} doodles")),
                        art.getId().toString()));
    }

    @Test
    void customBindingsUpdated_withoutActiveOne() {
        publisher.customBindingsUpdated(ownerId, List.of(), null);

        assertThat(published(ChannelEvents.CUSTOM_BINDINGS_UPDATED)).isEqualTo(
                new ChannelEvents.CustomBindingsUpdated(ownerId.toString(), "streamername", List.of(), null));
    }

    @Test
    void customBindingSchedulesUpdated_publishesTheStatesBindingsWithTheirSchedules() {
        UUID art = UUID.randomUUID();
        var binding = new CustomBindingDto(art, "Art", "509660", "Art", List.of(), List.of(), false);
        var slot = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto(UUID.randomUUID(),
                java.time.LocalDateTime.parse("2026-11-10T20:00:00"), java.time.LocalDateTime.parse("2026-11-10T22:00:00"),
                "NONE", List.of(), null, "Europe/Paris", false, false, null);
        var state = new fr.enimaloc.catapult.common.dto.binding.CustomBindingsStateDto(true, List.of(binding), art,
                null, null, java.util.Map.of(), java.util.Map.of(art, List.of(slot)), true);

        publisher.customBindingSchedulesUpdated(ownerId, state);

        assertThat(published(ChannelEvents.CUSTOM_BINDINGS_UPDATED)).isEqualTo(
                new ChannelEvents.CustomBindingsUpdated(ownerId.toString(), "streamername", List.of(binding),
                        art.toString(), java.util.Map.of(art, List.of(slot))));
    }

    @Test
    void dtddMappingChanged_publishesTheMappingAndWhetherAProposalIsPending() {
        DtddMappingCurrentDto current = new DtddMappingCurrentDto(7L, "Valheim", 0.8, false);

        publisher.dtddMappingChanged(ownerId, "42", current, true);

        assertThat(published(ChannelEvents.DTDD_MAPPING_CHANGED)).isEqualTo(
                new ChannelEvents.DtddMappingChanged(ownerId.toString(), "streamername", "42", current, true));
    }
}
