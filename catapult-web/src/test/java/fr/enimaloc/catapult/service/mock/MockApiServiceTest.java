package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingStatusDto;
import fr.enimaloc.catapult.common.dto.channel.ObsData;
import fr.enimaloc.catapult.common.dto.channel.SearchResponse;
import fr.enimaloc.catapult.common.dto.connect.LinkStateResponse;
import fr.enimaloc.catapult.event.BotStateChangedEvent;
import fr.enimaloc.catapult.event.ChannelConnectionChangedEvent;
import fr.enimaloc.catapult.event.steam.SteamConnectionStateEvent;
import fr.enimaloc.catapult.event.binding.BindingDeletedEvent;
import fr.enimaloc.catapult.event.binding.BindingIgnoredStateEvent;
import fr.enimaloc.catapult.event.binding.BindingUpdatedEvent;
import fr.enimaloc.catapult.event.binding.CclStateEvent;
import fr.enimaloc.catapult.event.binding.GameChangedEvent;
import fr.enimaloc.catapult.event.minecraft.MinecraftDisconnectedEvent;
import fr.enimaloc.catapult.event.minecraft.MinecraftEnrollEvent;
import fr.enimaloc.catapult.event.minecraft.MinecraftSyncEvent;
import fr.enimaloc.catapult.event.steam.SteamTokenDeletedEvent;
import fr.enimaloc.catapult.event.steam.SteamTokenSavedEvent;
import fr.enimaloc.catapult.event.steam.SteamTokenSharedStateEvent;
import fr.enimaloc.catapult.event.tw.TwEnabledStateEvent;
import fr.enimaloc.catapult.event.tw.TwResetEvent;
import fr.enimaloc.catapult.event.tw.TwUpdatedEvent;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetAccessResponse;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetConfig;
import fr.enimaloc.catapult.service.http.ApiClient;
import fr.enimaloc.catapult.twitchat.TwitchatDispatchHub;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MockApiServiceTest {

    private final List<Object> events = new ArrayList<>();
    private final TwitchatDispatchHub hub = org.mockito.Mockito.mock(TwitchatDispatchHub.class);
    private final org.springframework.context.support.StaticMessageSource messages = messages();
    private final MockApiService service = new MockApiService(events::add, hub,
            new fr.enimaloc.catapult.service.http.ApiErrorText(messages));

    private static org.springframework.context.support.StaticMessageSource messages() {
        org.springframework.context.support.StaticMessageSource messages =
                new org.springframework.context.support.StaticMessageSource();
        messages.addMessage("api.error.template_invalid", java.util.Locale.getDefault(), "Invalid template");
        messages.addMessage("template.problem.UNKNOWN_VARIABLE", java.util.Locale.getDefault(),
                "Unknown variable {0} (position {1})");
        return messages;
    }

    private MockData data;
    private String username;
    private String bindingId;

    /** Logs in through the mock flow and binds the resulting token to a fresh "browser session". */
    private void loginAs(String code) {
        String token = service.exchangeCode(code).token();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession(true).setAttribute(ApiClient.SESSION_JWT_KEY, token);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        data = service.getData();
        username = data.getChannelDto().twitchUsername();
        // A random session (digit code) may draw no binding at all.
        bindingId = data.getPrimaryBinding() == null ? null : data.getPrimaryBinding().id();
    }

    @BeforeEach
    void setUp() {
        loginAs("{}");
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    /** A visitor has no mock data: like catapult-api's 401, the channel page is null rather than a crash. */
    @Test
    void channelPage_isNullForAVisitor() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));

        assertThat(service.channelPage("anyone", 0, null, null)).isNull();
    }

    @Test
    void deleteAccount_onlyWhenTheNameMatches_ignoringCase() {
        assertThat(service.accountInfo().status()).isEqualTo("ACTIVE");

        assertThat(service.deleteAccount(username, "WRONG")).isEqualTo(400);
        assertThat(service.accountInfo().status()).isEqualTo("ACTIVE");

        assertThat(service.deleteAccount(username, username.toUpperCase())).isEqualTo(204);
        var pending = service.accountInfo();
        assertThat(pending.status()).isEqualTo("PENDING_DELETION");
        assertThat(pending.deletionRequestedAt()).isNotBlank();

        assertThat(service.cancelAccountDeletion(username)).isEqualTo(204);
        assertThat(service.accountInfo().status()).isEqualTo("ACTIVE");
        assertThat(service.accountInfo().deletionRequestedAt()).isNull();
    }

    @Test
    void invitePage_hasACodeAndRegenerateChangesIt() {
        var before = service.invitePage();

        assertThat(before.canInvite()).isTrue();
        assertThat(before.code()).matches("[A-Z2-9]{1,12}");
        assertThat(before.inviteUrl()).endsWith("/join?invite=" + before.code());
        assertThat(before.redemptions()).isNotNull();

        var regenerated = service.regenerateInvite();
        assertThat(regenerated.status()).isEqualTo(200);

        var after = service.invitePage();
        assertThat(regenerated.body().code()).isEqualTo(after.code());
        assertThat(after.code()).isNotEqualTo(before.code());
        assertThat(after.inviteUrl()).endsWith("/join?invite=" + after.code());
    }

    @Test
    void invitePage_isNullForAVisitor() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));

        assertThat(service.invitePage()).isNull();
        assertThat(service.regenerateInvite().status()).isEqualTo(401);
    }

    @Test
    void deleteAccount_isRefusedForAnotherChannel() {
        assertThat(service.deleteAccount("someone-else", "someone-else")).isEqualTo(403);
        assertThat(service.cancelAccountDeletion("someone-else")).isEqualTo(403);
        assertThat(service.accountInfo().status()).isEqualTo("ACTIVE");
    }

    @Test
    void accountDeletionDelayDays_isTheApiDefault() {
        assertThat(service.accountDeletionDelayDays()).isEqualTo(7);
    }

    @Test
    void steamConnect_linksAtOnce_andDisconnectUnlinks_eachTellingTheCard() {
        data.setProviders(true, false, false, false);

        assertThat(service.steamConnectUrl()).isEqualTo("/connect/steam/close");
        assertThat(data.isHasSteam()).isTrue();
        assertThat(events).contains(new ChannelConnectionChangedEvent(username, "STEAM", true));
        assertThat(events).anySatisfy(e -> assertThat(e).isInstanceOfSatisfying(SteamConnectionStateEvent.class,
                steam -> assertThat(steam.connected()).isTrue()));

        events.clear();
        assertThat(service.steamDisconnect()).isEqualTo(204);
        assertThat(data.isHasSteam()).isFalse();
        assertThat(events).contains(new ChannelConnectionChangedEvent(username, "STEAM", false),
                new SteamConnectionStateEvent(username, false, false, false, false));
    }

    @Test
    void steamConnect_unavailableWithoutSteam_orForAVisitor() {
        data.setProviders(false, false, false, false);
        assertThat(service.steamConnectUrl()).isNull();

        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        assertThat(service.steamConnectUrl()).isNull();
        assertThat(service.steamDisconnect()).isEqualTo(401);
    }

    @Test
    void changelogAndStatus_answerAsAnUpCatapultApi() {
        assertThat(service.changelog()).isNotEmpty().allSatisfy(section -> assertThat(section.groups()).isNotEmpty());
        assertThat(service.apiAvailable()).isTrue();
    }

    private BindingDto binding() {
        return data.getPrimaryBinding();
    }

    // --- sessions --------------------------------------------------------------------------------

    /** Shaped as catapult-api's JWT, so that ApiClient reads the login's claims in the mock too. */
    @Test
    void exchangeCode_mintsAJwtShapedToken_withTheMembersLogin() {
        assertThat(ApiClient.currentLogin()).isEqualTo(username);
        assertThat(ApiClient.currentSubject()).isEqualTo(data.getChannelDto().id());
        assertThat(ApiClient.currentRoles()).containsExactly("ROLE_USER");
    }

    @Test
    void exchangeCode_mintsADistinctTokenPerLogin() {
        assertThat(service.exchangeCode("{}").token()).isNotEqualTo(service.exchangeCode("{}").token());
    }

    @Test
    void eachSessionGetsItsOwnData() {
        MockData first = service.getData();
        loginAs("{\"username\": \"other\"}");

        assertThat(service.getData()).isNotSameAs(first);
        assertThat(service.getData().getChannelDto().twitchUsername()).isEqualTo("other");
    }

    @Test
    void digitCodes_getRandomSessions() {
        loginAs("0");

        assertThat(service.getData()).isNotNull();
    }

    @Test
    void unknownToken_regeneratesTheSameSessionEveryTime() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession(true).setAttribute(ApiClient.SESSION_JWT_KEY, "lost-after-restart");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        MockData regenerated = service.getData();

        assertThat(regenerated.getChannelDto()).isEqualTo(MockData.randomFrom("lost-after-restart").getChannelDto());
        assertThat(service.getData()).isSameAs(regenerated);
    }

    @Test
    void noSession_hasNoData() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        assertThat(service.getData()).isNull();

        RequestContextHolder.resetRequestAttributes();
        assertThat(service.getData()).isNull();
    }

    // --- reads -----------------------------------------------------------------------------------

    @Test
    void readsComeFromTheSessionsData() {
        assertThat(service.channelList()).isEqualTo(data.getChannelList());
        assertThat(service.channelPage(username, 0, null, null).channelUser()).isEqualTo(data.getChannelUser());
        assertThat(service.channelSettings(username)).isEqualTo(data.getUserSettings());
        assertThat(service.minecraftStatus(username)).isEqualTo(data.getMinecraftLink());
    }

    @Test
    void currentBinding_isTheDetectedGames_nullWhenItHasNone() {
        loginAs("{}");
        org.junit.jupiter.api.Assumptions.assumeTrue(bindingId != null);
        data.setDetectedGame(bindingId, "STEAM", "Valheim");
        assertThat(service.currentBinding(username)).isEqualTo(data.bindingById(bindingId));

        data.setDetectedGame(null, "STEAM", "Unbound");
        assertThat(service.currentBinding(username)).isNull();
        data.setDetectedGame("no-such-binding", "STEAM", "Gone");
        assertThat(service.currentBinding(username)).isNull();
    }

    @Test
    void twitchExtensions_areThreeFixedInstalledOnes_withNothingActive() {
        var extensions = service.twitchExtensions(username);

        assertThat(extensions.installed()).extracting("id").containsExactly("mock-panel", "mock-map", "mock-old");
        assertThat(extensions.installed()).extracting("canActivate").containsExactly(true, true, false);
        assertThat(extensions.active()).isEmpty();
    }

    @Test
    void extensionLayouts_areKeptPerConfiguration() {
        org.junit.jupiter.api.Assumptions.assumeTrue(bindingId != null);
        var slots = List.of(new fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto(
                fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto.Type.PANEL, 1, "mock-panel", "Build Guide"));

        assertThat(service.saveBindingExtensions(username, bindingId, slots)).isEqualTo(204);
        assertThat(service.saveNoGameExtensions(username, slots)).isEqualTo(204);
        assertThat(service.saveIncompleteFallbackExtensions(username, slots)).isEqualTo(204);
        UUID custom = service.customBindings(username).bindings().getFirst().id();
        assertThat(service.saveCustomBindingExtensions(username, custom, slots)).isEqualTo(204);

        assertThat(data.bindingById(bindingId).extensions()).isEqualTo(slots);
        assertThat(service.channelSettings(username).noGameExtensions()).isEqualTo(slots);
        assertThat(service.channelSettings(username).incompleteFallbackExtensions()).isEqualTo(slots);
        assertThat(service.customBindings(username).extensions()).containsEntry(custom, slots);
        assertThat(service.saveCustomBindingExtensions(username, UUID.randomUUID(), slots)).isEqualTo(404);
    }

    @Test
    void searchGames_matchesCategoryNamesIgnoringCase() {
        assertThat(service.searchGames(username, "VAL")).isEqualTo(List.of(Map.of("id", "508455", "name", "Valheim")));
        assertThat((List<?>) service.searchGames(username, "")).hasSize(MockPresets.CATEGORIES.size());
        assertThat((List<?>) service.searchGames(username, "zzz")).isEmpty();
    }

    @Test
    void dtddIsInert_butAProposalIsTold() {
        assertThat(service.dtddMappingStatus(username)).isEqualTo(new DtddMappingStatusDto(null, null, false, null));
        assertThat(service.dtddSearch("doom")).isEqualTo(new SearchResponse(List.of()));
        service.dtddValidate("1");
        assertThat(events).isEmpty();
        service.dtddPropose("1", 2L, "r");
        assertThat(events).containsExactly(new fr.enimaloc.catapult.event.DtddMappingChangedEvent(username));
    }

    @Test
    void dtddPropose_reachesTheAdminReview() {
        int before = service.adminDtddProposals("PENDING").size();

        service.dtddPropose("1", 2L, "r");

        assertThat(service.adminDtddProposals("PENDING")).hasSize(before + 1);
        var first = service.adminDtddProposals("PENDING").getFirst();
        assertThat(service.adminApproveDtddProposal(first.id())).isEqualTo(204);
        assertThat(service.adminApproveDtddProposal(first.id())).isEqualTo(409);
        assertThat(service.adminRejectDtddProposal(java.util.UUID.randomUUID(), "x")).isEqualTo(404);
    }

    @Test
    void groups_addMemberByLogin_404ForAnUnknownLoginOrGroup() {
        assertThat(service.adminCreateGroup("crew", "Crew", null)).isEqualTo(201);
        var group = service.adminGroups().stream().filter(g -> g.key().equals("crew")).findFirst().orElseThrow();
        String login = allMembers().getFirst().twitchUsername();

        assertThat(service.adminAddGroupMember(group.id(), "nobody-here")).isEqualTo(404);
        assertThat(service.adminAddGroupMember(java.util.UUID.randomUUID(), login)).isEqualTo(404);
        assertThat(service.adminAddGroupMember(group.id(), " " + login.toUpperCase() + " ")).isEqualTo(204);
        assertThat(service.adminGroups().stream().filter(g -> g.key().equals("crew")).findFirst().orElseThrow().memberCount()).isEqualTo(1);
        assertThat(service.adminDeleteGroup(group.id())).isEqualTo(204);
        assertThat(service.adminDeleteGroup(group.id())).isEqualTo(404);
    }

    @Test
    void targeting_flagsAndGroups_followTheActions() {
        var member = selfMember();
        var group = service.adminGroups().getFirst();

        assertThat(service.adminMember(member.id()).twitchUsername()).isEqualTo(member.twitchUsername());
        assertThat(service.adminMember(java.util.UUID.randomUUID())).isNull();
        assertThat(service.adminMemberTargeting(java.util.UUID.randomUUID())).isNull();

        assertThat(service.adminSetMemberFlag(member.id(), "tier", "2")).isEqualTo(204);
        assertThat(service.adminSetMemberFlag(member.id(), " ", "2")).isEqualTo(400);
        assertThat(service.adminSetMemberFlag(java.util.UUID.randomUUID(), "tier", "2")).isEqualTo(404);
        assertThat(service.adminAddMemberToGroup(member.id(), group.key())).isEqualTo(204);
        assertThat(service.adminAddMemberToGroup(member.id(), "nope")).isEqualTo(404);

        var targeting = service.adminMemberTargeting(member.id());
        assertThat(targeting.flags()).containsExactly(new fr.enimaloc.catapult.common.dto.admin.MemberTargetingDto.Flag("tier", "2"));
        assertThat(targeting.groupKeys()).containsExactly(group.key());

        assertThat(service.adminRemoveMemberFromGroup(member.id(), group.id())).isEqualTo(204);
        assertThat(service.adminRemoveMemberFromGroup(member.id(), java.util.UUID.randomUUID())).isEqualTo(404);
        assertThat(service.adminDeleteMemberFlag(member.id(), "tier")).isEqualTo(204);
        assertThat(service.adminMemberTargeting(member.id()).flags()).isEmpty();
        assertThat(service.adminMemberTargeting(member.id()).groupKeys()).isEmpty();
    }

    @Test
    void noOpActions_changeNothing() {
        service.refreshSteamProfileCache(username);

        assertThat(events).isEmpty();
    }

    @Test
    void recheckGame_tellsTheGameTheMockHas_asCatapultApiWould() {
        service.recheckGame(username);

        assertThat(events).singleElement().isInstanceOf(GameChangedEvent.class);
    }

    // --- mutations publish what changed ----------------------------------------------------------

    @Test
    void toggleBot() {
        service.toggleBot(username);

        assertThat(data.isBotEnabled()).isFalse();
        assertThat(events).containsExactly(new BotStateChangedEvent(username, false));
    }

    @Test
    void bindingToggles() {
        service.cclToggle(username, bindingId, false);
        service.ignoredToggle(username, bindingId, true);

        assertThat(binding().cclEnabled()).isFalse();
        assertThat(binding().ignored()).isTrue();
        assertThat(events).containsExactly(new CclStateEvent(username, bindingId, false),
                new BindingIgnoredStateEvent(username, bindingId, true));
    }

    @Test
    void steamPrivateAck_clearsThePresetsAdvice() {
        // A digit code draws its bindings at random: the session is given the advised preset itself
        loginAs("0");
        data.setBindings(List.of(MockPresets.BINDINGS.stream()
                .filter(b -> b.sourceName().equals("STUNTBOOST")).findFirst().orElseThrow()));
        bindingId = binding().id();
        assertThat(binding().sourceName()).isEqualTo("STUNTBOOST");
        assertThat(binding().steamPrivateAdvice()).isTrue();

        assertThat(service.steamPrivateAck(username, bindingId)).isEqualTo(204);

        assertThat(binding().steamPrivateAdvice()).isFalse();
    }

    @Test
    void updateBinding() {
        service.updateBinding(username, bindingId, "7", "Doom", Set.of("Gore"));

        assertThat(binding().twitchGameName()).isEqualTo("Doom");
        assertThat(events).containsExactly(new BindingUpdatedEvent(username, bindingId, "7", "Doom", Set.of("Gore")));
    }

    @Test
    void deleteBinding() {
        service.deleteBinding(username, bindingId);

        assertThat(data.getBinding()).isEmpty();
        assertThat(events).containsExactly(new BindingDeletedEvent(username, bindingId));
    }

    @Test
    void triggerWarnings_areAttributedToTheSessionsChannel() {
        service.saveTws(bindingId, Set.of("spiders"));
        service.toggleTwEnabled(bindingId, false);
        service.resetTws(bindingId);

        assertThat(binding().twEnabled()).isFalse();
        assertThat(binding().twOverride()).isFalse();
        assertThat(events).containsExactly(new TwUpdatedEvent(username, bindingId, Set.of("spiders")),
                new TwEnabledStateEvent(username, bindingId, false),
                new TwResetEvent(username, bindingId, Set.of()));
    }

    @Test
    void resetBinding_turnsItsTogglesBackOn() {
        service.toggleTwEnabled(bindingId, false);
        service.saveTws(bindingId, Set.of("spiders"));

        service.resetBinding(bindingId);

        assertThat(binding().twEnabled()).isTrue();
        assertThat(binding().twOverride()).isFalse();
        assertThat(binding().tws()).isEmpty();
    }

    @Test
    void steamToken() {
        service.saveSteamToken(username, "KEY", true);
        service.steamTokenSharing(username, false);
        service.deleteSteamToken(username);

        assertThat(events).containsExactly(new SteamTokenSavedEvent(username, true),
                new SteamTokenSharedStateEvent(username, false), new SteamTokenDeletedEvent(username));
    }

    @Test
    void battleNetDisconnect_unlinksAndTellsThePage() {
        data.battleNetDisconnect();
        events.clear();

        service.battleNetDisconnect(username);

        assertThat(data.getBattleNetLink().status()).isEqualTo("NONE");
        assertThat(events).containsExactly(
                new fr.enimaloc.catapult.event.battlenet.BattleNetLinkEvent(username, "NONE", null, null));
    }

    @Test
    void ankamaLink_enrollsResendsAndUnlinks_tellingThePage() {
        var enrolled = service.ankamaEnroll(username, " Me#1234 ");

        assertThat(enrolled.status()).isEqualTo(200);
        assertThat(data.getAnkamaLink().status()).isEqualTo("PENDING");
        assertThat(data.getAnkamaLink().nameTag()).isEqualTo("Me#1234");
        assertThat(data.getAnkamaLink().serviceAccountTag()).isNotBlank();

        service.ankamaResend(username);
        service.ankamaDisconnect(username);

        assertThat(data.getAnkamaLink().status()).isEqualTo("NONE");
        assertThat(events).hasSize(3).allSatisfy(event ->
                assertThat(event).isInstanceOf(fr.enimaloc.catapult.event.ankama.AnkamaLinkEvent.class));
        assertThat(events.getLast()).isEqualTo(
                new fr.enimaloc.catapult.event.ankama.AnkamaLinkEvent(username, "NONE", null, null));
    }

    @Test
    void epicLink_resendsAndUnlinks_tellingThePage() {
        service.epicResend(username);
        service.epicDisconnect(username);

        assertThat(data.getEpicLink().status()).isEqualTo("NONE");
        assertThat(service.epicStatus(username)).isEqualTo(data.getEpicLink());
        assertThat(events).hasSize(2).allSatisfy(event ->
                assertThat(event).isInstanceOf(fr.enimaloc.catapult.event.epic.EpicLinkEvent.class));
        assertThat(events.getLast()).isEqualTo(
                new fr.enimaloc.catapult.event.epic.EpicLinkEvent(username, "NONE", null, null));
    }

    @Test
    void speedrunAccount_followsTheSettingsAndTellsThePage() {
        assertThat(data.speedrunData().resolvedSource()).isNull();

        service.saveSpeedrunUsername(username, "Linkus7");
        assertThat(data.speedrunData()).isEqualTo(new fr.enimaloc.catapult.common.dto.channel.SpeedrunData("Linkus7",
                false, false, null, "Linkus7", "https://www.speedrun.com/users/Linkus7", "declared"));

        service.saveSpeedrunApiKey(username, "a-secret-key");
        assertThat(data.speedrunData().resolvedSource()).isEqualTo("api_key");
        assertThat(data.speedrunData().hasApiKey()).isTrue();

        service.deleteSpeedrunApiKey(username);
        service.deleteSpeedrunUsername(username);
        assertThat(data.speedrunData().resolvedSource()).isNull();
        assertThat(data.speedrunData().declaredUsername()).isNull();

        assertThat(events).hasSize(4).allSatisfy(event ->
                assertThat(event).isInstanceOf(fr.enimaloc.catapult.event.speedrun.SpeedrunAccountChangedEvent.class));
        assertThat(events.toString()).doesNotContain("a-secret-key");
        assertThat(events.getLast()).isEqualTo(new fr.enimaloc.catapult.event.speedrun.SpeedrunAccountChangedEvent(
                username, null, false, false, null, null, null, null));
    }

    @Test
    void osuLink_isUnlinkedAndTellsThePage() {
        assertThat(data.osuData().linked()).isTrue();

        assertThat(service.deleteOsuLink(username)).isEqualTo(204);

        assertThat(data.osuData()).isEqualTo(fr.enimaloc.catapult.common.dto.channel.OsuAccountData.unlinked(true));
        assertThat(events.getLast()).isEqualTo(new fr.enimaloc.catapult.event.osu.OsuAccountChangedEvent(username,
                false, false, "", false, true, true));
    }

    @Test
    void bungieLink_isUnlinkedAndTellsThePage() {
        assertThat(data.bungieData().linked()).isTrue();

        assertThat(service.deleteBungieLink(username)).isEqualTo(204);

        assertThat(data.bungieData()).isEqualTo(fr.enimaloc.catapult.common.dto.channel.BungieAccountData.unlinked(true));
        assertThat(events.getLast()).isEqualTo(new fr.enimaloc.catapult.event.bungie.BungieAccountChangedEvent(username,
                false, false, "", false, false, true, true));
    }

    @Test
    void chessAccounts_followTheSettingsAndTellThePage() {
        assertThat(data.chessData()).isEqualTo(new fr.enimaloc.catapult.common.dto.channel.ChessData(null, null));

        assertThat(service.saveChessUsername(username, "chesscom", " Hikaru ")).isEqualTo(204);
        assertThat(service.saveChessUsername(username, "lichess", "DrNykterstein")).isEqualTo(204);
        assertThat(service.saveChessUsername(username, "lichess", "gone")).isEqualTo(400);
        assertThat(data.chessData()).isEqualTo(new fr.enimaloc.catapult.common.dto.channel.ChessData("hikaru", "DrNykterstein"));

        assertThat(service.deleteChessUsername(username, "chesscom")).isEqualTo(204);
        assertThat(data.chessData().chesscomUsername()).isNull();
        assertThat(data.chessData().lichessUsername()).isEqualTo("DrNykterstein");

        assertThat(events).hasSize(3).allSatisfy(event -> assertThat(event)
                .isInstanceOf(fr.enimaloc.catapult.event.chess.ChessAccountChangedEvent.class));
        assertThat(events.getLast()).isEqualTo(new fr.enimaloc.catapult.event.chess.ChessAccountChangedEvent(
                username, null, "DrNykterstein"));
    }

    @Test
    void blizzardSettings_followTheChoicesAndTellThePage() {
        assertThat(data.blizzardStatsData().region()).isEqualTo("eu");
        assertThat(data.blizzardStatsData().characters()).hasSize(2);
        assertThat(data.blizzardStatsData().characters()).extracting(c -> c.label())
                .containsExactly("Thrall — Draenor (80, Shaman)", "Jaina — Archimonde (70, Mage)");

        assertThat(service.saveBlizzardRegion(username, "us")).isEqualTo(204);
        assertThat(service.saveBlizzardRegion(username, "xx")).isEqualTo(400);
        assertThat(data.blizzardStatsData().region()).isEqualTo("us");

        assertThat(service.saveBlizzardWowMain(username, "eu", 1002)).isEqualTo(204);
        assertThat(service.saveBlizzardWowMain(username, "eu", 5)).isEqualTo(400);
        assertThat(data.blizzardStatsData().wowMainKey()).isEqualTo("eu:1002");

        assertThat(service.deleteBlizzardWowCharacters(username)).isEqualTo(204);
        assertThat(data.blizzardStatsData().wowImported()).isFalse();
        assertThat(data.blizzardStatsData().characters()).isEmpty();
        assertThat(data.blizzardStatsData().wowMainKey()).isNull();

        assertThat(events).hasSize(3).allSatisfy(event -> assertThat(event).isInstanceOf(fr.enimaloc.catapult.event.blizzard.BlizzardAccountChangedEvent.class));
        assertThat(events.getLast()).isEqualTo(new fr.enimaloc.catapult.event.blizzard.BlizzardAccountChangedEvent(username, false, "us", false, false, null, "", true));
    }

    @Test
    void retroAchievementsAccount_followsTheSettingsAndTellsThePage() {
        assertThat(data.retroAchievementsData().username()).isNull();
        assertThat(data.retroAchievementsData().poolAvailable()).isTrue();

        service.saveRetroAchievementsUsername(username, "Bob");
        assertThat(data.retroAchievementsData()).isEqualTo(new fr.enimaloc.catapult.common.dto.channel.RetroAchievementsData("Bob",
                "https://retroachievements.org/user/Bob", false, false, true));

        service.saveRetroAchievementsApiKey(username, "a-secret-key");
        assertThat(data.retroAchievementsData().hasApiKey()).isTrue();

        service.deleteRetroAchievementsApiKey(username);
        service.deleteRetroAchievementsUsername(username);
        assertThat(data.retroAchievementsData().username()).isNull();
        assertThat(data.retroAchievementsData().hasApiKey()).isFalse();

        assertThat(events).hasSize(4).allSatisfy(event -> assertThat(event).isInstanceOf(fr.enimaloc.catapult.event.retroachievements.RetroAchievementsAccountChangedEvent.class));
        assertThat(events.toString()).doesNotContain("a-secret-key");
        assertThat(events.getLast()).isEqualTo(new fr.enimaloc.catapult.event.retroachievements.RetroAchievementsAccountChangedEvent(username, null, null, false, false, true));
    }

    @Test
    void hypixelAccount_isSavedByNameOrUuid_refusedWhenMalformed_andForgotten() {
        assertThat(service.saveHypixelAccount(username, "not a name!")).isEqualTo(400);
        assertThat(service.saveHypixelAccount(username, "ghost")).isEqualTo(400);

        assertThat(service.saveHypixelAccount(username, "Notch")).isEqualTo(204);
        assertThat(data.hypixelData().name()).isEqualTo("Notch");
        assertThat(data.hypixelData().uuid()).hasSize(32);

        assertThat(service.saveHypixelAccount(username, "069A79F4-44E9-4726-A5BE-FCA90E38AAF5")).isEqualTo(204);
        assertThat(data.hypixelData().uuid()).isEqualTo("069a79f444e94726a5befca90e38aaf5");

        assertThat(service.deleteHypixelAccount(username)).isEqualTo(204);
        assertThat(data.hypixelData().uuid()).isNull();

        assertThat(events).hasSize(3).allSatisfy(event ->
                assertThat(event).isInstanceOf(fr.enimaloc.catapult.event.hypixel.HypixelAccountChangedEvent.class));
    }

    @Test
    void supercellTag_isNormalized_refusedWhenMalformedOrUnknown_andForgotten() {
        assertThat(service.saveSupercellAccount(username, "clash-of-clans", "#ABC")).isEqualTo(400);
        assertThat(service.saveSupercellAccount(username, "clash-of-clans", "#000")).isEqualTo(400);
        assertThat(service.saveSupercellAccount(username, "clash-of-clans", null)).isEqualTo(400);
        assertThat(service.saveSupercellAccount(username, "hay-day", "#2PP")).isEqualTo(400);
        assertThat(service.deleteSupercellAccount(username, "hay-day")).isEqualTo(400);

        assertThat(service.saveSupercellAccount(username, "clash-of-clans", " 2p o ")).isEqualTo(204);
        assertThat(data.supercellData().clashOfClans()).isEqualTo(new fr.enimaloc.catapult.common.dto.channel.SupercellData.Game("#2P0", "Chief 2P0", true));
        assertThat(data.supercellData().brawlStars().available()).isFalse();

        assertThat(service.deleteSupercellAccount(username, "clash-of-clans")).isEqualTo(204);
        assertThat(data.supercellData().clashOfClans().tag()).isNull();

        assertThat(events).hasSize(2).allSatisfy(event -> assertThat(event).isInstanceOf(fr.enimaloc.catapult.event.supercell.SupercellAccountChangedEvent.class));
    }

    @Test
    void ankamaStatus_isTheMockLink() {
        assertThat(service.ankamaStatus(username)).isEqualTo(data.getAnkamaLink());
    }

    /** The admin calls go through the mock store: a Shield login, its code, then the pool actions. */
    @Test
    void adminEpicAccounts_addWithAPastedCode_thenPatchAndDelete() {
        int before = service.adminEpicAccounts().accounts().size();

        var bot = service.adminAddEpicAccount("0123456789abcdef0123456789abcdef", null).body();

        assertThat(bot.authState()).isEqualTo("READY");
        assertThat(service.adminEpicAccounts().accounts()).hasSize(before + 1);
        assertThat(service.adminPatchEpicAccount(bot.id(), Map.of("enabled", false)).body().enabled()).isFalse();
        assertThat(service.adminDeleteEpicAccount(bot.id())).isEqualTo(204);
        assertThat(service.adminEpicAccounts().accounts()).hasSize(before);
    }

    @Test
    void adminAnkamaAccounts_logInWithAShieldCode_thenPatchAndDelete() {
        int before = service.adminAnkamaAccounts().size();
        UUID loginId = service.adminStartAnkamaLogin(null).body().loginId();

        var bot = service.adminCompleteAnkamaLogin(loginId,
                "http://127.0.0.1:9001/authorized?code=" + MockAnkamaAccountsStore.SHIELD_LOGIN_CODE).body();

        assertThat(bot.authState()).isEqualTo("CODE_REQUIRED");
        assertThat(service.adminAnkamaAccounts()).hasSize(before + 1);
        assertThat(service.adminResendAnkamaCode(bot.id())).isEqualTo(202);
        assertThat(service.adminSubmitAnkamaCode(bot.id(), MockAnkamaAccountsStore.CODE).status()).isEqualTo(202);
        assertThat(service.adminPatchAnkamaAccount(bot.id(), Map.of("enabled", false)).body().enabled()).isFalse();
        assertThat(service.adminDeleteAnkamaAccount(bot.id())).isEqualTo(204);
        assertThat(service.adminAnkamaAccounts()).hasSize(before);
    }

    @Test
    void minecraftLink() {
        service.minecraftEnroll(username, "Steve");
        service.minecraftSync(username);
        service.minecraftDisconnect(username);

        assertThat(data.getMinecraftLink()).isEqualTo(new LinkStateResponse("NONE", null, null));
        assertThat(events).containsExactly(new MinecraftEnrollEvent(username, "PENDING", "Steve"),
                new MinecraftSyncEvent(username, "ACCEPTED", "Steve"), new MinecraftDisconnectedEvent(username));
    }

    @Test
    void obsSettings_areSavedWithoutEvents() {
        service.saveObsSettings(username, false, "10.0.0.2", 4456, null);

        assertThat(data.getPage(username, null, null).obs()).isEqualTo(new ObsData(false, "10.0.0.2", 4456, true));
        assertThat(events).isEmpty();
    }

    @Test
    void widget_resolvesItsTokenAcrossSessions_andFollowsTheObsToggle() {
        UUID token = data.getWidgetToken();
        UUID owner = data.getChannelDto().id();
        service.saveObsSettings(username, true, "10.0.0.2", 4456, "pw");
        // Read from another (anonymous) request, like an OBS browser source.
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));

        assertThat(service.widgetAccess(token).body())
                .isEqualTo(new TwitchatWidgetAccessResponse(owner.toString(), true));
        assertThat(service.widgetObsConfig(token))
                .isEqualTo(new TwitchatWidgetConfig("10.0.0.2", 4456, "pw", "auto"));

        data.saveObsSettings(false, "10.0.0.2", 4456, null);
        assertThat(service.widgetAccess(token).body())
                .isEqualTo(new TwitchatWidgetAccessResponse(owner.toString(), false));
        assertThat(service.widgetObsConfig(token)).isNull();

        UUID unknown = UUID.randomUUID();
        assertThat(service.widgetAccess(unknown).status()).isEqualTo(404);
        assertThat(service.widgetObsConfig(unknown)).isNull();
    }

    @Test
    void regeneratingTheWidget_changesItsToken_andTheOldOneStopsResolving() {
        UUID old = data.getWidgetToken();
        assertThat(service.twitchatSettings(username).widgetToken()).isEqualTo(old.toString());

        var regenerated = service.regenerateTwitchatWidget(username).body();

        assertThat(regenerated.widgetToken()).isNotEqualTo(old.toString());
        assertThat(service.twitchatSettings(username).widgetToken()).isEqualTo(regenerated.widgetToken());
        assertThat(service.widgetAccess(old).status()).isEqualTo(404);
        assertThat(service.widgetAccess(UUID.fromString(regenerated.widgetToken())).status()).isEqualTo(200);
    }

    @Test
    void settings_areSaved_eachSaveTellingTheirWholeState() {
        service.saveCclSettings(username, false, Set.of("Gore"));
        service.saveTwSettings(username, true, Set.of("spiders"));
        service.saveNoGameSettings(username, "1", "Just Chatting", Set.of(), true, true, false, null);
        service.saveIncompleteFallbackSettings(username, "2", "Other", Set.of("Drugs"), null);

        assertThat(data.getUserSettings().cclFeatureEnabled()).isFalse();
        assertThat(data.getUserSettings().twFeatureEnabled()).isTrue();
        assertThat(data.getUserSettings().noGameTwitchGameName()).isEqualTo("Just Chatting");
        assertThat(data.getUserSettings().incompleteFallbackCcls()).containsExactly("Drugs");
        assertThat(events).hasSize(4).allSatisfy(e -> assertThat(e).isInstanceOf(fr.enimaloc.catapult.event.ChannelSettingsUpdatedEvent.class));
        var last = ((fr.enimaloc.catapult.event.ChannelSettingsUpdatedEvent) events.getLast()).settings();
        assertThat(last.ccl().blockedCcls()).containsExactly("Gore");
        assertThat(last.tw().enabled()).isTrue();
        assertThat(last.noGame().twitchGameName()).isEqualTo("Just Chatting");
        assertThat(last.incompleteFallback().ccls()).containsExactly("Drugs");
    }

    @Test
    void fallbackTitles_keptWhenNull_clearedWhenBlank_likeCatapultApi() {
        assertThat(service.saveIncompleteFallbackSettings(username, "2", "Other", Set.of(), " {{GAME}} soon ").status()).isEqualTo(204);
        assertThat(data.getUserSettings().incompleteFallbackTitle()).isEqualTo("{{GAME}} soon");
        service.saveIncompleteFallbackSettings(username, "2", "Other", Set.of(), null);
        assertThat(data.getUserSettings().incompleteFallbackTitle()).isEqualTo("{{GAME}} soon");

        service.saveNoGameSettings(username, "1", "Just Chatting", Set.of(), true, true, false, "Chatting");
        assertThat(data.getUserSettings().noGameTitle()).isEqualTo("Chatting");
        var settings = ((fr.enimaloc.catapult.event.ChannelSettingsUpdatedEvent) events.getLast()).settings();
        assertThat(settings.title().noGame()).isEqualTo("Chatting");
        assertThat(settings.title().incompleteFallback()).isEqualTo("{{GAME}} soon");

        service.saveNoGameSettings(username, "1", "Just Chatting", Set.of(), true, true, false, "");
        assertThat(data.getUserSettings().noGameTitle()).isNull();
        assertThat(service.saveNoGameSettings(username, "1", "Just Chatting", Set.of(), true, true, false,
                "x".repeat(141)).status()).isEqualTo(400);
    }

    @Test
    void previewTitle_replacesTheVariablesWithExamples() {
        var preview = service.previewTitle(username, new fr.enimaloc.catapult.common.dto.channel.TitlePreviewRequest(
                "Live {{GAME}} {{HAS_GAME ? [[x]] : [[y]]}}", "TEMPLATE", null, null));

        assertThat(preview.title()).isEqualTo("Live " + MockApiService.PREVIEW_GAME + " {{HAS_GAME ? [[x]] : [[y]]}}");
        assertThat(service.previewTitle(username, new fr.enimaloc.catapult.common.dto.channel.TitlePreviewRequest(
                "  ", "TEMPLATE", null, null)).title()).isNull();
    }

    @Test
    void drops_areOffered_andFilterTheBindings() {
        var page = service.channelPage(username, 0, null, null);
        assertThat(page.drops()).hasSize(1);
        String category = page.drops().keySet().iterator().next();

        var filtered = service.channelPage(username, 0, null, "DROPS");
        assertThat(filtered.bindings().content()).extracting(b -> b.twitchGameId()).containsOnly(category);
        assertThat(filtered.filterSource()).isEqualTo("DROPS");
    }

    @Test
    void customBindingTitle_keptWhenNull_clearedWhenBlank_likeCatapultApi() {
        var created = service.createCustomBinding(username, new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "Titled", "509663", "Special Events", Set.of(), Set.of(), false, " {{GAME}} live ")).body();
        assertThat(created.title()).isEqualTo("{{GAME}} live");

        var kept = service.updateCustomBinding(username, created.id(), new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "Titled", "509663", "Special Events", Set.of(), Set.of(), false, null)).body().binding();
        assertThat(kept.title()).isEqualTo("{{GAME}} live");

        var cleared = service.updateCustomBinding(username, created.id(), new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "Titled", "509663", "Special Events", Set.of(), Set.of(), false, "")).body().binding();
        assertThat(cleared.title()).isNull();
        assertThat(service.updateCustomBinding(username, created.id(), new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "Titled", "509663", "Special Events", Set.of(), Set.of(), false, "x".repeat(141))).status()).isEqualTo(400);
    }

    @Test
    void titleSettings_areOfferedInMock_savedPerChannel_andToldAsAnEvent() {
        assertThat(data.getUserSettings().titleAvailable()).isTrue();

        assertThat(service.saveTitleSettings(username, true, "  Playing {{GAME}} ").status()).isEqualTo(204);
        assertThat(data.getUserSettings().titleFeatureEnabled()).isTrue();
        assertThat(data.getUserSettings().titleTemplate()).isEqualTo("Playing {{GAME}}");
        var settings = ((fr.enimaloc.catapult.event.ChannelSettingsUpdatedEvent) events.getLast()).settings();
        assertThat(settings.title()).isEqualTo(new fr.enimaloc.catapult.common.event.ChannelEvents.Settings.Title(
                true, "Playing {{GAME}}"));

        assertThat(service.saveTitleSettings(username, true, "x".repeat(141)).status()).isEqualTo(400);
        assertThat(data.getUserSettings().titleTemplate()).isEqualTo("Playing {{GAME}}");
    }

    @Test
    void titles_refusedByTheirLanguage_answerTemplateInvalid_likeCatapultApi() {
        var refused = service.saveTitleSettings(username, true, "{{NOPE}} live");
        assertThat(refused.status()).isEqualTo(400);
        assertThat(refused.error().code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.TEMPLATE_INVALID);
        tools.jackson.databind.JsonNode problem = refused.error().problem().get("problems").get(0);
        assertThat(problem.get("code").asString()).isEqualTo("UNKNOWN_VARIABLE");
        assertThat(problem.get("name").asString()).isEqualTo("NOPE");
        assertThat(problem.get("start").asInt()).isZero();
        assertThat(problem.get("path").isNull()).isTrue();
        assertThat(data.getUserSettings().titleTemplate()).isNotEqualTo("{{NOPE}} live");
        assertThat(new fr.enimaloc.catapult.service.http.ApiErrorText(messages)
                .templateLines(refused.error(), java.util.Locale.getDefault()))
                .containsExactly("Unknown variable NOPE (position 1)");

        assertThat(service.bindingTitle(username, bindingId, "{{NOPE}}").error().code())
                .isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.TEMPLATE_INVALID);
        assertThat(service.saveNoGameSettings(username, "1", "Just Chatting", Set.of(), true, true, false,
                "{{HAS_GAME ? [[x]]").status()).isEqualTo(400);
        assertThat(service.saveIncompleteFallbackSettings(username, "2", "Other", Set.of(), "{{CHANNEL}}").status())
                .isEqualTo(400);
        // a scope of the mock's own settings: every title experiment open
        assertThat(service.saveTitleSettings(username, true, "{{HAS_TW ? [[TW]] : [[{{DROP_NAME}}]]}}").status())
                .isEqualTo(204);
    }

    @Test
    void titleLimit_leavesTheVariablesOut_likeCatapultApi() {
        String template = "x".repeat(130) + " {{GAME}} {{GUEST_STARS}} {{CATEGORY}}";
        assertThat(service.saveTitleSettings(username, true, template).status()).isEqualTo(204);
        assertThat(service.bindingTitle(username, bindingId, template).status()).isEqualTo(204);
        assertThat(service.saveTitleSettings(username, true, "{{GAME}}".repeat(63)).status()).isEqualTo(400);
    }

    @Test
    void bindingTitle_isSaved_andToldAsAnEvent_blankBeingNone() {
        assertThat(service.bindingTitle(username, bindingId, "{{GAME}} blind").status()).isEqualTo(204);
        assertThat(binding().title()).isEqualTo("{{GAME}} blind");

        service.bindingTitle(username, bindingId, "  ");
        assertThat(binding().title()).isNull();
        assertThat(events).containsExactly(
                new fr.enimaloc.catapult.event.binding.BindingTitleEvent(username, bindingId, "{{GAME}} blind"),
                new fr.enimaloc.catapult.event.binding.BindingTitleEvent(username, bindingId, ""));
        assertThat(service.bindingTitle(username, bindingId, "x".repeat(141)).status()).isEqualTo(400);
        // A variable not written exactly is kept as typed
        assertThat(service.saveTitleSettings(username, true, "{{ORIGINAL_TITLE}} {{game}}").status()).isEqualTo(204);
    }

    @Test
    void raidSettings_areOfferedInMock_savedPerChannel_andToldAsAnEvent() {
        assertThat(data.getUserSettings().raidRestoreGameAvailable()).isTrue();

        assertThat(service.saveRaidSettings(username, 20)).isEqualTo(204);
        assertThat(data.getUserSettings().raidRestoreGameMinutes()).isEqualTo(20);
        var settings = ((fr.enimaloc.catapult.event.ChannelSettingsUpdatedEvent) events.getLast()).settings();
        assertThat(settings.raid().restoreGameMinutes()).isEqualTo(20);

        service.saveRaidSettings(username, 0);
        assertThat(data.getUserSettings().raidRestoreGameMinutes()).isNull();
        assertThat(service.saveRaidSettings(username, 121)).isEqualTo(400);
        assertThat(data.getUserSettings().raidRestoreGameMinutes()).isNull();
    }

    @Test
    void twitchatEvents_keepCatapultApisLimits() {
        TwitchatEventActionDto payload = new TwitchatEventActionDto("CUSTOM_CHAT_MESSAGE", "RAW", "{\"message\":\"hi\"}", true);

        assertThat(service.saveTwitchatEvent(username, "BOT_ENABLED", java.util.Collections.nCopies(21, payload)))
                .containsExactly(new fr.enimaloc.catapult.common.dto.twitchat.TwitchatValidationError(20, "action",
                        "At most 20 payloads per event"));
        String huge = "{\"message\":\"" + "x".repeat(33_000) + "\"}";
        assertThat(service.testTwitchatEvent(username, "BOT_ENABLED",
                List.of(payload, new TwitchatEventActionDto("CUSTOM_CHAT_MESSAGE", "RAW", huge, true))))
                .singleElement().satisfies(e -> {
                    assertThat(e.index()).isEqualTo(1);
                    assertThat(e.field()).isEqualTo("dataJson");
                });
        assertThat(service.twitchatEvents(username).get("BOT_ENABLED")).isNullOrEmpty();
    }

    @Test
    void twitchatEvents_areSavedThenReadBack() {
        List<TwitchatEventActionDto> payloads = List.of(new TwitchatEventActionDto("CUSTOM_CHAT_MESSAGE", "RAW", "{\"message\":\"hi\"}", true));

        assertThat(service.saveTwitchatEvent(username, "BOT_ENABLED", payloads)).isEmpty();

        assertThat(service.twitchatEvents(username).get("BOT_ENABLED")).isEqualTo(payloads);
    }

    @Test
    void invalidTwitchatEvent_returnsItsErrors_andIsNotSaved() {
        List<TwitchatEventActionDto> bad = List.of(new TwitchatEventActionDto("NOPE", "RAW", "{}", true));

        assertThat(service.saveTwitchatEvent(username, "BOT_ENABLED", bad)).isNotEmpty();

        assertThat(service.twitchatEvents(username).get("BOT_ENABLED")).isEmpty();
    }

    @Test
    void testTwitchatEvent_publishesTheDispatchOnTheHub() {
        List<TwitchatEventActionDto> payloads = List.of(new TwitchatEventActionDto("CUSTOM_CHAT_MESSAGE", "RAW", "{\"message\":\"hi\"}", true));

        assertThat(service.testTwitchatEvent(username, "BOT_ENABLED", payloads)).isEmpty();

        org.mockito.Mockito.verify(hub).publish(org.mockito.ArgumentMatchers.eq(service.currentUserId()),
                org.mockito.ArgumentMatchers.contains("\"eventType\":\"BOT_ENABLED\""));
    }

    @Test
    void testTwitchatEvent_rendersVariablesAndEveryButton() {
        List<TwitchatEventActionDto> payloads = List.of(new TwitchatEventActionDto("CUSTOM_CHAT_MESSAGE", "RAW",
                "{\"message\":\"{{CHANNEL}} joue à {{GAME_NAME}}\",\"actions\":[{\"label\":\"x\",\"url\":\"{{action:REVERT_CATEGORY}}\"}]}", true));

        service.testTwitchatEvent(username, "BOT_ENABLED", payloads);

        org.mockito.Mockito.verify(hub).publish(org.mockito.ArgumentMatchers.eq(service.currentUserId()), org.mockito.ArgumentMatchers.argThat(json ->
                json.contains(username + " joue à Jeu de test") && json.contains("mock-revert_category-")));
    }

    @Test
    void dispatchTwitchatEvent_sendsTheEnabledPayloads_withTheEventsActionsOnly() {
        service.saveTwitchatEvent(username, "STREAM_STARTED", List.of(
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{\"message\":\"{{CHANNEL}} is live\"}", true),
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{\"message\":\"off\"}", false),
                // REVERT_CATEGORY doesn't apply to a stream start: skipped whole, like catapult-api does.
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{\"message\":\"{{action:REVERT_CATEGORY}}\"}", true)));

        assertThat(service.dispatchTwitchatEvent("STREAM_STARTED", Map.of())).isEqualTo(1);

        org.mockito.Mockito.verify(hub).publish(org.mockito.ArgumentMatchers.eq(service.currentUserId()), org.mockito.ArgumentMatchers.argThat(json ->
                json.contains(username + " is live") && !json.contains("off") && json.contains("\"eventType\":\"STREAM_STARTED\"")));
    }

    @Test
    void twitchatEvent_withAnUnknownVariable_isRefusedLikeTheApi_andNotSaved() {
        List<TwitchatEventActionDto> bad = List.of(
                new TwitchatEventActionDto("CUSTOM_CHAT_MESSAGE", "RAW", "{\"message\":\"{{GAME_NAME}}\"}", true),
                new TwitchatEventActionDto("CUSTOM_CHAT_MESSAGE", "RAW",
                        "{\"message\":\"hi\",\"actions\":[{\"label\":\"{{NOPE}}\"}]}", true));

        // what catapult-api answers: a TEMPLATE_INVALID problem listing each problem at its path
        fr.enimaloc.catapult.service.http.ApiError problem = service.twitchatTemplateProblem("BOT_ENABLED", bad);
        assertThat(problem.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.TEMPLATE_INVALID);
        assertThat(problem.problem().get("status").asInt()).isEqualTo(400);
        tools.jackson.databind.JsonNode listed = problem.problem().get("problems");
        assertThat(listed.size()).isEqualTo(1);
        assertThat(listed.get(0).get("code").asString()).isEqualTo("UNKNOWN_VARIABLE");
        assertThat(listed.get(0).get("start").asInt()).isZero();
        assertThat(listed.get(0).get("length").asInt()).isEqualTo(8);
        assertThat(listed.get(0).get("name").asString()).isEqualTo("NOPE");
        assertThat(listed.get(0).get("path").asString()).isEqualTo("$[1].actions[0].label");
        assertThat(service.twitchatTemplateProblem("BOT_ENABLED", bad.subList(0, 1))).isNull();

        // and what the web makes of it, as with the real API
        assertThat(service.saveTwitchatEvent(username, "BOT_ENABLED", bad)).containsExactly(
                new fr.enimaloc.catapult.common.dto.twitchat.TwitchatValidationError(1, "actions[0].label",
                        "Unknown variable NOPE (position 1)"));
        assertThat(service.testTwitchatEvent(username, "STREAM_STARTED", List.of(new TwitchatEventActionDto(
                "CUSTOM_CHAT_MESSAGE", "RAW", "{\"message\":\"{{HAS_GAME ? [[x]]\"}", true)))).hasSize(1);
        assertThat(service.twitchatTemplateProblem("STREAM_STARTED", List.of(new TwitchatEventActionDto(
                "CUSTOM_CHAT_MESSAGE", "RAW", "{\"message\":\"{{HAS_GAME ? [[x]]\"}", true))).problem()
                .get("problems").get(0).get("name").isNull()).isTrue();
        assertThat(service.twitchatEvents(username).get("BOT_ENABLED")).isNullOrEmpty();
    }

    @Test
    void twitchatEvent_ofAnUnknownEvent_skipsTheTemplateCheck() {
        assertThat(service.saveTwitchatEvent(username, "NOPE", List.of(new TwitchatEventActionDto(
                "CUSTOM_CHAT_MESSAGE", "RAW", "{\"message\":\"{{NOPE}}\"}", true)))).isEmpty();
    }

    @Test
    void dispatchTwitchatEvent_rendersTheEventsVariables_andConditions() {
        service.saveTwitchatEvent(username, "KILL_SCORED", List.of(new TwitchatEventActionDto("CUSTOM_CHAT_MESSAGE",
                "RAW", "{\"message\":\"{{CHANNEL}}: {{WEAPON}}[{{STREAK}}]{{HAS_GAME ? [[ on {{GAME}}]] : [[]]}}"
                + "{{IS_MATURE ? [[ 18+]] : [[]]}}{{HAS_STREAK ? [[ streak]] : [[]]}} {{nope}}\"}", true)));

        service.dispatchTwitchatEvent("KILL_SCORED", Map.of("GAME_NAME", "CS2", "WEAPON", "ak47", "CHANNEL", "x"));

        org.mockito.Mockito.verify(hub).publish(org.mockito.ArgumentMatchers.eq(service.currentUserId()),
                org.mockito.ArgumentMatchers.contains(username + ": ak47[] on CS2 {{nope}}"));
    }

    @Test
    void dispatchTwitchatEvent_withoutGame_hasNoGame() {
        service.saveTwitchatEvent(username, "STREAM_STARTED", List.of(new TwitchatEventActionDto("CUSTOM_CHAT_MESSAGE",
                "RAW", "{\"message\":\"[{{GAME_NAME}}]{{HAS_GAME ? [[game]] : [[none]]}}\"}", true)));

        service.dispatchTwitchatEvent("STREAM_STARTED", Map.of());

        org.mockito.Mockito.verify(hub).publish(org.mockito.ArgumentMatchers.eq(service.currentUserId()),
                org.mockito.ArgumentMatchers.contains("[]none"));
    }

    @Test
    void dispatchTwitchatEvent_withNothingToSend_publishesNothing() {
        assertThat(service.dispatchTwitchatEvent("NO_GAME_DETECTED", Map.of())).isZero();

        org.mockito.Mockito.verifyNoInteractions(hub);
    }

    @Test
    void toggleBot_sendsItsTwitchatEvent() {
        service.saveTwitchatEvent(username, "BOT_DISABLED", List.of(
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{\"message\":\"bot off\"}", true)));

        service.toggleBot(username);

        org.mockito.Mockito.verify(hub).publish(org.mockito.ArgumentMatchers.eq(service.currentUserId()),
                org.mockito.ArgumentMatchers.contains("\"eventType\":\"BOT_DISABLED\""));
    }

    // --- admin: members ------------------------------------------------------------------------

    /** As catapult-api: an active member other than the admin, never the system account; the token logs in as them. */
    @Test
    void adminImpersonate_mintsATokenForTheMember_refusesSelfSystemAndUnknown() {
        data.addModeratedChannel();
        var members = allMembers();
        var target = members.stream().filter(m -> m.twitchUsername().equals("moderee_1")).findFirst().orElseThrow();
        assertThat(target.systemAccount()).isFalse();

        assertThat(service.adminImpersonate(selfMember().twitchUsername())).isEqualTo(new ApiClient.Result<>(403, null));
        assertThat(service.adminImpersonate("catapult_bot")).isEqualTo(new ApiClient.Result<>(403, null));
        assertThat(service.adminImpersonate("nobody")).isEqualTo(new ApiClient.Result<>(404, null));
        var result = service.adminImpersonate(target.twitchUsername());
        assertThat(result.status()).isEqualTo(200);
        String token = result.body();
        assertThat(token).isNotNull();

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession(true).setAttribute(ApiClient.SESSION_JWT_KEY, token);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertThat(service.getData().getChannelDto().twitchUsername()).isEqualTo(target.twitchUsername());
        assertThat(ApiClient.currentLogin()).isEqualTo(target.twitchUsername());
        assertThat(service.isAdmin()).isFalse();
    }

    /** As catapult-api: every account that logged in is a member, whichever session the admin looks from. */
    @Test
    void adminMembers_listsTheAccountsOfOtherMockSessions_soTheAdminCanImpersonateThem() {
        String other = username;
        loginAs("1");

        var members = allMembers();
        assertThat(selfMember().twitchUsername()).isEqualTo(username);
        assertThat(members).extracting(m -> m.twitchUsername()).contains(other);
        assertThat(service.adminImpersonate(other).status()).isEqualTo(200);
    }

    /** A deleted member stays deleted, even once their session is used again. */
    @Test
    void adminDeleteMember_isNotUndoneByTheMembersNextRequest() {
        UUID other = service.currentUserId();
        String otherToken = (String) ((ServletRequestAttributes) RequestContextHolder.getRequestAttributes())
                .getRequest().getSession().getAttribute(ApiClient.SESSION_JWT_KEY);
        loginAs("1");
        service.adminDeleteMember(other);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession(true).setAttribute(ApiClient.SESSION_JWT_KEY, otherToken);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertThat(allMembers()).noneMatch(m -> m.id().equals(other));
    }

    /** Every member, page after page, as the admin tab would browse them. */
    private java.util.List<fr.enimaloc.catapult.common.dto.admin.AdminMemberDto> allMembers() {
        java.util.List<fr.enimaloc.catapult.common.dto.admin.AdminMemberDto> all = new java.util.ArrayList<>();
        var first = service.adminMembers("", 0);
        all.addAll(first.members());
        for (int page = 1; page < first.totalPages(); page++) all.addAll(service.adminMembers("", page).members());
        return all;
    }

    private fr.enimaloc.catapult.common.dto.admin.AdminMemberDto selfMember() {
        return allMembers().stream().filter(m -> m.id().equals(service.currentUserId())).findFirst().orElseThrow();
    }

    @Test
    void adminMembers_pagesFiftyAtATime_byUsername_namelessLast() {
        var first = service.adminMembers("", 0);
        var last = service.adminMembers("", first.totalPages() - 1);

        assertThat(first.members()).hasSize(50);
        assertThat(first.number()).isZero();
        assertThat(first.totalPages()).isGreaterThan(2);
        assertThat(first.totalElements()).isGreaterThan(120);
        assertThat(first.members()).extracting(m -> m.twitchUsername()).isSorted();
        assertThat(last.members().getLast().twitchUsername()).isNull(); // the inactive account, nameless
        assertThat(allMembers()).filteredOn(m -> m.systemAccount()).hasSize(1);
        assertThat(allMembers()).extracting(m -> m.id()).contains(service.currentUserId());
        assertThat(service.adminMembers("", 99).members()).isEmpty();
    }

    @Test
    void adminMembers_filtersByUsernameSubstring_orExactTwitchId_andSearchesTwentyAtMost() {
        assertThat(service.adminMembers("VIEWER05", 0).members()).extracting(m -> m.twitchUsername())
                .containsExactly("viewer050", "viewer051", "viewer052", "viewer053", "viewer054", "viewer055",
                        "viewer056", "viewer057", "viewer058", "viewer059");
        assertThat(service.adminMembers("5000007", 0).members()).extracting(m -> m.twitchUsername()).containsExactly("viewer007");
        assertThat(service.adminMembers("500000", 0).members()).isEmpty(); // an id is matched whole
        assertThat(service.adminMembers("  ", 0).totalElements()).isGreaterThan(120);

        assertThat(service.adminSearchMembers("viewer")).hasSize(20).extracting(m -> m.twitchUsername()).isSorted();
        assertThat(service.adminSearchMembers("viewer10")).extracting(m -> m.twitchUsername())
                .containsExactly("viewer100", "viewer101", "viewer102", "viewer103", "viewer104", "viewer105",
                        "viewer106", "viewer107", "viewer108", "viewer109");
        assertThat(service.adminSearchMembers("  ")).isEmpty();
        assertThat(service.adminSearchMembers(null)).isEmpty();
    }

    @Test
    void adminMemberActions_changeTheList() {
        java.util.UUID self = service.currentUserId();

        service.adminToggleMemberBot(self);
        service.adminUnlinkMemberSteam(self);
        assertThat(selfMember()).matches(m -> !m.botEnabled() && m.steamId() == null);

        service.adminPromoteMemberToSystem(self);
        assertThat(allMembers()).filteredOn(m -> m.systemAccount())
                .extracting(m -> m.id()).containsExactly(self);

        service.adminUnlinkMemberTwitch(self);
        assertThat(selfMember()).matches(m -> m.twitchId() == null && "INACTIVE".equals(m.status()));
        assertThat(service.adminMembers("", 0).isLive(self)).isFalse();

        service.adminDeleteMember(self);
        assertThat(allMembers()).noneMatch(m -> m.id().equals(self));
    }

    // --- admin: CCL, caches, data ---

    @Test
    void adminCcl_savesACclsMappings() {
        loginAs("{}");
        var first = service.adminCcl().ccls().getFirst();

        assertThat(service.adminSaveCclMappings(first.id(), Set.of(3L))).isEqualTo(204);
        assertThat(service.adminSaveCclMappings("no-such-ccl", Set.of(3L))).isEqualTo(404);
        assertThat(service.adminRefreshCcl()).isEqualTo(204);

        assertThat(service.adminCcl().ccls().getFirst().mappedIds()).isEqualTo("3");
        assertThat(service.adminCcl().igdbDescriptors()).isNotEmpty();
    }

    @Test
    void adminCaches_pageSearchAndEvict() {
        loginAs("{}");
        assertThat(service.adminCaches()).extracting(c -> c.name()).contains("igdb-game-cache", "tw-known-paths");

        var entries = service.adminCacheEntries("igdb-game-cache", null, 0);
        assertThat(entries.content()).hasSize(25);
        assertThat(entries.totalPages()).isEqualTo(2);
        assertThat(service.adminCacheEntries("igdb-game-cache", "", 1).content()).hasSize(5);

        String key = entries.content().getFirst().key();
        assertThat(service.adminCacheEntries("igdb-game-cache", "#1", 0).content()).extracting(e -> e.key()).contains(key);
        assertThat(service.adminCacheEntry("igdb-game-cache", key).expiresInSeconds()).isPositive();
        assertThat(service.adminCacheEntry("chat-command-user-cache",
                service.adminCacheEntries("chat-command-user-cache", null, 0).content().getFirst().key()).detail())
                .isInstanceOf(java.util.List.class);

        assertThat(service.adminDeleteCacheEntry("igdb-game-cache", key)).isEqualTo(204);
        assertThat(service.adminDeleteCacheEntry("igdb-game-cache", key)).isEqualTo(404);
        assertThat(service.adminDeleteCacheEntry("tw-known-paths", "game.name")).isEqualTo(400);
        assertThat(service.adminCacheEntries("nope", null, 0)).isNull();
    }

    @Test
    void adminData_createUpdateDelete() {
        loginAs("{}");
        assertThat(service.adminDataRepos()).extracting(r -> r.name()).containsExactly("chat-command", "igdb-rating-descriptor");

        assertThat(service.adminCreateDataRow("chat-command", Map.of("name", "!hi", "template", "hello"))).isEqualTo(201);
        var created = service.adminDataRows("chat-command", "!hi", 0).content();
        assertThat(created).hasSize(1);
        String id = String.valueOf(created.getFirst().get("id"));

        assertThat(service.adminUpdateDataRow("chat-command", id, Map.of("template", "hey"))).isEqualTo(200);
        assertThat(service.adminDataRow("chat-command", id)).containsEntry("template", "hey").containsKey("aliases");

        assertThat(service.adminDeleteDataRow("chat-command", id)).isEqualTo(204);
        assertThat(service.adminDataRow("chat-command", id)).isNull();
        assertThat(service.adminUpdateDataRow("chat-command", id, Map.of())).isEqualTo(404);
    }

    @Test
    void adminData_refusesToDeleteADescriptorACclStillMaps() {
        loginAs("{}");
        String mapped = String.valueOf(service.adminCcl().ccls().getFirst().igdbMappings().getFirst().id());

        assertThat(service.adminDeleteDataRow("igdb-rating-descriptor", mapped)).isEqualTo(409);
    }

    @Test
    void experiments_areSharedAndEditableThroughTheService() {
        loginAs("exp");
        var list = service.adminExperiments();
        assertThat(list).extracting("key").contains("new-dashboard");
        UUID id = list.stream().filter(e -> e.key().equals("new-dashboard")).findFirst().orElseThrow().id();
        var settings = service.adminExperiment(id);
        UUID variant = settings.variants().get(1).id();
        assertThat(service.adminExperiment(UUID.randomUUID())).isNull();
        assertThat(service.adminFlagKeys()).isNotNull();

        assertThat(service.adminExperimentAction(id, "reassign")).isEqualTo(204);
        assertThat(service.adminExperimentWeightsPreview(id, Map.of(settings.variants().get(0).id(), 50, variant, 50))).isNotNull();
        assertThat(service.adminExperimentWeightsPreview(UUID.randomUUID(), Map.of())).isNull();
        assertThat(service.adminExperimentWeights(id, Map.of(settings.variants().get(0).id(), 50, variant, 50))).isEqualTo(204);

        assertThat(service.adminAddExperimentRule(id,
                new fr.enimaloc.catapult.common.dto.experiment.ExperimentRuleRequest("RANDOM", 1, 50, null, null, null)))
                .isEqualTo(204);
        UUID rule = service.adminExperiment(id).rules().getFirst().id();
        assertThat(service.adminDeleteExperimentRule(id, rule)).isEqualTo(204);

        String login = service.adminMembers("", 0).members().getFirst().twitchUsername();
        assertThat(service.adminAddExperimentOverride(id,
                new fr.enimaloc.catapult.common.dto.experiment.ExperimentOverrideRequest("USER", "EXCLUDE", 1, " " + login.toUpperCase() + " ",
                        null, null, null, null))).isEqualTo(204);
        assertThat(service.adminAddExperimentOverride(id,
                new fr.enimaloc.catapult.common.dto.experiment.ExperimentOverrideRequest("USER", "EXCLUDE", 1, "nobody-here",
                        null, null, null, null))).isEqualTo(404);
        UUID override = service.adminExperiment(id).overrides().getFirst().id();
        assertThat(service.adminDeleteExperimentOverride(id, override)).isEqualTo(204);

        var assignments = service.adminExperimentAssignments(id, null, "", 0);
        assertThat(assignments).isNotNull();
        assertThat(service.adminExperimentAssignments(UUID.randomUUID(), null, "", 0)).isNull();
        assertThat(service.adminMoveExperimentAssignment(id, UUID.randomUUID(), variant)).isEqualTo(404);
    }

    private static fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody toExperiment(UUID experiment, UUID variant) {
        return new fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody("T", "B",
                fr.enimaloc.catapult.common.dto.notification.Severity.INFO, null, null, null, null,
                fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody.EXPERIMENT, experiment, variant);
    }

    @Test
    void sendNotification_toAnExperimentsParticipants_reportsHowManyWereTold() {
        var dashboard = service.adminExperiments().stream().filter(e -> e.key().equals("new-dashboard")).findFirst().orElseThrow();
        UUID variant = dashboard.variants().get(1).id();
        long all = service.adminNotificationAudienceCount(dashboard.id(), null);
        long one = service.adminNotificationAudienceCount(dashboard.id(), variant);

        var everyone = service.adminSendNotification(toExperiment(dashboard.id(), null));
        var narrowed = service.adminSendNotification(toExperiment(dashboard.id(), variant));

        assertThat(everyone.status()).isEqualTo(201);
        assertThat(everyone.body()).isEqualTo((int) all);
        assertThat(narrowed.body()).isEqualTo((int) one);
        assertThat(one).isPositive().isLessThan(all);
        assertThat(service.adminCreateNotification(toExperiment(dashboard.id(), null))).isEqualTo(201);
    }

    @Test
    void sendNotification_toTheChatCommandsAudience_reportsItsCountLikeTheRealOne() {
        var body = new fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody("T", "B",
                fr.enimaloc.catapult.common.dto.notification.Severity.INFO, null, null, null, null,
                fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody.CHAT_COMMANDS);

        var result = service.adminSendNotification(body);

        assertThat(result.status()).isEqualTo(201);
        assertThat(result.body()).isPositive();
    }

    @Test
    void sendNotification_toAnExperiment_refusesAMissingOrUnknownOne() {
        assertThat(service.adminSendNotification(toExperiment(null, null)).status()).isEqualTo(400);
        assertThat(service.adminSendNotification(toExperiment(UUID.randomUUID(), null)).status()).isEqualTo(404);
        assertThat(service.adminNotificationAudienceCount(UUID.randomUUID(), null)).isNull();
    }

    @Test
    void notificationChannels_survivesASessionChange_andIsEmptyByDefault() {
        assertThat(service.notificationChannels().channels()).isEmpty();

        assertThat(service.saveNotificationChannels(Set.of(fr.enimaloc.catapult.common.dto.notification.NotificationChannel.TWITCHAT))).isEqualTo(204);
        assertThat(service.notificationChannels().channels())
                .containsExactly(fr.enimaloc.catapult.common.dto.notification.NotificationChannel.TWITCHAT);

        RequestContextHolder.resetRequestAttributes();
        loginAs("{}");
        // Kept with the account, not the browser session.
        assertThat(service.notificationChannels().channels())
                .containsExactly(fr.enimaloc.catapult.common.dto.notification.NotificationChannel.TWITCHAT);
    }

    @Test
    void notificationChannels_needASession() {
        RequestContextHolder.resetRequestAttributes();

        assertThat(service.notificationChannels()).isNull();
        assertThat(service.saveNotificationChannels(Set.of())).isEqualTo(401);
    }

    @Test
    void memberDebug_enableDisableAndClear_showInTheMembersListing() {
        UUID me = service.currentUserId();
        assertThat(service.memberDebug(me)).isNull();
        assertThat(service.myDebug().active()).isFalse();

        assertThat(service.enableMemberDebug(me, true, 0.25)).isEqualTo(204);
        assertThat(service.enableMemberDebug(me, true, 0.25)).isEqualTo(409);
        assertThat(service.myDebug()).isEqualTo(new fr.enimaloc.catapult.common.dto.MyDebugDto(true, 0.25));
        assertThat(service.memberDebug(me).revealSecrets()).isTrue();
        assertThat(service.memberDebug(me).replayRate()).isEqualTo(0.25);
        assertThat(allMembers().stream().filter(m -> m.id().equals(me)).findFirst().orElseThrow().debug().active()).isTrue();

        assertThat(service.clearMemberDebug(me)).isEqualTo(204);
        assertThat(service.memberDebug(me).exchangeCount()).isZero();

        assertThat(service.disableMemberDebug(me)).isEqualTo(204);
        assertThat(service.myDebug()).isEqualTo(new fr.enimaloc.catapult.common.dto.MyDebugDto(false, 0));
        assertThat(service.memberDebug(me).active()).isFalse();
        assertThat(allMembers().stream().filter(m -> m.id().equals(me)).findFirst().orElseThrow().debug().active()).isFalse();
    }

    @Test
    void memberDryRun_enableDisableAndTheMembersOwnWayOut_showInTheMembersListing() {
        UUID me = service.currentUserId();
        assertThat(service.myDryRun().active()).isFalse();
        assertThat(allMembers().stream().filter(m -> m.id().equals(me)).findFirst().orElseThrow().dryRun()).isFalse();

        assertThat(service.enableMemberDryRun(me)).isEqualTo(200);
        assertThat(service.enableMemberDryRun(me)).isEqualTo(409);
        assertThat(service.myDryRun().active()).isTrue();
        assertThat(service.myDryRun().since()).isNotNull();
        assertThat(allMembers().stream().filter(m -> m.id().equals(me)).findFirst().orElseThrow().dryRun()).isTrue();
        // the listing's other changes keep it
        service.adminToggleMemberBot(me);
        assertThat(allMembers().stream().filter(m -> m.id().equals(me)).findFirst().orElseThrow().dryRun()).isTrue();

        assertThat(service.disableMyDryRun()).isEqualTo(204);
        assertThat(service.myDryRun().active()).isFalse();
        assertThat(service.myDryRun().since()).isNull();
        assertThat(allMembers().stream().filter(m -> m.id().equals(me)).findFirst().orElseThrow().dryRun()).isFalse();
        // switched off by the member: they may turn it back on, which the listing shows and keeps
        assertThat(service.myDryRun().reenableable()).isTrue();
        service.adminToggleMemberBot(me);
        assertThat(allMembers().stream().filter(m -> m.id().equals(me)).findFirst().orElseThrow().dryRunReenableable())
                .isTrue();
        assertThat(service.enableMyDryRun()).isEqualTo(200);
        assertThat(service.enableMyDryRun()).isEqualTo(409);
        assertThat(service.myDryRun().active()).isTrue();
        assertThat(service.disableMyDryRun()).isEqualTo(204);
        // an admin's turning off takes the right away
        assertThat(service.disableMemberDryRun(me)).isEqualTo(204);
        assertThat(service.myDryRun().reenableable()).isFalse();
        assertThat(allMembers().stream().filter(m -> m.id().equals(me)).findFirst().orElseThrow().dryRunReenableable())
                .isFalse();
        assertThat(service.enableMyDryRun()).isEqualTo(409);

        assertThat(service.enableMemberDryRun(me)).isEqualTo(200);
        assertThat(service.disableMemberDryRun(me)).isEqualTo(204);
        assertThat(service.disableMemberDryRun(me)).isEqualTo(204);
        assertThat(service.myDryRun().active()).isFalse();
        assertThat(service.enableMemberDryRun(UUID.randomUUID())).isEqualTo(404);
    }

    @Test
    void memberDryRun_theMembersOwnWayOut_isANoOpBeforeTheListingKnowsThem_andNeedsASession() {
        assertThat(service.disableMyDryRun()).isEqualTo(204);

        RequestContextHolder.resetRequestAttributes();
        assertThat(service.myDryRun()).isNull();
        assertThat(service.disableMyDryRun()).isEqualTo(401);
        assertThat(service.enableMyDryRun()).isEqualTo(401);
    }

    @Test
    void memberDryRun_aSeededMemberIsInDryRun() {
        assertThat(allMembers().stream().anyMatch(m -> m.dryRun())).isTrue();
    }

    @Test
    void memberDebug_theSeededMemberHasExchanges_toListReadAndFilterByService() {
        UUID seeded = MockPresets.uuidOf("viewer001");
        var filter = new fr.enimaloc.catapult.service.DebugExchangeFilter("steam", null, null, null, null);

        var page = service.memberDebugExchanges(seeded, filter, 0);

        assertThat(page.content()).singleElement().satisfies(e -> assertThat(e.operation()).isEqualTo("getOwnedGames"));
        assertThat(service.memberDebugExchange(seeded, page.content().getFirst().id()).service()).isEqualTo("steam");
        assertThat(service.memberDebugExchange(service.currentUserId(), page.content().getFirst().id())).isNull();
        assertThat(service.memberDebugServices(seeded)).contains("steam", "twitch");
        assertThat(service.memberDebug(seeded).active()).isTrue();
    }

    private static final fr.enimaloc.catapult.common.dto.debug.ClientExchangeBatch DEBUG_BATCH =
            new fr.enimaloc.catapult.common.dto.debug.ClientExchangeBatch("page", java.time.Instant.EPOCH, List.of());

    @Test
    void clientDebugExchanges_areTakenOnlyInDebug() {
        UUID me = service.currentUserId();
        assertThat(service.postClientDebugExchanges(me, DEBUG_BATCH).status()).isEqualTo(409);

        service.enableMemberDebug(me, false, 0);
        assertThat(service.postClientDebugExchanges(me, DEBUG_BATCH).status()).isEqualTo(204);
        assertThat(service.postClientDebugExchanges(null, DEBUG_BATCH).status()).isEqualTo(401);
    }

    @Test
    void widgetClientDebugExchanges_followTheOwnersDebugMode_andTheWidgetsToggle() {
        UUID token = data.getWidgetToken();
        UUID owner = data.getChannelDto().id();
        service.saveObsSettings(username, true, "10.0.0.2", 4456, "pw");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));

        assertThat(service.postWidgetClientDebugExchanges(token, DEBUG_BATCH).status()).isEqualTo(409);
        assertThat(service.widgetObsConfig(token).debugCapture()).isFalse();

        service.enableMemberDebug(owner, false, 0);
        assertThat(service.postWidgetClientDebugExchanges(token, DEBUG_BATCH).status()).isEqualTo(204);
        assertThat(service.widgetObsConfig(token))
                .isEqualTo(new TwitchatWidgetConfig("10.0.0.2", 4456, "pw", "auto", true));

        data.saveObsSettings(false, "10.0.0.2", 4456, null);
        assertThat(service.postWidgetClientDebugExchanges(token, DEBUG_BATCH).status()).isEqualTo(404);
        assertThat(service.postWidgetClientDebugExchanges(UUID.randomUUID(), DEBUG_BATCH).status()).isEqualTo(404);
    }

    @Test
    void myDebug_isOffForAVisitor() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));

        assertThat(service.myDebug()).isEqualTo(new fr.enimaloc.catapult.common.dto.MyDebugDto(false, 0));
    }

    private static fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest customBinding(String name) {
        return new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(name, "509660", "Art", Set.of("Violence"), Set.of(), false);
    }

    @Test
    void readApiToken_isGeneratedOnce_apartFromTheFullToken_thenRevoked() {
        assertThat(service.readApiTokenStatus().exists()).isFalse();

        var created = service.regenerateReadApiToken();

        assertThat(created.status()).isEqualTo(200);
        assertThat(created.body().token()).startsWith("catr_");
        assertThat(service.readApiTokenStatus().exists()).isTrue();
        assertThat(service.apiTokenStatus().exists()).isFalse();
        assertThat(service.revokeReadApiToken()).isEqualTo(204);
        assertThat(service.readApiTokenStatus().exists()).isFalse();
    }

    /** The custom bindings' live event as the mock publishes it now: the whole list and the active one. */
    private fr.enimaloc.catapult.event.binding.CustomBindingsUpdatedEvent listed() {
        var state = service.customBindings(username);
        return new fr.enimaloc.catapult.event.binding.CustomBindingsUpdatedEvent(username, state.bindings(),
                state.activeId() == null ? null : state.activeId().toString(), null, state.schedules());
    }

    @Test
    void customBindings_startWithArtActiveAndDeveloppement_andShowOnTheOwnersPage() {
        var state = service.customBindings(username);

        assertThat(state.enabled()).isTrue();
        assertThat(state.bindings()).extracting(b -> b.name()).containsExactly("Art", "Développement");
        assertThat(state.activeId()).isEqualTo(state.bindings().get(0).id());
        assertThat(state.activatedAt()).isNotNull();
        assertThat(service.channelPage(username, 0, null, null).customBindings()).isEqualTo(state);
    }

    @Test
    void mockFreeAccountCannotRepeat() {
        var art = service.customBindings(username).bindings().get(0);
        var start = java.time.LocalDateTime.now().plusDays(1);
        var once = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null, start,
                start.plusHours(2), "NONE", null, null, null, false);
        var weekly = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null, start,
                start.plusHours(2), "WEEKLY", Set.of("MON"), null, null, false);

        assertThat(service.saveCustomBindingSchedules(username, art.id(), List.of(weekly)).code())
                .isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.PREMIUM_REQUIRED);
        assertThat(service.saveCustomBindingSchedules(username, art.id(), List.of(once)).code())
                .isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.PREMIUM_REQUIRED);
        assertThat(service.saveCustomBindingSchedules(username, UUID.randomUUID(), List.of()).status()).isEqualTo(404);

        var special = service.createCustomBinding(username, new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "Special", "509663", "Special Events", Set.of(), Set.of(), false)).body();
        events.clear();
        var kept = service.saveCustomBindingSchedules(username, special.id(), List.of(once));
        assertThat(kept.status()).isEqualTo(200);
        assertThat(kept.body()).hasSize(1);
        assertThat(kept.body().get(0).id()).isNotNull();
        // Carrying the list, as catapult-api's does: the page applies it in place, its open row stays open
        assertThat(events).contains(listed()).doesNotContain(new fr.enimaloc.catapult.event.binding.CustomBindingsUpdatedEvent(username));
        var state = service.customBindings(username);
        assertThat(state.schedules().get(special.id())).hasSize(1);
        assertThat(state.canRepeat()).isFalse();

        var backwards = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null, start,
                start.minusHours(1), "NONE", null, null, null, false);
        assertThat(service.saveCustomBindingSchedules(username, special.id(), List.of(backwards)).code())
                .isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.INVALID);
    }

    /** As catapult-api: a slot keeps the browser's zone (the default one without), an unknown zone is invalid. */
    @Test
    void mockSlotKeepsItsZone() {
        var start = java.time.LocalDateTime.now().plusDays(1).withNano(0);
        var special = service.createCustomBinding(username, new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "Special", "509663", "Special Events", Set.of(), Set.of(), false)).body();
        var tokyo = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null, start,
                start.plusHours(2), "NONE", null, null, "Asia/Tokyo", false);
        var plain = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null, start,
                start.plusHours(2), "NONE", null, null, null, false);
        var mars = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null, start,
                start.plusHours(2), "NONE", null, null, "Mars/Olympus", false);

        var saved = service.saveCustomBindingSchedules(username, special.id(), List.of(tokyo, plain)).body();
        assertThat(saved).extracting(fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto::timeZone)
                .containsExactly("Asia/Tokyo", "Europe/Paris");
        assertThat(service.saveCustomBindingSchedules(username, special.id(), List.of(mars)).code())
                .isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.INVALID);
        var tooLong = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null, start,
                start.plusDays(8), "NONE", null, null, null, false);
        assertThat(service.saveCustomBindingSchedules(username, special.id(), List.of(tooLong)).code())
                .isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.INVALID);
        assertThat(service.saveCustomBindingSchedules(username, special.id(),
                java.util.Collections.nCopies(21, plain)).code())
                .isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.INVALID);
    }

    /** As catapult-api: a list edited from other slots than the binding's is refused, the slots kept. */
    @Test
    void mockRefusesAListEditedFromAnother() {
        var start = java.time.LocalDateTime.now().plusDays(1).withNano(0);
        var special = service.createCustomBinding(username, new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "Special", "509663", "Special Events", Set.of(), Set.of(), false)).body();
        var once = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null, start,
                start.plusHours(2), "NONE", null, null, null, false);
        var saved = service.saveCustomBindingSchedules(username, special.id(), List.of(once)).body().get(0);

        var stale = service.saveCustomBindingSchedules(username, special.id(),
                new fr.enimaloc.catapult.common.dto.binding.CustomBindingSchedulesRequest(List.of(), List.of()));
        assertThat(stale.status()).isEqualTo(409);
        assertThat(stale.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.STALE);
        assertThat(service.customBindings(username).schedules().get(special.id())).hasSize(1);

        assertThat(service.saveCustomBindingSchedules(username, special.id(),
                new fr.enimaloc.catapult.common.dto.binding.CustomBindingSchedulesRequest(List.of(saved.id()), List.of()))
                .status()).isEqualTo(200);
    }

    /** Made premium from the mock admin page: no limit, any slot; back to free, its repeating slots are suspended. */
    @Test
    void mockPremiumAccountRepeatsAndLosingItSuspends() {
        var art = service.customBindings(username).bindings().get(0);
        var start = java.time.LocalDateTime.now().plusDays(1);
        var weekly = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null, start,
                start.plusHours(2), "WEEKLY", Set.of("MONDAY"), null, null, false);

        service.getData().setPremium(true);
        var saved = service.saveCustomBindingSchedules(username, art.id(), List.of(weekly));
        assertThat(saved.status()).isEqualTo(200);
        var premium = service.customBindings(username);
        assertThat(premium.canRepeat()).isTrue();
        assertThat(premium.limit()).isNull();
        assertThat(premium.schedules().get(art.id()).get(0).suspended()).isFalse();
        assertThat(service.premiumStatus().premium()).isTrue();
        assertThat(service.premiumStatus().customBindingLimit()).isNull();

        service.getData().setPremium(false);
        var free = service.customBindings(username);
        assertThat(free.canRepeat()).isFalse();
        assertThat(free.limit()).isEqualTo(5);
        assertThat(free.schedules().get(art.id()).get(0).suspended()).isTrue();
        assertThat(free.schedules().get(art.id()).get(0).nextStart()).isNull();
    }

    /** As catapult-api: a slot kept as saved stays (paused or not) once no longer allowed, suspended. */
    @Test
    void mockKeepsAnUnchangedSlotOnceNoLongerAllowed() {
        var start = java.time.LocalDateTime.now().plusDays(1).withNano(0);
        var special = service.createCustomBinding(username, new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "Special", "509663", "Special Events", Set.of(), Set.of(), false)).body();
        var once = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(null, start,
                start.plusHours(2), "NONE", null, null, null, false);
        var saved = service.saveCustomBindingSchedules(username, special.id(), List.of(once)).body().get(0);
        assertThat(service.updateCustomBinding(username, special.id(), new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "Special", "509660", "Art", Set.of(), Set.of(), false)).status()).isEqualTo(200);

        var paused = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(saved.id(), start,
                start.plusHours(2), "NONE", null, null, null, true);
        var kept = service.saveCustomBindingSchedules(username, special.id(), List.of(paused));
        assertThat(kept.status()).isEqualTo(200);
        assertThat(kept.body().get(0).paused()).isTrue();
        assertThat(kept.body().get(0).suspended()).isTrue();
        assertThat(kept.body().get(0).nextStart()).isNull();

        var moved = new fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest(saved.id(), start,
                start.plusHours(3), "NONE", null, null, null, true);
        assertThat(service.saveCustomBindingSchedules(username, special.id(), List.of(moved)).code())
                .isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.PREMIUM_REQUIRED);
        assertThat(service.customBindings(username).premiumUi()).isTrue();
    }

    @Test
    void customBindings_createValidatesLikeCatapultApi_andTellsThePage() {
        events.clear();
        var created = service.createCustomBinding(username, customBinding("  Musique "));
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().name()).isEqualTo("Musique");
        assertThat(events).contains(listed());

        assertThat(service.createCustomBinding(username, customBinding("musique")).code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.NAME_TAKEN);
        assertThat(service.createCustomBinding(username, customBinding("   ")).code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.INVALID);
        assertThat(service.createCustomBinding(username, customBinding("x".repeat(41))).status()).isEqualTo(400);
        assertThat(service.createCustomBinding(username, new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "No category", null, null, Set.of(), Set.of(), false)).status()).isEqualTo(400);
        for (int i = 0; i < 2; i++) assertThat(service.createCustomBinding(username, customBinding("n" + i)).status()).isEqualTo(201);
        assertThat(service.customBindings(username).bindings()).hasSize(5);
        assertThat(service.customBindings(username).limit()).isEqualTo(5);
        assertThat(service.createCustomBinding(username, customBinding("one more")).code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.LIMIT_REACHED);
    }

    @Test
    void customBindings_updateReappliesTheActiveOneOnly() {
        var state = service.customBindings(username);
        var art = state.bindings().get(0);
        var dev = state.bindings().get(1);

        var active = service.updateCustomBinding(username, art.id(), customBinding("Art 2"));
        assertThat(active.status()).isEqualTo(200);
        assertThat(active.body().binding().name()).isEqualTo("Art 2");
        assertThat(active.body().reapplyOutcome()).isEqualTo("applied");

        assertThat(service.updateCustomBinding(username, dev.id(), customBinding("Dev 2")).body().reapplyOutcome()).isNull();
        assertThat(service.updateCustomBinding(username, UUID.randomUUID(), customBinding("Nope")).status()).isEqualTo(404);
        assertThat(service.updateCustomBinding(username, dev.id(), customBinding("art 2")).code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.NAME_TAKEN);
    }

    @Test
    void customBindings_activateReplaces_deactivateAndDeleteClearIt() {
        var dev = service.customBindings(username).bindings().get(1);
        events.clear();

        assertThat(service.activateCustomBinding(username, dev.id())).isEqualTo(fr.enimaloc.catapult.service.ActivationOutcome.APPLIED);
        assertThat(service.customBindings(username).activeId()).isEqualTo(dev.id());
        assertThat(events).contains(new fr.enimaloc.catapult.event.binding.CustomBindingChangedEvent(username, dev.id().toString()));
        assertThat(service.activateCustomBinding(username, UUID.randomUUID())).isEqualTo(fr.enimaloc.catapult.service.ActivationOutcome.NOT_FOUND);

        // Deleting the active one deactivates it first.
        assertThat(service.deleteCustomBinding(username, dev.id())).isEqualTo(204);
        assertThat(service.customBindings(username).activeId()).isNull();
        assertThat(service.customBindings(username).bindings()).hasSize(1);
        assertThat(events).contains(new fr.enimaloc.catapult.event.binding.CustomBindingChangedEvent(username, null),
                listed());
        assertThat(service.deleteCustomBinding(username, dev.id())).isEqualTo(404);

        var art = service.customBindings(username).bindings().get(0);
        service.activateCustomBinding(username, art.id());
        assertThat(service.deactivateCustomBinding(username)).isEqualTo(204);
        assertThat(service.customBindings(username).activeId()).isNull();
    }

    @Test
    void apiToken_isShownOnceAtGeneration_andReplacedOrRevoked() {
        assertThat(service.apiTokenStatus().exists()).isFalse();

        var first = service.regenerateApiToken();
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.body().token()).startsWith("cat_");
        assertThat(service.apiTokenStatus().exists()).isTrue();
        assertThat(service.apiTokenStatus().createdAt()).isNotNull();

        assertThat(service.regenerateApiToken().body().token()).isNotEqualTo(first.body().token());

        assertThat(service.revokeApiToken()).isEqualTo(204);
        assertThat(service.apiTokenStatus().exists()).isFalse();
    }

    @Test
    void dtddCaches_areTheMocksStore() {
        assertThat(service.adminDtddCaches().topics()).isEqualTo(4);
        assertThat(service.adminDtddTopicsCache("", 0).content()).isNotEmpty();
        assertThat(service.adminDtddGamesCache("", 0).content()).isNotEmpty();
        assertThat(service.adminDtddSearchesCache("", 0).content()).isNotEmpty();
        assertThat(service.adminRefetchDtddCache("topics", "16758")).isEqualTo(200);
        assertThat(service.adminDtddCacheEntry("topics", "16758").dtddId()).isEqualTo(16758L);
        assertThat(service.adminStartDtddRefetch().status()).isEqualTo(202);
        assertThat(service.adminCancelDtddRefetch().body().state()).isEqualTo("CANCELLED");
    }

    @Test
    void rateLimits_areTheMocksStore() {
        var host = "HOST store.steampowered.com";
        assertThat(service.adminRateLimits()).hasSize(4);
        assertThat(service.adminCorrectRateLimit(host,
                new fr.enimaloc.catapult.common.dto.admin.LearnedRateLimitCorrectionDto(25, 60, 30, null))).isEqualTo(200);
        assertThat(service.adminResetRateLimit(host)).isEqualTo(200);
    }

    @Test
    void twDetailsAndDtddTopics_areTheMocks() {
        String bindingId = service.channelPage("enimaloc", 0, null, null).bindings().content().getFirst().id();
        assertThat(service.twDetails(bindingId)).isNotNull();
        assertThat(service.twDetails("nope")).isNull();
        assertThat(service.adminTwDtddTopics("violence")).isNotEmpty();
        assertThat(service.adminSetTwDtddTopics("violence", java.util.Map.of("someone dies", "Depicted"))).isEqualTo(204);
    }

    @Test
    void bgsCall_answersACatalogueAndAKnownOrRawResultWithPushes() {
        assertThat(service.adminBgsMethods()).extracting(s -> s.name())
                .contains("bgs.protocol.presence.v2.client.PresenceService");

        var known = service.adminBgsCall(java.util.UUID.randomUUID(), new fr.enimaloc.catapult.common.dto.admin.BgsCallRequest(
                "bgs.protocol.presence.v2.client.PresenceService", "Update", "", null, null, null, null));
        assertThat(known.status()).isEqualTo(200);
        assertThat(known.body().replyText()).isEmpty();
        assertThat(known.body().pushes()).isNotEmpty();
        var raw = service.adminBgsCall(java.util.UUID.randomUUID(), new fr.enimaloc.catapult.common.dto.admin.BgsCallRequest(
                null, null, null, "0xBCA72135", 1, "0800", true));
        assertThat(raw.body().replyText()).isNull();
        assertThat(raw.body().replyHex()).isNotEmpty();
    }

    @Test
    void adminDrops_listsTheSampleCampaigns_andRefreshReadsThemAgain() {
        var drops = service.adminDrops();
        assertThat(drops.campaigns()).hasSize(3);
        assertThat(drops.stale()).isFalse();
        assertThat(drops.campaigns()).filteredOn(c -> c.restricted()).singleElement()
                .satisfies(c -> assertThat(c.memberLogins()).isNotEmpty());

        var refreshed = service.adminRefreshDrops();
        assertThat(refreshed.status()).isEqualTo(200);
        assertThat(refreshed.body().ok()).isTrue();
        assertThat(refreshed.body().count()).isEqualTo(3);
        assertThat(refreshed.body().state().fetchedAt()).isAfterOrEqualTo(drops.fetchedAt());
    }

    @Test
    void battleNetGameVariants_goThroughTheStore() {
        var request = new fr.enimaloc.catapult.common.dto.admin.BattleNetGameVariantRequest("WoW", "Classic", "CONTAINS",
                java.util.List.of("Classic"), "WoW Classic", false);

        var created = service.adminCreateBattleNetGameVariant(request);
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().updatedBy()).isEqualTo("admin");
        assertThat(service.adminUpdateBattleNetGameVariant(created.body().id(), request).status()).isEqualTo(200);
        assertThat(service.adminBattleNetGameVariants()).hasSize(2);
        assertThat(service.adminDeleteBattleNetGameVariant(created.body().id()).status()).isEqualTo(204);
        assertThat(service.adminBattleNetGameVariants()).hasSize(1);
    }

    @Test
    void riotAccount_followsTheSettingsAndTellsThePage() {
        assertThat(data.riotData()).isEqualTo(new fr.enimaloc.catapult.common.dto.channel.RiotData(null, null, true));

        assertThat(service.saveRiotAccount(username, "Catapult#EUW", "na1")).isEqualTo(204);
        assertThat(data.riotData()).isEqualTo(new fr.enimaloc.catapult.common.dto.channel.RiotData("Catapult#EUW",
                "na1", true));
        assertThat(service.saveRiotAccount(username, "Ghost#0000", "euw1")).isEqualTo(400);
        assertThat(service.saveRiotAccount(username, "Catapult", "euw1")).isEqualTo(400);
        assertThat(service.saveRiotAccount(username, "Catapult#EUW", "mars")).isEqualTo(400);
        assertThat(service.saveRiotAccount(username, "Catapult#EUWEST", "euw1")).isEqualTo(400);
        assertThat(service.saveRiotAccount(username, null, "euw1")).isEqualTo(400);

        assertThat(service.deleteRiotAccount(username)).isEqualTo(204);
        assertThat(data.riotData().riotId()).isNull();
        assertThat(events).hasSize(2).allSatisfy(event ->
                assertThat(event).isInstanceOf(fr.enimaloc.catapult.event.riot.RiotAccountChangedEvent.class));
    }

    @Test
    void faceitNickname_followsTheSettingsAndTellsThePage() {
        assertThat(data.faceitData()).isEqualTo(new fr.enimaloc.catapult.common.dto.channel.FaceitData(null, null, true));

        assertThat(service.saveFaceitNickname(username, " Catapult ")).isEqualTo(204);
        assertThat(data.faceitData()).isEqualTo(new fr.enimaloc.catapult.common.dto.channel.FaceitData("Catapult",
                "https://www.faceit.com/en/players/Catapult", true));
        assertThat(service.saveFaceitNickname(username, "Ghost")).isEqualTo(400);
        assertThat(service.saveFaceitNickname(username, "x")).isEqualTo(400);
        assertThat(service.saveFaceitNickname(username, "has space")).isEqualTo(400);
        assertThat(service.saveFaceitNickname(username, null)).isEqualTo(400);

        assertThat(service.deleteFaceitNickname(username)).isEqualTo(204);
        assertThat(data.faceitData().nickname()).isNull();
        assertThat(events).hasSize(2).allSatisfy(event ->
                assertThat(event).isInstanceOf(fr.enimaloc.catapult.event.faceit.FaceitAccountChangedEvent.class));
    }

    @Test
    void mockGuestStarsOfferedNeedingConsent_untilConnected() {
        assertThat(service.channelSettings(username).titleGuestStars()).isEqualTo("NEEDS_CONSENT");

        assertThat(service.guestStarConnect()).isEqualTo(username);

        assertThat(service.channelSettings(username).titleGuestStars()).isEqualTo("READY");
    }

    @Test
    void mockPreviewRendersGuestStars() {
        var request = new fr.enimaloc.catapult.common.dto.channel.TitlePreviewRequest(
                "{{GAME}} avec {{GUEST_STARS}}", "TEMPLATE", null, null);
        assertThat(service.previewTitle(username, request).title()).as("not authorized yet").isEqualTo(
                MockApiService.PREVIEW_GAME + " avec");

        service.guestStarConnect();
        service.getData().setChannelLive(true);
        assertThat(service.previewTitle(username, request).title())
                .isEqualTo(MockApiService.PREVIEW_GAME + " avec MockGuest1, MockGuest2");
        assertThat(service.previewTitle(username, new fr.enimaloc.catapult.common.dto.channel.TitlePreviewRequest(
                "Avec {{@GUEST_STARS}}", "TEMPLATE", null, null)).title()).isEqualTo("Avec @MockGuest1, @MockGuest2");
        assertThat(service.saveTitleSettings(username, true, "x".repeat(130) + " {{@GUEST_STARS}}").status()).isEqualTo(204);
    }

    @Test
    void mockSettingsSaveKeepsTheGuestStarState() {
        service.guestStarConnect();
        service.saveTitleSettings(username, true, "{{GAME}} {{GUEST_STARS}}");
        assertThat(service.channelSettings(username).titleGuestStars()).isEqualTo("READY");
    }

    @Test
    void gameEventRules_areKeptPerCard_andTheOwnersPageOffersThem() {
        UUID binding = UUID.randomUUID();
        var request = new fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest("faceit", "elo",
                new java.math.BigDecimal("2000"), "UP");

        var added = service.addGameEventRule(username, binding, request);
        assertThat(added.status()).isEqualTo(201);
        assertThat(service.gameEventRules(username, binding).body().rules()).hasSize(1);
        assertThat(service.gameEventRules(username, UUID.randomUUID()).body().rules()).isEmpty();
        assertThat(service.channelPage(username, 0, null, null).gameEvents()).isTrue();
        assertThat(service.deleteGameEventRule(username, binding, added.body().id())).isEqualTo(204);
    }

    @Test
    void gameEventRoutes_followTheDefaults_andNameTheCard() {
        UUID binding = bindingId == null ? UUID.randomUUID() : UUID.fromString(bindingId);
        var hook = service.createWebhook(username, new fr.enimaloc.catapult.common.dto.webhook.WebhookRequest(
                "Discord", "https://discord.com/api/webhooks/1/a", "DISCORD", java.util.List.of("*"), null, true))
                .body().webhook().id();
        var tick = new fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest(null, "MATCH_ENDED", null,
                "WEBHOOK", hook, true);

        assertThat(service.gameEventRoutes(username, binding).body().destinations())
                .extracting(destination -> destination.kind()).containsExactly("TWITCHAT", "WEBHOOK");
        assertThat(service.setGameEventRoute(username, binding, tick).body().lines().getFirst().routes())
                .hasSize(1);
        assertThat(service.defaultEventRoutes(username).body().lines()).hasSize(50);
        var usage = service.deleteWebhook(username, hook).usages().getFirst();
        assertThat(usage.bindingId()).isEqualTo(binding);
        assertThat(service.resetGameEventRoute(username, binding, new fr.enimaloc.catapult.common.dto.gameevents
                .EventLineResetRequest(null, "MATCH_ENDED")).status()).isEqualTo(200);
        assertThat(service.deleteWebhook(username, hook).status()).isEqualTo(204);
    }

    @Test
    void gsiSetup_reportsCs2OnceAFileIsDownloaded_andRefusesAnUnknownGame() {
        var before = service.gsiSetup(username);
        assertThat(before.status()).isEqualTo(200);
        assertThat(before.body().tokenExists()).isFalse();
        assertThat(before.body().games().get("cs2").lastReceivedAt()).isNull();

        var file = service.gsiConfigFile(username, "cs2");
        assertThat(file.status()).isEqualTo(200);
        assertThat(file.body()).contains("\"token\" \"cat_mock\"");
        assertThat(service.gsiSetup(username).body().games().get("cs2").lastReceivedAt()).isNotNull();
        assertThat(service.gsiSetup(username).body().games().get("dota2").lastReceivedAt()).isNull();

        assertThat(service.regenerateGsiToken(username)).isEqualTo(204);
        assertThat(service.gsiConfigFile(username, "dota2").body()).doesNotContain("\"token\" \"cat_mock\"");
        assertThat(service.gsiConfigFile(username, "valorant").status()).isEqualTo(404);
    }

    /** A Discord message is checked against its subscription and every game event, as catapult-api checks it. */
    @Test
    void webhookDiscordMessage_refusedByItsLanguage_answersTemplateInvalid_likeCatapultApi() {
        java.util.function.BiFunction<java.util.List<String>, String, fr.enimaloc.catapult.common.dto.webhook.WebhookRequest>
                discord = (events, content) -> new fr.enimaloc.catapult.common.dto.webhook.WebhookRequest("Discord",
                "https://discord.com/api/webhooks/1/a", "DISCORD", events, content, true);

        var refused = service.createWebhook(username, discord.apply(java.util.List.of("stream.started"), "{{RAIDER}}"));
        assertThat(refused.status()).isEqualTo(400);
        assertThat(refused.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.TEMPLATE_INVALID);
        assertThat(refused.error().problem().get("problems").get(0).get("name").asString()).isEqualTo("RAIDER");

        // the raid subscribed, every event, or a game event's variable: taken
        var created = service.createWebhook(username, discord.apply(java.util.List.of("raid.received_from_member"),
                "{{RAIDER}} {{ACHIEVEMENT_NAME}}"));
        assertThat(created.status()).isEqualTo(201);
        UUID id = created.body().webhook().id();
        assertThat(service.updateWebhook(username, id, discord.apply(java.util.List.of("*"), "{{PREVIOUS_GAME_NAME}}"))
                .status()).isEqualTo(200);
        assertThat(service.updateWebhook(username, id, discord.apply(java.util.List.of("*"), "{{NOPE}}")).code())
                .isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.TEMPLATE_INVALID);
        // a generic webhook has no message to check
        assertThat(service.updateWebhook(username, id, new fr.enimaloc.catapult.common.dto.webhook.WebhookRequest(
                "Generic", null, "GENERIC", java.util.List.of("*"), "{{NOPE}}", true)).status()).isEqualTo(200);
    }

    @Test
    void customBindingTitle_refusedByItsLanguage_answersTemplateInvalid_likeCatapultApi() {
        var refused = service.createCustomBinding(username, new fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest(
                "Titled", "509663", "Special Events", Set.of(), Set.of(), false, "{{CHANNEL}} live"));
        assertThat(refused.status()).isEqualTo(400);
        assertThat(refused.code()).isEqualTo(fr.enimaloc.catapult.common.error.ErrorCode.TEMPLATE_INVALID);
        assertThat(refused.error().problem().get("problems").get(0).get("name").asString()).isEqualTo("CHANNEL");
    }

    @Test
    void webhooks_areOfferedInMock_withTheFreeLimit_andShowOnTheOwnersPage() {
        var request = new fr.enimaloc.catapult.common.dto.webhook.WebhookRequest("Discord", "https://discord.com/api/webhooks/1/a", "DISCORD",
                java.util.List.of("*"), null, true);
        var created = service.createWebhook(username, request);
        assertThat(created.status()).isEqualTo(201);
        UUID id = created.body().webhook().id();

        assertThat(service.webhooks(username).webhooks()).hasSize(1);
        assertThat(service.channelPage(username, 0, null, null).webhooks().webhooks()).hasSize(1);
        assertThat(service.updateWebhook(username, id, request).status()).isEqualTo(200);
        assertThat(service.regenerateWebhookSecret(username, id).body().secret()).startsWith("whsec_");
        assertThat(service.testWebhook(username, id, new fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest("stream.started"))).isEqualTo(202);
        assertThat(service.webhookDeliveries(username, id)).hasSize(1);
        assertThat(service.setDefaultEventRoute(username, new fr.enimaloc.catapult.common.dto.gameevents
                .EventRouteRequest("ALL_GAMES", "ACHIEVEMENTS", null, "WEBHOOK", id, true)).status()).isEqualTo(200);
        var refused = service.deleteWebhook(username, id);
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.usages()).extracting(usage -> usage.line()).containsExactly("ACHIEVEMENTS");
        service.resetDefaultEventRoute(username, new fr.enimaloc.catapult.common.dto.gameevents
                .EventLineResetRequest("ALL_GAMES", "ACHIEVEMENTS"));
        assertThat(service.deleteWebhook(username, id).status()).isEqualTo(204);
        assertThat(service.deleteWebhook(username, id).status()).isEqualTo(404);
    }

    @Test
    void memberObservations_haveNoAdapterInMock_soObservingIsRefused() {
        UUID member = UUID.randomUUID();
        UUID variant = UUID.randomUUID();

        assertThat(service.memberObservations(member).experiments()).isEmpty();
        var refused = service.observeMemberVariant(member, "xbox.realtime-presence", "friend");
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body().reason()).isEqualTo("observation.refused.no-adapter");
        assertThat(service.stopMemberObservation(member, "xbox.realtime-presence", "friend")).isEqualTo(204);
        assertThat(service.resumeMemberObservation(member, "xbox.realtime-presence", "friend")).isEqualTo(204);
        assertThat(service.setMemberEffectiveVariant(member, "xbox.realtime-presence", variant).status()).isEqualTo(404);
    }
}
