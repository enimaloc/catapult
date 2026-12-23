package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelPageData;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingStatusDto;
import fr.enimaloc.catapult.common.dto.channel.GameDto;
import fr.enimaloc.catapult.common.dto.channel.MinecraftData;
import fr.enimaloc.catapult.common.dto.channel.ObsData;
import fr.enimaloc.catapult.common.dto.channel.TwitchatData;
import fr.enimaloc.catapult.common.dto.channel.StatusData;
import fr.enimaloc.catapult.common.dto.channel.SteamData;
import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.dtdd.DtddGameCache;
import fr.enimaloc.catapult.domain.dtdd.DtddGameMapping;
import fr.enimaloc.catapult.domain.dtdd.DtddMappingProposal;
import fr.enimaloc.catapult.domain.minecraft.MinecraftFriendLink;
import fr.enimaloc.catapult.domain.minecraft.MinecraftServiceAccount;
import fr.enimaloc.catapult.domain.tw.TwDefinition;
import fr.enimaloc.catapult.domain.twitch.TwitchCategoryCache;
import fr.enimaloc.catapult.domain.twitch.TwitchCclDefinition;
import fr.enimaloc.catapult.domain.twitchat.TwitchatWidgetSettings;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.getter.steam.SteamApiClient;
import fr.enimaloc.catapult.getter.steam.SteamApiKeyRotator;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.dtdd.DtddGameCacheRepository;
import fr.enimaloc.catapult.repository.dtdd.DtddGameMappingRepository;
import fr.enimaloc.catapult.repository.dtdd.DtddMappingProposalRepository;
import fr.enimaloc.catapult.repository.tw.TwDefinitionRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.RaidRestoreGateService;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.connections.SteamProfileDiagnostics;
import fr.enimaloc.catapult.service.igdb.AdminCclService;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import fr.enimaloc.catapult.service.battlenet.BattleNetGateService;
import fr.enimaloc.catapult.service.battlenet.BattleNetLinkStateService;
import fr.enimaloc.catapult.repository.battlenet.BattleNetFriendLinkRepository;
import fr.enimaloc.catapult.repository.battlenet.BattleNetServiceAccountRepository;
import fr.enimaloc.catapult.domain.battlenet.BattleNetFriendLink;
import fr.enimaloc.catapult.domain.battlenet.BattleNetServiceAccount;
import fr.enimaloc.catapult.common.dto.channel.BattleNetData;
import fr.enimaloc.catapult.service.minecraft.MinecraftFriendService;
import fr.enimaloc.catapult.service.minecraft.MinecraftGateService;
import fr.enimaloc.catapult.service.minecraft.MinecraftLinkStateService;
import fr.enimaloc.catapult.repository.minecraft.MinecraftServiceAccountRepository;
import fr.enimaloc.catapult.repository.twitch.TwitchCategoryCacheRepository;
import fr.enimaloc.catapult.service.notification.TwitchatWidgetSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ChannelDashboardAssemblerTest {

    private final GameBindingRepository bindings = mock(GameBindingRepository.class);
    private final fr.enimaloc.catapult.service.binding.SteamPrivateAdviceLookup steamPrivateAdvice =
            mock(fr.enimaloc.catapult.service.binding.SteamPrivateAdviceLookup.class);
    private final UserSettingsRepository settingsRepository = mock(UserSettingsRepository.class);
    private final StreamStateService streamState = mock(StreamStateService.class);
    private final GameStateService gameState = mock(GameStateService.class);
    private final AdminCclService ccls = mock(AdminCclService.class);
    private final TwDefinitionRepository tws = mock(TwDefinitionRepository.class);
    private final TokenEncryptionService encryption = mock(TokenEncryptionService.class);
    private final SteamApiKeyRotator keyRotator = mock(SteamApiKeyRotator.class);
    private final SteamApiClient steam = mock(SteamApiClient.class);
    private final IgdbService igdb = mock(IgdbService.class);
    private final DtddGameMappingRepository dtddMappings = mock(DtddGameMappingRepository.class);
    private final DtddGameCacheRepository dtddCache = mock(DtddGameCacheRepository.class);
    private final DtddMappingProposalRepository dtddProposals = mock(DtddMappingProposalRepository.class);
    private final OAuthTokenRepository oauthTokens = mock(OAuthTokenRepository.class);
    private final MinecraftFriendService minecraft = mock(MinecraftFriendService.class);
    private final MinecraftGateService minecraftGate = mock(MinecraftGateService.class);
    private final MinecraftServiceAccountRepository minecraftAccounts = mock(MinecraftServiceAccountRepository.class);
    private final BattleNetGateService battleNetGate = mock(BattleNetGateService.class);
    private final BattleNetFriendLinkRepository battleNetLinks = mock(BattleNetFriendLinkRepository.class);
    private final BattleNetServiceAccountRepository battleNetAccounts = mock(BattleNetServiceAccountRepository.class);
    private final BattleNetLinkStateService battleNetStates =
            new BattleNetLinkStateService(battleNetGate, battleNetLinks, battleNetAccounts);
    private final fr.enimaloc.catapult.service.ankama.AnkamaLinkStateService ankamaStates =
            mock(fr.enimaloc.catapult.service.ankama.AnkamaLinkStateService.class);
    private final fr.enimaloc.catapult.service.epic.EpicLinkStateService epicStates =
            mock(fr.enimaloc.catapult.service.epic.EpicLinkStateService.class);
    private final fr.enimaloc.catapult.service.speedrun.SpeedrunAccountService speedrunAccounts =
            mock(fr.enimaloc.catapult.service.speedrun.SpeedrunAccountService.class);
    private final fr.enimaloc.catapult.service.blizzard.BlizzardAccountService blizzardAccounts =
            mock(fr.enimaloc.catapult.service.blizzard.BlizzardAccountService.class);
    private final fr.enimaloc.catapult.service.faceit.FaceitAccountService faceitAccounts =
            mock(fr.enimaloc.catapult.service.faceit.FaceitAccountService.class);
    private final fr.enimaloc.catapult.service.hypixel.HypixelAccountService hypixelAccounts =
            mock(fr.enimaloc.catapult.service.hypixel.HypixelAccountService.class);
    private final fr.enimaloc.catapult.service.supercell.SupercellAccountService supercellAccounts =
            mock(fr.enimaloc.catapult.service.supercell.SupercellAccountService.class);
    private final fr.enimaloc.catapult.service.bungie.BungieLinkService bungieLinks =
            mock(fr.enimaloc.catapult.service.bungie.BungieLinkService.class);
    private final fr.enimaloc.catapult.service.riot.RiotAccountService riotAccounts =
            mock(fr.enimaloc.catapult.service.riot.RiotAccountService.class);
    private final fr.enimaloc.catapult.service.osu.OsuLinkService osuLinks =
            mock(fr.enimaloc.catapult.service.osu.OsuLinkService.class);
    private final fr.enimaloc.catapult.service.retroachievements.RetroAchievementsAccountService raAccounts =
            mock(fr.enimaloc.catapult.service.retroachievements.RetroAchievementsAccountService.class);
    private final fr.enimaloc.catapult.service.chess.ChessAccountService chessAccounts =
            mock(fr.enimaloc.catapult.service.chess.ChessAccountService.class);
    private final MinecraftLinkStateService minecraftStates =
            new MinecraftLinkStateService(minecraft, minecraftGate, minecraftAccounts);
    private final TwitchatWidgetSettingsService twitchat = mock(TwitchatWidgetSettingsService.class);
    private final RaidRestoreGateService raidRestoreGate = mock(RaidRestoreGateService.class);
    private final fr.enimaloc.catapult.service.binding.CustomBindingService customBindings =
            mock(fr.enimaloc.catapult.service.binding.CustomBindingService.class);
    private final TwitchCategoryCacheRepository categoryCache = mock(TwitchCategoryCacheRepository.class);
    private final fr.enimaloc.catapult.service.gameevents.GameEventsGate gameEventsGate =
            org.mockito.Mockito.mock(fr.enimaloc.catapult.service.gameevents.GameEventsGate.class);
    private final fr.enimaloc.catapult.service.webhook.WebhookService webhookService =
            org.mockito.Mockito.mock(fr.enimaloc.catapult.service.webhook.WebhookService.class);
    private final fr.enimaloc.catapult.service.gueststar.GuestStarConsent guestStarConsent =
            org.mockito.Mockito.mock(fr.enimaloc.catapult.service.gueststar.GuestStarConsent.class);
    private final fr.enimaloc.catapult.service.title.StreamTitleService streamTitle =
            mock(fr.enimaloc.catapult.service.title.StreamTitleService.class);
    private final fr.enimaloc.catapult.service.drops.DropsGate dropsGate =
            mock(fr.enimaloc.catapult.service.drops.DropsGate.class);
    private final fr.enimaloc.catapult.service.drops.DropsCatalog dropsCatalog =
            mock(fr.enimaloc.catapult.service.drops.DropsCatalog.class);
    private final fr.enimaloc.catapult.service.experiment.ExperimentService experiments =
            mock(fr.enimaloc.catapult.service.experiment.ExperimentService.class);
    // The event messages' experiments, by the code that reads their values (drops and guest stars read-only)
    private final fr.enimaloc.catapult.service.template.StreamVariables streamVariables =
            new fr.enimaloc.catapult.service.template.StreamVariables(null, null, null, experiments, dropsGate,
                    dropsCatalog, null, guestStarConsent);

    private UserAccount owner;
    private UserAccount moderator;

    private ChannelDashboardAssembler assembler(Optional<SteamApiClient> steamClient,
                                                Optional<MinecraftLinkStateService> minecraftService,
                                                Optional<BattleNetLinkStateService> battleNetService,
                                                boolean xboxEnabled) {
        SteamProfileDiagnostics diagnostics = new SteamProfileDiagnostics(steamClient, Optional.of(keyRotator), encryption);
        ChannelDashboardAssembler assembler = new ChannelDashboardAssembler(bindings, settingsRepository, streamState,
                gameState, ccls, tws, encryption, steamClient, diagnostics, igdb, dtddMappings, dtddCache,
                dtddProposals, oauthTokens, minecraftService, battleNetService, Optional.of(ankamaStates),
                Optional.of(epicStates), twitchat, raidRestoreGate,
                new fr.enimaloc.catapult.api.CustomBindingViews(customBindings,
                        org.mockito.Mockito.mock(fr.enimaloc.catapult.service.premium.PremiumUiGate.class),
                        org.mockito.Mockito.mock(fr.enimaloc.catapult.service.binding.schedule.CustomBindingScheduleService.class),
                        org.mockito.Mockito.mock(fr.enimaloc.catapult.repository.binding.CustomBindingScheduleRepository.class),
                        org.mockito.Mockito.mock(fr.enimaloc.catapult.service.premium.PremiumService.class)), categoryCache,
                streamTitle, dropsGate, dropsCatalog, speedrunAccounts, raAccounts, java.util.Optional.of(blizzardAccounts),
                bungieLinks, riotAccounts, faceitAccounts, chessAccounts, osuLinks, hypixelAccounts,
                supercellAccounts, guestStarConsent, webhookService, gameEventsGate, streamVariables, steamPrivateAdvice);
        ReflectionTestUtils.setField(assembler, "xboxEnabled", xboxEnabled);
        return assembler;
    }

    private ChannelDashboardAssembler assembler() {
        return assembler(Optional.of(steam), Optional.of(minecraftStates), Optional.of(battleNetStates), true);
    }

    private static UserAccount account(String username) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setTwitchUsername(username);
        account.setTwitchId(username + "-id");
        account.setProfileImageUrl("https://img/" + username);
        return account;
    }

    private static GameBinding binding(UserAccount user, String sourceId, String name) {
        GameBinding binding = new GameBinding();
        binding.setId(UUID.randomUUID());
        binding.setUser(user);
        binding.setSourceId(sourceId);
        binding.setSourceType(GameBinding.SourceType.STEAM);
        binding.setSourceName(name);
        binding.setStatus(GameBinding.Status.AUTO);
        binding.setTwitchGameId("tw-" + sourceId);
        binding.setTwitchGameName(name);
        return binding;
    }

    @BeforeEach
    void setUp() {
        owner = account("streamer");
        moderator = account("mod");
        TwitchCclDefinition ccl = new TwitchCclDefinition();
        ccl.setId("Gore");
        ccl.setName("Gore");
        when(ccls.getAllCcls()).thenReturn(List.of(ccl));
        TwDefinition tw = new TwDefinition();
        tw.setId("spiders");
        tw.setLabel("Spiders");
        when(tws.findAllByEnabledTrueOrderBySortOrderAscIdAsc()).thenReturn(List.of(tw));
        when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of()));
        when(steam.getProfileCacheTtl()).thenReturn(Duration.ofMinutes(30));
        when(steam.getProfileStatus(any(), any()))
                .thenReturn(CompletableFuture.completedFuture(new SteamApiClient.SteamProfileStatus(true, false)));
        TwitchatWidgetSettings obs = new TwitchatWidgetSettings();
        obs.setEnabled(true);
        obs.setObsHost("10.0.0.2");
        obs.setObsPort(4456);
        obs.setTwitchatBranch("beta");
        when(twitchat.getOrCreate(owner)).thenReturn(obs);
        when(minecraftGate.isAvailableFor(owner)).thenReturn(true);
        when(minecraftAccounts.countByEnabledTrue()).thenReturn(1L);
        when(minecraftAccounts.countByEnabledTrueAndFriendLimitReachedFalse()).thenReturn(1L);
    }

    @Nested
    class Page {
        private GameBinding bound(String categoryId) {
            GameBinding binding = new GameBinding();
            binding.setId(UUID.randomUUID());
            binding.setUser(owner);
            binding.setSourceType(GameBinding.SourceType.STEAM);
            binding.setSourceName("Game " + categoryId);
            binding.setStatus(GameBinding.Status.AUTO);
            binding.setTwitchGameId(categoryId);
            return binding;
        }

        private fr.enimaloc.catapult.service.drops.DropCampaign campaign(String categoryId) {
            return new fr.enimaloc.catapult.service.drops.DropCampaign("c" + categoryId, "Season " + categoryId,
                    categoryId, "Game", java.time.Instant.EPOCH, java.time.Instant.parse("2026-11-25T23:59:59Z"),
                    "https://example.test/c", null, false, Set.of());
        }

        @Test
        void drops_offeredOnlyWithTheExperiment_forThePagesCategories() {
            owner.setTwitchId("42");
            GameBinding delta = bound("1282866981");
            GameBinding other = bound("7");
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of(delta, other)));
            when(dropsCatalog.firstEndingFor(eq("42"), any())).thenReturn(Map.of("1282866981", campaign("1282866981")));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).drops()).isNull();

            when(dropsGate.isAvailableFor(owner)).thenReturn(true);
            ChannelPageData page = assembler().page(owner, owner, "streamer", 0, null, null);
            assertThat(page.drops()).containsOnlyKeys("1282866981");
            assertThat(page.drops().get("1282866981")).isEqualTo(new fr.enimaloc.catapult.common.dto.channel.DropDto(
                    "Season 1282866981", java.time.Instant.parse("2026-11-25T23:59:59Z"), "https://example.test/c"));
            assertThat(page.drops().get(null)).as("a binding without a category looks it up").isNull();
        }

        @Test
        void withDrops_filtersToCategoriesWithACampaign() {
            owner.setTwitchId("42");
            GameBinding delta = bound("1282866981");
            when(dropsGate.isAvailableFor(owner)).thenReturn(true);
            when(dropsCatalog.runningCategoryIds("42")).thenReturn(Set.of("1282866981"));
            when(bindings.findByUserAndTwitchGameIdIn(eq(owner), eq(Set.of("1282866981")), any()))
                    .thenReturn(new PageImpl<>(List.of(delta)));

            ChannelPageData page = assembler().page(owner, owner, "streamer", 0, null, "drops");

            assertThat(page.bindings().content()).extracting(b -> b.twitchGameId()).containsExactly("1282866981");
            assertThat(page.filterSource()).isEqualTo("DROPS");
        }

        @Test
        void withDrops_outsideTheExperiment_isEveryBinding() {
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of(bound("7"))));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, "DROPS").bindings().content()).hasSize(1);
        }

        @Test
        void marksPendingSteamPrivateBindings() {
            GameBinding advised = bound("7");
            GameBinding other = bound("8");
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of(advised, other)));
            when(steamPrivateAdvice.pending(List.of(advised, other))).thenReturn(Set.of(advised.getId()));

            ChannelPageData page = assembler().page(owner, owner, "streamer", 0, null, null);

            assertThat(page.bindings().content())
                    .extracting(b -> b.id(), b -> b.steamPrivateAdvice())
                    .containsExactly(org.assertj.core.groups.Tuple.tuple(advised.getId().toString(), true),
                            org.assertj.core.groups.Tuple.tuple(other.getId().toString(), false));
            verify(steamPrivateAdvice, org.mockito.Mockito.times(1)).pending(any());
        }

        @Test
        void customBindings_areTheOwnersOnly_andOnlyOnceTheExperimentIsOpen() {
            fr.enimaloc.catapult.domain.binding.CustomBinding art = new fr.enimaloc.catapult.domain.binding.CustomBinding();
            art.setId(UUID.randomUUID());
            art.setUser(owner);
            art.setName("Art");
            art.setTwitchGameId("509660");
            art.setTwitchGameName("Art");
            when(customBindings.list(owner)).thenReturn(List.of(art));
            when(customBindings.active(owner)).thenReturn(Optional.of(
                    new fr.enimaloc.catapult.domain.binding.CustomBindingActivation(owner.getId(), art,
                            java.time.Instant.EPOCH)));

            when(customBindings.enabled(owner)).thenReturn(false);
            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).customBindings()).isNull();

            when(customBindings.enabled(owner)).thenReturn(true);
            var state = assembler().page(owner, owner, "streamer", 0, null, null).customBindings();
            assertThat(state).isNotNull();
            assertThat(state.enabled()).isTrue();
            assertThat(state.activeId()).isEqualTo(art.getId());
            assertThat(state.bindings()).extracting(b -> b.name()).containsExactly("Art");

            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).customBindings()).isNull();
        }

        @Test
        void gameEvents_areTheOwnersOnlyWhenOpen() {
            when(gameEventsGate.enabled(owner)).thenReturn(true);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).gameEvents()).isTrue();
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).gameEvents()).isNull();
            when(gameEventsGate.enabled(owner)).thenReturn(false);
            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).gameEvents()).isNull();
        }

        @Test
        void webhooks_areTheOwnersOnly() {
            var state = new fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto(List.of(), 2, true,
                    List.of("stream.started"));
            when(webhookService.stateIfEnabled(owner)).thenReturn(state);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).webhooks()).isSameAs(state);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).webhooks()).isNull();
        }

        @Test
        void describesTheChannelForItsOwner() {
            owner.setBotEnabled(true);
            when(streamState.isLive(owner)).thenReturn(true);
            UserSettings settings = new UserSettings();
            settings.setBlockedCcls(Set.of("Gore"));
            settings.setBlockedTws(Set.of("spiders"));
            when(settingsRepository.findById(owner.getId())).thenReturn(Optional.of(settings));

            ChannelPageData page = assembler().page(owner, owner, "streamer", 0, null, null);

            assertThat(page.channelUser().twitchUsername()).isEqualTo("streamer");
            assertThat(page.channelUser().profileImageUrl()).isEqualTo("https://img/streamer");
            assertThat(page.channelUsername()).isEqualTo("streamer");
            assertThat(page.isOwner()).isTrue();
            assertThat(page.isLive()).isTrue();
            assertThat(page.botEnabled()).isTrue();
            assertThat(page.availableCcls()).extracting("id").containsExactly("Gore");
            assertThat(page.availableTws()).extracting("id").containsExactly("spiders");
            assertThat(page.blockedCcls()).containsExactly("Gore");
            assertThat(page.blockedTws()).containsExactly("spiders");
            assertThat(page.obs()).isEqualTo(new ObsData(true, "10.0.0.2", 4456, false));
            assertThat(page.twitchat()).isEqualTo(new TwitchatData("beta", List.of("stable", "beta")));
            assertThat(page.minecraft()).isEqualTo(new MinecraftData("NONE", null, null));
            verify(twitchat, org.mockito.Mockito.times(1)).getOrCreate(owner);
        }

        @Test
        void moderatorsDontSeeTheOwnersConnections() {
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of()));

            ChannelPageData page = assembler().page(moderator, owner, "streamer", 0, null, null);

            assertThat(page.isOwner()).isFalse();
            assertThat(page.minecraft()).isNull();
            assertThat(page.obs()).isNull();
            assertThat(page.twitchat()).isNull();
            assertThat(page.blockedCcls()).isEmpty();
            verifyNoInteractions(minecraft, minecraftGate, twitchat);
        }

        @Test
        void mapsAPageOfBindings() {
            GameBinding valheim = binding(owner, "892970", "Valheim");
            valheim.setIgnored(true);
            valheim.setCcls(Set.of("Gore"));
            when(bindings.findByUser(owner, PageRequest.of(2, 20)))
                    .thenReturn(new PageImpl<>(List.of(valheim), PageRequest.of(2, 20), 41));

            var paged = assembler().page(owner, owner, "streamer", 2, null, null).bindings();

            assertThat(paged.number()).isEqualTo(2);
            assertThat(paged.totalPages()).isEqualTo(3);
            assertThat(paged.totalElements()).isEqualTo(41);
            assertThat(paged.content()).singleElement().satisfies(dto -> {
                assertThat(dto.id()).isEqualTo(valheim.getId().toString());
                assertThat(dto.status()).isEqualTo("AUTO");
                assertThat(dto.sourceType()).isEqualTo("STEAM");
                assertThat(dto.sourceName()).isEqualTo("Valheim");
                assertThat(dto.ignored()).isTrue();
                assertThat(dto.ccls()).containsExactly("Gore");
            });
        }

        @Test
        void bindingsCarryTheirCategorysBoxArt_whenTheCacheKnowsIt() {
            GameBinding valheim = binding(owner, "892970", "Valheim");
            GameBinding doom = binding(owner, "2280", "Doom");
            GameBinding unbound = binding(owner, "1", "Unbound");
            unbound.setTwitchGameId(null);
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of(valheim, doom, unbound)));
            when(categoryCache.findAllById(Set.of("tw-892970", "tw-2280"))).thenReturn(List.of(
                    new TwitchCategoryCache("tw-892970", "Valheim", "https://static-cdn.jtvnw.net/ttv-boxart/1-52x72.jpg"),
                    new TwitchCategoryCache("tw-2280", "Doom", "")));

            var content = assembler().page(owner, owner, "streamer", 0, null, null).bindings().content();

            assertThat(content).extracting(BindingDto::boxArtUrl)
                    .containsExactly("https://static-cdn.jtvnw.net/ttv-boxart/1-52x72.jpg", null, null);
        }

        @Test
        void aVariantNamesItsParentBinding() {
            GameBinding wow = battleNet("WoW", "World of Warcraft");
            GameBinding forever = battleNet("WoW:Forever", "WoW: Forever");
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of(wow, forever)));
            when(bindings.findByUserAndSourceTypeAndSourceIdIn(owner, GameBinding.SourceType.BATTLENET, Set.of("WoW")))
                    .thenReturn(List.of(wow));

            var content = assembler().page(owner, owner, "streamer", 0, null, null).bindings().content();

            assertThat(content).extracting(BindingDto::parentName).containsExactly(null, "World of Warcraft");
            assertThat(content).extracting(BindingDto::parentBindingId).containsExactly(null, wow.getId().toString());
        }

        @Test
        void aVariantWithoutParentBindingNamesTheGame() {
            GameBinding forever = battleNet("WoW:Forever", "WoW: Forever");
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of(forever)));
            when(bindings.findByUserAndSourceTypeAndSourceIdIn(eq(owner), eq(GameBinding.SourceType.BATTLENET), any()))
                    .thenReturn(List.of());

            var dto = assembler().page(owner, owner, "streamer", 0, null, null).bindings().content().getFirst();

            assertThat(dto.parentName()).isEqualTo("World of Warcraft");
            assertThat(dto.parentBindingId()).isNull();
        }

        @Test
        void aPageWithoutVariantsAsksNoParents() {
            when(bindings.findByUser(eq(owner), any()))
                    .thenReturn(new PageImpl<>(List.of(binding(owner, "1", "Doom"), battleNet("WoW", "World of Warcraft"))));

            assembler().page(owner, owner, "streamer", 0, null, null);

            verify(bindings, never()).findByUserAndSourceTypeAndSourceIdIn(any(), any(), any());
        }

        private GameBinding battleNet(String sourceId, String name) {
            GameBinding binding = binding(owner, sourceId, name);
            binding.setSourceType(GameBinding.SourceType.BATTLENET);
            return binding;
        }

        @Test
        void aPageWhoseBindingsHaveNoTwitchCategory_buildsWithoutBoxArt() {
            GameBinding incomplete = binding(owner, "1", "Incomplete");
            incomplete.setTwitchGameId(null);
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of(incomplete)));

            var content = assembler().page(owner, owner, "streamer", 0, null, null).bindings().content();

            assertThat(content).extracting(BindingDto::boxArtUrl).containsExactly((String) null);
        }

        @Test
        void filtersByStatusFirst_thenBySource_caseInsensitive() {
            when(bindings.findByUserAndStatusIn(eq(owner), eq(Set.of(GameBinding.Status.MANUAL)), any()))
                    .thenReturn(new PageImpl<>(List.of()));
            when(bindings.findByUserAndSourceType(eq(owner), eq(GameBinding.SourceType.XBOX), any()))
                    .thenReturn(new PageImpl<>(List.of()));

            assembler().page(owner, owner, "streamer", 0, "manual", "steam");
            verify(bindings).findByUserAndStatusIn(eq(owner), eq(Set.of(GameBinding.Status.MANUAL)), any());

            assembler().page(owner, owner, "streamer", 0, " ", "xbox");
            verify(bindings).findByUserAndSourceType(eq(owner), eq(GameBinding.SourceType.XBOX), any());
        }

        @Test
        void autoFilter_includesMappedBindings() {
            Set<GameBinding.Status> automatic = Set.of(GameBinding.Status.AUTO, GameBinding.Status.MAPPED);
            when(bindings.findByUserAndStatusIn(eq(owner), eq(automatic), any()))
                    .thenReturn(new PageImpl<>(List.of()));

            assembler().page(owner, owner, "streamer", 0, "auto", null);

            verify(bindings).findByUserAndStatusIn(eq(owner), eq(automatic), any());
        }

        @Test
        void currentGameCarriesTheMatchingBindingId() {
            GameBinding valheim = binding(owner, "892970", "Valheim");
            when(gameState.getLastKnownGame(owner))
                    .thenReturn(Optional.of(new DetectedGame("892970", GameBinding.SourceType.STEAM, "Valheim")));
            when(bindings.findByUserAndSourceIdAndSourceType(owner, "892970", GameBinding.SourceType.STEAM))
                    .thenReturn(Optional.of(valheim));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).currentGame())
                    .isEqualTo(new GameDto(valheim.getId().toString(), "Valheim", "STEAM"));
        }

        @Test
        void unboundCurrentGameHasNoBindingId() {
            when(gameState.getLastKnownGame(owner))
                    .thenReturn(Optional.of(new DetectedGame("1", GameBinding.SourceType.XBOX, "Halo")));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).currentGame())
                    .isEqualTo(new GameDto(null, "Halo", "XBOX"));
        }

        @Test
        void unavailableProvidersAreNull() {
            ChannelPageData page = assembler(Optional.empty(), Optional.empty(), Optional.empty(), false)
                    .page(owner, owner, "streamer", 0, null, null);

            assertThat(page.steam()).isNull();
            assertThat(page.xbox()).isNull();
            assertThat(page.minecraft()).isNull();
        }

        @Test
        void xboxIsConnectedOnceItsTokenIsStored() {
            when(oauthTokens.findByUserAndProvider(owner, OAuthToken.Provider.XBOX))
                    .thenReturn(Optional.of(new OAuthToken()));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).xbox().connected()).isTrue();
        }

        @Test
        void minecraftLinkIsDescribed() {
            MinecraftServiceAccount bot = new MinecraftServiceAccount();
            bot.setMinecraftUsername("CatapultBot");
            MinecraftFriendLink link = new MinecraftFriendLink();
            link.setStatus(MinecraftFriendLink.Status.ACCEPTED);
            link.setMinecraftName("Steve");
            link.setServiceAccount(bot);
            when(minecraft.getLink(owner)).thenReturn(Optional.of(link));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).minecraft())
                    .isEqualTo(new MinecraftData("ACCEPTED", "Steve", "CatapultBot"));
        }

        @Test
        void minecraftClosedToTheChannelIsNull_likeTheConnectEndpointsUnavailable() {
            when(minecraftGate.isAvailableFor(owner)).thenReturn(false);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).minecraft()).isNull();
            verify(minecraft, never()).getLink(any());
        }

        @Test
        void minecraftWithoutARunningServiceAccountIsNull() {
            when(minecraftAccounts.countByEnabledTrue()).thenReturn(0L);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).minecraft()).isNull();
        }

        @Test
        void minecraftIsFullWhenEveryServiceAccountIsFull() {
            when(minecraftAccounts.countByEnabledTrueAndFriendLimitReachedFalse()).thenReturn(0L);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).minecraft())
                    .isEqualTo(new MinecraftData("FULL", null, null));
        }

        @Test
        void dashboardCarriesBattleNetDataForTheOwnerOnly() {
            BattleNetServiceAccount bot = new BattleNetServiceAccount();
            bot.setBattleTag("Bot#1111");
            BattleNetFriendLink link = new BattleNetFriendLink();
            link.setStatus(BattleNetFriendLink.Status.ACCEPTED);
            link.setBattleTag("Name#1234");
            link.setServiceAccount(bot);
            when(battleNetGate.isAvailableFor(owner)).thenReturn(true);
            when(battleNetAccounts.countByEnabledTrueAndAuthState(BattleNetServiceAccount.AuthState.READY))
                    .thenReturn(1L);
            when(battleNetLinks.findWithServiceAccountByUser(owner)).thenReturn(Optional.of(link));
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of()));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).battleNet())
                    .isEqualTo(new BattleNetData("ACCEPTED", "Name#1234", "Bot#1111"));
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).battleNet()).isNull();
        }

        @Test
        void dashboardCarriesAnkamaDataForTheOwnerOnly() {
            when(ankamaStates.state(owner)).thenReturn(
                    new fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse("PENDING", "Name#1234", "Bot#1111"));
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of()));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).ankama())
                    .isEqualTo(new fr.enimaloc.catapult.common.dto.channel.AnkamaData("PENDING", "Name#1234", "Bot#1111"));
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).ankama()).isNull();
        }

        @Test
        void ankamaUnavailableToTheChannelIsNull() {
            when(ankamaStates.state(owner)).thenReturn(
                    fr.enimaloc.catapult.service.ankama.AnkamaLinkStateService.of(
                            fr.enimaloc.catapult.service.ankama.AnkamaLinkStateService.UNAVAILABLE));
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of()));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).ankama()).isNull();
        }

        @Test
        void dashboardCarriesEpicDataForTheOwnerOnly() {
            when(epicStates.state(owner)).thenReturn(
                    new fr.enimaloc.catapult.common.dto.connect.EpicLinkStateResponse("PENDING", "Streamer", "CatapultBot"));
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of()));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).epic())
                    .isEqualTo(new fr.enimaloc.catapult.common.dto.channel.EpicData("PENDING", "Streamer", "CatapultBot"));
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).epic()).isNull();
        }

        @Test
        void dashboardCarriesTheSpeedrunAccountForTheOwnerOnly() {
            var account = new fr.enimaloc.catapult.common.dto.channel.SpeedrunData("n1", true, false, "KeyOwner",
                    "KeyOwner", "https://www.speedrun.com/users/KeyOwner", "api_key");
            when(speedrunAccounts.data(owner)).thenReturn(account);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).speedrun()).isEqualTo(account);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).speedrun()).isNull();
            verify(speedrunAccounts, never()).data(moderator);
        }

        @Test
        void dashboardNeverCarriesTheKey() {
            when(speedrunAccounts.data(owner)).thenReturn(new fr.enimaloc.catapult.common.dto.channel.SpeedrunData(
                    "n1", true, false, "KeyOwner", "KeyOwner", "https://www.speedrun.com/users/KeyOwner", "api_key"));

            // The card's data is the names and flags only: no component could hold the key or its ciphertext.
            assertThat(java.util.Arrays.stream(fr.enimaloc.catapult.common.dto.channel.SpeedrunData.class
                    .getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                    .containsExactly("declaredUsername", "hasApiKey", "keyInvalid", "keyAccountName", "resolvedName",
                            "resolvedUrl", "resolvedSource");
        }

        @Test
        void dashboardCarriesTheRetroAchievementsAccountForTheOwnerOnly() {
            var account = new fr.enimaloc.catapult.common.dto.channel.RetroAchievementsData("Bob",
                    "https://retroachievements.org/user/Bob", true, false, true);
            when(raAccounts.data(owner)).thenReturn(account);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).retroAchievements())
                    .isEqualTo(account);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).retroAchievements()).isNull();
            verify(raAccounts, never()).data(moderator);
        }

        @Test
        void retroAchievementsDashboardDataNeverCarriesTheKey() {
            assertThat(java.util.Arrays.stream(fr.enimaloc.catapult.common.dto.channel.RetroAchievementsData.class
                    .getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                    .containsExactly("username", "profileUrl", "hasApiKey", "keyInvalid", "poolAvailable");
        }

        @Test
        void dashboardCarriesTheBlizzardSettingsForTheOwnerOnly() {
            var account = new fr.enimaloc.catapult.common.dto.channel.BlizzardStatsData(true, "eu", true,
                    List.of(new fr.enimaloc.catapult.common.dto.channel.BlizzardStatsData.WowCharacterOption(
                            "eu:1", "Thrall")), "eu:1", true, java.time.Instant.parse("2026-11-20T10:00:00Z"));
            when(blizzardAccounts.data(owner)).thenReturn(account);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).blizzardStats()).isEqualTo(account);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).blizzardStats()).isNull();
            verify(blizzardAccounts, never()).data(moderator);
        }

        @Test
        void dashboardCarriesTheOsuLinkForTheOwnerOnly_withoutAnyToken() {
            var account = new fr.enimaloc.catapult.common.dto.channel.OsuAccountData(true, "Inspector", false, true,
                    java.time.Instant.parse("2026-11-20T10:00:00Z"));
            when(osuLinks.data(owner)).thenReturn(account);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).osu()).isEqualTo(account);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).osu()).isNull();
            verify(osuLinks, never()).data(moderator);
            assertThat(java.util.Arrays.stream(fr.enimaloc.catapult.common.dto.channel.OsuAccountData.class
                    .getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                    .containsExactly("linked", "account", "invalid", "available", "linkedAt");
        }

        @Test
        void dashboardCarriesTheBungieLinkForTheOwnerOnly_withoutAnyToken() {
            var account = new fr.enimaloc.catapult.common.dto.channel.BungieAccountData(true, "G#0042", "steam", false,
                    true, java.time.Instant.parse("2026-11-20T10:00:00Z"));
            when(bungieLinks.data(owner)).thenReturn(account);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).bungie()).isEqualTo(account);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).bungie()).isNull();
            verify(bungieLinks, never()).data(moderator);
            assertThat(java.util.Arrays.stream(fr.enimaloc.catapult.common.dto.channel.BungieAccountData.class
                    .getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                    .containsExactly("linked", "account", "platform", "invalid", "available", "linkedAt");
        }

        @Test
        void dashboardCarriesTheRiotSettingsForTheOwnerOnly() {
            var account = new fr.enimaloc.catapult.common.dto.channel.RiotData("Catapult#EUW", "euw1", true);
            when(riotAccounts.data(owner)).thenReturn(account);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).riot()).isEqualTo(account);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).riot()).isNull();
            verify(riotAccounts, never()).data(moderator);
            assertThat(java.util.Arrays.stream(fr.enimaloc.catapult.common.dto.channel.RiotData.class
                    .getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                    .containsExactly("riotId", "platform", "available");
        }

        @Test
        void dashboardCarriesTheFaceitSettingsForTheOwnerOnly() {
            var account = new fr.enimaloc.catapult.common.dto.channel.FaceitData("Catapult",
                    "https://www.faceit.com/en/players/Catapult", true);
            when(faceitAccounts.data(owner)).thenReturn(account);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).faceit()).isEqualTo(account);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).faceit()).isNull();
            verify(faceitAccounts, never()).data(moderator);
            assertThat(java.util.Arrays.stream(fr.enimaloc.catapult.common.dto.channel.FaceitData.class
                    .getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                    .containsExactly("nickname", "profileUrl", "available");
        }

        @Test
        void dashboardCarriesTheHypixelSettingsForTheOwnerOnly() {
            var account = new fr.enimaloc.catapult.common.dto.channel.HypixelData("Notch",
                    "069a79f444e94726a5befca90e38aaf5", true);
            when(hypixelAccounts.data(owner)).thenReturn(account);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).hypixel()).isEqualTo(account);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).hypixel()).isNull();
            verify(hypixelAccounts, never()).data(moderator);
            assertThat(java.util.Arrays.stream(fr.enimaloc.catapult.common.dto.channel.HypixelData.class
                    .getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                    .containsExactly("name", "uuid", "available");
        }

        @Test
        void dashboardCarriesTheSupercellSettingsForTheOwnerOnly() {
            var game = new fr.enimaloc.catapult.common.dto.channel.SupercellData.Game("#2PP", "Chief", true);
            var account = new fr.enimaloc.catapult.common.dto.channel.SupercellData(game, null, null);
            when(supercellAccounts.data(owner)).thenReturn(account);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).supercell()).isEqualTo(account);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).supercell()).isNull();
            verify(supercellAccounts, never()).data(moderator);
            assertThat(java.util.Arrays.stream(fr.enimaloc.catapult.common.dto.channel.SupercellData.Game.class
                    .getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                    .containsExactly("tag", "name", "available");
        }

        @Test
        void blizzardDashboardDataNeverCarriesInternalIdsOrTokens() {
            assertThat(java.util.Arrays.stream(fr.enimaloc.catapult.common.dto.channel.BlizzardStatsData.class
                    .getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                    .containsExactly("linked", "region", "wowImported", "characters", "wowMainKey", "available",
                            "wowImportedAt");
        }

        @Test
        void dashboardCarriesTheChessAccountsForTheOwnerOnly() {
            var account = new fr.enimaloc.catapult.common.dto.channel.ChessData("hikaru", "DrNykterstein");
            when(chessAccounts.data(owner)).thenReturn(account);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).chess()).isEqualTo(account);
            assertThat(assembler().page(moderator, owner, "streamer", 0, null, null).chess()).isNull();
            verify(chessAccounts, never()).data(moderator);
        }

        @Test
        void epicUnavailableToTheChannelIsNull() {
            when(epicStates.state(owner)).thenReturn(
                    fr.enimaloc.catapult.service.epic.EpicLinkStateService.of(
                            fr.enimaloc.catapult.service.epic.EpicLinkStateService.UNAVAILABLE));
            when(bindings.findByUser(eq(owner), any())).thenReturn(new PageImpl<>(List.of()));

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).epic()).isNull();
        }

        @Test
        void battleNetClosedToTheChannelIsNull() {
            when(battleNetGate.isAvailableFor(owner)).thenReturn(false);

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).battleNet()).isNull();
        }

        @Test
        void obsReportsAStoredPasswordWithoutSendingIt() {
            twitchat.getOrCreate(owner).setObsPasswordEncrypted("encrypted");

            assertThat(assembler().page(owner, owner, "streamer", 0, null, null).obs().hasPassword()).isTrue();
        }
    }

    @Nested
    class CurrentBinding {
        @Test
        void isTheBindingOfTheGamePlayedNow() {
            GameBinding valheim = binding(owner, "892970", "Valheim");
            when(gameState.getLastKnownGame(owner))
                    .thenReturn(Optional.of(new DetectedGame("892970", GameBinding.SourceType.STEAM, "Valheim")));
            when(bindings.findByUserAndSourceIdAndSourceType(owner, "892970", GameBinding.SourceType.STEAM))
                    .thenReturn(Optional.of(valheim));

            assertThat(assembler().currentBinding(owner)).get()
                    .extracting(BindingDto::id).isEqualTo(valheim.getId().toString());
        }

        @Test
        void hasNoBoxArt_whenTheBindingHasNoTwitchCategory() {
            GameBinding incomplete = binding(owner, "1", "Incomplete");
            incomplete.setTwitchGameId(null);
            when(gameState.getLastKnownGame(owner))
                    .thenReturn(Optional.of(new DetectedGame("1", GameBinding.SourceType.STEAM, "Incomplete")));
            when(bindings.findByUserAndSourceIdAndSourceType(owner, "1", GameBinding.SourceType.STEAM))
                    .thenReturn(Optional.of(incomplete));

            assertThat(assembler().currentBinding(owner)).get().extracting(BindingDto::boxArtUrl).isNull();
        }

        @Test
        void isAbsentWithoutAGameOrWithAnUnboundOne() {
            assertThat(assembler().currentBinding(owner)).isEmpty();

            when(gameState.getLastKnownGame(owner))
                    .thenReturn(Optional.of(new DetectedGame("1", GameBinding.SourceType.XBOX, "Halo")));
            assertThat(assembler().currentBinding(owner)).isEmpty();
        }
    }

    @Nested
    class Steam {
        private SteamData steamFor(UserAccount viewer) {
            return assembler().page(viewer, owner, "streamer", 0, null, null).steam();
        }

        @Test
        void notConnected() {
            assertThat(steamFor(owner)).isEqualTo(new SteamData(false, false, false, false, false, false, 30));
            verify(steam, never()).getProfileStatus(any(), any());
        }

        @Test
        void connectedPublicProfile() {
            owner.setSteamId("7656");

            assertThat(steamFor(owner)).isEqualTo(new SteamData(true, false, false, false, false, false, 30));
            verify(steam).getProfileStatus("7656", null);
        }

        @Test
        void privateOrOfflineProfile() {
            owner.setSteamId("7656");
            when(steam.getProfileStatus("7656", null))
                    .thenReturn(CompletableFuture.completedFuture(new SteamApiClient.SteamProfileStatus(false, true)));

            assertThat(steamFor(owner)).isEqualTo(new SteamData(true, false, false, true, false, true, 30));
        }

        @Test
        void privateProfileWhileRateLimited_isReportedAsRateLimiting() {
            owner.setSteamId("7656");
            when(steam.getProfileStatus(any(), any()))
                    .thenReturn(CompletableFuture.completedFuture(new SteamApiClient.SteamProfileStatus(false, false)));
            when(steam.isRateLimited()).thenReturn(true);

            assertThat(steamFor(owner)).isEqualTo(new SteamData(true, false, false, false, true, false, 30));
        }

        @Test
        void privateProfileWhileEveryKeyIsBlocked_isReportedAsRateLimiting() {
            owner.setSteamId("7656");
            when(steam.getProfileStatus(any(), any()))
                    .thenReturn(CompletableFuture.completedFuture(new SteamApiClient.SteamProfileStatus(false, false)));
            when(keyRotator.isAllKeysBlocked()).thenReturn(true);

            assertThat(steamFor(owner).rateLimited()).isTrue();
        }

        @Test
        void unreachableProfile_isReportedPrivate() {
            owner.setSteamId("7656");
            when(steam.getProfileStatus(any(), any())).thenReturn(CompletableFuture.failedFuture(new RuntimeException()));

            assertThat(steamFor(owner).profilePrivate()).isTrue();
        }

        @Test
        void failingClient_isReportedPrivate() {
            owner.setSteamId("7656");
            when(steam.getProfileStatus(any(), any())).thenThrow(new IllegalStateException());

            assertThat(steamFor(owner).profilePrivate()).isTrue();
        }

        @Test
        void personalTokenIsDecryptedForTheProfileCall() {
            owner.setSteamId("7656");
            owner.setSteamPersonalToken("enc");
            owner.setSteamTokenShared(true);
            when(encryption.decrypt("enc")).thenReturn("KEY");

            SteamData data = steamFor(owner);

            assertThat(data.hasPersonalToken()).isTrue();
            assertThat(data.tokenShared()).isTrue();
            verify(steam).getProfileStatus("7656", "KEY");
        }

        @Test
        void moderatorsGetNoProfileDiagnostics() {
            owner.setSteamId("7656");

            assertThat(steamFor(moderator)).isEqualTo(new SteamData(true, false, false, false, false, false, 30));
            verify(steam, never()).getProfileStatus(any(), any());
        }
    }

    @Test
    void status() {
        owner.setBotEnabled(true);
        when(streamState.isLive(owner)).thenReturn(false);
        when(gameState.getLastKnownGame(owner))
                .thenReturn(Optional.of(new DetectedGame("1", GameBinding.SourceType.STEAM, "Doom")));

        StatusData status = assembler().status(moderator, owner, "Streamer");

        assertThat(status).isEqualTo(new StatusData("Streamer", false, true, false, new GameDto(null, "Doom", "STEAM")));
    }

    @Nested
    class Settings {
        @Test
        void savedSettings() {
            UserSettings saved = new UserSettings();
            saved.setUserId(owner.getId());
            saved.setCclFeatureEnabled(false);
            saved.setBlockedCcls(Set.of("Gore"));
            saved.setNoGameTwitchGameId("1");
            saved.setNoGameTwitchGameName("Just Chatting");
            saved.setApplyDefaultOnStreamEnd(true);
            saved.setTwFeatureEnabled(true);
            when(settingsRepository.findById(owner.getId())).thenReturn(Optional.of(saved));

            UserSettingsDto dto = assembler().settings(owner);

            assertThat(dto.cclFeatureEnabled()).isFalse();
            assertThat(dto.blockedCcls()).containsExactly("Gore");
            assertThat(dto.noGameTwitchGameName()).isEqualTo("Just Chatting");
            assertThat(dto.applyDefaultOnStreamEnd()).isTrue();
            assertThat(dto.twFeatureEnabled()).isTrue();
            assertThat(dto.availableCcls()).extracting("id").containsExactly("Gore");
            assertThat(dto.availableTws()).extracting("id").containsExactly("spiders");
        }

        @Test
        void defaultsWhenNeverSaved() {
            UserSettings defaults = new UserSettings();

            UserSettingsDto dto = assembler().settings(owner);

            assertThat(dto.cclFeatureEnabled()).isEqualTo(defaults.isCclFeatureEnabled());
            assertThat(dto.twFeatureEnabled()).isEqualTo(defaults.isTwFeatureEnabled());
            assertThat(dto.raidRestoreGameMinutes()).isNull();
        }

        @Test
        void streamTitle_isOfferedOnlyWhileTheExperimentIsOnForTheChannel() {
            UserSettings saved = new UserSettings();
            saved.setTitleFeatureEnabled(true);
            saved.setTitleTemplate("Playing {{GAME}}");
            when(settingsRepository.findById(owner.getId())).thenReturn(Optional.of(saved));

            when(streamTitle.isAvailableFor(owner)).thenReturn(true);
            UserSettingsDto on = assembler().settings(owner);
            when(streamTitle.isAvailableFor(owner)).thenReturn(false);
            UserSettingsDto off = assembler().settings(owner);

            assertThat(on.titleAvailable()).isTrue();
            assertThat(on.titleFeatureEnabled()).isTrue();
            assertThat(on.titleTemplate()).isEqualTo("Playing {{GAME}}");
            assertThat(off.titleAvailable()).isFalse();
        }

        /** The title's settings are where the conditions are used: reading them may enrol the channel. */
        @Test
        void streamTitle_enrolsTheChannelInTheConditions_onlyWhileTheTitleIsOffered() {
            when(streamTitle.isAvailableFor(owner)).thenReturn(true);
            assembler().settings(owner);
            verify(streamTitle).conditionsAvailableFor(owner);

            clearInvocations(streamTitle);
            when(streamTitle.isAvailableFor(owner)).thenReturn(false);
            assembler().settings(owner);
            verify(streamTitle, never()).conditionsAvailableFor(owner);
        }

        /** The title's drops are read only with its conditions (StreamTitleService#context): the help says the same. */
        @Test
        void streamTitle_offersTheDropsOnlyWithTheConditions() {
            when(streamTitle.isAvailableFor(owner)).thenReturn(true);
            when(dropsGate.isAvailableFor(owner)).thenReturn(true);

            when(streamTitle.conditionsAvailableFor(owner)).thenReturn(true);
            UserSettingsDto both = assembler().settings(owner);
            when(streamTitle.conditionsAvailableFor(owner)).thenReturn(false);
            UserSettingsDto noConditions = assembler().settings(owner);

            assertThat(both.titleConditionsAvailable()).isTrue();
            assertThat(both.titleDropsAvailable()).isTrue();
            assertThat(noConditions.titleConditionsAvailable()).isFalse();
            assertThat(noConditions.titleDropsAvailable()).isFalse();
        }

        /**
         * The event messages (Twitchat, Discord) read the drops and the guests under their own experiments, not the
         * title's: a member with the drops but neither the title nor its conditions still writes them there.
         */
        @Test
        void templateEventExperiments_areTheEventMessagesOwn_withoutTheTitle() {
            when(streamTitle.isAvailableFor(owner)).thenReturn(false);
            when(streamTitle.conditionsAvailableFor(owner)).thenReturn(false);
            when(dropsGate.isAvailableReadOnly(owner)).thenReturn(true);
            when(experiments.isRolledOut(owner, fr.enimaloc.catapult.service.title.StreamTitleService.GUEST_STARS_KEY))
                    .thenReturn(true);

            UserSettingsDto dto = assembler().settings(owner);

            assertThat(dto.titleDropsAvailable()).isFalse();
            assertThat(dto.templateEventExperiments()).isEqualTo(streamVariables.openExperiments(owner))
                    .containsExactlyInAnyOrder(fr.enimaloc.catapult.common.template.TemplateCatalog.DROPS_EXPERIMENT,
                            fr.enimaloc.catapult.common.template.TemplateCatalog.GUEST_STARS_EXPERIMENT);
            verify(dropsGate, never()).isAvailableFor(owner);

            when(dropsGate.isAvailableReadOnly(owner)).thenReturn(false);
            when(experiments.isRolledOut(owner, fr.enimaloc.catapult.service.title.StreamTitleService.GUEST_STARS_KEY))
                    .thenReturn(false);
            assertThat(assembler().settings(owner).templateEventExperiments()).isEmpty();
        }

        @Test
        void titleGuestStarsOfferedWithState() {
            when(streamTitle.isAvailableFor(owner)).thenReturn(true);
            when(streamTitle.guestStarsAvailableFor(owner)).thenReturn(true);
            when(guestStarConsent.state(owner)).thenReturn(
                    fr.enimaloc.catapult.service.gueststar.GuestStarConsent.State.NEEDS_CONSENT);
            assertThat(assembler().settings(owner).titleGuestStars()).isEqualTo("NEEDS_CONSENT");

            when(guestStarConsent.state(owner)).thenReturn(
                    fr.enimaloc.catapult.service.gueststar.GuestStarConsent.State.READY);
            assertThat(assembler().settings(owner).titleGuestStars()).isEqualTo("READY");
        }

        @Test
        void titleGuestStarsNullOutsideExperiment() {
            when(streamTitle.isAvailableFor(owner)).thenReturn(true);
            when(streamTitle.guestStarsAvailableFor(owner)).thenReturn(false);
            assertThat(assembler().settings(owner).titleGuestStars()).isNull();

            clearInvocations(streamTitle);
            when(streamTitle.isAvailableFor(owner)).thenReturn(false);
            when(streamTitle.guestStarsAvailableFor(owner)).thenReturn(true);
            assertThat(assembler().settings(owner).titleGuestStars()).isNull();
            verify(streamTitle, never()).guestStarsAvailableFor(owner);
        }

        @Test
        void raidRestore_isOfferedOnlyWhileTheExperimentIsOnForTheChannel() {
            UserSettings saved = new UserSettings();
            saved.setRaidRestoreGameMinutes(15);
            when(settingsRepository.findById(owner.getId())).thenReturn(Optional.of(saved));

            when(raidRestoreGate.isAvailableFor(owner)).thenReturn(true);
            UserSettingsDto on = assembler().settings(owner);
            when(raidRestoreGate.isAvailableFor(owner)).thenReturn(false);
            UserSettingsDto off = assembler().settings(owner);

            assertThat(on.raidRestoreGameAvailable()).isTrue();
            assertThat(on.raidRestoreGameMinutes()).isEqualTo(15);
            assertThat(off.raidRestoreGameAvailable()).isFalse();
        }
    }

    @Nested
    class DtddMapping {
        private static final DtddMappingStatusDto NONE = new DtddMappingStatusDto(null, null, false, null);

        private void playing(GameBinding.SourceType type, String id, String name) {
            when(gameState.getLastKnownGame(owner)).thenReturn(Optional.of(new DetectedGame(id, type, name)));
        }

        @Test
        void nothingWithoutACurrentGame() {
            assertThat(assembler().dtddMapping(moderator, owner, true)).isEqualTo(NONE);
        }

        @Test
        void nothingForGamesIgdbDoesntKnow() {
            playing(GameBinding.SourceType.XBOX, "1", "Halo");

            assertThat(assembler().dtddMapping(moderator, owner, true)).isEqualTo(NONE);
            verify(igdb).resolveDetected(any(), any(), eq("Halo"));
        }

        @Test
        void unverifiedMappingWithoutProposals_canBeValidated() {
            playing(GameBinding.SourceType.STEAM, "892970", "Valheim");
            when(igdb.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("892970"), any())).thenReturn(Optional.of(new IgdbService.IgdbGame("42", "Valheim")));
            DtddGameMapping mapping = new DtddGameMapping();
            mapping.setIgdbId("42");
            mapping.setDtddId(7L);
            mapping.setConfidence(0.8);
            when(dtddMappings.findById("42")).thenReturn(Optional.of(mapping));
            DtddGameCache cached = new DtddGameCache();
            cached.setDtddId(7L);
            cached.setName("Valheim (2021)");
            when(dtddCache.findById(7L)).thenReturn(Optional.of(cached));

            DtddMappingStatusDto status = assembler().dtddMapping(moderator, owner, true);

            assertThat(status.igdbId()).isEqualTo("42");
            assertThat(status.canValidateDirectly()).isTrue();
            assertThat(status.viewerIsAdmin()).isTrue();
            assertThat(status.current().dtddId()).isEqualTo(7L);
            assertThat(status.current().name()).isEqualTo("Valheim (2021)");
            assertThat(status.current().confidence()).isEqualTo(0.8);
            assertThat(status.myPendingProposal()).isNull();
        }

        @Test
        void dtddMapping_memberCannotValidateDirectly() {
            playing(GameBinding.SourceType.STEAM, "892970", "Valheim");
            when(igdb.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("892970"), any())).thenReturn(Optional.of(new IgdbService.IgdbGame("42", "Valheim")));
            DtddGameMapping mapping = new DtddGameMapping();
            mapping.setIgdbId("42");
            mapping.setDtddId(7L);
            when(dtddMappings.findById("42")).thenReturn(Optional.of(mapping));

            DtddMappingStatusDto status = assembler().dtddMapping(moderator, owner, false);

            assertThat(status.canValidateDirectly()).isFalse();
            assertThat(status.viewerIsAdmin()).isFalse();
            assertThat(status.igdbId()).isEqualTo("42");
        }

        @Test
        void dtddMapping_adminCanValidateDirectly() {
            playing(GameBinding.SourceType.STEAM, "892970", "Valheim");
            when(igdb.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("892970"), any())).thenReturn(Optional.of(new IgdbService.IgdbGame("42", "Valheim")));
            DtddGameMapping mapping = new DtddGameMapping();
            mapping.setIgdbId("42");
            mapping.setDtddId(7L);
            when(dtddMappings.findById("42")).thenReturn(Optional.of(mapping));

            assertThat(assembler().dtddMapping(moderator, owner, true).canValidateDirectly()).isTrue();
        }

        @Test
        void pendingProposalsOrVerifiedMappings_cantBeValidated() {
            playing(GameBinding.SourceType.STEAM, "892970", "Valheim");
            when(igdb.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("892970"), any())).thenReturn(Optional.of(new IgdbService.IgdbGame("42", "Valheim")));
            DtddGameMapping mapping = new DtddGameMapping();
            when(dtddMappings.findById("42")).thenReturn(Optional.of(mapping));
            when(dtddProposals.countByIgdbIdAndStatus("42", DtddMappingProposal.Status.PENDING)).thenReturn(1L);
            DtddMappingProposal mine = new DtddMappingProposal();
            mine.setProposedDtddId(9L);
            mine.setReason("wrong edition");
            when(dtddProposals.findFirstByProposerAndIgdbIdAndStatus(moderator, "42", DtddMappingProposal.Status.PENDING))
                    .thenReturn(Optional.of(mine));

            DtddMappingStatusDto status = assembler().dtddMapping(moderator, owner, true);
            assertThat(status.canValidateDirectly()).isFalse();
            assertThat(status.current().name()).isNull();
            assertThat(status.myPendingProposal().proposedDtddId()).isEqualTo(9L);

            when(dtddProposals.countByIgdbIdAndStatus("42", DtddMappingProposal.Status.PENDING)).thenReturn(0L);
            mapping.setVerified(true);
            assertThat(assembler().dtddMapping(moderator, owner, true).canValidateDirectly()).isFalse();
        }

        @Test
        void unmappedGame() {
            playing(GameBinding.SourceType.STEAM, "1", "New");
            when(igdb.resolveDetected(eq(GameBinding.SourceType.STEAM), eq("1"), any())).thenReturn(Optional.of(new IgdbService.IgdbGame("5", "New")));

            DtddMappingStatusDto status = assembler().dtddMapping(moderator, owner, true);

            assertThat(status).isEqualTo(new DtddMappingStatusDto(null, null, false, "5", true));
        }
    }

    @Nested
    class SteamProfileCache {
        @Test
        void invalidatesTheConnectedProfile_withThePersonalToken() {
            owner.setSteamId("7656");
            owner.setSteamPersonalToken("enc");
            when(encryption.decrypt("enc")).thenReturn("KEY");

            assembler().refreshSteamProfileCache(owner);

            verify(steam).invalidateProfileCache("7656", "KEY");
        }

        @Test
        void invalidatesWithoutPersonalToken() {
            owner.setSteamId("7656");

            assembler().refreshSteamProfileCache(owner);

            verify(steam).invalidateProfileCache("7656", null);
        }

        @Test
        void nothingToDoWithoutSteam() {
            assembler().refreshSteamProfileCache(owner);
            assembler(Optional.empty(), Optional.empty(), Optional.empty(), false).refreshSteamProfileCache(owner);

            verify(steam, never()).invalidateProfileCache(any(), any());
        }
    }
}
