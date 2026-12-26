package fr.enimaloc.catapult.service.real;

import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsRefreshDto;
import fr.enimaloc.catapult.common.dto.DegradedStatusDto;
import fr.enimaloc.catapult.common.dto.InvitePageData;
import fr.enimaloc.catapult.common.dto.UserInfoResponse;
import fr.enimaloc.catapult.common.dto.AppConfigResponse;
import fr.enimaloc.catapult.common.dto.LaunchedPlatformsResponse;
import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.premium.PremiumStatusDto;
import fr.enimaloc.catapult.common.dto.channel.DeleteAccountRequest;
import fr.enimaloc.catapult.common.dto.TokenResponse;
import fr.enimaloc.catapult.common.dto.admin.BgsCallRequest;
import fr.enimaloc.catapult.common.dto.admin.BgsCallResult;
import fr.enimaloc.catapult.common.dto.admin.BgsServiceDto;
import fr.enimaloc.catapult.common.dto.admin.LearnedRateLimitCorrectionDto;
import fr.enimaloc.catapult.common.dto.admin.LearnedRateLimitDto;
import fr.enimaloc.catapult.common.dto.admin.AdminMemberDto;
import fr.enimaloc.catapult.common.dto.admin.AdminMembersPage;
import fr.enimaloc.catapult.common.dto.admin.AdminCclPage;
import fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody;
import fr.enimaloc.catapult.common.dto.admin.AudienceCountDto;
import fr.enimaloc.catapult.common.dto.admin.AudienceCountRequest;
import fr.enimaloc.catapult.common.dto.admin.NotificationSentDto;
import fr.enimaloc.catapult.common.dto.admin.DtddProposalDto;
import fr.enimaloc.catapult.common.dto.admin.ImpersonateRequest;
import fr.enimaloc.catapult.common.dto.admin.ImpersonateResponse;
import fr.enimaloc.catapult.common.dto.admin.AdminMemberSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.FlagKeyDto;
import fr.enimaloc.catapult.common.dto.admin.GroupSummaryDto;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentAssignmentsDto;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentOverrideRequest;
import fr.enimaloc.catapult.common.dto.experiment.MoveAssignmentRequest;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentRebalanceDto;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentRuleRequest;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentSettingsDto;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider;
import fr.enimaloc.catapult.common.dto.admin.ApiKeysPageDto;
import fr.enimaloc.catapult.common.dto.admin.AdminTwCreateBody;
import fr.enimaloc.catapult.common.dto.admin.SteamKeywordBody;
import fr.enimaloc.catapult.common.dto.admin.SteamSignalTestBody;
import fr.enimaloc.catapult.common.dto.admin.TwDefinitionDto;
import fr.enimaloc.catapult.common.dto.admin.TwKeywordTestDto;
import fr.enimaloc.catapult.common.dto.admin.TwRebuild;
import fr.enimaloc.catapult.common.dto.admin.AccountDto;
import fr.enimaloc.catapult.common.dto.admin.AnkamaAccountDto;
import fr.enimaloc.catapult.common.dto.admin.AnkamaLoginStartDto;
import fr.enimaloc.catapult.common.dto.admin.EpicAccountDto;
import fr.enimaloc.catapult.common.dto.admin.EpicAccountsDto;
import fr.enimaloc.catapult.common.dto.admin.BattleNetAccountDto;
import fr.enimaloc.catapult.common.dto.admin.MetaTagDto;
import fr.enimaloc.catapult.common.dto.admin.MetaTagRequest;
import fr.enimaloc.catapult.common.dto.admin.SocialLinkDto;
import fr.enimaloc.catapult.common.dto.admin.SocialLinkOrderRequest;
import fr.enimaloc.catapult.common.dto.admin.SocialLinkRequest;
import fr.enimaloc.catapult.common.dto.admin.MinecraftDeviceCodeDto;
import fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.BattleNetLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.EpicLinkStateResponse;
import fr.enimaloc.catapult.common.dto.admin.DtddKeysPageData;
import fr.enimaloc.catapult.common.dto.admin.SteamGridDbKeysPageData;
import fr.enimaloc.catapult.common.dto.admin.ItadKeysPageData;
import fr.enimaloc.catapult.common.dto.admin.OpenCriticKeysPageData;
import fr.enimaloc.catapult.common.dto.admin.RetroAchievementsKeysPageData;
import fr.enimaloc.catapult.common.dto.admin.RiotKeysPageData;
import fr.enimaloc.catapult.common.dto.admin.FaceitKeysPageData;
import fr.enimaloc.catapult.common.dto.admin.HypixelKeysPageData;
import fr.enimaloc.catapult.common.dto.admin.SupercellKeysPageData;
import fr.enimaloc.catapult.common.dto.admin.SteamKeysPageData;
import fr.enimaloc.catapult.common.dto.admin.WhitelistPageDto;
import fr.enimaloc.catapult.common.dto.admin.MemberTargetingDto;
import fr.enimaloc.catapult.common.dto.admin.AdminPage;
import fr.enimaloc.catapult.common.dto.admin.DetectedGameDto;
import fr.enimaloc.catapult.common.dto.admin.DtddCacheEntryDetailDto;
import fr.enimaloc.catapult.common.dto.admin.DtddCachesSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.DtddGameCacheEntryDto;
import fr.enimaloc.catapult.common.dto.admin.DtddRefetchJobDto;
import fr.enimaloc.catapult.common.dto.admin.DtddSearchCacheEntryDto;
import fr.enimaloc.catapult.common.dto.admin.DtddTopicsCacheEntryDto;
import fr.enimaloc.catapult.common.dto.admin.BattleNetGameVariantDto;
import fr.enimaloc.catapult.common.dto.admin.BattleNetGameVariantRequest;
import fr.enimaloc.catapult.common.dto.admin.GameMappingDto;
import fr.enimaloc.catapult.common.dto.admin.GameMappingRequest;
import fr.enimaloc.catapult.common.dto.admin.GameMappingResult;
import fr.enimaloc.catapult.common.dto.admin.IgdbGameOption;
import fr.enimaloc.catapult.common.dto.admin.TwitchCategoryDto;
import fr.enimaloc.catapult.common.dto.notification.AdminNotificationDto;
import fr.enimaloc.catapult.common.dto.notification.BroadcastRequestDto;
import fr.enimaloc.catapult.common.dto.notification.NotificationChannel;
import fr.enimaloc.catapult.common.dto.notification.NotificationChannelsDto;
import fr.enimaloc.catapult.common.dto.notification.NotificationDto;
import fr.enimaloc.catapult.common.dto.notification.NotificationPreviewDto;
import fr.enimaloc.catapult.common.dto.notification.NotificationPreviewRequest;
import fr.enimaloc.catapult.common.dto.notification.NotificationSnapshotDto;
import fr.enimaloc.catapult.common.dto.admin.CacheEntryDetailDto;
import fr.enimaloc.catapult.common.dto.admin.CacheEntryDto;
import fr.enimaloc.catapult.common.dto.admin.CacheSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.RepoSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.IanaRegistryDto;
import fr.enimaloc.catapult.common.dto.admin.WellKnownFileDetailDto;
import fr.enimaloc.catapult.common.dto.admin.WellKnownFileDto;
import fr.enimaloc.catapult.common.dto.admin.WellKnownFileRequest;
import fr.enimaloc.catapult.common.dto.admin.WellKnownLocation;
import fr.enimaloc.catapult.common.dto.admin.WellKnownResponseDto;
import fr.enimaloc.catapult.service.WellKnownContent;
import fr.enimaloc.catapult.common.dto.admin.SaveMappingsRequest;
import fr.enimaloc.catapult.common.dto.admin.MigrateRequest;
import fr.enimaloc.catapult.common.dto.premium.GrantPremiumRequest;
import fr.enimaloc.catapult.common.dto.channel.CclSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.CclToggleRequest;
import fr.enimaloc.catapult.common.dto.channel.ChannelListResponse;
import fr.enimaloc.catapult.common.dto.channel.ChannelPageData;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingStatusDto;
import fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto;
import fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto;
import fr.enimaloc.catapult.common.dto.channel.DtddProposalRequest;
import fr.enimaloc.catapult.common.dto.channel.IgnoredToggleRequest;
import fr.enimaloc.catapult.common.dto.channel.BindingTitleRequest;
import fr.enimaloc.catapult.common.dto.channel.IncompleteFallbackRequest;
import fr.enimaloc.catapult.common.dto.channel.NoGameSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.ObsSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.RaidSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.TitleSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.TwitchatBranchRequest;
import fr.enimaloc.catapult.common.dto.channel.SaveBody;
import fr.enimaloc.catapult.common.dto.channel.SearchResponse;
import fr.enimaloc.catapult.common.dto.channel.RetroAchievementsApiKeyRequest;
import fr.enimaloc.catapult.common.dto.channel.FaceitNicknameRequest;
import fr.enimaloc.catapult.common.dto.channel.RetroAchievementsUsernameRequest;
import fr.enimaloc.catapult.common.dto.channel.RiotAccountRequest;
import fr.enimaloc.catapult.common.dto.channel.ChessUsernameRequest;
import fr.enimaloc.catapult.common.dto.channel.BlizzardRegionRequest;
import fr.enimaloc.catapult.common.dto.channel.BlizzardWowMainRequest;
import fr.enimaloc.catapult.common.dto.channel.SpeedrunApiKeyRequest;
import fr.enimaloc.catapult.common.dto.channel.SpeedrunUsernameRequest;
import fr.enimaloc.catapult.common.dto.channel.SteamTokenRequest;
import fr.enimaloc.catapult.common.dto.channel.SteamTokenSharingRequest;
import fr.enimaloc.catapult.common.dto.channel.TwEnabledBody;
import fr.enimaloc.catapult.common.dto.channel.TwSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.UpdateBindingRequest;
import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
import fr.enimaloc.catapult.common.dto.connect.LinkStateResponse;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatValidationError;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatSettingsResponse;
import fr.enimaloc.catapult.common.dto.debug.ClientExchangeBatch;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetConfig;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetAccessResponse;
import fr.enimaloc.catapult.common.dto.channel.ConfigResponse;
import fr.enimaloc.catapult.common.dto.channel.TwitchatData;
import fr.enimaloc.catapult.common.dto.connect.SteamStartResponse;
import fr.enimaloc.catapult.dto.changelog.ChangelogSection;
import fr.enimaloc.catapult.common.dto.account.ApiTokenCreatedDto;
import fr.enimaloc.catapult.common.dto.account.ApiTokenStatusDto;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingDto;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingSaveResult;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingsStateDto;
import fr.enimaloc.catapult.service.ActivationOutcome;
import fr.enimaloc.catapult.service.CustomBindingSave;
import fr.enimaloc.catapult.service.WebhookDeletion;
import tools.jackson.databind.JsonNode;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.http.ApiClient;
import fr.enimaloc.catapult.service.http.ApiError;
import fr.enimaloc.catapult.service.http.ApiErrorText;
import fr.enimaloc.catapult.service.http.TwitchatErrors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntFunction;

@Service
@RequiredArgsConstructor
@Profile("!mock")
public class RealApiService implements ApiService {
    /** catapult-api's own default, used when its config can't be read. */
    private static final int DEFAULT_DELETION_DELAY_DAYS = 7;
    private static final ParameterizedTypeReference<Map<String, List<TwitchatEventActionDto>>> EVENTS = new ParameterizedTypeReference<>() {};

    private static final ParameterizedTypeReference<AdminPage<CacheEntryDto>> CACHE_ENTRIES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<WellKnownFileDto>> WELL_KNOWN_FILES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<String>> FEATURE_KEYS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<AdminPage<Map<String, Object>>> DATA_ROWS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Map<String, Object>> DATA_ROW = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<AdminPage<NotificationDto>> NOTIFICATIONS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<AdminMemberDto>> MEMBERS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<AdminPage<fr.enimaloc.catapult.common.dto.admin.DebugExchangeSummaryDto>> DEBUG_EXCHANGES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<String>> DEBUG_SERVICES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<AdminPage<GameMappingDto>> GAME_MAPPINGS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<AdminPage<DtddTopicsCacheEntryDto>> DTDD_TOPICS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<AdminPage<DtddGameCacheEntryDto>> DTDD_GAMES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<AdminPage<DtddSearchCacheEntryDto>> DTDD_SEARCHES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<AdminPage<DetectedGameDto>> MISSING_GAMES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<DetectedGameDto>> DETECTED_GAMES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<TwitchCategoryDto>> CATEGORIES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<IgdbGameOption>> IGDB_GAMES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<DtddProposalDto>> DTDD_PROPOSALS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<TwDefinitionDto>> TWS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<BattleNetGameVariantDto>> BATTLENET_GAME_VARIANTS =
            new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<fr.enimaloc.catapult.common.dto.chatcommand.EnabledChatCommandDto>> ENABLED_COMMANDS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<GroupSummaryDto>> GROUPS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<fr.enimaloc.catapult.common.dto.emergency.EmergencyStopDto>> EMERGENCY_STOPS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<fr.enimaloc.catapult.common.dto.emergency.EmergencyReportDto>> EMERGENCY_REPORTS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<LearnedRateLimitDto>> RATE_LIMITS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<ExperimentSummaryDto>> EXPERIMENTS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<List<FlagKeyDto>> FLAG_KEYS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<AdminPage<AdminNotificationDto>> ADMIN_NOTIFICATIONS = new ParameterizedTypeReference<>() {};

    private static final tools.jackson.databind.json.JsonMapper SAVE_JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    private static final tools.jackson.core.type.TypeReference<List<fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto>> SCHEDULES =
            new tools.jackson.core.type.TypeReference<>() {};

    private final ApiClient client;
    private final ApiErrorText errorText;
    private final ChannelIds channelIds;

    @Override
    public TokenResponse exchangeCode(String code) {
        return client.post("/api/internal/auth/exchange?code={code}", TokenResponse.class, code);
    }

    @Override
    public ChannelListResponse channelList() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/channels", ChannelListResponse.class, me);
    }

    @Override
    public ChannelPageData channelPage(String username, int page, String status, String source) {
        return readChannel(username, id -> {
            StringBuilder path = new StringBuilder("/api/internal/users/{userId}/dashboard?page={page}");
            List<Object> vars = new ArrayList<>(List.of(id, page));
            if (status != null && !status.isBlank()) {
                path.append("&status={status}");
                vars.add(status);
            } else if (source != null && !source.isBlank()) {
                path.append("&source={source}");
                vars.add(source);
            }
            return client.getResult(path.toString(), ChannelPageData.class, vars.toArray());
        });
    }

    @Override
    public int toggleBot(String username) {
        return onChannel(username, id -> client.postVoid("/api/internal/users/{userId}/settings/bot/toggle", null, id),
                status -> status);
    }

    @Override
    public int recheckGame(String username) {
        return onChannel(username, id -> client.postVoid("/api/internal/users/{userId}/game/recheck", null, id),
                status -> status);
    }

    @Override
    public int cclToggle(String username, String bindingId, boolean enabled) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/bindings/{bindingId}/ccl-enabled",
                new CclToggleRequest(enabled), id, bindingId), status -> status);
    }

    @Override
    public int steamPrivateAck(String username, String bindingId) {
        return onChannel(username, id -> client.postVoid("/api/internal/users/{userId}/bindings/{bindingId}/steam-private-ack",
                null, id, bindingId), status -> status);
    }

    @Override
    public int ignoredToggle(String username, String bindingId, boolean ignored) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/bindings/{bindingId}/ignored",
                new IgnoredToggleRequest(ignored), id, bindingId), status -> status);
    }

    @Override
    public ApiClient.Result<Void> bindingTitle(String username, String bindingId, String title) {
        return onChannel(username, id -> client.call(HttpMethod.PUT, "/api/internal/users/{userId}/bindings/{bindingId}/title",
                new BindingTitleRequest(title), Void.class, id, bindingId), RealApiService::refusedCall);
    }

    @Override
    public int deleteBinding(String username, String bindingId) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/bindings/{bindingId}", id, bindingId),
                status -> status);
    }

    @Override
    public Object searchGames(String username, String q) {
        return readChannel(username, id -> client.getResult("/api/internal/users/{userId}/games?q={q}", Object.class, id, q));
    }

    @Override
    public int updateBinding(String username, String bindingId, String twitchGameId, String twitchGameName, Set<String> ccls) {
        return onChannel(username, id -> client.patchVoid("/api/internal/users/{userId}/bindings/{bindingId}",
                new UpdateBindingRequest(twitchGameId, twitchGameName, ccls), id, bindingId), status -> status);
    }

    @Override
    public int saveTws(String bindingId, Set<String> tws) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.putVoid("/api/internal/users/{userId}/bindings/{bindingId}/tws", new SaveBody(tws), me, bindingId);
    }

    @Override
    public int resetTws(String bindingId) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.delete("/api/internal/users/{userId}/bindings/{bindingId}/tws", me, bindingId);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.channel.TwDetailsDto twDetails(String bindingId) {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/bindings/{bindingId}/tws/details",
                fr.enimaloc.catapult.common.dto.channel.TwDetailsDto.class, me, bindingId);
    }

    @Override
    public int resetBinding(String bindingId) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.postVoid("/api/internal/users/{userId}/bindings/{bindingId}/reset", null, me, bindingId);
    }

    @Override
    public int toggleTwEnabled(String bindingId, boolean enabled) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.putVoid("/api/internal/users/{userId}/bindings/{bindingId}/tw-enabled", new TwEnabledBody(enabled), me,
                bindingId);
    }

    @Override
    public int saveSteamToken(String username, String token, boolean shared) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/steam-personal-token",
                new SteamTokenRequest(token, shared), id), status -> status);
    }

    @Override
    public int steamTokenSharing(String username, boolean shared) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/steam-personal-token/sharing",
                new SteamTokenSharingRequest(shared), id), status -> status);
    }

    @Override
    public int deleteSteamToken(String username) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/settings/steam-personal-token", id),
                status -> status);
    }

    @Override
    public int saveSpeedrunUsername(String username, String speedrunName) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/speedrun/username",
                new SpeedrunUsernameRequest(speedrunName), id), status -> status);
    }

    @Override
    public int deleteSpeedrunUsername(String username) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/settings/speedrun/username", id),
                status -> status);
    }

    @Override
    public int saveSpeedrunApiKey(String username, String apiKey) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/speedrun/api-key",
                new SpeedrunApiKeyRequest(apiKey), id), status -> status);
    }

    @Override
    public int deleteSpeedrunApiKey(String username) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/settings/speedrun/api-key", id),
                status -> status);
    }

    @Override
    public int saveRetroAchievementsUsername(String username, String raName) {
        return onChannel(username, id -> client.putVoid(
                "/api/internal/users/{userId}/settings/retroachievements/username",
                new RetroAchievementsUsernameRequest(raName), id), status -> status);
    }

    @Override
    public int saveRiotAccount(String username, String riotId, String platform) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/riot/account",
                new RiotAccountRequest(riotId, platform), id), status -> status);
    }

    @Override
    public int deleteRiotAccount(String username) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/settings/riot/account", id),
                status -> status);
    }

    @Override
    public int saveFaceitNickname(String username, String nickname) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/faceit/nickname",
                new FaceitNicknameRequest(nickname), id), status -> status);
    }

    @Override
    public int deleteFaceitNickname(String username) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/settings/faceit/nickname", id),
                status -> status);
    }

    @Override
    public int saveSupercellAccount(String username, String game, String tag) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/supercell/{game}",
                new fr.enimaloc.catapult.common.dto.channel.SupercellAccountRequest(tag), id, game),
                status -> status);
    }

    @Override
    public int deleteSupercellAccount(String username, String game) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/settings/supercell/{game}", id,
                game), status -> status);
    }

    @Override
    public int saveHypixelAccount(String username, String player) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/hypixel/account",
                new fr.enimaloc.catapult.common.dto.channel.HypixelAccountRequest(player), id), status -> status);
    }

    @Override
    public int deleteHypixelAccount(String username) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/settings/hypixel/account", id),
                status -> status);
    }

    @Override
    public int deleteRetroAchievementsUsername(String username) {
        return onChannel(username, id -> client.delete(
                "/api/internal/users/{userId}/settings/retroachievements/username", id), status -> status);
    }

    @Override
    public int saveRetroAchievementsApiKey(String username, String apiKey) {
        return onChannel(username, id -> client.putVoid(
                "/api/internal/users/{userId}/settings/retroachievements/api-key",
                new RetroAchievementsApiKeyRequest(apiKey), id), status -> status);
    }

    @Override
    public int deleteRetroAchievementsApiKey(String username) {
        return onChannel(username, id -> client.delete(
                "/api/internal/users/{userId}/settings/retroachievements/api-key", id), status -> status);
    }

    @Override
    public int saveChessUsername(String username, String site, String name) {
        ChessUsernameRequest body = new ChessUsernameRequest(name);
        return onChannel(username, id -> "lichess".equals(site)
                ? client.putVoid("/api/internal/users/{userId}/settings/chess/lichess", body, id)
                : client.putVoid("/api/internal/users/{userId}/settings/chess/chesscom", body, id), status -> status);
    }

    @Override
    public int deleteChessUsername(String username, String site) {
        return onChannel(username, id -> "lichess".equals(site)
                ? client.delete("/api/internal/users/{userId}/settings/chess/lichess", id)
                : client.delete("/api/internal/users/{userId}/settings/chess/chesscom", id), status -> status);
    }

    @Override
    public int saveBlizzardRegion(String username, String region) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/blizzard/region",
                new BlizzardRegionRequest(region), id), status -> status);
    }

    @Override
    public int saveBlizzardWowMain(String username, String region, long characterId) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/blizzard/wow-main",
                new BlizzardWowMainRequest(region, characterId), id), status -> status);
    }

    @Override
    public int deleteBlizzardWowCharacters(String username) {
        return onChannel(username, id -> client.delete(
                "/api/internal/users/{userId}/settings/blizzard/wow-characters", id), status -> status);
    }

    @Override
    public int deleteBungieLink(String username) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/settings/bungie", id),
                status -> status);
    }

    @Override
    public int deleteOsuLink(String username) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/settings/osu", id),
                status -> status);
    }

    @Override
    public int refreshSteamProfileCache(String username) {
        return onChannel(username, id -> client.postVoid("/api/internal/users/{userId}/steam-profile/refresh", null, id),
                status -> status);
    }

    @Override
    public LinkStateResponse minecraftStatus(String username) {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/links/minecraft", LinkStateResponse.class, me);
    }

    @Override
    public int minecraftEnroll(String username, String name) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.putVoid("/api/internal/users/{userId}/links/minecraft", Map.of("name", name), me);
    }

    @Override
    public int minecraftSync(String username) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.postVoid("/api/internal/users/{userId}/links/minecraft/sync", null, me);
    }

    @Override
    public int minecraftDisconnect(String username) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.delete("/api/internal/users/{userId}/links/minecraft", me);
    }

    @Override
    public BattleNetLinkStateResponse battleNetStatus(String username) {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/links/battlenet", BattleNetLinkStateResponse.class, me);
    }

    @Override
    public AnkamaLinkStateResponse ankamaStatus(String username) {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/links/ankama", AnkamaLinkStateResponse.class, me);
    }

    @Override
    public ApiClient.Result<AnkamaLinkStateResponse> ankamaEnroll(String username, String nameTag) {
        UUID me = me();
        if (me == null) return new ApiClient.Result<>(HttpStatus.UNAUTHORIZED.value(), null);
        return client.call(HttpMethod.PUT, "/api/internal/users/{userId}/links/ankama", Map.of("nameTag", nameTag),
                AnkamaLinkStateResponse.class, me);
    }

    @Override
    public int ankamaResend(String username) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.postVoid("/api/internal/users/{userId}/links/ankama/resend", null, me);
    }

    @Override
    public int ankamaDisconnect(String username) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.delete("/api/internal/users/{userId}/links/ankama", me);
    }

    @Override
    public EpicLinkStateResponse epicStatus(String username) {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/links/epic", EpicLinkStateResponse.class, me);
    }

    @Override
    public int epicResend(String username) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.postVoid("/api/internal/users/{userId}/links/epic/resend", null, me);
    }

    @Override
    public int epicDisconnect(String username) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.delete("/api/internal/users/{userId}/links/epic", me);
    }

    @Override
    public int battleNetDisconnect(String username) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.delete("/api/internal/users/{userId}/links/battlenet", me);
    }

    @Override
    public int xboxDisconnect(String username) {
        return onChannel(username, id -> client.delete("/api/internal/users/{userId}/oauth-tokens/{provider}", id, "xbox"),
                status -> status);
    }

    @Override
    public TwitchatWidgetConfig obsConnection() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/obs", TwitchatWidgetConfig.class, me);
    }

    @Override
    public TwitchatWidgetConfig widgetObsConfig(UUID token) {
        // The body carries the OBS password: never logged.
        ApiClient.Result<ConfigResponse> result = client.getAnonymous("/api/twitchat/widget/{token}", ConfigResponse.class, token);
        ConfigResponse config = result.status() == 200 ? result.body() : null;
        // The owner's Twitchat branch; "auto" (detected by the widget) when catapult-api tells none.
        return config == null ? null : new TwitchatWidgetConfig(config.obsHost(), config.obsPort(), config.obsPassword(),
                config.twitchatBranch() == null ? TwitchatData.AUTO : config.twitchatBranch(), config.debugCapture());
    }

    @Override
    public ApiClient.Result<TwitchatWidgetAccessResponse> widgetAccess(UUID token) {
        return client.getAnonymous("/api/twitchat/widget/{token}/access", TwitchatWidgetAccessResponse.class, token);
    }

    @Override
    public ApiClient.Result<Void> postClientDebugExchanges(UUID userId, ClientExchangeBatch batch) {
        if (userId == null) return new ApiClient.Result<>(HttpStatus.UNAUTHORIZED.value(), null);
        return client.call(HttpMethod.POST, "/api/internal/users/{userId}/debug/client-exchanges", batch, Void.class, userId);
    }

    @Override
    public ApiClient.Result<Void> postWidgetClientDebugExchanges(UUID token, ClientExchangeBatch batch) {
        // The widget's token names its owner: no session's bearer, as for the widget's other routes
        return client.postAnonymous("/api/internal/twitchat-widgets/{token}/debug/client-exchanges", batch, token);
    }

    @Override
    public TwitchatSettingsResponse twitchatSettings(String username) {
        return readChannel(username, id -> client.getResult("/api/internal/users/{userId}/settings/twitchat",
                TwitchatSettingsResponse.class, id));
    }

    @Override
    public ApiClient.Result<TwitchatSettingsResponse> regenerateTwitchatWidget(String username) {
        // The answer carries the new token: never logged.
        ApiClient.Result<TwitchatSettingsResponse> result = onChannel(username, id -> client.call(HttpMethod.POST,
                "/api/internal/users/{userId}/settings/twitchat/regenerate", null, TwitchatSettingsResponse.class, id),
                status -> new ApiClient.Result<>(status, null));
        return result.ok() ? result : new ApiClient.Result<>(result.status(), null);
    }

    @Override
    public int saveObsSettings(String username, boolean enabled, String host, Integer port, String password) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/obs",
                new ObsSettingsRequest(enabled, host, port, password), id), status -> status);
    }

    @Override
    public int saveTwitchatBranch(String username, String branch) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/twitchat/branch",
                new TwitchatBranchRequest(branch), id), status -> status);
    }

    @Override
    public int saveCclSettings(String username, boolean enabled, Set<String> blockedCcls) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/ccl",
                new CclSettingsRequest(enabled, blockedCcls), id), status -> status);
    }

    @Override
    public int saveTwSettings(String username, boolean enabled, Set<String> blockedTws) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/tws",
                new TwSettingsRequest(enabled, blockedTws), id), status -> status);
    }

    @Override
    public UserSettingsDto channelSettings(String username) {
        return readChannel(username, id -> client.getResult("/api/internal/users/{userId}/settings", UserSettingsDto.class, id));
    }

    @Override
    public BindingDto currentBinding(String username) {
        return readChannel(username, id -> client.getResult("/api/internal/users/{userId}/bindings/current", BindingDto.class, id));
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.chatcommand.EnabledChatCommandDto> enabledChatCommands() {
        UUID me = me();
        if (me == null) return List.of();
        var commands = client.get("/api/internal/users/{userId}/chat-commands/enabled", ENABLED_COMMANDS, me);
        return commands == null ? List.of() : commands;
    }

    @Override
    public ApiClient.Result<Void> saveNoGameSettings(String username, String twitchGameId, String twitchGameName,
                                                     Set<String> ccls, boolean applyOnStreamStart, boolean applyOnNoGame,
                                                     boolean applyOnStreamEnd, String title) {
        return onChannel(username, id -> client.call(HttpMethod.PUT, "/api/internal/users/{userId}/settings/no-game",
                new NoGameSettingsRequest(twitchGameId, twitchGameName, ccls, applyOnStreamStart, applyOnNoGame,
                        applyOnStreamEnd, title),
                Void.class, id), RealApiService::refusedCall);
    }

    @Override
    public int saveRaidSettings(String username, Integer restoreGameMinutes) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/raid",
                new RaidSettingsRequest(restoreGameMinutes), id), status -> status);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.channel.TitlePreviewDto previewTitle(String username,
            fr.enimaloc.catapult.common.dto.channel.TitlePreviewRequest request) {
        return readChannel(username, id -> client.call(HttpMethod.POST,
                "/api/internal/users/{userId}/title/preview", request,
                fr.enimaloc.catapult.common.dto.channel.TitlePreviewDto.class, id));
    }

    @Override
    public ApiClient.Result<Void> saveTitleSettings(String username, boolean enabled, String template) {
        return onChannel(username, id -> client.call(HttpMethod.PUT, "/api/internal/users/{userId}/settings/title",
                new TitleSettingsRequest(enabled, template), Void.class, id), RealApiService::refusedCall);
    }

    @Override
    public ApiClient.Result<Void> saveIncompleteFallbackSettings(String username, String twitchGameId,
                                                                 String twitchGameName, Set<String> ccls, String title) {
        return onChannel(username, id -> client.call(HttpMethod.PUT,
                "/api/internal/users/{userId}/settings/incomplete-fallback",
                new IncompleteFallbackRequest(twitchGameId, twitchGameName, ccls, title), Void.class, id),
                RealApiService::refusedCall);
    }

    @Override
    public TwitchExtensionsDto twitchExtensions(String username) {
        TwitchExtensionsDto extensions = readChannel(username,
                id -> client.getResult("/api/internal/users/{userId}/twitch/extensions", TwitchExtensionsDto.class, id));
        return extensions == null ? new TwitchExtensionsDto(List.of(), List.of()) : extensions;
    }

    @Override
    public int saveBindingExtensions(String username, String bindingId, List<ExtensionSlotDto> slots) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/bindings/{bindingId}/extensions",
                slots, id, bindingId), status -> status);
    }

    @Override
    public int saveCustomBindingExtensions(String username, UUID customBindingId, List<ExtensionSlotDto> slots) {
        return onChannel(username, id -> client.putVoid(
                "/api/internal/users/{userId}/custom-bindings/{customBindingId}/extensions", slots, id, customBindingId),
                status -> status);
    }

    @Override
    public int saveNoGameExtensions(String username, List<ExtensionSlotDto> slots) {
        return onChannel(username, id -> client.putVoid("/api/internal/users/{userId}/settings/no-game/extensions",
                slots, id), status -> status);
    }

    @Override
    public int saveIncompleteFallbackExtensions(String username, List<ExtensionSlotDto> slots) {
        return onChannel(username, id -> client.putVoid(
                "/api/internal/users/{userId}/settings/incomplete-fallback/extensions", slots, id), status -> status);
    }

    @Override
    public DtddMappingStatusDto dtddMappingStatus(String username) {
        return readChannel(username, id -> client.getResult("/api/internal/users/{userId}/dtdd-mapping",
                DtddMappingStatusDto.class, id));
    }

    @Override
    public SearchResponse dtddSearch(String q) {
        return client.get("/api/internal/dtdd-games?q={q}", SearchResponse.class, q);
    }

    @Override
    public int dtddValidate(String igdbId) {
        return client.postVoid("/api/internal/admin/dtdd-mappings/{igdbId}/validate", null, igdbId);
    }

    @Override
    public int dtddPropose(String igdbId, Long dtddId, String reason) {
        return client.postVoid("/api/internal/dtdd-mappings/{igdbId}/proposals", new DtddProposalRequest(dtddId, reason), igdbId);
    }

    @Override
    public UUID currentUserId() {
        return ApiClient.currentSubject();
    }

    @Override
    public boolean isAdmin() {
        return ApiClient.currentRoles().contains("ROLE_ADMIN");
    }

    @Override
    public Map<String, List<TwitchatEventActionDto>> twitchatEvents(String username) {
        Map<String, List<TwitchatEventActionDto>> events = readChannel(username,
                id -> client.getResult("/api/internal/users/{userId}/twitchat-events", EVENTS, id));
        return events == null ? Map.of() : events;
    }

    @Override
    public List<TwitchatValidationError> saveTwitchatEvent(String username, String eventType, List<TwitchatEventActionDto> payloads) {
        return errors(onChannel(username, id -> client.call(HttpMethod.PUT,
                "/api/internal/users/{userId}/twitchat-events/{eventType}/actions", payloads, Void.class, id, eventType),
                status -> new ApiClient.Result<>(status, null)));
    }

    @Override
    public List<TwitchatValidationError> testTwitchatEvent(String username, String eventType, List<TwitchatEventActionDto> payloads) {
        return errors(onChannel(username, id -> client.call(HttpMethod.POST,
                "/api/internal/users/{userId}/twitchat-events/{eventType}/test", payloads, Void.class, id, eventType),
                status -> new ApiClient.Result<>(status, null)));
    }

    @Override
    public boolean executeTwitchatAction(String token) {
        @SuppressWarnings("unchecked")
        Map<String, Object> result = client.post("/api/twitchat/actions/{token}", Map.class, token);
        return result != null && "EXECUTED".equals(result.get("result"));
    }

    @Override
    public AdminMembersPage adminMembers(String q, int page) {
        return client.get("/api/internal/admin/members?page={page}&q={q}", AdminMembersPage.class, page, q == null ? "" : q);
    }

    @Override
    public List<AdminMemberDto> adminSearchMembers(String q) {
        return client.get("/api/internal/admin/members/search?q={q}", MEMBERS, q == null ? "" : q);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.MemberDebugStateDto memberDebug(UUID memberId) {
        return client.get("/api/internal/admin/members/{id}/debug", fr.enimaloc.catapult.common.dto.admin.MemberDebugStateDto.class, memberId);
    }

    @Override
    public int enableMemberDebug(UUID memberId, boolean revealSecrets, double replayRate) {
        return client.postVoid("/api/internal/admin/members/{id}/debug/enable",
                new fr.enimaloc.catapult.common.dto.admin.DebugEnableRequest(revealSecrets, replayRate), memberId);
    }

    @Override
    public int disableMemberDebug(UUID memberId) {
        return client.postVoid("/api/internal/admin/members/{id}/debug/disable", null, memberId);
    }

    @Override
    public int clearMemberDebug(UUID memberId) {
        return client.delete("/api/internal/admin/members/{id}/debug/exchanges", memberId);
    }

    @Override
    public AdminPage<fr.enimaloc.catapult.common.dto.admin.DebugExchangeSummaryDto> memberDebugExchanges(
            UUID memberId, fr.enimaloc.catapult.service.DebugExchangeFilter filter, int page) {
        // Unset filters go as empty values, which catapult-api reads as absent
        return client.get("/api/internal/admin/members/{id}/debug/exchanges?service={service}&direction={direction}&outcome={outcome}&from={from}&to={to}"
                        + "&status={status}&minDurationMs={min}&maxDurationMs={max}&method={method}&q={q}&filtered={filtered}&page={page}&size=50",
                DEBUG_EXCHANGES, memberId, param(filter.service()), param(filter.direction()), param(filter.outcome()),
                param(filter.from()), param(filter.to()), param(filter.status()), param(filter.minDurationMs()),
                param(filter.maxDurationMs()), param(filter.method()), param(filter.q()), param(filter.filtered()), page);
    }

    /** A query parameter's value; an unset one goes empty, which catapult-api reads as absent. */
    private static String param(Object value) {
        return value == null ? "" : value.toString();
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.DebugExchangeDto memberDebugExchange(UUID memberId, UUID exchangeId) {
        return client.get("/api/internal/admin/members/{id}/debug/exchanges/{exchangeId}",
                fr.enimaloc.catapult.common.dto.admin.DebugExchangeDto.class, memberId, exchangeId);
    }

    @Override
    public List<String> memberDebugServices(UUID memberId) {
        List<String> services = client.get("/api/internal/admin/members/{id}/debug/services", DEBUG_SERVICES, memberId);
        return services == null ? List.of() : services;
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto memberObservations(UUID memberId) {
        return client.get("/api/internal/admin/members/{id}/debug/observations",
                fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.class, memberId);
    }

    @Override
    public ApiClient.Result<fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.Refusal> observeMemberVariant(
            UUID memberId, String experimentKey, String variantKey) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/members/{id}/debug/observations/{experimentKey}/{variantKey}",
                null, fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.Refusal.class,
                memberId, experimentKey, variantKey);
    }

    @Override
    public int stopMemberObservation(UUID memberId, String experimentKey, String variantKey) {
        return client.delete("/api/internal/admin/members/{id}/debug/observations/{experimentKey}/{variantKey}",
                memberId, experimentKey, variantKey);
    }

    @Override
    public int resumeMemberObservation(UUID memberId, String experimentKey, String variantKey) {
        return client.postVoid("/api/internal/admin/members/{id}/debug/observations/{experimentKey}/{variantKey}/resume",
                null, memberId, experimentKey, variantKey);
    }

    @Override
    public ApiClient.Result<fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.Refusal> setMemberEffectiveVariant(
            UUID memberId, String experimentKey, UUID variantId) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/members/{id}/debug/effective-variants/{experimentKey}",
                new fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.EffectiveVariantRequest(variantId),
                fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.Refusal.class, memberId, experimentKey);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.MyDebugDto myDebug() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/debug", fr.enimaloc.catapult.common.dto.MyDebugDto.class, me);
    }

    @Override
    public int enableMemberDryRun(UUID memberId) {
        return client.postVoid("/api/internal/admin/members/{id}/dry-run/enable", null, memberId);
    }

    @Override
    public int disableMemberDryRun(UUID memberId) {
        return client.postVoid("/api/internal/admin/members/{id}/dry-run/disable", null, memberId);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.DryRunStateDto myDryRun() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/dry-run", fr.enimaloc.catapult.common.dto.DryRunStateDto.class, me);
    }

    @Override
    public int disableMyDryRun() {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.postVoid("/api/internal/users/{userId}/dry-run/disable", null, me);
    }

    @Override
    public int enableMyDryRun() {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.postVoid("/api/internal/users/{userId}/dry-run/enable", null, me);
    }

    @Override
    public int adminToggleMemberBot(UUID memberId) {
        return client.postVoid("/api/internal/admin/members/{id}/bot/toggle", null, memberId);
    }

    @Override
    public int adminUnlinkMemberSteam(UUID memberId) {
        return client.delete("/api/internal/admin/members/{id}/links/steam", memberId);
    }

    @Override
    public int adminUnlinkMemberTwitch(UUID memberId) {
        return client.delete("/api/internal/admin/members/{id}/links/twitch", memberId);
    }

    @Override
    public int adminPromoteMemberToSystem(UUID memberId) {
        return client.postVoid("/api/internal/admin/members/{id}/promote-to-system", null, memberId);
    }

    @Override
    public int adminDeleteMember(UUID memberId) {
        return client.delete("/api/internal/admin/members/{id}", memberId);
    }

    @Override
    public int adminGrantMemberPremium(UUID memberId, java.time.LocalDate until) {
        return client.postVoid("/api/internal/admin/members/{id}/premium", new GrantPremiumRequest(until), memberId);
    }

    @Override
    public int adminRevokeMemberPremium(UUID memberId) {
        return client.delete("/api/internal/admin/members/{id}/premium", memberId);
    }

    @Override
    public int adminMigrateMember(UUID memberId, UUID targetId, boolean settings, boolean getters, boolean bindings) {
        return client.postVoid("/api/internal/admin/members/{id}/migrate", new MigrateRequest(targetId, settings, getters, bindings), memberId);
    }

    @Override
    public AdminCclPage adminCcl() {
        return client.get("/api/internal/admin/ccls", AdminCclPage.class);
    }

    @Override
    public int adminRefreshCcl() {
        return client.call(HttpMethod.POST, "/api/internal/admin/ccls/refresh", null, Void.class).status();
    }

    @Override
    public int adminSaveCclMappings(String cclId, Set<Long> igdbDescriptorIds) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/ccls/{id}/mappings",
                new SaveMappingsRequest(igdbDescriptorIds), Void.class, cclId).status();
    }

    @Override
    public List<CacheSummaryDto> adminCaches() {
        CacheSummaryDto[] caches = client.get("/api/internal/admin/caches", CacheSummaryDto[].class);
        return caches == null ? null : List.of(caches);
    }

    @Override
    public AdminPage<CacheEntryDto> adminCacheEntries(String name, String q, int page) {
        return client.get("/api/internal/admin/caches/{name}?q={q}&page={page}", CACHE_ENTRIES, name, q == null ? "" : q, page);
    }

    @Override
    public CacheEntryDetailDto adminCacheEntry(String name, String key) {
        return client.get("/api/internal/admin/caches/{name}/entry?key={key}", CacheEntryDetailDto.class, name, key);
    }

    @Override
    public int adminDeleteCacheEntry(String name, String key) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/caches/{name}?key={key}", null, Void.class, name, key).status();
    }

    @Override
    public AdminDropsDto adminDrops() {
        return client.get("/api/internal/admin/drops", AdminDropsDto.class);
    }

    @Override
    public AdminCall<AdminDropsRefreshDto> adminRefreshDrops() {
        ApiClient.Result<AdminDropsRefreshDto> result = client.call(HttpMethod.POST, "/api/internal/admin/drops/refresh",
                null, AdminDropsRefreshDto.class);
        return new AdminCall<>(result.status(), result.ok() ? result.body() : null,
                result.error() == null ? null : result.error().detail());
    }

    @Override
    public List<RepoSummaryDto> adminDataRepos() {
        RepoSummaryDto[] repos = client.get("/api/internal/admin/data", RepoSummaryDto[].class);
        return repos == null ? null : List.of(repos);
    }

    @Override
    public AdminPage<Map<String, Object>> adminDataRows(String repo, String q, int page) {
        return client.get("/api/internal/admin/data/{repo}?q={q}&page={page}", DATA_ROWS, repo, q == null ? "" : q, page);
    }

    @Override
    public Map<String, Object> adminDataRow(String repo, String id) {
        return client.get("/api/internal/admin/data/{repo}/{id}", DATA_ROW, repo, id);
    }

    @Override
    public int adminCreateDataRow(String repo, Map<String, String> fields) {
        return client.call(HttpMethod.POST, "/api/internal/admin/data/{repo}", fields, Void.class, repo).status();
    }

    @Override
    public int adminUpdateDataRow(String repo, String id, Map<String, String> fields) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/data/{repo}/{id}", fields, Void.class, repo, id).status();
    }

    @Override
    public WellKnownContent wellKnown(WellKnownLocation location, String path) {
        ApiClient.Result<WellKnownResponseDto> result = client.getAnonymous(
                "/api/internal/well-known-files?location={location}&path={path}", WellKnownResponseDto.class, location.name(), path);
        if (result.status() == 200 && result.body() == null) return new WellKnownContent(502, null);
        return new WellKnownContent(result.status(), result.body());
    }

    @Override
    public String adminWellKnownSchema(String path) {
        return client.get("/api/internal/admin/well-known-files/schema?path={path}", String.class, path);
    }

    @Override
    public List<WellKnownFileDto> adminWellKnownFiles() {
        return client.get("/api/internal/admin/well-known-files", WELL_KNOWN_FILES);
    }

    @Override
    public WellKnownFileDetailDto adminWellKnownFile(long id) {
        return client.get("/api/internal/admin/well-known-files/{id}", WellKnownFileDetailDto.class, id);
    }

    @Override
    public IanaRegistryDto adminIanaRegistry() {
        return client.get("/api/internal/admin/well-known-files/iana", IanaRegistryDto.class);
    }

    @Override
    public int adminCreateWellKnownFile(WellKnownFileRequest request) {
        return client.call(HttpMethod.POST, "/api/internal/admin/well-known-files", request, Void.class).status();
    }

    @Override
    public int adminUpdateWellKnownFile(long id, WellKnownFileRequest request) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/well-known-files/{id}", request, Void.class, id).status();
    }

    @Override
    public int adminDeleteWellKnownFile(long id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/well-known-files/{id}", null, Void.class, id).status();
    }

    @Override
    public List<MetaTagDto> metaTags() {
        ApiClient.Result<MetaTagDto[]> result = client.getAnonymous("/api/internal/meta-tags", MetaTagDto[].class);
        return result.status() == 200 && result.body() != null ? List.of(result.body()) : null;
    }

    @Override
    public int adminCreateMetaTag(MetaTagRequest request) {
        return client.call(HttpMethod.POST, "/api/internal/admin/meta-tags", request, Void.class).status();
    }

    @Override
    public int adminUpdateMetaTag(long id, MetaTagRequest request) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/meta-tags/{id}", request, Void.class, id).status();
    }

    @Override
    public int adminDeleteMetaTag(long id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/meta-tags/{id}", null, Void.class, id).status();
    }

    @Override
    public List<String> launchedPlatforms() {
        ApiClient.Result<LaunchedPlatformsResponse> result =
                client.getAnonymous("/api/internal/config/launched-platforms", LaunchedPlatformsResponse.class);
        return result.status() == 200 && result.body() != null ? result.body().platforms() : null;
    }

    @Override
    public List<SocialLinkDto> socialLinks() {
        ApiClient.Result<SocialLinkDto[]> result = client.getAnonymous("/api/internal/social-links", SocialLinkDto[].class);
        return result.status() == 200 && result.body() != null ? List.of(result.body()) : null;
    }

    @Override
    public List<SocialLinkDto> adminSocialLinks() {
        ApiClient.Result<SocialLinkDto[]> result = client.getResult("/api/internal/admin/social-links", SocialLinkDto[].class);
        return result.status() == 200 && result.body() != null ? List.of(result.body()) : null;
    }

    @Override
    public int adminCreateSocialLink(SocialLinkRequest request) {
        return client.call(HttpMethod.POST, "/api/internal/admin/social-links", request, Void.class).status();
    }

    @Override
    public int adminUpdateSocialLink(long id, SocialLinkRequest request) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/social-links/{id}", request, Void.class, id).status();
    }

    @Override
    public int adminDeleteSocialLink(long id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/social-links/{id}", null, Void.class, id).status();
    }

    @Override
    public int adminOrderSocialLinks(List<Long> ids) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/social-links/order", new SocialLinkOrderRequest(ids),
                Void.class).status();
    }

    @Override
    public int adminDeleteDataRow(String repo, String id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/data/{repo}/{id}", null, Void.class, repo, id).status();
    }

    private List<TwitchatValidationError> errors(ApiClient.Result<Void> result) {
        return TwitchatErrors.of(result, errorText);
    }

    @Override
    public NotificationSnapshotDto notificationSnapshot() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/notifications/snapshot", NotificationSnapshotDto.class, me);
    }

    @Override
    public AdminPage<NotificationDto> notifications(int page) {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/notifications?page={page}&size=20", NOTIFICATIONS, me, page);
    }

    @Override
    public int markNotificationRead(UUID id) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.call(HttpMethod.POST, "/api/internal/users/{userId}/notifications/{id}/read", null, Void.class, me, id).status();
    }

    @Override
    public int markAllNotificationsRead() {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.call(HttpMethod.POST, "/api/internal/users/{userId}/notifications/read-all", null, Void.class, me).status();
    }

    @Override
    public PremiumStatusDto premiumStatus() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/premium", PremiumStatusDto.class, me);
    }

    @Override
    public NotificationChannelsDto notificationChannels() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/notification-channels", NotificationChannelsDto.class, me);
    }

    @Override
    public int saveNotificationChannels(java.util.Set<NotificationChannel> channels) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.call(HttpMethod.PUT, "/api/internal/users/{userId}/notification-channels", new NotificationChannelsDto(channels), Void.class, me).status();
    }

    @Override
    public List<String> seenFeatures() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/seen-features", FEATURE_KEYS, me);
    }

    @Override
    public int markFeatureSeen(String key) {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.call(HttpMethod.PUT, "/api/internal/users/{userId}/seen-features/{key}", null, Void.class, me, key).status();
    }

    @Override
    public AdminPage<AdminNotificationDto> adminNotifications(int page) {
        return client.get("/api/internal/admin/notifications?page={page}&size=20", ADMIN_NOTIFICATIONS, page);
    }

    @Override
    public ApiClient.Result<Integer> adminSendNotification(AdminNotificationCreateBody body) {
        ApiClient.Result<NotificationSentDto> result = client.call(HttpMethod.POST, "/api/internal/admin/notifications", body,
                NotificationSentDto.class);
        return new ApiClient.Result<>(result.status(), result.body() == null ? null : result.body().sent());
    }

    @Override
    public Long adminNotificationAudienceCount(UUID experimentId, UUID variantId) {
        ApiClient.Result<AudienceCountDto> result = client.call(HttpMethod.POST, "/api/internal/admin/notifications/audience-count",
                new AudienceCountRequest(AdminNotificationCreateBody.EXPERIMENT, experimentId, variantId), AudienceCountDto.class);
        return result.ok() && result.body() != null ? result.body().count() : null;
    }

    @Override
    public int adminDeleteNotification(UUID id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/notifications/{id}", null, Void.class, id).status();
    }

    @Override
    public ApiClient.Result<String> adminPreviewNotification(String body) {
        ApiClient.Result<NotificationPreviewDto> result = client.call(HttpMethod.POST, "/api/internal/admin/notifications/preview",
                new NotificationPreviewRequest(body), NotificationPreviewDto.class);
        if (!result.ok()) return new ApiClient.Result<>(result.status(), null);
        return result.body() != null && result.body().bodyHtml() != null
                ? new ApiClient.Result<>(result.status(), result.body().bodyHtml())
                : new ApiClient.Result<>(502, null);
    }

    @Override
    public ApiClient.Result<String> adminImpersonate(String username) {
        ApiClient.Result<ImpersonateResponse> result = client.call(HttpMethod.POST, "/api/internal/admin/impersonations",
                new ImpersonateRequest(username), ImpersonateResponse.class);
        if (!result.ok()) return new ApiClient.Result<>(result.status(), null);
        return result.body() != null && result.body().token() != null && !result.body().token().isBlank()
                ? new ApiClient.Result<>(result.status(), result.body().token())
                : new ApiClient.Result<>(502, null);
    }

    @Override
    public List<DtddProposalDto> adminDtddProposals(String status) {
        return client.get("/api/internal/admin/dtdd-mapping-proposals?status={status}", DTDD_PROPOSALS, status);
    }

    @Override
    public int adminApproveDtddProposal(UUID id) {
        return client.call(HttpMethod.POST, "/api/internal/admin/dtdd-mapping-proposals/{id}/approve", null, Void.class, id).status();
    }

    @Override
    public int adminRejectDtddProposal(UUID id, String reason) {
        Map<String, String> body = reason == null || reason.isBlank() ? Map.of() : Map.of("reason", reason);
        return client.call(HttpMethod.POST, "/api/internal/admin/dtdd-mapping-proposals/{id}/reject", body, Void.class, id).status();
    }

    @Override
    public AdminPage<GameMappingDto> adminGameMappings(int page) {
        return client.get("/api/internal/admin/game-mappings?page={page}&size=20", GAME_MAPPINGS, page);
    }

    @Override
    public AdminPage<DetectedGameDto> adminMissingGameMappings(int page) {
        return client.get("/api/internal/admin/game-mappings/missing?page={page}&size=20", MISSING_GAMES, page);
    }

    @Override
    public List<DetectedGameDto> adminDetectedGames(String sourceType, String q) {
        return client.get("/api/internal/admin/game-mappings/detected?sourceType={sourceType}&q={q}", DETECTED_GAMES,
                sourceType, q == null ? "" : q);
    }

    @Override
    public List<TwitchCategoryDto> adminSearchCategories(String q) {
        return client.get("/api/internal/admin/game-mappings/categories?q={q}", CATEGORIES, q == null ? "" : q);
    }

    @Override
    public List<IgdbGameOption> adminSearchIgdbGames(String q) {
        return client.get("/api/internal/admin/game-mappings/igdb-games?q={q}", IGDB_GAMES, q == null ? "" : q);
    }

    @Override
    public ApiClient.Result<GameMappingResult> adminCreateGameMapping(GameMappingRequest request) {
        return client.call(HttpMethod.POST, "/api/internal/admin/game-mappings", request, GameMappingResult.class);
    }

    @Override
    public ApiClient.Result<GameMappingResult> adminUpdateGameMapping(UUID id, GameMappingRequest request) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/game-mappings/{id}", request, GameMappingResult.class, id);
    }

    @Override
    public ApiClient.Result<GameMappingResult> adminDeleteGameMapping(UUID id, boolean applyLive) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/game-mappings/{id}?applyLive={applyLive}", null,
                GameMappingResult.class, id, applyLive);
    }

    @Override
    public List<BattleNetGameVariantDto> adminBattleNetGameVariants() {
        return client.get("/api/internal/admin/battlenet-game-variants", BATTLENET_GAME_VARIANTS);
    }

    @Override
    public ApiClient.Result<BattleNetGameVariantDto> adminCreateBattleNetGameVariant(
            BattleNetGameVariantRequest request) {
        return client.call(HttpMethod.POST, "/api/internal/admin/battlenet-game-variants", request,
                BattleNetGameVariantDto.class);
    }

    @Override
    public ApiClient.Result<BattleNetGameVariantDto> adminUpdateBattleNetGameVariant(
            UUID id, BattleNetGameVariantRequest request) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/battlenet-game-variants/{id}", request,
                BattleNetGameVariantDto.class, id);
    }

    @Override
    public ApiClient.Result<Void> adminDeleteBattleNetGameVariant(UUID id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/battlenet-game-variants/{id}", null, Void.class,
                id);
    }

    @Override
    public DtddCachesSummaryDto adminDtddCaches() {
        return client.get("/api/internal/admin/dtdd-caches", DtddCachesSummaryDto.class);
    }

    @Override
    public AdminPage<DtddTopicsCacheEntryDto> adminDtddTopicsCache(String q, int page) {
        return client.get("/api/internal/admin/dtdd-caches/{kind}?q={q}&page={page}&size=20", DTDD_TOPICS, "topics",
                q == null ? "" : q, page);
    }

    @Override
    public AdminPage<DtddGameCacheEntryDto> adminDtddGamesCache(String q, int page) {
        return client.get("/api/internal/admin/dtdd-caches/{kind}?q={q}&page={page}&size=20", DTDD_GAMES, "games",
                q == null ? "" : q, page);
    }

    @Override
    public AdminPage<DtddSearchCacheEntryDto> adminDtddSearchesCache(String q, int page) {
        return client.get("/api/internal/admin/dtdd-caches/{kind}?q={q}&page={page}&size=20", DTDD_SEARCHES, "searches",
                q == null ? "" : q, page);
    }

    @Override
    public int adminRefetchDtddCache(String kind, String key) {
        return client.call(HttpMethod.POST, "/api/internal/admin/dtdd-caches/{kind}/refetch?key={key}", null,
                Void.class, kind, key).status();
    }

    @Override
    public DtddCacheEntryDetailDto adminDtddCacheEntry(String kind, String key) {
        return client.get("/api/internal/admin/dtdd-caches/{kind}/entry?key={key}", DtddCacheEntryDetailDto.class,
                kind, key);
    }

    @Override
    public ApiClient.Result<DtddRefetchJobDto> adminStartDtddRefetch() {
        return client.call(HttpMethod.POST, "/api/internal/admin/dtdd-caches/refetch-all", null, DtddRefetchJobDto.class);
    }

    @Override
    public ApiClient.Result<DtddRefetchJobDto> adminCancelDtddRefetch() {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/dtdd-caches/refetch-all", null,
                DtddRefetchJobDto.class);
    }

    @Override
    public List<LearnedRateLimitDto> adminRateLimits() {
        return client.get("/api/internal/admin/rate-limits", RATE_LIMITS);
    }

    @Override
    public int adminCorrectRateLimit(String id, LearnedRateLimitCorrectionDto correction) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/rate-limits/entry?id={id}", correction,
                LearnedRateLimitDto.class, id).status();
    }

    @Override
    public int adminResetRateLimit(String id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/rate-limits/entry?id={id}", null,
                LearnedRateLimitDto.class, id).status();
    }

    @Override
    public List<GroupSummaryDto> adminGroups() {
        return client.get("/api/internal/admin/groups", GROUPS);
    }

    @Override
    public int adminCreateGroup(String key, String name, String description) {
        Map<String, String> body = new java.util.LinkedHashMap<>();
        body.put("key", key);
        body.put("name", name);
        body.put("description", description);
        return client.call(HttpMethod.POST, "/api/internal/admin/groups", body, Void.class).status();
    }

    @Override
    public int adminRenameGroup(UUID id, String name, String description) {
        Map<String, String> body = new java.util.LinkedHashMap<>();
        body.put("name", name);
        body.put("description", description);
        return client.call(HttpMethod.PATCH, "/api/internal/admin/groups/{id}", body, Void.class, id).status();
    }

    @Override
    public int adminDeleteGroup(UUID id) {
        return client.delete("/api/internal/admin/groups/{id}", id);
    }

    @Override
    public int adminAddGroupMember(UUID id, String twitchUsername) {
        return client.call(HttpMethod.POST, "/api/internal/admin/groups/{id}/members", Map.of("twitchUsername", twitchUsername), Void.class, id).status();
    }

    @Override
    public List<ExperimentSummaryDto> adminExperiments() {
        return client.get("/api/internal/admin/experiments", EXPERIMENTS);
    }

    @Override
    public ExperimentSettingsDto adminExperiment(UUID id) {
        return client.get("/api/internal/admin/experiments/{id}/settings", ExperimentSettingsDto.class, id);
    }

    @Override
    public List<FlagKeyDto> adminFlagKeys() {
        return client.get("/api/internal/admin/flags", FLAG_KEYS);
    }

    @Override
    public int adminExperimentAction(UUID id, String action) {
        // one literal per route, so catapult-web's calls can be checked against catapult-api's routes
        ApiClient.Result<Void> result = switch (action) {
            case "activate" -> client.call(HttpMethod.POST, "/api/internal/admin/experiments/{id}/activate", null, Void.class, id);
            case "pause" -> client.call(HttpMethod.POST, "/api/internal/admin/experiments/{id}/pause", null, Void.class, id);
            case "end" -> client.call(HttpMethod.POST, "/api/internal/admin/experiments/{id}/end", null, Void.class, id);
            case "assign" -> client.call(HttpMethod.POST, "/api/internal/admin/experiments/{id}/assign", null, Void.class, id);
            case "reassign" -> client.call(HttpMethod.POST, "/api/internal/admin/experiments/{id}/reassign", null, Void.class, id);
            // no such route: what catapult-api answers it
            default -> new ApiClient.Result<>(HttpStatus.NOT_FOUND.value(), null);
        };
        return result.status();
    }

    @Override
    public int adminExperimentWeights(UUID id, Map<UUID, Integer> weights) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/experiments/{id}/variants/weights", weights, Void.class, id).status();
    }

    @Override
    public ExperimentRebalanceDto adminExperimentWeightsPreview(UUID id, Map<UUID, Integer> weights) {
        ApiClient.Result<ExperimentRebalanceDto> result = client.call(HttpMethod.POST,
                "/api/internal/admin/experiments/{id}/variants/weights/preview", weights, ExperimentRebalanceDto.class, id);
        return result.ok() ? result.body() : null;
    }

    @Override
    public int adminAddExperimentRule(UUID id, ExperimentRuleRequest rule) {
        return client.call(HttpMethod.POST, "/api/internal/admin/experiments/{id}/rules", rule, Void.class, id).status();
    }

    @Override
    public int adminDeleteExperimentRule(UUID id, UUID ruleId) {
        return client.delete("/api/internal/admin/experiments/{id}/rules/{ruleId}", id, ruleId);
    }

    @Override
    public int adminAddExperimentOverride(UUID id, ExperimentOverrideRequest override) {
        return client.call(HttpMethod.POST, "/api/internal/admin/experiments/{id}/overrides", override, Void.class, id).status();
    }

    @Override
    public int adminDeleteExperimentOverride(UUID id, UUID overrideId) {
        return client.delete("/api/internal/admin/experiments/{id}/overrides/{overrideId}", id, overrideId);
    }

    @Override
    public ExperimentAssignmentsDto adminExperimentAssignments(UUID id, UUID variantId, String q, int page) {
        return client.get("/api/internal/admin/experiments/{id}/assignments?variant={variant}&q={q}&page={page}",
                ExperimentAssignmentsDto.class, id, variantId == null ? "" : variantId, q == null ? "" : q, page);
    }

    @Override
    public int adminMoveExperimentAssignment(UUID id, UUID userId, UUID variantId) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/experiments/{id}/assignments/{memberId}/variant",
                new MoveAssignmentRequest(variantId), Void.class, id, userId).status();
    }

    @Override
    public WhitelistPageDto adminWhitelist() {
        return client.get("/api/internal/admin/whitelist", WhitelistPageDto.class);
    }

    @Override
    public int adminToggleWhitelist() {
        return client.call(HttpMethod.POST, "/api/internal/admin/whitelist/toggle", null, Void.class).status();
    }

    @Override
    public int adminAddWhitelist(String twitchId) {
        return client.call(HttpMethod.POST, "/api/internal/admin/whitelist/entries", Map.of("twitchId", twitchId), Void.class).status();
    }

    @Override
    public int adminDeleteWhitelist(String twitchId) {
        return client.delete("/api/internal/admin/whitelist/entries/{id}", twitchId);
    }

    @Override
    public int adminToggleInvites() {
        return client.call(HttpMethod.POST, "/api/internal/admin/whitelist/invite/toggle", null, Void.class).status();
    }

    @Override
    public int adminSaveInviteSettings(Integer globalMaxMembers, Integer defaultMaxUses, boolean defaultCanReinvite) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("globalMaxMembers", globalMaxMembers);
        body.put("defaultMaxUses", defaultMaxUses);
        body.put("defaultCanReinvite", defaultCanReinvite);
        return client.call(HttpMethod.PUT, "/api/internal/admin/whitelist/invite/settings", body, Void.class).status();
    }

    @Override
    public int adminSaveInviteQuota(UUID inviteId, Integer maxUses, Boolean canReinvite) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("maxUses", maxUses);
        body.put("canReinvite", canReinvite);
        return client.call(HttpMethod.PUT, "/api/internal/admin/whitelist/invite/{inviteId}/quota", body, Void.class, inviteId).status();
    }

    @Override
    public AdminMemberSummaryDto adminMember(UUID id) {
        return client.get("/api/internal/admin/members/{id}", AdminMemberSummaryDto.class, id);
    }

    @Override
    public MemberTargetingDto adminMemberTargeting(UUID id) {
        return client.get("/api/internal/admin/members/{id}/targeting", MemberTargetingDto.class, id);
    }

    @Override
    public int adminSetMemberFlag(UUID id, String key, String value) {
        // a body map (not Map.of): the value is null for a flag set without one
        Map<String, String> body = new java.util.LinkedHashMap<>();
        body.put("key", key);
        body.put("value", value);
        return client.call(HttpMethod.POST, "/api/internal/admin/members/{id}/flags", body, Void.class, id).status();
    }

    @Override
    public int adminDeleteMemberFlag(UUID id, String key) {
        // the key is a URI variable, so a "/", "%" or space in it is encoded rather than read as part of the path
        return client.delete("/api/internal/admin/members/{id}/flags/{key}", id, key);
    }

    @Override
    public int adminAddMemberToGroup(UUID id, String groupKey) {
        return client.call(HttpMethod.POST, "/api/internal/admin/members/{id}/groups", Map.of("groupKey", groupKey), Void.class, id).status();
    }

    @Override
    public int adminRemoveMemberFromGroup(UUID id, UUID groupId) {
        return client.delete("/api/internal/admin/members/{id}/groups/{groupId}", id, groupId);
    }

    @Override
    public int adminBroadcast(BroadcastRequestDto body) {
        return client.call(HttpMethod.POST, "/api/internal/admin/broadcasts", body, Void.class).status();
    }

    @Override
    public UserInfoResponse accountInfo() {
        return client.get("/api/internal/auth/validate", UserInfoResponse.class);
    }

    @Override
    public int validateSession() {
        return client.call(HttpMethod.GET, "/api/internal/auth/validate", null, Void.class).status();
    }

    @Override
    public int accountDeletionDelayDays() {
        AppConfigResponse config = client.get("/api/internal/config/app", AppConfigResponse.class);
        return config == null || config.deletionDelayDays() <= 0 ? DEFAULT_DELETION_DELAY_DAYS : config.deletionDelayDays();
    }

    @Override
    public int deleteAccount(String username, String confirmUsername) {
        return onChannel(username, id -> client.call(HttpMethod.POST, "/api/internal/users/{userId}/deletion",
                new DeleteAccountRequest(confirmUsername), Void.class, id).status(), status -> status);
    }

    @Override
    public int cancelAccountDeletion(String username) {
        return onChannel(username, id -> client.call(HttpMethod.DELETE, "/api/internal/users/{userId}/deletion", null,
                Void.class, id).status(), status -> status);
    }

    @Override
    public InvitePageData invitePage() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/invite", InvitePageData.class, me);
    }

    @Override
    public ApiClient.Result<InvitePageData> regenerateInvite() {
        UUID me = me();
        if (me == null) return new ApiClient.Result<>(HttpStatus.UNAUTHORIZED.value(), null);
        return client.call(HttpMethod.POST, "/api/internal/users/{userId}/invite/regenerate", null, InvitePageData.class, me);
    }

    @Override
    public ApiKeysPageDto adminApiKeys(ApiKeyProvider provider) {
        return switch (provider) {
            case STEAM -> {
                SteamKeysPageData page = client.get("/api/internal/admin/steam-keys", SteamKeysPageData.class);
                yield page == null ? null : ApiKeysPageDto.of(page);
            }
            case DTDD -> {
                DtddKeysPageData page = client.get("/api/internal/admin/dtdd-keys", DtddKeysPageData.class);
                yield page == null ? null : ApiKeysPageDto.of(page);
            }
            case STEAMGRIDDB -> {
                SteamGridDbKeysPageData page = client.get("/api/internal/admin/steamgriddb-keys", SteamGridDbKeysPageData.class);
                yield page == null ? null : ApiKeysPageDto.of(page);
            }
            case ITAD -> {
                ItadKeysPageData page = client.get("/api/internal/admin/itad-keys", ItadKeysPageData.class);
                yield page == null ? null : ApiKeysPageDto.of(page);
            }
            case OPENCRITIC -> {
                OpenCriticKeysPageData page = client.get("/api/internal/admin/opencritic-keys", OpenCriticKeysPageData.class);
                yield page == null ? null : ApiKeysPageDto.of(page);
            }
            case RETROACHIEVEMENTS -> {
                RetroAchievementsKeysPageData page = client.get("/api/internal/admin/retroachievements-keys", RetroAchievementsKeysPageData.class);
                yield page == null ? null : ApiKeysPageDto.of(page);
            }
            case RIOT -> {
                RiotKeysPageData page = client.get("/api/internal/admin/riot-keys", RiotKeysPageData.class);
                yield page == null ? null : ApiKeysPageDto.of(page);
            }
            case FACEIT -> {
                FaceitKeysPageData page = client.get("/api/internal/admin/faceit-keys", FaceitKeysPageData.class);
                yield page == null ? null : ApiKeysPageDto.of(page);
            }
            case HYPIXEL -> {
                HypixelKeysPageData page = client.get("/api/internal/admin/hypixel-keys", HypixelKeysPageData.class);
                yield page == null ? null : ApiKeysPageDto.of(page);
            }
            case CLASHOFCLANS, CLASHROYALE, BRAWLSTARS -> {
                SupercellKeysPageData page = client.get("/api/internal/admin/supercell-keys/{game}/keys",
                        SupercellKeysPageData.class, supercellGame(provider));
                yield page == null ? null : ApiKeysPageDto.of(page);
            }
        };
    }

    @Override
    public int adminAddApiKey(ApiKeyProvider provider, String apiKey) {
        Map<String, String> body = Map.of("apiKey", apiKey);
        ApiClient.Result<Void> result = switch (provider) {
            case STEAM -> client.call(HttpMethod.POST, "/api/internal/admin/steam-keys", body, Void.class);
            case DTDD -> client.call(HttpMethod.POST, "/api/internal/admin/dtdd-keys", body, Void.class);
            case STEAMGRIDDB -> client.call(HttpMethod.POST, "/api/internal/admin/steamgriddb-keys", body, Void.class);
            case ITAD -> client.call(HttpMethod.POST, "/api/internal/admin/itad-keys", body, Void.class);
            case OPENCRITIC -> client.call(HttpMethod.POST, "/api/internal/admin/opencritic-keys", body, Void.class);
            case RETROACHIEVEMENTS -> client.call(HttpMethod.POST, "/api/internal/admin/retroachievements-keys", body, Void.class);
            case RIOT -> client.call(HttpMethod.POST, "/api/internal/admin/riot-keys", body, Void.class);
            case FACEIT -> client.call(HttpMethod.POST, "/api/internal/admin/faceit-keys", body, Void.class);
            case HYPIXEL -> client.call(HttpMethod.POST, "/api/internal/admin/hypixel-keys", body, Void.class);
            case CLASHOFCLANS, CLASHROYALE, BRAWLSTARS -> client.call(HttpMethod.POST,
                    "/api/internal/admin/supercell-keys/{game}/keys", body, Void.class, supercellGame(provider));
        };
        return result.status();
    }

    @Override
    public int adminDeleteApiKey(ApiKeyProvider provider, String keyId) {
        ApiClient.Result<Void> result = switch (provider) {
            case STEAM -> client.call(HttpMethod.DELETE, "/api/internal/admin/steam-keys/{keyId}", null, Void.class, keyId);
            case DTDD -> client.call(HttpMethod.DELETE, "/api/internal/admin/dtdd-keys/{keyId}", null, Void.class, keyId);
            case STEAMGRIDDB -> client.call(HttpMethod.DELETE, "/api/internal/admin/steamgriddb-keys/{keyId}", null, Void.class, keyId);
            case ITAD -> client.call(HttpMethod.DELETE, "/api/internal/admin/itad-keys/{keyId}", null, Void.class, keyId);
            case OPENCRITIC -> client.call(HttpMethod.DELETE, "/api/internal/admin/opencritic-keys/{keyId}", null, Void.class, keyId);
            case RETROACHIEVEMENTS -> client.call(HttpMethod.DELETE, "/api/internal/admin/retroachievements-keys/{keyId}", null, Void.class, keyId);
            case RIOT -> client.call(HttpMethod.DELETE, "/api/internal/admin/riot-keys/{keyId}", null, Void.class, keyId);
            case FACEIT -> client.call(HttpMethod.DELETE, "/api/internal/admin/faceit-keys/{keyId}", null, Void.class, keyId);
            case HYPIXEL -> client.call(HttpMethod.DELETE, "/api/internal/admin/hypixel-keys/{keyId}", null, Void.class, keyId);
            case CLASHOFCLANS, CLASHROYALE, BRAWLSTARS -> client.call(HttpMethod.DELETE,
                    "/api/internal/admin/supercell-keys/{game}/keys/{keyId}", null, Void.class, supercellGame(provider),
                    keyId);
        };
        return result.status();
    }

    @Override
    public int adminRefreshApiKeys(ApiKeyProvider provider) {
        ApiClient.Result<Void> result = switch (provider) {
            case STEAM -> client.call(HttpMethod.POST, "/api/internal/admin/steam-keys/refresh", null, Void.class);
            case DTDD -> client.call(HttpMethod.POST, "/api/internal/admin/dtdd-keys/refresh", null, Void.class);
            case STEAMGRIDDB -> client.call(HttpMethod.POST, "/api/internal/admin/steamgriddb-keys/refresh", null, Void.class);
            case ITAD -> client.call(HttpMethod.POST, "/api/internal/admin/itad-keys/refresh", null, Void.class);
            case OPENCRITIC -> client.call(HttpMethod.POST, "/api/internal/admin/opencritic-keys/refresh", null, Void.class);
            case RETROACHIEVEMENTS -> client.call(HttpMethod.POST, "/api/internal/admin/retroachievements-keys/refresh", null, Void.class);
            case RIOT -> client.call(HttpMethod.POST, "/api/internal/admin/riot-keys/refresh", null, Void.class);
            case FACEIT -> client.call(HttpMethod.POST, "/api/internal/admin/faceit-keys/refresh", null, Void.class);
            case HYPIXEL -> client.call(HttpMethod.POST, "/api/internal/admin/hypixel-keys/refresh", null, Void.class);
            case CLASHOFCLANS, CLASHROYALE, BRAWLSTARS -> client.call(HttpMethod.POST,
                    "/api/internal/admin/supercell-keys/{game}/keys/refresh", null, Void.class, supercellGame(provider));
        };
        return result.status();
    }

    /**
     * The catapult-api game segment of a Supercell key pool: {@code clash-of-clans} for
     * {@code supercell-keys/clash-of-clans/keys}.
     */
    static String supercellGame(ApiKeyProvider provider) {
        String path = provider.apiPath();
        return path.substring(path.indexOf('/') + 1, path.lastIndexOf('/'));
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.BungieCredentialsData adminBungieCredentials() {
        return client.get("/api/internal/admin/bungie-credentials",
                fr.enimaloc.catapult.common.dto.admin.BungieCredentialsData.class);
    }

    @Override
    public int adminSaveBungieCredentials(String clientId, String clientSecret, String apiKey) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/bungie-credentials",
                new fr.enimaloc.catapult.common.dto.admin.BungieCredentialsRequest(clientId, clientSecret, apiKey),
                Void.class).status();
    }

    @Override
    public int adminDeleteBungieCredentials() {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/bungie-credentials", null, Void.class).status();
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.OsuCredentialsData adminOsuCredentials() {
        return client.get("/api/internal/admin/osu-credentials",
                fr.enimaloc.catapult.common.dto.admin.OsuCredentialsData.class);
    }

    @Override
    public int adminSaveOsuCredentials(String clientId, String clientSecret) {
        return client.call(HttpMethod.PUT, "/api/internal/admin/osu-credentials",
                new fr.enimaloc.catapult.common.dto.admin.OsuCredentialsRequest(clientId, clientSecret),
                Void.class).status();
    }

    @Override
    public int adminDeleteOsuCredentials() {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/osu-credentials", null, Void.class).status();
    }

    @Override
    public List<BattleNetAccountDto> adminBattleNetAccounts() {
        // a 404 (Battle.net disabled in catapult-api) is null, like any failed read
        BattleNetAccountDto[] accounts = client.get("/api/internal/admin/battlenet-accounts", BattleNetAccountDto[].class);
        return accounts == null ? null : List.of(accounts);
    }

    @Override
    public int adminCreateBattleNetAccount(String email, String password) {
        return client.call(HttpMethod.POST, "/api/internal/admin/battlenet-accounts",
                Map.of("email", email, "password", password), Void.class).status();
    }

    @Override
    public int adminSubmitBattleNetCode(UUID id, String code) {
        return client.call(HttpMethod.POST, "/api/internal/admin/battlenet-accounts/{id}/code", Map.of("code", code), Void.class, id).status();
    }

    @Override
    public int adminReauthBattleNetAccount(UUID id) {
        return client.call(HttpMethod.POST, "/api/internal/admin/battlenet-accounts/{id}/reauth", null, Void.class, id).status();
    }

    @Override
    public int adminPatchBattleNetAccount(UUID id, Map<String, Object> patch) {
        return client.call(HttpMethod.PATCH, "/api/internal/admin/battlenet-accounts/{id}", patch, Void.class, id).status();
    }

    @Override
    public int adminDeleteBattleNetAccount(UUID id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/battlenet-accounts/{id}", null, Void.class, id).status();
    }

    @Override
    public List<BgsServiceDto> adminBgsMethods() {
        BgsServiceDto[] services = client.get("/api/internal/admin/battlenet-accounts/bgs-methods", BgsServiceDto[].class);
        return services == null ? null : List.of(services);
    }

    @Override
    public AdminCall<BgsCallResult> adminBgsCall(UUID id, BgsCallRequest request) {
        // catapult-api refuses with a problem: its detail is the admin's message
        ApiClient.Result<BgsCallResult> result = client.call(HttpMethod.POST,
                "/api/internal/admin/battlenet-accounts/{id}/bgs-call", request, BgsCallResult.class, id);
        return new AdminCall<>(result.status(), result.ok() ? result.body() : null,
                result.error() == null ? null : result.error().detail());
    }

    @Override
    public List<AnkamaAccountDto> adminAnkamaAccounts() {
        // a 404 (Ankama disabled in catapult-api) is null, like any failed read
        AnkamaAccountDto[] accounts = client.get("/api/internal/admin/ankama-accounts", AnkamaAccountDto[].class);
        return accounts == null ? null : List.of(accounts);
    }

    @Override
    public AdminCall<AnkamaLoginStartDto> adminStartAnkamaLogin(UUID accountId) {
        Map<String, Object> body = accountId == null ? Map.of() : Map.of("accountId", accountId.toString());
        return adminAnswer(client.call(HttpMethod.POST, "/api/internal/admin/ankama-accounts/login", body, JsonNode.class),
                AnkamaLoginStartDto.class);
    }

    @Override
    public AdminCall<AnkamaAccountDto> adminCompleteAnkamaLogin(UUID loginId, String redirectUrl) {
        // the URL holds a one-time code: it only travels in the body
        return adminAnswer(client.call(HttpMethod.POST, "/api/internal/admin/ankama-accounts/login/{loginId}/complete",
                Map.of("redirectUrl", redirectUrl), JsonNode.class, loginId), AnkamaAccountDto.class);
    }

    @Override
    public AdminCall<Void> adminSubmitAnkamaCode(UUID id, String code) {
        return adminAnswer(client.call(HttpMethod.POST, "/api/internal/admin/ankama-accounts/{id}/code",
                Map.of("code", code), JsonNode.class, id), Void.class);
    }

    @Override
    public int adminResendAnkamaCode(UUID id) {
        return client.call(HttpMethod.POST, "/api/internal/admin/ankama-accounts/{id}/code/resend", null, Void.class, id).status();
    }

    @Override
    public AdminCall<AnkamaAccountDto> adminPatchAnkamaAccount(UUID id, Map<String, Object> patch) {
        return adminAnswer(client.call(HttpMethod.PATCH, "/api/internal/admin/ankama-accounts/{id}", patch, JsonNode.class, id),
                AnkamaAccountDto.class);
    }

    @Override
    public int adminDeleteAnkamaAccount(UUID id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/ankama-accounts/{id}", null, Void.class, id).status();
    }

    @Override
    public EpicAccountsDto adminEpicAccounts() {
        // a 404 (Epic disabled in catapult-api) is null, like any failed read
        return client.get("/api/internal/admin/epic-accounts", EpicAccountsDto.class);
    }

    @Override
    public AdminCall<EpicAccountDto> adminAddEpicAccount(String pasted, UUID accountId) {
        // what was pasted holds a one-time code: it only travels in the body
        Map<String, Object> body = accountId == null ? Map.of("code", pasted)
                : Map.of("code", pasted, "accountId", accountId.toString());
        return adminAnswer(client.call(HttpMethod.POST, "/api/internal/admin/epic-accounts", body, JsonNode.class),
                EpicAccountDto.class);
    }

    @Override
    public AdminCall<EpicAccountDto> adminPatchEpicAccount(UUID id, Map<String, Object> patch) {
        return adminAnswer(client.call(HttpMethod.PATCH, "/api/internal/admin/epic-accounts/{id}", patch, JsonNode.class, id),
                EpicAccountDto.class);
    }

    @Override
    public int adminDeleteEpicAccount(UUID id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/epic-accounts/{id}", null, Void.class, id).status();
    }

    /** An Ankama or Epic admin call's status, its body read as {@code type} on a 2xx, and the {@code error} text of a refusal. */
    private static <T> AdminCall<T> adminAnswer(ApiClient.Result<JsonNode> result, Class<T> type) {
        JsonNode node = result.body();
        if (!result.ok()) {
            JsonNode error = node == null ? null : node.get("error");
            return new AdminCall<>(result.status(), null, error != null && error.isString() ? error.stringValue() : null);
        }
        if (node == null || type == Void.class) return new AdminCall<>(result.status(), null, null);
        try {
            return new AdminCall<>(result.status(), SAVE_JSON.treeToValue(node, type), null);
        } catch (RuntimeException e) {
            // an answer that is no {@code type}: the status still counts
            return new AdminCall<>(result.status(), null, null);
        }
    }

    @Override
    public List<AccountDto> adminMinecraftAccounts() {
        // a 404 (Minecraft disabled in catapult-api) is null, like any failed read
        AccountDto[] accounts = client.get("/api/internal/admin/minecraft-accounts", AccountDto[].class);
        return accounts == null ? null : List.of(accounts);
    }

    @Override
    public int adminPatchMinecraftAccount(UUID id, Map<String, Object> patch) {
        return client.call(HttpMethod.PATCH, "/api/internal/admin/minecraft-accounts/{id}", patch, Void.class, id).status();
    }

    @Override
    public int adminDeleteMinecraftAccount(UUID id) {
        return client.call(HttpMethod.DELETE, "/api/internal/admin/minecraft-accounts/{id}", null, Void.class, id).status();
    }

    @Override
    public MinecraftDeviceCodeStart adminMinecraftDeviceCode() {
        // read as a map: the code on 200 (snake_case, Microsoft's own fields); a refusal is read as its problem
        @SuppressWarnings("rawtypes")
        ApiClient.Result<Map> result = client.call(HttpMethod.POST, "/api/internal/admin/minecraft-accounts/device-code", null, Map.class);
        Map<?, ?> body = result.body() == null ? Map.of() : result.body();
        if (result.status() == 200) {
            if (!(body.get("device_code") instanceof String deviceCode) || deviceCode.isBlank()) {
                return new MinecraftDeviceCodeStart(502, null, null);
            }
            return new MinecraftDeviceCodeStart(200, new MinecraftDeviceCodeDto(deviceCode, text(body.get("user_code")),
                    text(body.get("verification_uri")), body.get("interval") instanceof Number n ? n.intValue() : 0,
                    body.get("expires_in") instanceof Number n ? n.intValue() : 0), null);
        }
        return new MinecraftDeviceCodeStart(result.ok() ? 502 : result.status(), null, result.error());
    }

    private static String text(Object value) {
        return value instanceof String s ? s : null;
    }

    @Override
    public ApiClient.Result<Map<String, Object>> adminCreateMinecraftAccount(String deviceCode) {
        return mapResult(client.call(HttpMethod.POST, "/api/internal/admin/minecraft-accounts", Map.of("deviceCode", deviceCode), Map.class));
    }

    @Override
    public ApiClient.Result<Map<String, Object>> adminReauthMinecraftAccount(UUID id, String deviceCode) {
        return mapResult(client.call(HttpMethod.POST, "/api/internal/admin/minecraft-accounts/{id}/reauth", Map.of("deviceCode", deviceCode), Map.class, id));
    }

    @SuppressWarnings("unchecked")
    private static ApiClient.Result<Map<String, Object>> mapResult(@SuppressWarnings("rawtypes") ApiClient.Result<Map> result) {
        return new ApiClient.Result<>(result.status(), (Map<String, Object>) result.body());
    }

    @Override
    public List<TwDefinitionDto> adminTws() {
        return client.get("/api/internal/admin/tws", TWS);
    }

    @Override
    public TwDefinitionDto adminTw(String id) {
        return client.get("/api/internal/admin/tws/{id}", TwDefinitionDto.class, id);
    }

    @Override
    public int adminCreateTw(String id, String label, int sortOrder) {
        return client.call(HttpMethod.POST, "/api/internal/admin/tws", new AdminTwCreateBody(id, label, null, sortOrder), Void.class).status();
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.TwRebuildStatusDto adminTwRebuildStatus() {
        return client.get("/api/internal/admin/tws/rebuild/status", fr.enimaloc.catapult.common.dto.admin.TwRebuildStatusDto.class);
    }

    @Override
    public int adminCancelTwRebuild() {
        return client.call(HttpMethod.POST, "/api/internal/admin/tws/rebuild/cancel", null, Void.class).status();
    }

    @Override
    public int adminRebuildTws(TwRebuild mode) {
        ApiClient.Result<Void> result = switch (mode) {
            case NON_OVERRIDDEN -> client.call(HttpMethod.POST, "/api/internal/admin/tws/rebuild", null, Void.class);
            case UNTOUCHED -> client.call(HttpMethod.POST, "/api/internal/admin/tws/rebuild/force", null, Void.class);
            case FORCE_PINNED -> client.call(HttpMethod.POST, "/api/internal/admin/tws/rebuild/force-pinned", null, Void.class);
        };
        return result.status();
    }

    @Override
    public List<String> adminTwKeywords(String id) {
        return client.get("/api/internal/admin/tws/{id}/steam-keywords", new ParameterizedTypeReference<List<String>>() {}, id);
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.admin.TwDtddTopicDto> adminTwDtddTopics(String id) {
        return client.get("/api/internal/admin/tws/{id}/dtdd-topics",
                new ParameterizedTypeReference<List<fr.enimaloc.catapult.common.dto.admin.TwDtddTopicDto>>() {}, id);
    }

    @Override
    public int adminSetTwDtddTopics(String id, Map<String, String> minByTopic) {
        Map<String, String> thresholds = new java.util.LinkedHashMap<>();
        minByTopic.forEach((topic, min) -> {
            if (min != null && !min.isBlank()) thresholds.put(topic, min);
        });
        return client.call(HttpMethod.PUT, "/api/internal/admin/tws/{id}/dtdd-topics",
                new fr.enimaloc.catapult.common.dto.admin.DtddTopicsBody(minByTopic.keySet(), thresholds), Void.class,
                id).status();
    }

    @Override
    public int adminAddTwKeyword(String id, String keyword) {
        return client.call(HttpMethod.POST, "/api/internal/admin/tws/{id}/steam-keywords", new SteamKeywordBody(keyword), Void.class, id).status();
    }

    @Override
    public int adminRemoveTwKeyword(String id, String keyword) {
        // free text: a URI variable, encoded as one segment
        return client.call(HttpMethod.DELETE, "/api/internal/admin/tws/{id}/steam-keywords/{keyword}", null, Void.class, id, keyword).status();
    }

    @Override
    public TwKeywordTestDto adminTestTwKeyword(String id, String appId, String draftKeyword) {
        var result = client.call(HttpMethod.POST, "/api/internal/admin/tws/{id}/steam-keywords/test",
                new SteamSignalTestBody(appId, draftKeyword), TwKeywordTestDto.class, id);
        return result.ok() ? result.body() : null;
    }

    @Override
    public fr.enimaloc.catapult.common.dto.HelpContent help(String cardId, java.util.Locale locale) {
        return client.getLocalized("/api/internal/help-cards/{cardId}", fr.enimaloc.catapult.common.dto.HelpContent.class, locale, cardId);
    }

    @Override
    public String steamConnectUrl() {
        UUID me = me();
        if (me == null) return null;
        SteamStartResponse start = client.get("/api/internal/users/{userId}/links/steam/start", SteamStartResponse.class, me);
        return start == null ? null : start.redirectUrl();
    }

    @Override
    public int steamDisconnect() {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.delete("/api/internal/users/{userId}/links/steam", me);
    }

    @Override
    public List<ChangelogSection> changelog() {
        ApiClient.Result<ChangelogSection[]> result = client.getAnonymous("/api/internal/changelog", ChangelogSection[].class);
        return result.ok() && result.body() != null ? List.of(result.body()) : null;
    }

    @Override
    public DegradedStatusDto degradedStatus() {
        ApiClient.Result<DegradedStatusDto> result = client.getAnonymous("/api/internal/status/degraded", DegradedStatusDto.class);
        return result.ok() ? result.body() : null;
    }

    @Override
    public fr.enimaloc.catapult.common.dto.emergency.EmergencyStatusDto emergencyStatus() {
        ApiClient.Result<fr.enimaloc.catapult.common.dto.emergency.EmergencyStatusDto> result = client.getAnonymous(
                "/api/internal/emergency/status", fr.enimaloc.catapult.common.dto.emergency.EmergencyStatusDto.class);
        return result.ok() ? result.body() : null;
    }

    @Override
    public fr.enimaloc.catapult.common.dto.emergency.ChannelEmergencyDto channelEmergency(String username) {
        return readChannel(username, id -> client.getResult("/api/internal/users/{userId}/emergency",
                fr.enimaloc.catapult.common.dto.emergency.ChannelEmergencyDto.class, id));
    }

    @Override
    public int resumeChannelEmergency(String username) {
        return onChannel(username, id -> client.postVoid("/api/internal/users/{userId}/emergency/resume", null, id),
                status -> status);
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.emergency.EmergencyStopDto> adminEmergencyStops(boolean active) {
        return client.get("/api/internal/admin/emergency/stops?active={active}", EMERGENCY_STOPS, active);
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.emergency.EmergencyReportDto> adminEmergencyReports(int page) {
        return client.get("/api/internal/admin/emergency/reports?page={page}", EMERGENCY_REPORTS, page);
    }

    @Override
    public int adminEmergencyStop(String provider) {
        return client.postVoid("/api/internal/admin/emergency/stops", java.util.Map.of("provider", provider));
    }

    @Override
    public int adminEmergencyResume(String provider) {
        return client.delete("/api/internal/admin/emergency/stops?provider={provider}", provider);
    }

    @Override
    @SuppressWarnings("rawtypes")
    public boolean apiAvailable() {
        ApiClient.Result<Map> health = client.getAnonymous("/api/internal/health", Map.class);
        return health.ok() && health.body() != null && "UP".equals(health.body().get("status"));
    }

    @Override
    public CustomBindingsStateDto customBindings(String username) {
        return readChannel(username, id -> client.getResult("/api/internal/users/{userId}/custom-bindings",
                CustomBindingsStateDto.class, id));
    }

    @Override
    public CustomBindingSave<CustomBindingDto> createCustomBinding(String username, CustomBindingRequest request) {
        return save(onChannel(username, id -> client.call(HttpMethod.POST, "/api/internal/users/{userId}/custom-bindings",
                request, JsonNode.class, id), status -> new ApiClient.Result<>(status, null)), CustomBindingDto.class);
    }

    @Override
    public CustomBindingSave<CustomBindingSaveResult> updateCustomBinding(String username, UUID id, CustomBindingRequest request) {
        return save(onChannel(username, userId -> client.call(HttpMethod.PUT,
                "/api/internal/users/{userId}/custom-bindings/{customBindingId}", request, JsonNode.class, userId, id),
                status -> new ApiClient.Result<>(status, null)), CustomBindingSaveResult.class);
    }

    @Override
    public CustomBindingSave<List<fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto>> saveCustomBindingSchedules(
            String username, UUID id, fr.enimaloc.catapult.common.dto.binding.CustomBindingSchedulesRequest schedules) {
        CustomBindingSave<JsonNode> saved = save(onChannel(username, userId -> client.call(HttpMethod.PUT,
                "/api/internal/users/{userId}/custom-bindings/{customBindingId}/schedules", schedules, JsonNode.class, userId, id),
                status -> new ApiClient.Result<>(status, null)), JsonNode.class);
        return new CustomBindingSave<>(saved.status(), saved.body() == null ? null
                : SAVE_JSON.treeToValue(saved.body(), SCHEDULES), saved.code(), saved.error());
    }

    /** The saved binding when catapult-api took it; else the code of its problem, and the problem itself. */
    private static <T> CustomBindingSave<T> save(ApiClient.Result<JsonNode> result, Class<T> type) {
        JsonNode body = result.body();
        if (result.ok()) {
            return body == null ? new CustomBindingSave<>(502, null, null)
                    : new CustomBindingSave<>(result.status(), SAVE_JSON.treeToValue(body, type), null);
        }
        ApiError error = result.error();
        return new CustomBindingSave<>(result.status(), null, error == null ? null : error.code(), error);
    }

    /** A call {@link #onChannel} made without calling: the lookup's status. */
    private static ApiClient.Result<Void> refusedCall(int status) {
        return new ApiClient.Result<>(status, null);
    }

    @Override
    public int deleteCustomBinding(String username, UUID id) {
        return onChannel(username, userId -> client.delete("/api/internal/users/{userId}/custom-bindings/{customBindingId}",
                userId, id), status -> status);
    }

    @Override
    public ActivationOutcome activateCustomBinding(String username, UUID id) {
        // Its 409 problem tells a missing Twitch link from a paused bot.
        ApiClient.Result<Void> result = onChannel(username, userId -> client.call(HttpMethod.POST,
                "/api/internal/users/{userId}/custom-bindings/{customBindingId}/activate", null, Void.class, userId, id),
                status -> new ApiClient.Result<>(status, null));
        return ActivationOutcome.of(result.status(), result.error() == null ? null : result.error().code());
    }

    @Override
    public int deactivateCustomBinding(String username) {
        return onChannel(username, id -> client.postVoid("/api/internal/users/{userId}/custom-bindings/deactivate", null, id),
                status -> status);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto> gameEventRules(String username, UUID bindingId) {
        return save(onChannel(username, userId -> client.call(HttpMethod.GET,
                "/api/internal/users/{userId}/bindings/{bindingId}/event-rules", null, JsonNode.class, userId, bindingId),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto.class);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto> addGameEventRule(String username, UUID bindingId, fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest request) {
        return save(onChannel(username, userId -> client.call(HttpMethod.POST,
                "/api/internal/users/{userId}/bindings/{bindingId}/event-rules", request, JsonNode.class, userId, bindingId),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto.class);
    }

    @Override
    public int deleteGameEventRule(String username, UUID bindingId, UUID ruleId) {
        return onChannel(username, userId -> client.delete(
                "/api/internal/users/{userId}/bindings/{bindingId}/event-rules/{ruleId}", userId, bindingId, ruleId),
                status -> status);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> gameEventRoutes(String username, UUID bindingId) {
        return save(onChannel(username, userId -> client.call(HttpMethod.GET,
                "/api/internal/users/{userId}/bindings/{bindingId}/event-routes", null, JsonNode.class, userId, bindingId),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.class);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> setGameEventRoute(String username, UUID bindingId, fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest request) {
        return save(onChannel(username, userId -> client.call(HttpMethod.PUT,
                "/api/internal/users/{userId}/bindings/{bindingId}/event-routes", request, JsonNode.class, userId, bindingId),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.class);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> resetGameEventRoute(String username, UUID bindingId, fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest request) {
        return save(onChannel(username, userId -> client.call(HttpMethod.POST,
                "/api/internal/users/{userId}/bindings/{bindingId}/event-routes/reset", request, JsonNode.class, userId, bindingId),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.class);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> defaultEventRoutes(String username) {
        return save(onChannel(username, userId -> client.call(HttpMethod.GET,
                "/api/internal/users/{userId}/event-routes/defaults", null, JsonNode.class, userId),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.class);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> setDefaultEventRoute(String username, fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest request) {
        return save(onChannel(username, userId -> client.call(HttpMethod.PUT,
                "/api/internal/users/{userId}/event-routes/defaults", request, JsonNode.class, userId),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.class);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> resetDefaultEventRoute(String username, fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest request) {
        return save(onChannel(username, userId -> client.call(HttpMethod.POST,
                "/api/internal/users/{userId}/event-routes/defaults/reset", request, JsonNode.class, userId),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.class);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.GsiSetupDto> gsiSetup(String username) {
        return save(onChannel(username, userId -> client.call(HttpMethod.GET,
                "/api/internal/users/{userId}/gsi", null, JsonNode.class, userId),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.gameevents.GsiSetupDto.class);
    }

    @Override
    public int regenerateGsiToken(String username) {
        return onChannel(username, userId -> client.postVoid("/api/internal/users/{userId}/gsi/token", null, userId),
                status -> status);
    }

    @Override
    public CustomBindingSave<String> gsiConfigFile(String username, String game) {
        ApiClient.Result<String> result = onChannel(username, userId -> client.call(HttpMethod.GET,
                "/api/internal/users/{userId}/gsi/{game}.cfg", null, String.class, userId, game),
                status -> new ApiClient.Result<>(status, null));
        return new CustomBindingSave<>(result.status(), result.body(),
                result.error() == null ? null : result.error().code());
    }

    @Override
    public fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto webhooks(String username) {
        return readChannel(username, id -> client.getResult("/api/internal/users/{userId}/webhooks",
                fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto.class, id));
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto> createWebhook(String username, fr.enimaloc.catapult.common.dto.webhook.WebhookRequest request) {
        // The answer carries the secret, shown once: ApiClient never logs a body, and nothing here keeps it.
        return save(onChannel(username, id -> client.call(HttpMethod.POST, "/api/internal/users/{userId}/webhooks",
                request, JsonNode.class, id), status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto.class);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.webhook.WebhookDto> updateWebhook(String username, UUID id, fr.enimaloc.catapult.common.dto.webhook.WebhookRequest request) {
        return save(onChannel(username, userId -> client.call(HttpMethod.PUT,
                "/api/internal/users/{userId}/webhooks/{webhookId}", request, JsonNode.class, userId, id),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.webhook.WebhookDto.class);
    }

    @Override
    public WebhookDeletion deleteWebhook(String username, UUID id) {
        ApiClient.Result<Void> result = onChannel(username, userId -> client.call(HttpMethod.DELETE,
                "/api/internal/users/{userId}/webhooks/{webhookId}", null, Void.class, userId, id),
                status -> new ApiClient.Result<>(status, null));
        fr.enimaloc.catapult.common.dto.webhook.WebhookUsageDto[] usages = result.error() == null ? null
                : result.error().property("usages", fr.enimaloc.catapult.common.dto.webhook.WebhookUsageDto[].class);
        return new WebhookDeletion(result.status(), usages == null ? null : List.of(usages));
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.webhook.WebhookSecretDto> regenerateWebhookSecret(String username, UUID id) {
        return save(onChannel(username, userId -> client.call(HttpMethod.POST,
                "/api/internal/users/{userId}/webhooks/{webhookId}/secret", null, JsonNode.class, userId, id),
                status -> new ApiClient.Result<>(status, null)), fr.enimaloc.catapult.common.dto.webhook.WebhookSecretDto.class);
    }

    @Override
    public int testWebhook(String username, UUID id, fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest request) {
        ApiClient.Result<Void> result = onChannel(username, userId -> client.call(HttpMethod.POST,
                "/api/internal/users/{userId}/webhooks/{webhookId}/test", request, Void.class, userId, id),
                status -> new ApiClient.Result<>(status, null));
        return result.status();
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto> webhookDeliveries(String username, UUID id) {
        fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto[] deliveries = readChannel(username, userId -> client.getResult(
                "/api/internal/users/{userId}/webhooks/{webhookId}/deliveries", fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto[].class,
                userId, id));
        return deliveries == null ? null : List.of(deliveries);
    }

    @Override
    public ApiTokenStatusDto apiTokenStatus() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/api-token", ApiTokenStatusDto.class, me);
    }

    @Override
    public ApiClient.Result<ApiTokenCreatedDto> regenerateApiToken() {
        UUID me = me();
        if (me == null) return new ApiClient.Result<>(HttpStatus.UNAUTHORIZED.value(), null);
        // The answer carries the new token, shown once: ApiClient never logs a body, and nothing here keeps it.
        ApiClient.Result<ApiTokenCreatedDto> result = client.call(HttpMethod.POST, "/api/internal/users/{userId}/api-token", null,
                ApiTokenCreatedDto.class, me);
        return result.ok() && result.body() != null ? result : new ApiClient.Result<>(result.ok() ? 502 : result.status(), null);
    }

    @Override
    public int revokeApiToken() {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.delete("/api/internal/users/{userId}/api-token", me);
    }

    @Override
    public ApiTokenStatusDto readApiTokenStatus() {
        UUID me = me();
        if (me == null) return null;
        return client.get("/api/internal/users/{userId}/api-token/read", ApiTokenStatusDto.class, me);
    }

    @Override
    public ApiClient.Result<ApiTokenCreatedDto> regenerateReadApiToken() {
        UUID me = me();
        if (me == null) return new ApiClient.Result<>(HttpStatus.UNAUTHORIZED.value(), null);
        // Same as the full token: the answer is never logged, and nothing here keeps it.
        ApiClient.Result<ApiTokenCreatedDto> result = client.call(HttpMethod.POST, "/api/internal/users/{userId}/api-token/read",
                null, ApiTokenCreatedDto.class, me);
        return result.ok() && result.body() != null ? result : new ApiClient.Result<>(result.ok() ? 502 : result.status(), null);
    }

    @Override
    public int revokeReadApiToken() {
        UUID me = me();
        if (me == null) return HttpStatus.UNAUTHORIZED.value();
        return client.delete("/api/internal/users/{userId}/api-token/read", me);
    }

    /**
     * {@code call} on the channel named {@code username}, given its account id (the {@code userId} of a channel's
     * routes): {@code refused} with the lookup's status, without calling, when catapult-api does not tell it (401 for
     * an unknown caller, 404 for an unknown channel, as the channel route would answer). A call that answers 404 drops
     * the id kept for {@code username}, which may have been deleted then re-created.
     */
    private <T> T onChannel(String username, Function<UUID, T> call, IntFunction<T> refused) {
        ChannelIds.Lookup lookup = channelIds.resolve(username);
        if (!lookup.found()) return refused.apply(lookup.status());
        T answer = call.apply(lookup.id());
        if (statusOf(answer) == HttpStatus.NOT_FOUND.value()) channelIds.forget(username);
        return answer;
    }

    /** A channel's read ({@link #onChannel}): its body, null when refused or empty. */
    private <T> T readChannel(String username, Function<UUID, ApiClient.Result<T>> read) {
        ApiClient.Result<T> result = onChannel(username, read, status -> new ApiClient.Result<>(status, null));
        return result.ok() ? result.body() : null;
    }

    /** The status a channel call answered: its {@code int}, or its {@link ApiClient.Result}'s; 0 for anything else. */
    private static int statusOf(Object answer) {
        if (answer instanceof Integer status) return status;
        if (answer instanceof ApiClient.Result<?> result) return result.status();
        return 0;
    }

    /**
     * The calling session's account id, the {@code userId} of a member's own routes (an impersonating admin's session
     * holds the target's JWT, so it is the target's); null without a session.
     */
    private static UUID me() {
        return ApiClient.currentSubject();
    }
}
