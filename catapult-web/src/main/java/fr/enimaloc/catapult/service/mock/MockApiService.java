package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsRefreshDto;
import fr.enimaloc.catapult.common.dto.DegradedEffectDto;
import fr.enimaloc.catapult.common.dto.DegradedStatusDto;
import fr.enimaloc.catapult.common.dto.InvitePageData;
import fr.enimaloc.catapult.common.dto.UserInfoResponse;
import fr.enimaloc.catapult.common.dto.TokenResponse;
import fr.enimaloc.catapult.common.dto.admin.BattleNetGameVariantDto;
import fr.enimaloc.catapult.common.dto.admin.BattleNetGameVariantRequest;
import fr.enimaloc.catapult.common.dto.admin.BgsCallRequest;
import fr.enimaloc.catapult.common.dto.admin.BgsCallResult;
import fr.enimaloc.catapult.common.dto.admin.BgsMethodDto;
import fr.enimaloc.catapult.common.dto.admin.BgsPushDto;
import fr.enimaloc.catapult.common.dto.admin.BgsServiceDto;
import fr.enimaloc.catapult.common.dto.admin.MetaTagDto;
import fr.enimaloc.catapult.common.dto.admin.MetaTagRequest;
import fr.enimaloc.catapult.common.dto.admin.SocialLinkDto;
import fr.enimaloc.catapult.common.dto.admin.SocialLinkRequest;
import fr.enimaloc.catapult.common.dto.admin.AdminMembersPage;
import fr.enimaloc.catapult.common.dto.admin.AdminCclPage;
import fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody;
import fr.enimaloc.catapult.common.dto.admin.DtddProposalDto;
import fr.enimaloc.catapult.common.dto.admin.AdminPage;
import fr.enimaloc.catapult.common.dto.admin.DetectedGameDto;
import fr.enimaloc.catapult.common.dto.admin.GameMappingDto;
import fr.enimaloc.catapult.common.dto.admin.GameMappingRequest;
import fr.enimaloc.catapult.common.dto.admin.GameMappingResult;
import fr.enimaloc.catapult.common.dto.admin.IgdbGameOption;
import fr.enimaloc.catapult.common.dto.admin.TwitchCategoryDto;
import fr.enimaloc.catapult.common.dto.admin.AdminMemberDto;
import fr.enimaloc.catapult.common.dto.admin.AdminMemberSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.FlagKeyDto;
import fr.enimaloc.catapult.common.dto.admin.GroupSummaryDto;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentAssignmentsDto;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentOverrideRequest;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentRebalanceDto;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentRuleRequest;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentSettingsDto;
import fr.enimaloc.catapult.common.dto.experiment.ExperimentSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.ApiKeyProvider;
import fr.enimaloc.catapult.common.dto.admin.ApiKeysPageDto;
import fr.enimaloc.catapult.common.dto.admin.TwDefinitionDto;
import fr.enimaloc.catapult.common.dto.admin.TwKeywordTestDto;
import fr.enimaloc.catapult.common.dto.admin.TwRebuild;
import fr.enimaloc.catapult.common.dto.admin.AccountDto;
import fr.enimaloc.catapult.common.dto.admin.AnkamaAccountDto;
import fr.enimaloc.catapult.common.dto.admin.AnkamaLoginStartDto;
import fr.enimaloc.catapult.common.dto.admin.EpicAccountDto;
import fr.enimaloc.catapult.common.dto.admin.EpicAccountsDto;
import fr.enimaloc.catapult.common.dto.admin.BattleNetAccountDto;
import fr.enimaloc.catapult.common.dto.admin.WhitelistPageDto;
import fr.enimaloc.catapult.common.dto.admin.MemberTargetingDto;
import fr.enimaloc.catapult.common.dto.admin.AdminPage;
import fr.enimaloc.catapult.common.dto.notification.AdminNotificationDto;
import fr.enimaloc.catapult.common.dto.notification.BroadcastRequestDto;
import fr.enimaloc.catapult.common.dto.notification.NotificationChannel;
import fr.enimaloc.catapult.common.dto.notification.NotificationChannelsDto;
import fr.enimaloc.catapult.common.dto.notification.NotificationDto;
import fr.enimaloc.catapult.common.dto.notification.NotificationSnapshotDto;
import fr.enimaloc.catapult.common.dto.premium.PremiumOfferDto;
import fr.enimaloc.catapult.common.dto.premium.PremiumStatusDto;
import fr.enimaloc.catapult.common.dto.admin.CacheEntryDetailDto;
import fr.enimaloc.catapult.common.dto.admin.CacheEntryDto;
import fr.enimaloc.catapult.common.dto.admin.CacheSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.RepoSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.IanaRegistryDto;
import fr.enimaloc.catapult.common.dto.admin.WellKnownFileDetailDto;
import fr.enimaloc.catapult.common.dto.admin.WellKnownFileDto;
import fr.enimaloc.catapult.common.dto.admin.WellKnownFileRequest;
import fr.enimaloc.catapult.common.dto.admin.WellKnownLocation;
import fr.enimaloc.catapult.service.WellKnownContent;
import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelListResponse;
import fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto;
import fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelPageData;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingStatusDto;
import fr.enimaloc.catapult.common.dto.channel.GameDto;
import fr.enimaloc.catapult.common.dto.channel.SearchResponse;
import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
import fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.BattleNetLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.EpicLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.LinkStateResponse;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatDispatch;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatPayload;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatValidationError;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatSettingsResponse;
import fr.enimaloc.catapult.common.dto.debug.ClientExchangeBatch;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetConfig;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetAccessResponse;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatActionType;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEvents;
import fr.enimaloc.catapult.common.template.PathProblem;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.common.twitchat.TwitchatCatalog;
import fr.enimaloc.catapult.common.twitchat.TwitchatPayloadRenderer;
import fr.enimaloc.catapult.common.twitchat.TwitchatPayloadValidator;
import fr.enimaloc.catapult.event.BotStateChangedEvent;
import fr.enimaloc.catapult.event.binding.BindingDeletedEvent;
import fr.enimaloc.catapult.event.binding.BindingIgnoredStateEvent;
import fr.enimaloc.catapult.event.binding.BindingTitleEvent;
import fr.enimaloc.catapult.event.binding.BindingUpdatedEvent;
import fr.enimaloc.catapult.event.binding.CclStateEvent;
import fr.enimaloc.catapult.event.binding.GameChangedEvent;
import fr.enimaloc.catapult.event.ankama.AnkamaLinkEvent;
import fr.enimaloc.catapult.event.battlenet.BattleNetLinkEvent;
import fr.enimaloc.catapult.event.epic.EpicLinkEvent;
import fr.enimaloc.catapult.event.blizzard.BlizzardAccountChangedEvent;
import fr.enimaloc.catapult.event.bungie.BungieAccountChangedEvent;
import fr.enimaloc.catapult.event.chess.ChessAccountChangedEvent;
import fr.enimaloc.catapult.event.osu.OsuAccountChangedEvent;
import fr.enimaloc.catapult.event.retroachievements.RetroAchievementsAccountChangedEvent;
import fr.enimaloc.catapult.event.speedrun.SpeedrunAccountChangedEvent;
import fr.enimaloc.catapult.event.minecraft.MinecraftDisconnectedEvent;
import fr.enimaloc.catapult.event.minecraft.MinecraftEnrollEvent;
import fr.enimaloc.catapult.event.minecraft.MinecraftSyncEvent;
import fr.enimaloc.catapult.event.steam.SteamTokenDeletedEvent;
import fr.enimaloc.catapult.event.steam.SteamConnectionStateEvent;
import fr.enimaloc.catapult.event.ChannelConnectionChangedEvent;
import fr.enimaloc.catapult.controller.ChannelState;
import fr.enimaloc.catapult.event.ChannelSettingsUpdatedEvent;
import fr.enimaloc.catapult.event.DtddMappingChangedEvent;
import fr.enimaloc.catapult.dto.changelog.ChangelogSection;
import fr.enimaloc.catapult.event.steam.SteamTokenSavedEvent;
import fr.enimaloc.catapult.event.steam.SteamTokenSharedStateEvent;
import fr.enimaloc.catapult.event.tw.TwEnabledStateEvent;
import fr.enimaloc.catapult.event.tw.TwResetEvent;
import fr.enimaloc.catapult.event.tw.TwUpdatedEvent;
import fr.enimaloc.catapult.common.dto.account.ApiTokenCreatedDto;
import fr.enimaloc.catapult.common.dto.account.ApiTokenStatusDto;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingDto;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingSaveResult;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingSchedulesRequest;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingsStateDto;
import fr.enimaloc.catapult.event.binding.CustomBindingChangedEvent;
import fr.enimaloc.catapult.event.binding.CustomBindingsUpdatedEvent;
import fr.enimaloc.catapult.service.ActivationOutcome;
import fr.enimaloc.catapult.service.CustomBindingSave;
import fr.enimaloc.catapult.service.WebhookDeletion;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.http.ApiClient;
import fr.enimaloc.catapult.twitchat.TwitchatDispatchHub;
import fr.enimaloc.catapult.service.http.ApiError;
import fr.enimaloc.catapult.service.http.ApiErrorText;
import fr.enimaloc.catapult.service.http.TwitchatErrors;
import fr.enimaloc.catapult.common.error.ErrorCode;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
@Profile("mock")
public class MockApiService implements ApiService {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** What catapult-api answers an action that went through. */
    private static final int NO_CONTENT = 204;
    private static final int BAD_REQUEST = 400;

    /** {@code catapult.mock.degraded=true} shows the degraded banner. */
    @Value("${catapult.mock.degraded:false}")
    private boolean degraded;

    private final ApplicationEventPublisher eventPublisher;
    private final TwitchatDispatchHub twitchatHub;
    private final ApiErrorText errorText;
    private final TwitchatPayloadValidator twitchatValidator = new TwitchatPayloadValidator(TwitchatCatalog.load());

    /**
     * One {@link MockData} per mock connection, keyed by a random token minted in
     * {@link #exchangeCode} — the same token {@link fr.enimaloc.catapult.controller.AuthController}
     * stores under {@link ApiClient#SESSION_JWT_KEY}, so each browser session gets its own
     * isolated mock state instead of every tab sharing one global instance.
     */
    private final Map<String, MockData> data = new ConcurrentHashMap<>();
    private final MockWellKnownStore wellKnown = new MockWellKnownStore();
    /** The free tier's custom binding limit, as catapult-api's default. */
    private static final int MOCK_FREE_BINDING_LIMIT = MockCustomBindings.FREE_LIMIT;
    /** Application-wide too: every page shows them, logged in or not. */
    private final MockMetaTagStore metaTags = new MockMetaTagStore();
    private final MockSocialLinkStore socialLinks = new MockSocialLinkStore();
    /** Application-wide, like the well-known files: a notification sent in one session reaches the others. */
    private MockNotificationStore notifications;
    private final MockDtddProposalsStore dtddProposals = new MockDtddProposalsStore();
    /** Application-wide: the game mappings an admin edits are the same for every mock session. */
    private final MockGameMappingsStore gameMappings = new MockGameMappingsStore();
    private final MockBattleNetGameVariantsStore battleNetGameVariants = new MockBattleNetGameVariantsStore();
    private final MockDtddCachesStore dtddCaches = new MockDtddCachesStore();
    private final MockEmergencyStore emergency = new MockEmergencyStore(Clock.systemUTC());
    private final MockRateLimitsStore rateLimits = new MockRateLimitsStore(Clock.systemUTC());
    /** Application-wide: the groups an admin creates are the same for every mock session. */
    private final MockGroupsStore groups = new MockGroupsStore();
    /** Application-wide: the experiments an admin edits are the same for every mock session. */
    private final MockExperimentsStore experiments = new MockExperimentsStore();
    /** Application-wide: the whitelist and its invitations are the same for every mock session. */
    private final MockWhitelistStore whitelist = new MockWhitelistStore();
    /** Application-wide: the shared Steam and DTDD keys are the same for every mock session. */
    private final MockKeysStore apiKeys = new MockKeysStore();
    /** Application-wide: the trigger warning definitions are the same for every mock session. */
    private final MockTwStore tws = new MockTwStore();
    /** Application-wide: the Minecraft service accounts are the same for every mock session. */
    private final MockMinecraftAccountsStore minecraftAccounts = new MockMinecraftAccountsStore();
    private final MockBattleNetAccountsStore battleNetAccounts = new MockBattleNetAccountsStore();
    private final MockAnkamaAccountsStore ankamaAccounts = new MockAnkamaAccountsStore();
    private final MockEpicAccountsStore epicAccounts = new MockEpicAccountsStore();
    /** Application-wide, as catapult-api's: every mock account that logged in is a member any admin session lists. */
    private final MockMembers members = new MockMembers();
    /** Application-wide too: a member's custom flags are the same for every mock session. */
    private final MockTargetingStore targeting = new MockTargetingStore();
    /** By account, the channels each one also receives notifications through. */
    private final Map<UUID, Set<NotificationChannel>> notificationChannels = new ConcurrentHashMap<>();
    /** By account, as catapult-api's seen_feature: the new features each one has opened. */
    private final Map<UUID, Set<String>> seenFeatures = new ConcurrentHashMap<>();

    /**
     * Every member (the whole list, not a page), the calling session's own account first; that account (and the channels it
     * moderates) is registered here too, for a session rebuilt by {@link #currentData} or given
     * a moderated channel by the mock admin page. Null without a session, as catapult-api's 401.
     */
    private AdminMembersPage memberPage() {
        MockData current = currentData();
        if (current == null) return null;
        members.register(current);
        return members.page(current.getChannelDto().id());
    }

    /** The mock member {@code id}'s login; null when there is no such member or no session. */
    private String mockMemberLogin(UUID id) {
        AdminMembersPage page = memberPage();
        if (page == null) return null;
        return page.members().stream().filter(m -> id.equals(m.id()))
                .map(m -> m.twitchUsername()).findFirst().orElse(null);
    }

    private synchronized MockNotificationStore notifications() {
        if (notifications == null) notifications = new MockNotificationStore(eventPublisher, Clock.systemUTC(), this::mockMemberLogin);
        return notifications;
    }

    /**
     * Resolves the calling session's data the same way {@link ApiClient} resolves its JWT.
     * The token is minted in {@link #exchangeCode} (JWT-shaped, unsigned), not a mock config, so it can't be
     * fed to {@link MockData#fromJwt} — if the entry is missing (e.g. the server restarted and
     * lost its in-memory state while the browser session cookie survived), data is regenerated
     * deterministically from the token via {@link MockData#randomFrom} so it stays the same
     * across repeated requests instead of reshuffling every time it's rebuilt.
     */
    private MockData currentData() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) return null;
        HttpSession session = attrs.getRequest().getSession(false);
        String token = session != null ? (String) session.getAttribute(ApiClient.SESSION_JWT_KEY) : null;
        if (token != null && !data.containsKey(token)) data.put(token, MockData.randomFrom(token));
        return token != null ? data.get(token) : null;
    }

    /**
     * The Guest Star consent given (catapult-api's twitch-guest-star login, without leaving): the settings follow.
     * The member's username, null without a session.
     */
    public String guestStarConnect() {
        MockData current = currentData();
        if (current == null) return null;
        current.setGuestStarsState("READY");
        String username = current.getChannelDto().twitchUsername();
        publishSettings(username);
        return username;
    }

    /** Exposes the calling session's live instance for {@link fr.enimaloc.catapult.controller.mock.MockAdminController} to read and mutate. */
    public MockData getData() {
        return currentData();
    }

    @Override
    public TokenResponse exchangeCode(String code) {
        log.trace("exchangeCode({})", code);
        // A full JSON config from the mock login form still gets honored, so scenarios stay
        // reproducible; anything else (the digit quick-launch links) gets fresh random data
        // instead of always reusing the same fixed preset.
        MockData mockData = code != null && code.startsWith("{") ? MockData.fromJwt(code) : MockData.random();
        return new TokenResponse(mint(mockData, List.of("ROLE_USER")));
    }

    /**
     * A token for {@code session}'s member, keyed to it: shaped as a JWT (unsigned, its claims as
     * catapult-api's, a random signature keeping each login distinct) so that ApiClient reads its
     * login. Whether the member is an admin stays the session's (the mock admin page changes it).
     */
    private String mint(MockData session, List<String> roles) {
        var channel = session.getChannelDto();
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", channel.id().toString());
        claims.put("twitchId", channel.twitchId());
        claims.put("username", channel.twitchUsername());
        claims.put("roles", roles);
        Base64.Encoder base64 = Base64.getUrlEncoder().withoutPadding();
        String token = base64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + base64.encodeToString(JSON.writeValueAsBytes(claims)) + "." + UUID.randomUUID();
        data.put(token, session);
        members.register(session);
        return token;
    }

    /**
     * As catapult-api: a token for an active member other than the admin (404 unknown, 403 for the
     * admin themself, an inactive or a system account; 401 without a session), keyed to the member's
     * own mock session.
     */
    @Override
    public ApiClient.Result<String> adminImpersonate(String username) {
        log.trace("adminImpersonate({})", username);
        MockData current = currentData();
        if (current == null) return new ApiClient.Result<>(401, null);
        UUID self = current.getChannelDto().id();
        AdminMemberDto target = memberPage().members().stream()
                .filter(m -> username != null && username.equals(m.twitchUsername())).findFirst().orElse(null);
        if (target == null) return new ApiClient.Result<>(404, null);
        if (target.twitchId() == null || target.systemAccount() || target.id().equals(self) || !target.isActive()) {
            return new ApiClient.Result<>(403, null);
        }
        return new ApiClient.Result<>(200, mint(MockData.impersonating(target), List.of("ROLE_USER", "ROLE_PREVIOUS_ADMINISTRATOR")));
    }

    @Override
    public ChannelListResponse channelList() {
        log.trace("channelList()");
        return currentData().getChannelList();
    }

    @Override
    public ChannelPageData channelPage(String username, int page, String status, String source) {
        log.trace("channelPage({}, {}, {}, {})", username, page, status, source);
        MockData current = currentData();
        return current != null ? current.getPage(username, status, source) : null; // a visitor: catapult-api's 401
    }

    @Override
    public int toggleBot(String username) {
        log.trace("toggleBot({})", username);
        MockData data = currentData();
        data.setBotEnabled(!data.isBotEnabled());
        eventPublisher.publishEvent(new BotStateChangedEvent(username, data.isBotEnabled()));
        dispatchTwitchatEvent(data.isBotEnabled() ? "BOT_ENABLED" : "BOT_DISABLED", Map.of());
        return NO_CONTENT;
    }

    @Override
    public int recheckGame(String username) {
        log.trace("recheckGame({})", username);
        // Nothing to detect in mock mode: the dashboards are told the game the mock has, as catapult-api would.
        GameDto game = currentData().getGameDto();
        eventPublisher.publishEvent(game == null ? new GameChangedEvent(username, null, null, null)
                : new GameChangedEvent(username, game.bindingId(), game.sourceType(), game.sourceName()));
        return NO_CONTENT;
    }

    @Override
    public int cclToggle(String username, String bindingId, boolean enabled) {
        log.trace("cclToggle({}, {}, {})", username, bindingId, enabled);
        currentData().setBindingCclEnabled(bindingId, enabled);
        eventPublisher.publishEvent(new CclStateEvent(username, bindingId, enabled));
        return NO_CONTENT;
    }

    @Override
    public int steamPrivateAck(String username, String bindingId) {
        log.trace("steamPrivateAck({}, {})", username, bindingId);
        currentData().setBindingSteamPrivateDone(bindingId);
        return 204;
    }

    @Override
    public int ignoredToggle(String username, String bindingId, boolean ignored) {
        log.trace("ignoredToggle({}, {}, {})", username, bindingId, ignored);
        currentData().setBindingIgnored(bindingId, ignored);
        eventPublisher.publishEvent(new BindingIgnoredStateEvent(username, bindingId, ignored));
        return NO_CONTENT;
    }

    /** Checked like catapult-api ({@link #titleRefusal}), blank for the channel-wide title. */
    @Override
    public ApiClient.Result<Void> bindingTitle(String username, String bindingId, String title) {
        log.trace("bindingTitle({}, {}, {})", username, bindingId, title);
        String cleaned = title == null || title.isBlank() ? null : title.strip();
        ApiClient.Result<Void> refused = titleRefusal(cleaned);
        if (refused != null) return refused;
        currentData().setBindingTitle(bindingId, cleaned);
        eventPublisher.publishEvent(new BindingTitleEvent(username, bindingId, cleaned == null ? "" : cleaned));
        return new ApiClient.Result<>(NO_CONTENT, null);
    }

    /**
     * catapult-api's refusal of a title or template ({@code null}: none to check): 400 when too long
     * ({@link #validTitle}), its problems when its language is refused ({@link MockTemplates#title}); null when taken.
     */
    private static ApiClient.Result<Void> titleRefusal(String title) {
        if (!validTitle(title)) return new ApiClient.Result<>(BAD_REQUEST, null);
        ApiError refused = MockTemplates.title(title);
        return refused == null ? null : new ApiClient.Result<>(BAD_REQUEST, null, refused);
    }

    @Override
    public int deleteBinding(String username, String bindingId) {
        log.trace("deleteBinding({}, {})", username, bindingId);
        currentData().deleteBinding(bindingId);
        eventPublisher.publishEvent(new BindingDeletedEvent(username, bindingId));
        return NO_CONTENT;
    }

    @Override
    public Object searchGames(String username, String q) {
        log.trace("searchGames({}, {})", username, q);
        return MockPresets.CATEGORIES.stream()
                .filter(dto -> dto.name().toLowerCase().contains(q.toLowerCase()))
                .map(dto -> Map.of("id", dto.id(), "name", dto.name()))
                .limit(10)
                .toList();
    }

    @Override
    public int updateBinding(String username, String bindingId, String twitchGameId, String twitchGameName, Set<String> ccls) {
        log.trace("updateBinding({}, {}, {}, {}, {})", username, bindingId, twitchGameId, twitchGameName, ccls);
        currentData().updateBindingGame(bindingId, twitchGameId, twitchGameName, ccls);
        eventPublisher.publishEvent(new BindingUpdatedEvent(username, bindingId, twitchGameId, twitchGameName, ccls));
        return NO_CONTENT;
    }

    @Override
    public int saveTws(String bindingId, Set<String> tws) {
        log.trace("saveTws({}, {})", bindingId, tws);
        MockData data = currentData();
        data.setBindingTws(bindingId, tws);
        eventPublisher.publishEvent(new TwUpdatedEvent(data.getChannelDto().twitchUsername(), bindingId, tws));
        return NO_CONTENT;
    }

    /**
     * The mock's TWs explained: each one the binding has detected by a sample source (the first by Steam and a DTDD
     * topic over its threshold), and jump scares kept off by a DTDD topic under its own.
     */
    @Override
    public fr.enimaloc.catapult.common.dto.channel.TwDetailsDto twDetails(String bindingId) {
        log.trace("twDetails({})", bindingId);
        BindingDto binding = currentData().bindingById(bindingId);
        if (binding == null) return null;
        Map<String, String> labels = new HashMap<>();
        MockPresets.AVAILABLE_TWS.forEach(t -> labels.put(t.id(), t.label()));
        List<fr.enimaloc.catapult.common.dto.channel.TwDetailsDto.Tw> tws = new ArrayList<>();
        for (String id : binding.tws()) {
            String label = labels.getOrDefault(id, id);
            List<fr.enimaloc.catapult.common.dto.channel.TwDetailsDto.Source> sources = tws.isEmpty()
                    ? List.of(new fr.enimaloc.catapult.common.dto.channel.TwDetailsDto.Source(id, label, "STEAM_CONTENT", "2", null),
                            new fr.enimaloc.catapult.common.dto.channel.TwDetailsDto.Source(id, label, "DTDD_TOPIC",
                                    "there's blood/gore", new fr.enimaloc.catapult.common.dto.channel.TwDetailsDto.Severity(
                                            "VOTES", "Depicted", "Excessive", 12, 83)))
                    : List.of(new fr.enimaloc.catapult.common.dto.channel.TwDetailsDto.Source(id, label, "STEAM_KEYWORD", id, null));
            tws.add(new fr.enimaloc.catapult.common.dto.channel.TwDetailsDto.Tw(id, label, true,
                    binding.twOverride() ? "STREAMER" : "DETECTED", binding.twOverride() ? List.of() : sources));
        }
        return new fr.enimaloc.catapult.common.dto.channel.TwDetailsDto(binding.twOverride(), tws, List.of(
                new fr.enimaloc.catapult.common.dto.channel.TwDetailsDto.Source("jumpscares",
                        labels.getOrDefault("jumpscares", "Jump scares"), "DTDD_TOPIC", "there are jump scares",
                        new fr.enimaloc.catapult.common.dto.channel.TwDetailsDto.Severity("BELOW_VOTES", "Startling", "Mild",
                                9, 22))));
    }

    @Override
    public int resetTws(String bindingId) {
        log.trace("resetTws({})", bindingId);
        MockData data = currentData();
        data.resetBindingTws(bindingId);
        eventPublisher.publishEvent(new TwResetEvent(data.getChannelDto().twitchUsername(), bindingId, Set.of()));
        return NO_CONTENT;
    }

    @Override
    public int resetBinding(String bindingId) {
        log.trace("resetBinding({})", bindingId);
        MockData data = currentData();
        data.resetBinding(bindingId);
        eventPublisher.publishEvent(new TwResetEvent(data.getChannelDto().twitchUsername(), bindingId, Set.of()));
        return NO_CONTENT;
    }

    @Override
    public int toggleTwEnabled(String bindingId, boolean enabled) {
        log.trace("toggleTwEnabled({}, {})", bindingId, enabled);
        MockData data = currentData();
        data.setBindingTwEnabled(bindingId, enabled);
        eventPublisher.publishEvent(new TwEnabledStateEvent(data.getChannelDto().twitchUsername(), bindingId, enabled));
        return NO_CONTENT;
    }

    @Override
    public int saveSteamToken(String username, String token, boolean shared) {
        log.trace("saveSteamToken({}, {}, {})", username, token, shared);
        currentData().saveSteamToken(shared);
        eventPublisher.publishEvent(new SteamTokenSavedEvent(username, shared));
        return NO_CONTENT;
    }

    @Override
    public int steamTokenSharing(String username, boolean shared) {
        log.trace("steamTokenSharing({}, {})", username, shared);
        currentData().setSteamTokenShared(shared);
        eventPublisher.publishEvent(new SteamTokenSharedStateEvent(username, shared));
        return NO_CONTENT;
    }

    @Override
    public int deleteSteamToken(String username) {
        log.trace("deleteSteamToken({})", username);
        currentData().deleteSteamToken();
        eventPublisher.publishEvent(new SteamTokenDeletedEvent(username));
        return NO_CONTENT;
    }

    @Override
    public int refreshSteamProfileCache(String username) {
        log.trace("refreshSteamProfileCache({})", username);
        // no-op in mock mode
        return NO_CONTENT;
    }

    @Override
    public LinkStateResponse minecraftStatus(String username) {
        log.trace("minecraftStatus({})", username);
        return currentData().getMinecraftLink();
    }

    @Override
    public int minecraftEnroll(String username, String name) {
        log.trace("minecraftEnroll({}, {})", username, name);
        MockData data = currentData();
        data.minecraftEnroll(name);
        LinkStateResponse link = data.getMinecraftLink();
        eventPublisher.publishEvent(new MinecraftEnrollEvent(username, link.status(), link.minecraftName()));
        return NO_CONTENT;
    }

    @Override
    public int minecraftSync(String username) {
        log.trace("minecraftSync({})", username);
        MockData data = currentData();
        data.minecraftSync();
        LinkStateResponse link = data.getMinecraftLink();
        eventPublisher.publishEvent(new MinecraftSyncEvent(username, link.status(), link.minecraftName()));
        return NO_CONTENT;
    }

    @Override
    public int minecraftDisconnect(String username) {
        log.trace("minecraftDisconnect({})", username);
        currentData().minecraftDisconnect();
        eventPublisher.publishEvent(new MinecraftDisconnectedEvent(username));
        return NO_CONTENT;
    }

    @Override
    public BattleNetLinkStateResponse battleNetStatus(String username) {
        log.trace("battleNetStatus({})", username);
        return currentData().getBattleNetLink();
    }

    @Override
    public AnkamaLinkStateResponse ankamaStatus(String username) {
        log.trace("ankamaStatus({})", username);
        return currentData().getAnkamaLink();
    }

    @Override
    public ApiClient.Result<AnkamaLinkStateResponse> ankamaEnroll(String username, String nameTag) {
        log.trace("ankamaEnroll({}, {})", username, nameTag);
        MockData data = currentData();
        data.ankamaEnroll(nameTag.trim());
        AnkamaLinkStateResponse link = data.getAnkamaLink();
        eventPublisher.publishEvent(new AnkamaLinkEvent(username, link.status(), link.nameTag(), link.serviceAccountTag()));
        return new ApiClient.Result<>(200, link);
    }

    @Override
    public int ankamaResend(String username) {
        log.trace("ankamaResend({})", username);
        AnkamaLinkStateResponse link = currentData().getAnkamaLink();
        eventPublisher.publishEvent(new AnkamaLinkEvent(username, link.status(), link.nameTag(), link.serviceAccountTag()));
        return 200;
    }

    @Override
    public int ankamaDisconnect(String username) {
        log.trace("ankamaDisconnect({})", username);
        MockData data = currentData();
        data.ankamaDisconnect();
        eventPublisher.publishEvent(new AnkamaLinkEvent(username, data.getAnkamaLink().status(), null, null));
        return NO_CONTENT;
    }

    @Override
    public EpicLinkStateResponse epicStatus(String username) {
        log.trace("epicStatus({})", username);
        return currentData().getEpicLink();
    }

    // The key is never logged, in the mock either.
    @Override
    public int saveSpeedrunUsername(String username, String speedrunName) {
        log.trace("saveSpeedrunUsername({}, {})", username, speedrunName);
        return speedrunChanged(username, data -> data.saveSpeedrunUsername(speedrunName));
    }

    @Override
    public int deleteSpeedrunUsername(String username) {
        log.trace("deleteSpeedrunUsername({})", username);
        return speedrunChanged(username, MockData::deleteSpeedrunUsername);
    }

    @Override
    public int saveSpeedrunApiKey(String username, String apiKey) {
        log.trace("saveSpeedrunApiKey({})", username);
        return speedrunChanged(username, MockData::saveSpeedrunKey);
    }

    @Override
    public int deleteSpeedrunApiKey(String username) {
        log.trace("deleteSpeedrunApiKey({})", username);
        return speedrunChanged(username, MockData::deleteSpeedrunKey);
    }

    private int speedrunChanged(String username, java.util.function.Consumer<MockData> change) {
        MockData data = currentData();
        change.accept(data);
        eventPublisher.publishEvent(SpeedrunAccountChangedEvent.of(username, data.speedrunData()));
        return NO_CONTENT;
    }

    @Override
    public int saveRetroAchievementsUsername(String username, String raName) {
        log.trace("saveRetroAchievementsUsername({}, {})", username, raName);
        return retroAchievementsChanged(username, data -> data.saveRetroAchievementsUsername(raName));
    }

    @Override
    public int deleteRetroAchievementsUsername(String username) {
        log.trace("deleteRetroAchievementsUsername({})", username);
        return retroAchievementsChanged(username, MockData::deleteRetroAchievementsUsername);
    }

    @Override
    public int saveRetroAchievementsApiKey(String username, String apiKey) {
        log.trace("saveRetroAchievementsApiKey({})", username);
        return retroAchievementsChanged(username, MockData::saveRetroAchievementsKey);
    }

    @Override
    public int deleteRetroAchievementsApiKey(String username) {
        log.trace("deleteRetroAchievementsApiKey({})", username);
        return retroAchievementsChanged(username, MockData::deleteRetroAchievementsKey);
    }

    /** Like catapult-api: a Riot ID gameName#tagLine on a known platform; the game name "ghost" is unknown. */
    @Override
    public int saveRiotAccount(String username, String riotId, String platform) {
        log.trace("saveRiotAccount({}, {}, {})", username, riotId, platform);
        String id = riotId == null ? "" : riotId.strip();
        int hash = id.lastIndexOf('#');
        if (hash < 3 || hash > id.length() - 4 || hash < id.length() - 6
                || !fr.enimaloc.catapult.controller.IntegrationCards.RIOT_PLATFORMS.contains(platform)) {
            return BAD_REQUEST;
        }
        if (id.substring(0, hash).strip().equalsIgnoreCase("ghost")) {
            return BAD_REQUEST;
        }
        return riotChanged(username, data -> data.saveRiotAccount(id, platform));
    }

    @Override
    public int deleteRiotAccount(String username) {
        log.trace("deleteRiotAccount({})", username);
        return riotChanged(username, MockData::deleteRiotAccount);
    }

    private int riotChanged(String username, java.util.function.Consumer<MockData> change) {
        MockData data = currentData();
        change.accept(data);
        eventPublisher.publishEvent(fr.enimaloc.catapult.event.riot.RiotAccountChangedEvent.of(username,
                data.riotData()));
        return NO_CONTENT;
    }

    /** Like catapult-api: 2 to 32 letters, digits, dots, dashes or underscores; the nickname "ghost" is unknown. */
    @Override
    public int saveFaceitNickname(String username, String nickname) {
        log.trace("saveFaceitNickname({}, {})", username, nickname);
        String name = nickname == null ? "" : nickname.strip();
        if (!name.matches("[\\p{L}\\p{N}._-]{2,32}") || name.equalsIgnoreCase("ghost")) {
            return BAD_REQUEST;
        }
        return faceitChanged(username, data -> data.saveFaceitNickname(name));
    }

    @Override
    public int deleteFaceitNickname(String username) {
        log.trace("deleteFaceitNickname({})", username);
        return faceitChanged(username, MockData::deleteFaceitNickname);
    }

    private int faceitChanged(String username, java.util.function.Consumer<MockData> change) {
        MockData data = currentData();
        change.accept(data);
        eventPublisher.publishEvent(fr.enimaloc.catapult.event.faceit.FaceitAccountChangedEvent.of(username,
                data.faceitData()));
        return NO_CONTENT;
    }

    /** Like catapult-api: a Minecraft name or UUID; the name "ghost" is unknown, "stranger" never joined Hypixel. */
    @Override
    public int saveHypixelAccount(String username, String player) {
        log.trace("saveHypixelAccount({}, {})", username, player);
        String raw = player == null ? "" : player.strip();
        boolean uuid = raw.matches("[0-9a-fA-F]{32}|[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");
        if (!uuid && !raw.matches("[A-Za-z0-9_]{3,16}")) {
            return BAD_REQUEST;
        }
        if (raw.equalsIgnoreCase("ghost") || raw.equalsIgnoreCase("stranger")) {
            return BAD_REQUEST;
        }
        String id = uuid ? raw.replace("-", "").toLowerCase(java.util.Locale.ROOT)
                : java.util.UUID.nameUUIDFromBytes(raw.toLowerCase(java.util.Locale.ROOT)
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString().replace("-", "");
        return hypixelChanged(username, data -> data.saveHypixelAccount(uuid ? id : raw, id));
    }

    @Override
    public int deleteHypixelAccount(String username) {
        log.trace("deleteHypixelAccount({})", username);
        return hypixelChanged(username, MockData::deleteHypixelAccount);
    }

    /**
     * Like catapult-api: a known game and a tag of Supercell's characters ({@code #} optional, O read as 0); the tag
     * {@code #000} is no player's.
     */
    @Override
    public int saveSupercellAccount(String username, String game, String tag) {
        log.trace("saveSupercellAccount({}, {}, {})", username, game, tag);
        String body = tag == null ? "" : tag.replaceAll("\\s+", "").toUpperCase(java.util.Locale.ROOT).replace('O', '0');
        body = body.startsWith("#") ? body.substring(1) : body;
        if (!MockData.SUPERCELL_GAMES.contains(game) || !SUPERCELL_TAG.matcher(body).matches()
                || body.equals("000")) {
            return BAD_REQUEST;
        }
        String normalized = "#" + body;
        return supercellChanged(username, data -> data.saveSupercellAccount(game, normalized));
    }

    @Override
    public int deleteSupercellAccount(String username, String game) {
        log.trace("deleteSupercellAccount({}, {})", username, game);
        if (!MockData.SUPERCELL_GAMES.contains(game)) {
            return BAD_REQUEST;
        }
        return supercellChanged(username, data -> data.deleteSupercellAccount(game));
    }

    /** The characters of a Supercell tag, after its {@code #}. */
    private static final java.util.regex.Pattern SUPERCELL_TAG = java.util.regex.Pattern.compile("[0289PYLQGRJCUV]{3,12}");

    private int supercellChanged(String username, java.util.function.Consumer<MockData> change) {
        MockData data = currentData();
        change.accept(data);
        eventPublisher.publishEvent(fr.enimaloc.catapult.event.supercell.SupercellAccountChangedEvent.of(username,
                data.supercellData()));
        return NO_CONTENT;
    }

    private int hypixelChanged(String username, java.util.function.Consumer<MockData> change) {
        MockData data = currentData();
        change.accept(data);
        eventPublisher.publishEvent(fr.enimaloc.catapult.event.hypixel.HypixelAccountChangedEvent.of(username,
                data.hypixelData()));
        return NO_CONTENT;
    }

    private int retroAchievementsChanged(String username, java.util.function.Consumer<MockData> change) {
        MockData data = currentData();
        change.accept(data);
        eventPublisher.publishEvent(RetroAchievementsAccountChangedEvent.of(username, data.retroAchievementsData()));
        return NO_CONTENT;
    }

    @Override
    public int saveBlizzardRegion(String username, String region) {
        log.trace("saveBlizzardRegion({}, {})", username, region);
        if (!MockData.BLIZZARD_REGIONS.contains(region)) {
            return BAD_REQUEST;
        }
        return blizzardChanged(username, data -> data.saveBlizzardRegion(region));
    }

    @Override
    public int saveBlizzardWowMain(String username, String region, long characterId) {
        log.trace("saveBlizzardWowMain({}, {}, {})", username, region, characterId);
        MockData data = currentData();
        if (!data.saveBlizzardWowMain(region + ":" + characterId)) {
            return BAD_REQUEST;
        }
        eventPublisher.publishEvent(BlizzardAccountChangedEvent.of(username, data.blizzardStatsData()));
        return NO_CONTENT;
    }

    @Override
    public int deleteBlizzardWowCharacters(String username) {
        log.trace("deleteBlizzardWowCharacters({})", username);
        return blizzardChanged(username, MockData::deleteBlizzardWowCharacters);
    }

    @Override
    public int deleteBungieLink(String username) {
        log.trace("deleteBungieLink({})", username);
        MockData data = currentData();
        data.unlinkBungie();
        eventPublisher.publishEvent(BungieAccountChangedEvent.of(username, data.bungieData()));
        return NO_CONTENT;
    }

    @Override
    public int saveChessUsername(String username, String site, String name) {
        log.trace("saveChessUsername({}, {}, {})", username, site, name);
        // "gone" stands for a name the site does not know
        if (name == null || name.isBlank() || "gone".equalsIgnoreCase(name.strip())) {
            return BAD_REQUEST;
        }
        return chessChanged(username, data -> data.saveChessUsername(site, name.strip()));
    }

    @Override
    public int deleteChessUsername(String username, String site) {
        log.trace("deleteChessUsername({}, {})", username, site);
        return chessChanged(username, data -> data.deleteChessUsername(site));
    }

    private int chessChanged(String username, java.util.function.Consumer<MockData> change) {
        MockData data = currentData();
        change.accept(data);
        eventPublisher.publishEvent(ChessAccountChangedEvent.of(username, data.chessData()));
        return NO_CONTENT;
    }

    @Override
    public int deleteOsuLink(String username) {
        log.trace("deleteOsuLink({})", username);
        MockData data = currentData();
        data.unlinkOsu();
        eventPublisher.publishEvent(OsuAccountChangedEvent.of(username, data.osuData()));
        return NO_CONTENT;
    }

    private int blizzardChanged(String username, java.util.function.Consumer<MockData> change) {
        MockData data = currentData();
        change.accept(data);
        eventPublisher.publishEvent(BlizzardAccountChangedEvent.of(username, data.blizzardStatsData()));
        return NO_CONTENT;
    }

    @Override
    public int epicResend(String username) {
        log.trace("epicResend({})", username);
        EpicLinkStateResponse link = currentData().getEpicLink();
        eventPublisher.publishEvent(new EpicLinkEvent(username, link.status(), link.displayName(),
                link.serviceAccountName()));
        return 200;
    }

    @Override
    public int epicDisconnect(String username) {
        log.trace("epicDisconnect({})", username);
        MockData data = currentData();
        data.epicDisconnect();
        eventPublisher.publishEvent(new EpicLinkEvent(username, data.getEpicLink().status(), null, null));
        return NO_CONTENT;
    }

    @Override
    public int battleNetDisconnect(String username) {
        log.trace("battleNetDisconnect({})", username);
        MockData data = currentData();
        data.battleNetDisconnect();
        BattleNetLinkStateResponse link = data.getBattleNetLink();
        eventPublisher.publishEvent(new BattleNetLinkEvent(username, link.status(), null, null));
        return NO_CONTENT;
    }

    @Override
    public int xboxDisconnect(String username) {
        log.trace("xboxDisconnect({})", username);
        currentData().xboxDisconnect();
        eventPublisher.publishEvent(new ChannelConnectionChangedEvent(username, "XBOX", false));
        return NO_CONTENT;
    }

    /**
     * Links the member's Xbox account, standing in for Microsoft's login (MockAuthController); null
     * without a session, else the member's channel login.
     */
    public String xboxConnect() {
        log.trace("xboxConnect()");
        MockData current = currentData();
        if (current == null) return null;
        current.xboxConnect();
        String username = current.getChannelDto().twitchUsername();
        eventPublisher.publishEvent(new ChannelConnectionChangedEvent(username, "XBOX", true));
        return username;
    }

    @Override
    public TwitchatWidgetConfig obsConnection() {
        log.trace("obsConnection()");
        MockData current = currentData();
        return current == null ? null : current.obsConnection();
    }

    @Override
    public TwitchatWidgetConfig widgetObsConfig(UUID token) {
        log.trace("widgetObsConfig({})", token);
        // Like catapult-api's /api/twitchat/widget/{token}: the owner's connection, on their branch.
        return widgetOwner(token)
                .map(d -> {
                    TwitchatWidgetConfig connection = d.obsConnection();
                    return connection == null ? null : connection.withDebugCapture(inDebug(d.getChannelDto().id()));
                })
                .orElse(null);
    }

    @Override
    public ApiClient.Result<Void> postClientDebugExchanges(UUID userId, ClientExchangeBatch batch) {
        log.trace("postClientDebugExchanges({})", userId);
        // Nothing recorded for real: only catapult-api's answer
        if (userId == null) return new ApiClient.Result<>(401, null);
        return new ApiClient.Result<>(inDebug(userId) ? 204 : 409, null);
    }

    @Override
    public ApiClient.Result<Void> postWidgetClientDebugExchanges(UUID token, ClientExchangeBatch batch) {
        // The token is a credential: never logged
        log.trace("postWidgetClientDebugExchanges(***)");
        return widgetOwner(token)
                .filter(d -> d.obsConnection() != null)
                .map(d -> new ApiClient.Result<Void>(inDebug(d.getChannelDto().id()) ? 204 : 409, null))
                .orElseGet(() -> new ApiClient.Result<>(404, null));
    }

    private boolean inDebug(UUID member) {
        return members.debug().mine(member).active();
    }

    @Override
    public ApiClient.Result<TwitchatWidgetAccessResponse> widgetAccess(UUID token) {
        log.trace("widgetAccess({})", token);
        return widgetOwner(token)
                .map(d -> new ApiClient.Result<>(200, new TwitchatWidgetAccessResponse(d.getChannelDto().id().toString(), d.obsConnection() != null)))
                .orElseGet(() -> new ApiClient.Result<>(404, null));
    }

    /** The session whose widget link {@code token} is: an OBS browser source has no session of its own. */
    private Optional<MockData> widgetOwner(UUID token) {
        return data.values().stream().filter(d -> token.equals(d.getWidgetToken())).findFirst();
    }

    @Override
    public TwitchatSettingsResponse twitchatSettings(String username) {
        log.trace("twitchatSettings({})", username);
        return currentData().twitchatSettings();
    }

    @Override
    public ApiClient.Result<TwitchatSettingsResponse> regenerateTwitchatWidget(String username) {
        log.trace("regenerateTwitchatWidget({})", username);
        MockData current = currentData();
        current.regenerateWidgetToken();
        return new ApiClient.Result<>(200, current.twitchatSettings());
    }

    @Override
    public int saveObsSettings(String username, boolean enabled, String host, Integer port, String password) {
        log.trace("saveObsSettings({}, {}, {}, {})", username, enabled, host, port);
        currentData().saveObsSettings(enabled, host, port, password);
        return NO_CONTENT;
    }

    @Override
    public int saveTwitchatBranch(String username, String branch) {
        log.trace("saveTwitchatBranch({}, {})", username, branch);
        currentData().saveTwitchatBranch(branch);
        return NO_CONTENT;
    }

    @Override
    public int saveCclSettings(String username, boolean enabled, Set<String> blockedCcls) {
        log.trace("saveCclSettings({}, {}, {})", username, enabled, blockedCcls);
        currentData().saveCclSettings(enabled, blockedCcls);
        publishSettings(username);
        return NO_CONTENT;
    }

    @Override
    public int saveTwSettings(String username, boolean enabled, Set<String> blockedTws) {
        log.trace("saveTwSettings({}, {}, {})", username, enabled, blockedTws);
        currentData().saveTwSettings(enabled, blockedTws);
        publishSettings(username);
        return NO_CONTENT;
    }

    /** The settings cards' whole state, as ChannelEventRedisBridge relays catapult-api's settings.updated. */
    /** Tells the channel's pages its settings changed (the mock admin page changed them). */
    public void publishSettingsOf(String username) {
        publishSettings(username);
    }

    private void publishSettings(String username) {
        UserSettingsDto s = currentData().getUserSettings();
        eventPublisher.publishEvent(new ChannelSettingsUpdatedEvent(username, ChannelState.settings(s)));
    }

    @Override
    public UserSettingsDto channelSettings(String username) {
        log.trace("channelSettings({})", username);
        return currentData().getUserSettings();
    }

    @Override
    public BindingDto currentBinding(String username) {
        log.trace("currentBinding({})", username);
        MockData data = currentData();
        GameDto game = data == null ? null : data.getGameDto();
        return game == null || game.bindingId() == null ? null : data.bindingById(game.bindingId());
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.chatcommand.EnabledChatCommandDto> enabledChatCommands() {
        log.trace("enabledChatCommands()");
        return List.of(
                new fr.enimaloc.catapult.common.dto.chatcommand.EnabledChatCommandDto("!game", "VIEWERS", "game"),
                new fr.enimaloc.catapult.common.dto.chatcommand.EnabledChatCommandDto("!setgame", "MODERATOR", "setgame"),
                new fr.enimaloc.catapult.common.dto.chatcommand.EnabledChatCommandDto("!triggers", "SUBS", "triggers"),
                new fr.enimaloc.catapult.common.dto.chatcommand.EnabledChatCommandDto("!release", "VIEWERS", "release"));
    }

    @Override
    public ApiClient.Result<Void> saveNoGameSettings(String username, String twitchGameId, String twitchGameName,
                                                     Set<String> ccls, boolean applyOnStreamStart, boolean applyOnNoGame,
                                                     boolean applyOnStreamEnd, String title) {
        log.trace("saveNoGameSettings({}, {}, {}, {}, {}, {}, {}, {})", username, twitchGameId, twitchGameName,
                ccls, applyOnStreamStart, applyOnNoGame, applyOnStreamEnd, title);
        ApiClient.Result<Void> refused = titleRefusal(title == null ? null : title.strip());
        if (refused != null) return refused;
        currentData().saveNoGameSettings(twitchGameId, twitchGameName, ccls, applyOnStreamStart, applyOnNoGame, applyOnStreamEnd);
        if (title != null) currentData().saveNoGameTitle(title.isBlank() ? null : title.strip());
        publishSettings(username);
        return new ApiClient.Result<>(NO_CONTENT, null);
    }

    /** The game a title is previewed with in the mock. */
    static final String PREVIEW_GAME = "Hades II";

    /**
     * Only the game and category are replaced, by examples, and the Guest Star guests by the mock's: the mock has no
     * conditions to evaluate.
     */
    @Override
    public fr.enimaloc.catapult.common.dto.channel.TitlePreviewDto previewTitle(String username,
            fr.enimaloc.catapult.common.dto.channel.TitlePreviewRequest request) {
        log.trace("previewTitle({}, {})", username, request);
        String template = request.template() == null ? "" : request.template();
        MockData data = currentData();
        String title = data != null ? data.renderTitle(template)
                : template.replace("{{GAME}}", PREVIEW_GAME).replace("{{CATEGORY}}", PREVIEW_GAME).strip();
        return new fr.enimaloc.catapult.common.dto.channel.TitlePreviewDto(title.isEmpty() ? null : title);
    }

    /** Checked like catapult-api ({@link #titleRefusal}), blank for none. */
    @Override
    public ApiClient.Result<Void> saveTitleSettings(String username, boolean enabled, String template) {
        log.trace("saveTitleSettings({}, {}, {})", username, enabled, template);
        String cleaned = template == null || template.isBlank() ? null : template.strip();
        ApiClient.Result<Void> refused = titleRefusal(cleaned);
        if (refused != null) return refused;
        currentData().saveTitleSettings(enabled, cleaned);
        publishSettings(username);
        return new ApiClient.Result<>(NO_CONTENT, null);
    }

    /** The variables catapult-api replaces in a title, written exactly. */
    private static final java.util.regex.Pattern TITLE_VARIABLE = java.util.regex.Pattern.compile(
            "\\{\\{(GAME|CATEGORY|TITLE|ORIGINAL_TITLE|DROP_NAME|DROP_END|@?GUEST_STARS)}}");

    /**
     * A title or template catapult-api would take: at most 140 characters of its own, its variables left out, and 500
     * as typed. Simpler than catapult-api: a ternary's syntax is counted.
     */
    static boolean validTitle(String title) {
        if (title == null) return true;
        String own = TITLE_VARIABLE.matcher(title).replaceAll("");
        return title.codePointCount(0, title.length()) <= 500 && own.codePointCount(0, own.length()) <= 140;
    }

    /** Validated like catapult-api: 1..120 minutes, null or 0 for off, else 400. */
    @Override
    public int saveRaidSettings(String username, Integer restoreGameMinutes) {
        log.trace("saveRaidSettings({}, {})", username, restoreGameMinutes);
        if (restoreGameMinutes != null && restoreGameMinutes != 0 && (restoreGameMinutes < 1 || restoreGameMinutes > 120)) {
            return 400;
        }
        currentData().saveRaidSettings(restoreGameMinutes == null || restoreGameMinutes == 0 ? null : restoreGameMinutes);
        publishSettings(username);
        return NO_CONTENT;
    }

    @Override
    public ApiClient.Result<Void> saveIncompleteFallbackSettings(String username, String twitchGameId,
                                                                 String twitchGameName, Set<String> ccls, String title) {
        log.trace("saveIncompleteFallbackSettings({}, {}, {}, {}, {})", username, twitchGameId, twitchGameName, ccls, title);
        ApiClient.Result<Void> refused = titleRefusal(title == null ? null : title.strip());
        if (refused != null) return refused;
        currentData().saveIncompleteFallbackSettings(twitchGameId, twitchGameName, ccls);
        if (title != null) currentData().saveIncompleteFallbackTitle(title.isBlank() ? null : title.strip());
        publishSettings(username);
        return new ApiClient.Result<>(NO_CONTENT, null);
    }

    @Override
    public TwitchExtensionsDto twitchExtensions(String username) {
        log.trace("twitchExtensions({})", username);
        return new TwitchExtensionsDto(List.of(
                new TwitchExtensionsDto.Installed("mock-panel", "Build Guide", "1.2",
                        List.of(TwitchExtensionsDto.Type.PANEL), true),
                new TwitchExtensionsDto.Installed("mock-map", "Live Map", "3.0",
                        List.of(TwitchExtensionsDto.Type.OVERLAY, TwitchExtensionsDto.Type.COMPONENT), true),
                new TwitchExtensionsDto.Installed("mock-old", "Old Poll", "0.9",
                        List.of(TwitchExtensionsDto.Type.PANEL), false)), List.of());
    }

    @Override
    public int saveBindingExtensions(String username, String bindingId, List<ExtensionSlotDto> slots) {
        log.trace("saveBindingExtensions({}, {}, {})", username, bindingId, slots);
        if (currentData().bindingById(bindingId) == null) return 404;
        currentData().setBindingExtensions(bindingId, slots);
        return NO_CONTENT;
    }

    @Override
    public int saveCustomBindingExtensions(String username, UUID id, List<ExtensionSlotDto> slots) {
        log.trace("saveCustomBindingExtensions({}, {}, {})", username, id, slots);
        int status = currentData().customBindings().saveExtensions(id, slots);
        if (status == NO_CONTENT) publishCustomBindings(username);
        return status;
    }

    @Override
    public int saveNoGameExtensions(String username, List<ExtensionSlotDto> slots) {
        log.trace("saveNoGameExtensions({}, {})", username, slots);
        currentData().saveNoGameExtensions(slots);
        publishSettings(username);
        return NO_CONTENT;
    }

    @Override
    public int saveIncompleteFallbackExtensions(String username, List<ExtensionSlotDto> slots) {
        log.trace("saveIncompleteFallbackExtensions({}, {})", username, slots);
        currentData().saveIncompleteFallbackExtensions(slots);
        publishSettings(username);
        return NO_CONTENT;
    }

    @Override
    public DtddMappingStatusDto dtddMappingStatus(String username) {
        log.trace("dtddMappingStatus({})", username);
        return new DtddMappingStatusDto(null, null, false, null);
    }

    @Override
    public SearchResponse dtddSearch(String q) {
        log.trace("dtddSearch({})", q);
        return new SearchResponse(List.of());
    }

    @Override
    public int dtddValidate(String igdbId) {
        log.trace("dtddValidate({})", igdbId);
        // no-op in mock mode
        return NO_CONTENT;
    }

    @Override
    public int dtddPropose(String igdbId, Long dtddId, String reason) {
        log.trace("dtddPropose({}, {}, {})", igdbId, dtddId, reason);
        MockData current = currentData();
        dtddProposals.propose(igdbId, dtddId, reason, current == null ? null : current.getChannelDto().twitchUsername());
        if (current != null) eventPublisher.publishEvent(new DtddMappingChangedEvent(current.getChannelDto().twitchUsername()));
        return NO_CONTENT;
    }

    @Override
    public AdminPage<GameMappingDto> adminGameMappings(int page) {
        log.trace("adminGameMappings({})", page);
        return gameMappings.list(page);
    }

    @Override
    public AdminPage<DetectedGameDto> adminMissingGameMappings(int page) {
        log.trace("adminMissingGameMappings({})", page);
        return gameMappings.missing(page);
    }

    @Override
    public List<DetectedGameDto> adminDetectedGames(String sourceType, String q) {
        log.trace("adminDetectedGames({}, {})", sourceType, q);
        return gameMappings.detected(sourceType, q);
    }

    @Override
    public List<TwitchCategoryDto> adminSearchCategories(String q) {
        log.trace("adminSearchCategories({})", q);
        if (q == null || q.isBlank()) return List.of();
        return MockPresets.CATEGORIES.stream()
                .filter(c -> c.name().toLowerCase().contains(q.trim().toLowerCase()))
                .limit(10)
                .toList();
    }

    @Override
    public List<IgdbGameOption> adminSearchIgdbGames(String q) {
        log.trace("adminSearchIgdbGames({})", q);
        return gameMappings.igdbGames(q);
    }

    @Override
    public ApiClient.Result<GameMappingResult> adminCreateGameMapping(GameMappingRequest request) {
        log.trace("adminCreateGameMapping({})", request);
        return gameMappings.create(request, "admin");
    }

    @Override
    public ApiClient.Result<GameMappingResult> adminUpdateGameMapping(UUID id, GameMappingRequest request) {
        log.trace("adminUpdateGameMapping({}, {})", id, request);
        return gameMappings.update(id, request, "admin");
    }

    @Override
    public ApiClient.Result<GameMappingResult> adminDeleteGameMapping(UUID id, boolean applyLive) {
        log.trace("adminDeleteGameMapping({}, {})", id, applyLive);
        return gameMappings.delete(id, applyLive);
    }

    @Override
    public List<BattleNetGameVariantDto> adminBattleNetGameVariants() {
        log.trace("adminBattleNetGameVariants()");
        return battleNetGameVariants.list();
    }

    @Override
    public ApiClient.Result<BattleNetGameVariantDto> adminCreateBattleNetGameVariant(
            BattleNetGameVariantRequest request) {
        log.trace("adminCreateBattleNetGameVariant({})", request);
        return battleNetGameVariants.create(request, "admin");
    }

    @Override
    public ApiClient.Result<BattleNetGameVariantDto> adminUpdateBattleNetGameVariant(
            UUID id, BattleNetGameVariantRequest request) {
        log.trace("adminUpdateBattleNetGameVariant({}, {})", id, request);
        return battleNetGameVariants.update(id, request, "admin");
    }

    @Override
    public ApiClient.Result<Void> adminDeleteBattleNetGameVariant(UUID id) {
        log.trace("adminDeleteBattleNetGameVariant({})", id);
        return battleNetGameVariants.delete(id);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.DtddCachesSummaryDto adminDtddCaches() {
        log.trace("adminDtddCaches()");
        return dtddCaches.summary();
    }

    @Override
    public AdminPage<fr.enimaloc.catapult.common.dto.admin.DtddTopicsCacheEntryDto> adminDtddTopicsCache(String q, int page) {
        log.trace("adminDtddTopicsCache({}, {})", q, page);
        return dtddCaches.topics(q, page);
    }

    @Override
    public AdminPage<fr.enimaloc.catapult.common.dto.admin.DtddGameCacheEntryDto> adminDtddGamesCache(String q, int page) {
        log.trace("adminDtddGamesCache({}, {})", q, page);
        return dtddCaches.games(q, page);
    }

    @Override
    public AdminPage<fr.enimaloc.catapult.common.dto.admin.DtddSearchCacheEntryDto> adminDtddSearchesCache(String q, int page) {
        log.trace("adminDtddSearchesCache({}, {})", q, page);
        return dtddCaches.searches(q, page);
    }

    @Override
    public int adminRefetchDtddCache(String kind, String key) {
        log.trace("adminRefetchDtddCache({}, {})", kind, key);
        return dtddCaches.refetch(kind, key);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.DtddCacheEntryDetailDto adminDtddCacheEntry(String kind, String key) {
        log.trace("adminDtddCacheEntry({}, {})", kind, key);
        return dtddCaches.detail(kind, key);
    }

    @Override
    public ApiClient.Result<fr.enimaloc.catapult.common.dto.admin.DtddRefetchJobDto> adminStartDtddRefetch() {
        log.trace("adminStartDtddRefetch()");
        return dtddCaches.start();
    }

    @Override
    public ApiClient.Result<fr.enimaloc.catapult.common.dto.admin.DtddRefetchJobDto> adminCancelDtddRefetch() {
        log.trace("adminCancelDtddRefetch()");
        return dtddCaches.cancel();
    }

    @Override
    public List<DtddProposalDto> adminDtddProposals(String status) {
        log.trace("adminDtddProposals({})", status);
        return dtddProposals.list(status);
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.admin.LearnedRateLimitDto> adminRateLimits() {
        log.trace("adminRateLimits()");
        return rateLimits.list();
    }

    @Override
    public int adminCorrectRateLimit(String id,
                                     fr.enimaloc.catapult.common.dto.admin.LearnedRateLimitCorrectionDto correction) {
        log.trace("adminCorrectRateLimit({}, {})", id, correction);
        return rateLimits.correct(id, correction);
    }

    @Override
    public int adminResetRateLimit(String id) {
        log.trace("adminResetRateLimit({})", id);
        return rateLimits.reset(id);
    }

    @Override
    public List<GroupSummaryDto> adminGroups() {
        log.trace("adminGroups()");
        return groups.list();
    }

    @Override
    public int adminCreateGroup(String key, String name, String description) {
        log.trace("adminCreateGroup({}, {})", key, name);
        return groups.create(key, name, description);
    }

    @Override
    public int adminRenameGroup(UUID id, String name, String description) {
        log.trace("adminRenameGroup({})", id);
        return groups.rename(id, name, description);
    }

    @Override
    public int adminDeleteGroup(UUID id) {
        log.trace("adminDeleteGroup({})", id);
        return groups.delete(id);
    }

    @Override
    public int adminAddGroupMember(UUID id, String twitchUsername) {
        log.trace("adminAddGroupMember({}, {})", id, twitchUsername);
        AdminMembersPage page = memberPage();
        String wanted = twitchUsername == null ? "" : twitchUsername.trim();
        UUID memberId = page == null ? null : page.members().stream()
                .filter(m -> m.twitchUsername() != null && m.twitchUsername().equalsIgnoreCase(wanted))
                .map(m -> m.id()).findFirst().orElse(null);
        return memberId == null ? 404 : groups.addMember(id, memberId);
    }

    @Override
    public List<ExperimentSummaryDto> adminExperiments() {
        log.trace("adminExperiments()");
        return experiments.list();
    }

    @Override
    public ExperimentSettingsDto adminExperiment(UUID id) {
        log.trace("adminExperiment({})", id);
        return experiments.find(id).orElse(null);
    }

    @Override
    public List<FlagKeyDto> adminFlagKeys() {
        log.trace("adminFlagKeys()");
        return targeting.flagKeys();
    }

    @Override
    public int adminExperimentAction(UUID id, String action) {
        log.trace("adminExperimentAction({}, {})", id, action);
        return experiments.action(id, action);
    }

    @Override
    public ExperimentRebalanceDto adminExperimentWeightsPreview(UUID id, Map<UUID, Integer> weights) {
        log.trace("adminExperimentWeightsPreview({})", id);
        return experiments.previewWeights(id, weights).orElse(null);
    }

    @Override
    public int adminExperimentWeights(UUID id, Map<UUID, Integer> weights) {
        log.trace("adminExperimentWeights({})", id);
        return experiments.setWeights(id, weights);
    }

    @Override
    public int adminAddExperimentRule(UUID id, ExperimentRuleRequest rule) {
        log.trace("adminAddExperimentRule({})", id);
        return experiments.addRule(id, rule);
    }

    @Override
    public int adminDeleteExperimentRule(UUID id, UUID ruleId) {
        log.trace("adminDeleteExperimentRule({}, {})", id, ruleId);
        return experiments.deleteRule(id, ruleId);
    }

    @Override
    public int adminAddExperimentOverride(UUID id, ExperimentOverrideRequest override) {
        log.trace("adminAddExperimentOverride({})", id);
        boolean userKnown = false;
        if ("USER".equals(override.overrideType())) {
            AdminMembersPage page = memberPage();
            String wanted = override.twitchUsername() == null ? "" : override.twitchUsername().trim();
            userKnown = page != null && page.members().stream()
                    .anyMatch(m -> m.twitchUsername() != null && m.twitchUsername().equalsIgnoreCase(wanted));
        }
        return experiments.addOverride(id, override, userKnown);
    }

    @Override
    public int adminDeleteExperimentOverride(UUID id, UUID overrideId) {
        log.trace("adminDeleteExperimentOverride({}, {})", id, overrideId);
        return experiments.deleteOverride(id, overrideId);
    }

    @Override
    public ExperimentAssignmentsDto adminExperimentAssignments(UUID id, UUID variantId, String q, int page) {
        log.trace("adminExperimentAssignments({}, {}, {}, {})", id, variantId, q, page);
        return experiments.assignments(id, variantId, q, page).orElse(null);
    }

    @Override
    public int adminMoveExperimentAssignment(UUID id, UUID userId, UUID variantId) {
        log.trace("adminMoveExperimentAssignment({}, {}, {})", id, userId, variantId);
        return experiments.move(id, userId, variantId);
    }

    @Override
    public WhitelistPageDto adminWhitelist() {
        log.trace("adminWhitelist()");
        return whitelist.page();
    }

    @Override
    public int adminToggleWhitelist() {
        log.trace("adminToggleWhitelist()");
        return whitelist.toggle();
    }

    @Override
    public int adminAddWhitelist(String twitchId) {
        log.trace("adminAddWhitelist({})", twitchId);
        return whitelist.add(twitchId);
    }

    @Override
    public int adminDeleteWhitelist(String twitchId) {
        log.trace("adminDeleteWhitelist({})", twitchId);
        return whitelist.delete(twitchId);
    }

    @Override
    public int adminToggleInvites() {
        log.trace("adminToggleInvites()");
        return whitelist.toggleInvites();
    }

    @Override
    public int adminSaveInviteSettings(Integer globalMaxMembers, Integer defaultMaxUses, boolean defaultCanReinvite) {
        log.trace("adminSaveInviteSettings({}, {}, {})", globalMaxMembers, defaultMaxUses, defaultCanReinvite);
        return whitelist.saveSettings(globalMaxMembers, defaultMaxUses, defaultCanReinvite);
    }

    @Override
    public int adminSaveInviteQuota(UUID inviteId, Integer maxUses, Boolean canReinvite) {
        log.trace("adminSaveInviteQuota({}, {}, {})", inviteId, maxUses, canReinvite);
        return whitelist.saveQuota(inviteId, maxUses, canReinvite);
    }

    private boolean mockMemberExists(UUID id) {
        AdminMembersPage page = memberPage();
        return page != null && page.members().stream().anyMatch(m -> id.equals(m.id()));
    }

    @Override
    public AdminMemberSummaryDto adminMember(UUID id) {
        log.trace("adminMember({})", id);
        AdminMembersPage page = memberPage();
        if (page == null) return null;
        return page.members().stream().filter(m -> id.equals(m.id()))
                .map(m -> new AdminMemberSummaryDto(m.id(), m.twitchUsername())).findFirst().orElse(null);
    }

    @Override
    public MemberTargetingDto adminMemberTargeting(UUID id) {
        log.trace("adminMemberTargeting({})", id);
        return mockMemberExists(id) ? new MemberTargetingDto(targeting.flagsOf(id), groups.keysOf(id)) : null;
    }

    @Override
    public int adminSetMemberFlag(UUID id, String key, String value) {
        log.trace("adminSetMemberFlag({}, {})", id, key);
        return mockMemberExists(id) ? targeting.setFlag(id, key, value) : 404;
    }

    @Override
    public int adminDeleteMemberFlag(UUID id, String key) {
        log.trace("adminDeleteMemberFlag({}, {})", id, key);
        return mockMemberExists(id) ? targeting.deleteFlag(id, key) : 404;
    }

    @Override
    public int adminAddMemberToGroup(UUID id, String groupKey) {
        log.trace("adminAddMemberToGroup({}, {})", id, groupKey);
        if (!mockMemberExists(id)) return 404;
        return groups.find(groupKey).map(g -> groups.addMember(g.id(), id)).orElse(404);
    }

    @Override
    public int adminRemoveMemberFromGroup(UUID id, UUID groupId) {
        log.trace("adminRemoveMemberFromGroup({}, {})", id, groupId);
        return groups.removeMember(groupId, id);
    }

    @Override
    public int adminApproveDtddProposal(UUID id) {
        log.trace("adminApproveDtddProposal({})", id);
        return dtddProposals.approve(id);
    }

    @Override
    public int adminRejectDtddProposal(UUID id, String reason) {
        log.trace("adminRejectDtddProposal({})", id);
        return dtddProposals.reject(id);
    }

    @Override
    public UUID currentUserId() {
        MockData current = currentData();
        return current == null ? null : current.getChannelDto().id();
    }

    @Override
    public boolean isAdmin() {
        MockData current = currentData();
        return current != null && current.isAdmin();
    }

    @Override
    public AdminMembersPage adminMembers(String q, int page) {
        log.trace("adminMembers({}, {})", q, page);
        MockData current = currentData();
        if (current == null) return null;
        members.register(current);
        return members.page(q, page);
    }

    @Override
    public List<AdminMemberDto> adminSearchMembers(String q) {
        log.trace("adminSearchMembers({})", q);
        MockData current = currentData();
        if (current == null) return null;
        members.register(current);
        return members.search(q);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.MemberDebugStateDto memberDebug(UUID memberId) {
        log.trace("memberDebug({})", memberId);
        return members.debug().state(memberId);
    }

    @Override
    public int enableMemberDebug(UUID memberId, boolean revealSecrets, double replayRate) {
        log.trace("enableMemberDebug({}, {}, {})", memberId, revealSecrets, replayRate);
        return members.debugAction(memberId, store -> store.enable(memberId, revealSecrets, replayRate));
    }

    @Override
    public int disableMemberDebug(UUID memberId) {
        log.trace("disableMemberDebug({})", memberId);
        return members.debugAction(memberId, store -> store.disable(memberId));
    }

    @Override
    public int clearMemberDebug(UUID memberId) {
        log.trace("clearMemberDebug({})", memberId);
        return members.debugAction(memberId, store -> store.clear(memberId));
    }

    @Override
    public AdminPage<fr.enimaloc.catapult.common.dto.admin.DebugExchangeSummaryDto> memberDebugExchanges(
            UUID memberId, fr.enimaloc.catapult.service.DebugExchangeFilter filter, int page) {
        log.trace("memberDebugExchanges({}, {}, {})", memberId, filter, page);
        return members.debug().list(memberId, filter, page);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.DebugExchangeDto memberDebugExchange(UUID memberId, UUID exchangeId) {
        log.trace("memberDebugExchange({}, {})", memberId, exchangeId);
        return members.debug().exchange(memberId, exchangeId);
    }

    @Override
    public List<String> memberDebugServices(UUID memberId) {
        log.trace("memberDebugServices({})", memberId);
        return members.debug().services(memberId);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto memberObservations(UUID memberId) {
        log.trace("memberObservations({})", memberId);
        // the mock has no observable experiment: the section says so
        return new fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto(List.of());
    }

    @Override
    public ApiClient.Result<fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.Refusal> observeMemberVariant(
            UUID memberId, String experimentKey, String variantKey) {
        log.trace("observeMemberVariant({}, {}, {})", memberId, experimentKey, variantKey);
        return new ApiClient.Result<>(409,
                new fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.Refusal("observation.refused.no-adapter"));
    }

    @Override
    public int stopMemberObservation(UUID memberId, String experimentKey, String variantKey) {
        log.trace("stopMemberObservation({}, {}, {})", memberId, experimentKey, variantKey);
        return 204;
    }

    @Override
    public int resumeMemberObservation(UUID memberId, String experimentKey, String variantKey) {
        log.trace("resumeMemberObservation({}, {}, {})", memberId, experimentKey, variantKey);
        return 204;
    }

    @Override
    public ApiClient.Result<fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.Refusal> setMemberEffectiveVariant(
            UUID memberId, String experimentKey, UUID variantId) {
        log.trace("setMemberEffectiveVariant({}, {}, {})", memberId, experimentKey, variantId);
        return new ApiClient.Result<>(404, null);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.MyDebugDto myDebug() {
        UUID account = currentUserId();
        return account == null ? new fr.enimaloc.catapult.common.dto.MyDebugDto(false, 0) : members.debug().mine(account);
    }

    @Override
    public int enableMemberDryRun(UUID memberId) {
        log.trace("enableMemberDryRun({})", memberId);
        return members.dryRunAction(memberId, store -> store.enable(memberId));
    }

    @Override
    public int disableMemberDryRun(UUID memberId) {
        log.trace("disableMemberDryRun({})", memberId);
        return members.dryRunAction(memberId, store -> store.disable(memberId));
    }

    @Override
    public fr.enimaloc.catapult.common.dto.DryRunStateDto myDryRun() {
        UUID account = currentUserId();
        return account == null ? null : members.dryRun().state(account);
    }

    @Override
    public int disableMyDryRun() {
        UUID account = currentUserId();
        if (account == null) return 401;
        // a no-op for an account the listing doesn't know yet, as catapult-api's for one out of dry run
        int status = members.dryRunAction(account, store -> store.disableByMember(account));
        return status == 404 ? members.dryRun().disableByMember(account) : status;
    }

    @Override
    public int enableMyDryRun() {
        UUID account = currentUserId();
        if (account == null) return 401;
        int status = members.dryRunAction(account, store -> store.reenable(account));
        return status == 404 ? members.dryRun().reenable(account) : status;
    }

    @Override
    public int adminToggleMemberBot(UUID memberId) {
        log.trace("adminToggleMemberBot({})", memberId);
        members.toggleBot(memberId);
        return NO_CONTENT;
    }

    @Override
    public int adminUnlinkMemberSteam(UUID memberId) {
        log.trace("adminUnlinkMemberSteam({})", memberId);
        members.unlinkSteam(memberId);
        return NO_CONTENT;
    }

    @Override
    public int adminUnlinkMemberTwitch(UUID memberId) {
        log.trace("adminUnlinkMemberTwitch({})", memberId);
        members.unlinkTwitch(memberId);
        return NO_CONTENT;
    }

    @Override
    public int adminPromoteMemberToSystem(UUID memberId) {
        log.trace("adminPromoteMemberToSystem({})", memberId);
        members.promoteToSystem(memberId);
        return NO_CONTENT;
    }

    @Override
    public int adminDeleteMember(UUID memberId) {
        log.trace("adminDeleteMember({})", memberId);
        members.delete(memberId);
        return NO_CONTENT;
    }

    @Override
    public int adminGrantMemberPremium(UUID memberId, java.time.LocalDate until) {
        log.trace("adminGrantMemberPremium({}, {})", memberId, until);
        if (until != null && until.isBefore(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Paris")))) return 400;
        members.setPremium(memberId, true, until);
        return NO_CONTENT;
    }

    @Override
    public int adminRevokeMemberPremium(UUID memberId) {
        log.trace("adminRevokeMemberPremium({})", memberId);
        members.setPremium(memberId, false, null);
        return NO_CONTENT;
    }

    @Override
    public int adminMigrateMember(UUID memberId, UUID targetId, boolean settings, boolean getters, boolean bindings) {
        log.trace("adminMigrateMember({}, {}, {}, {}, {})", memberId, targetId, settings, getters, bindings);
        // no-op in mock mode: a mock session holds a single channel's data
        return NO_CONTENT;
    }

    @Override
    public AdminCclPage adminCcl() {
        log.trace("adminCcl()");
        return currentData().getAdminData().ccl();
    }

    @Override
    public int adminRefreshCcl() {
        log.trace("adminRefreshCcl()");
        // no-op in mock mode: there is no Twitch to reload the CCLs from
        return 204;
    }

    @Override
    public int adminSaveCclMappings(String cclId, Set<Long> igdbDescriptorIds) {
        log.trace("adminSaveCclMappings({}, {})", cclId, igdbDescriptorIds);
        return currentData().getAdminData().saveCclMappings(cclId, igdbDescriptorIds);
    }

    @Override
    public List<CacheSummaryDto> adminCaches() {
        log.trace("adminCaches()");
        return currentData().getAdminData().caches();
    }

    @Override
    public AdminPage<CacheEntryDto> adminCacheEntries(String name, String q, int page) {
        log.trace("adminCacheEntries({}, {}, {})", name, q, page);
        return currentData().getAdminData().cacheEntries(name, q, page);
    }

    @Override
    public CacheEntryDetailDto adminCacheEntry(String name, String key) {
        log.trace("adminCacheEntry({}, {})", name, key);
        return currentData().getAdminData().cacheEntry(name, key);
    }

    @Override
    public int adminDeleteCacheEntry(String name, String key) {
        log.trace("adminDeleteCacheEntry({}, {})", name, key);
        return currentData().getAdminData().deleteCacheEntry(name, key);
    }

    @Override
    public AdminDropsDto adminDrops() {
        log.trace("adminDrops()");
        return mockDrops(Instant.now().minusSeconds(600));
    }

    @Override
    public AdminCall<AdminDropsRefreshDto> adminRefreshDrops() {
        log.trace("adminRefreshDrops()");
        AdminDropsDto state = mockDrops(Instant.now());
        return new AdminCall<>(200, new AdminDropsRefreshDto(true, state.campaigns().size(), null, state), null);
    }

    /** Three campaigns: one ending within the hour, one restricted to a mock member and one other channel. */
    private static AdminDropsDto mockDrops(Instant fetchedAt) {
        Instant now = Instant.now();
        String ttv = "https://ttvdrops.org/twitch/campaigns/";
        return new AdminDropsDto(List.of(
                new fr.enimaloc.catapult.common.dto.admin.AdminDropCampaignDto("mock-soon", "Winter Rewards",
                        "21779", "League of Legends", now.minus(java.time.Duration.ofDays(6)),
                        now.plus(java.time.Duration.ofMinutes(40)), ttv + "mock-soon/", null, false, 0, List.of()),
                new fr.enimaloc.catapult.common.dto.admin.AdminDropCampaignDto("mock-restricted", "Partner Drops",
                        "27471", "Minecraft", now.minus(java.time.Duration.ofDays(1)),
                        now.plus(java.time.Duration.ofDays(3)), ttv + "mock-restricted/", null, true, 2,
                        List.of("mock_streamer")),
                new fr.enimaloc.catapult.common.dto.admin.AdminDropCampaignDto("mock-long", "Season Pass Drops",
                        "32982", "Grand Theft Auto V", now.minus(java.time.Duration.ofDays(2)),
                        now.plus(java.time.Duration.ofDays(12)), ttv + "mock-long/", null, false, 0, List.of())),
                fetchedAt, false, null, null);
    }

    @Override
    public List<RepoSummaryDto> adminDataRepos() {
        log.trace("adminDataRepos()");
        return currentData().getAdminData().repos();
    }

    @Override
    public AdminPage<Map<String, Object>> adminDataRows(String repo, String q, int page) {
        log.trace("adminDataRows({}, {}, {})", repo, q, page);
        return currentData().getAdminData().rows(repo, q, page);
    }

    @Override
    public Map<String, Object> adminDataRow(String repo, String id) {
        log.trace("adminDataRow({}, {})", repo, id);
        return currentData().getAdminData().row(repo, id);
    }

    @Override
    public int adminCreateDataRow(String repo, Map<String, String> fields) {
        log.trace("adminCreateDataRow({}, {})", repo, fields);
        return currentData().getAdminData().create(repo, fields);
    }

    @Override
    public int adminUpdateDataRow(String repo, String id, Map<String, String> fields) {
        log.trace("adminUpdateDataRow({}, {}, {})", repo, id, fields);
        return currentData().getAdminData().update(repo, id, fields);
    }

    @Override
    public int adminDeleteDataRow(String repo, String id) {
        log.trace("adminDeleteDataRow({}, {})", repo, id);
        return currentData().getAdminData().delete(repo, id);
    }

    @Override
    public WellKnownContent wellKnown(WellKnownLocation location, String path) {
        log.trace("wellKnown({}, {})", location, path);
        return wellKnown.serve(location, path);
    }

    @Override
    public String adminWellKnownSchema(String path) {
        log.trace("adminWellKnownSchema({})", path);
        return wellKnown.schema(path);
    }

    @Override
    public List<WellKnownFileDto> adminWellKnownFiles() {
        log.trace("adminWellKnownFiles()");
        return wellKnown.list();
    }

    @Override
    public WellKnownFileDetailDto adminWellKnownFile(long id) {
        log.trace("adminWellKnownFile({})", id);
        return wellKnown.get(id);
    }

    @Override
    public IanaRegistryDto adminIanaRegistry() {
        log.trace("adminIanaRegistry()");
        return wellKnown.registry();
    }

    @Override
    public int adminCreateWellKnownFile(WellKnownFileRequest request) {
        log.trace("adminCreateWellKnownFile({})", request);
        return wellKnown.create(request);
    }

    @Override
    public int adminUpdateWellKnownFile(long id, WellKnownFileRequest request) {
        log.trace("adminUpdateWellKnownFile({}, {})", id, request);
        return wellKnown.update(id, request);
    }

    @Override
    public int adminDeleteWellKnownFile(long id) {
        log.trace("adminDeleteWellKnownFile({})", id);
        return wellKnown.delete(id);
    }

    @Override
    public List<MetaTagDto> metaTags() {
        log.trace("metaTags()");
        return metaTags.list();
    }

    @Override
    public int adminCreateMetaTag(MetaTagRequest request) {
        log.trace("adminCreateMetaTag({})", request);
        return metaTags.create(request);
    }

    @Override
    public int adminUpdateMetaTag(long id, MetaTagRequest request) {
        log.trace("adminUpdateMetaTag({}, {})", id, request);
        return metaTags.update(id, request);
    }

    @Override
    public int adminDeleteMetaTag(long id) {
        log.trace("adminDeleteMetaTag({})", id);
        return metaTags.delete(id);
    }

    @Override
    public List<String> launchedPlatforms() {
        log.trace("launchedPlatforms()");
        // Like a fresh production: Battle.net and Ankama's experiments are created DRAFT
        return List.of();
    }

    @Override
    public List<SocialLinkDto> socialLinks() {
        log.trace("socialLinks()");
        return socialLinks.list().stream().filter(SocialLinkDto::visible).toList();
    }

    @Override
    public List<SocialLinkDto> adminSocialLinks() {
        log.trace("adminSocialLinks()");
        return socialLinks.list();
    }

    @Override
    public int adminCreateSocialLink(SocialLinkRequest request) {
        log.trace("adminCreateSocialLink({})", request);
        return socialLinks.create(request);
    }

    @Override
    public int adminUpdateSocialLink(long id, SocialLinkRequest request) {
        log.trace("adminUpdateSocialLink({}, {})", id, request);
        return socialLinks.update(id, request);
    }

    @Override
    public int adminDeleteSocialLink(long id) {
        log.trace("adminDeleteSocialLink({})", id);
        return socialLinks.delete(id);
    }

    @Override
    public int adminOrderSocialLinks(List<Long> ids) {
        log.trace("adminOrderSocialLinks({})", ids);
        return socialLinks.order(ids);
    }

    @Override
    public NotificationSnapshotDto notificationSnapshot() {
        log.trace("notificationSnapshot()");
        UUID account = currentUserId();
        return account == null ? null : notifications().snapshot(account);
    }

    /** Free by default (its custom bindings count against the free limit); the mock admin page makes it premium. */
    @Override
    public PremiumStatusDto premiumStatus() {
        log.trace("premiumStatus()");
        MockData current = currentData();
        if (current == null) return null;
        int count = current.customBindings().state().bindings().size();
        boolean premium = current.isPremium();
        return new PremiumStatusDto(premium, null, count, premium ? null : MOCK_FREE_BINDING_LIMIT,
                new PremiumOfferDto(60, 30, 90, 60, MOCK_FREE_BINDING_LIMIT));
    }

    @Override
    public AdminPage<NotificationDto> notifications(int page) {
        log.trace("notifications({})", page);
        UUID account = currentUserId();
        return account == null ? null : notifications().page(account, page);
    }

    @Override
    public int markNotificationRead(UUID id) {
        log.trace("markNotificationRead({})", id);
        UUID account = currentUserId();
        return account == null ? 401 : notifications().markRead(account, id);
    }

    @Override
    public int markAllNotificationsRead() {
        log.trace("markAllNotificationsRead()");
        UUID account = currentUserId();
        return account == null ? 401 : notifications().markAllRead(account);
    }

    @Override
    public NotificationChannelsDto notificationChannels() {
        log.trace("notificationChannels()");
        UUID account = currentUserId();
        return account == null ? null : new NotificationChannelsDto(notificationChannels.getOrDefault(account, Set.of()));
    }

    @Override
    public int saveNotificationChannels(Set<NotificationChannel> channels) {
        log.trace("saveNotificationChannels({})", channels);
        UUID account = currentUserId();
        if (account == null) return 401;
        notificationChannels.put(account, new NotificationChannelsDto(channels).channels());
        return 204;
    }

    @Override
    public List<String> seenFeatures() {
        log.trace("seenFeatures()");
        UUID account = currentUserId();
        return account == null ? null : List.copyOf(seenFeatures.getOrDefault(account, Set.of()));
    }

    @Override
    public int markFeatureSeen(String key) {
        log.trace("markFeatureSeen({})", key);
        UUID account = currentUserId();
        if (account == null) return 401;
        seenFeatures.computeIfAbsent(account, a -> ConcurrentHashMap.newKeySet()).add(key);
        return 204;
    }

    @Override
    public AdminPage<AdminNotificationDto> adminNotifications(int page) {
        log.trace("adminNotifications({})", page);
        return notifications().adminPage(page);
    }

    @Override
    public ApiClient.Result<Integer> adminSendNotification(AdminNotificationCreateBody body) {
        log.trace("adminSendNotification({})", body);
        UUID creator = currentUserId();
        // The creator's bell exists before an "everyone" notification goes out, so it reaches them too.
        if (creator != null) notifications().snapshot(creator);
        if (AdminNotificationCreateBody.EXPERIMENT.equals(body.audience())) {
            if (body.experimentId() == null) return new ApiClient.Result<>(400, null);
            Optional<List<UUID>> participants = experiments.participantIds(body.experimentId(), body.variantId());
            if (participants.isEmpty()) return new ApiClient.Result<>(404, null);
            List<UUID> recipients = participants.get();
            if (recipients.isEmpty()) return new ApiClient.Result<>(201, 0);
            int status = notifications().createShared(body.title(), body.body(), body.severity(), body.ctaUrl(),
                    body.ctaLabel(), body.expiresAt(), recipients);
            return new ApiClient.Result<>(status, status == 201 ? recipients.size() : null);
        }
        int status = notifications().create(body.title(), body.body(), body.severity(), body.ctaUrl(),
                body.ctaLabel(), body.expiresAt(), body.targetUserId());
        // the mock has no chat commands: everyone it has seen stands for the streamers told
        boolean counted = AdminNotificationCreateBody.CHAT_COMMANDS.equals(body.audience()) && status == 201;
        return new ApiClient.Result<>(status, counted ? notifications().accountCount() : null);
    }

    @Override
    public Long adminNotificationAudienceCount(UUID experimentId, UUID variantId) {
        log.trace("adminNotificationAudienceCount({}, {})", experimentId, variantId);
        return experiments.participantIds(experimentId, variantId).map(ids -> (long) ids.size()).orElse(null);
    }

    @Override
    public int adminDeleteNotification(UUID id) {
        log.trace("adminDeleteNotification({})", id);
        return notifications().delete(id);
    }

    @Override
    public ApiClient.Result<String> adminPreviewNotification(String body) {
        log.trace("adminPreviewNotification()");
        return body == null || body.isBlank()
                ? new ApiClient.Result<>(400, null)
                : new ApiClient.Result<>(200, notifications().preview(body));
    }

    @Override
    public int adminBroadcast(BroadcastRequestDto body) {
        log.trace("adminBroadcast({})", body);
        return notifications().broadcast(body);
    }

    @Override
    public Map<String, List<TwitchatEventActionDto>> twitchatEvents(String username) {
        log.trace("twitchatEvents({})", username);
        return currentData().getTwitchatEvents();
    }

    /** catapult-api's own limits on an event's payloads (TwitchatEventActionService). */
    private static final int MAX_TWITCHAT_PAYLOADS = 20;
    private static final int MAX_TWITCHAT_DATA_JSON = 32_768;

    /**
     * As catapult-api checks them: the number of payloads, their size, the payloads themselves, then the template
     * language of their strings ({@link #twitchatTemplateProblem}), shown as the real API's answer is.
     */
    private List<TwitchatValidationError> validateTwitchat(String eventType, List<TwitchatEventActionDto> payloads) {
        List<TwitchatValidationError> errors = validateTwitchat(payloads);
        if (!errors.isEmpty()) return errors;
        ApiError problem = twitchatTemplateProblem(eventType, payloads);
        return problem == null ? errors : TwitchatErrors.of(new ApiClient.Result<>(BAD_REQUEST, null, problem), errorText);
    }

    /**
     * catapult-api's 400 {@code TEMPLATE_INVALID} for what the template language refuses in {@code payloads}' strings
     * in {@code eventType}'s scope (every experiment open): each problem as {@code {code, start, length, name, path}},
     * the path its payload's index then the JSON path in its data ({@code $[1].message}); null when none, or for an
     * unknown event.
     */
    ApiError twitchatTemplateProblem(String eventType, List<TwitchatEventActionDto> payloads) {
        TemplateScope scope = twitchatScope(eventType);
        if (scope == null) return null;
        List<PathProblem> problems = new ArrayList<>();
        for (int i = 0; i < payloads.size(); i++) {
            for (PathProblem found : twitchatValidator.checkTemplates(twitchatValidator.parse(payloads.get(i).dataJson()), scope)) {
                problems.add(new PathProblem("$[" + i + "]" + found.path().substring(1), found.problem()));
            }
        }
        return MockTemplates.refusal(problems);
    }

    /** The scope of {@code eventType}'s messages, null for an unknown event. */
    private static TemplateScope twitchatScope(String eventType) {
        try {
            return TemplateCatalog.eventForTwitchat(eventType);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** As catapult-api checks them: the number of payloads, their size, then the payloads themselves. */
    private List<TwitchatValidationError> validateTwitchat(List<TwitchatEventActionDto> payloads) {
        if (payloads.size() > MAX_TWITCHAT_PAYLOADS) {
            return List.of(new TwitchatValidationError(MAX_TWITCHAT_PAYLOADS, "action",
                    "At most " + MAX_TWITCHAT_PAYLOADS + " payloads per event"));
        }
        List<TwitchatValidationError> tooBig = new ArrayList<>();
        for (int i = 0; i < payloads.size(); i++) {
            String dataJson = payloads.get(i) == null ? null : payloads.get(i).dataJson();
            if (dataJson != null && dataJson.length() > MAX_TWITCHAT_DATA_JSON) {
                tooBig.add(new TwitchatValidationError(i, "dataJson", "At most " + MAX_TWITCHAT_DATA_JSON + " characters"));
            }
        }
        return tooBig.isEmpty() ? new ArrayList<>(twitchatValidator.validate(payloads)) : tooBig;
    }

    @Override
    public List<TwitchatValidationError> saveTwitchatEvent(String username, String eventType, List<TwitchatEventActionDto> payloads) {
        log.trace("saveTwitchatEvent({}, {})", username, eventType);
        List<TwitchatValidationError> errors = validateTwitchat(eventType, payloads);
        if (errors.isEmpty()) currentData().setTwitchatEvent(eventType, payloads);
        return errors;
    }

    @Override
    public List<TwitchatValidationError> testTwitchatEvent(String username, String eventType, List<TwitchatEventActionDto> payloads) {
        log.trace("testTwitchatEvent({}, {})", username, eventType);
        List<TwitchatValidationError> errors = validateTwitchat(eventType, payloads);
        if (errors.isEmpty()) {
            // As the API's test: every button shows, its token leading nowhere.
            publishTwitchat(username, eventType, render(eventType, payloads,
                    Map.of("GAME_NAME", "Jeu de test", "PREVIOUS_GAME_NAME", "Jeu précédent"),
                    EnumSet.allOf(TwitchatActionType.class)));
        }
        return errors;
    }

    /**
     * Sends the session's enabled payloads of {@code eventType} to its Twitchat, as catapult-api's
     * TwitchatEventDispatcher would when Catapult sees the event: variables filled, buttons of
     * the event's Catapult actions kept (with mock tokens). Returns how many payloads went.
     */
    public int dispatchTwitchatEvent(String eventType, Map<String, String> eventVariables) {
        log.trace("dispatchTwitchatEvent({}, {})", eventType, eventVariables);
        MockData current = currentData();
        if (current == null) return 0;
        List<TwitchatEventActionDto> enabled = current.getTwitchatEvents().getOrDefault(eventType, List.of()).stream()
                .filter(TwitchatEventActionDto::enabled)
                .toList();
        Set<TwitchatActionType> applicable = EnumSet.noneOf(TwitchatActionType.class);
        applicable.addAll(TwitchatEvents.ACTIONS.getOrDefault(eventType, List.of()));
        List<TwitchatPayload> rendered = render(eventType, enabled, eventVariables, applicable);
        publishTwitchat(current.getChannelDto().twitchUsername(), eventType, rendered);
        return rendered.size();
    }

    private List<TwitchatPayload> render(String eventType, List<TwitchatEventActionDto> payloads,
                                         Map<String, String> eventVariables, Set<TwitchatActionType> applicable) {
        TwitchatPayloadRenderer renderer = new TwitchatPayloadRenderer(twitchatValues(eventType, eventVariables), applicable,
                action -> "mock-" + action.name().toLowerCase() + "-" + UUID.randomUUID());
        List<TwitchatPayload> rendered = new ArrayList<>();
        for (TwitchatEventActionDto payload : payloads) {
            renderer.render(payload.action(), twitchatValidator.parse(payload.dataJson())).ifPresent(rendered::add);
        }
        return rendered;
    }

    /**
     * The values of {@code eventType}'s messages, as catapult-api builds them: the channel and the site's address
     * (never an event field's), the event's own, empty for any other variable of the event; the stream is the
     * event's game, {@code HAS_GAME} with it, every other condition false.
     */
    private TemplateValues twitchatValues(String eventType, Map<String, String> eventVariables) {
        Map<String, String> values = new HashMap<>(eventVariables);
        values.put("BASE_URL", ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString());
        MockData current = currentData();
        values.put("CHANNEL", current == null ? "" : current.getChannelDto().twitchUsername());
        values.putIfAbsent("GAME_NAME", "");
        TemplateScope scope = twitchatScope(eventType);
        return new TemplateValues() {
            @Override
            public String value(String name) {
                String value = values.get(name);
                return value != null || scope == null || !scope.hasVariable(name) ? value : "";
            }

            @Override
            public Boolean condition(String name) {
                if (TemplateCatalog.STREAM_CONDITIONS.stream().noneMatch(def -> def.name().equals(name))) return null;
                return "HAS_GAME".equals(name) && !values.get("GAME_NAME").isEmpty();
            }
        };
    }

    private void publishTwitchat(String username, String eventType, List<TwitchatPayload> payloads) {
        if (!payloads.isEmpty()) {
            twitchatHub.publish(currentUserId(), JSON.writeValueAsString(new TwitchatDispatch(username, eventType, payloads)));
        }
    }

    @Override
    public boolean executeTwitchatAction(String token) {
        log.trace("executeTwitchatAction({})", token);
        return true;
    }

    @Override
    public UserInfoResponse accountInfo() {
        log.trace("accountInfo()");
        MockData current = currentData();
        if (current == null) return null;
        var channel = current.getChannelDto();
        return new UserInfoResponse(channel.id(), channel.twitchId(), channel.twitchUsername(),
                channel.profileImageUrl(), current.getAccountStatus(),
                current.isAdmin() ? List.of("ROLE_USER", "ROLE_ADMIN") : List.of("ROLE_USER"),
                current.getDeletionRequestedAt() == null ? null : current.getDeletionRequestedAt().toString());
    }

    @Override
    public int validateSession() {
        // the mock's tokens never expire
        return 200;
    }

    @Override
    public int accountDeletionDelayDays() {
        return 7;
    }

    @Override
    public int deleteAccount(String username, String confirmUsername) {
        log.trace("deleteAccount({})", username);
        MockData current = currentData();
        if (current == null) return 401;
        if (!current.getChannelDto().twitchUsername().equals(username)) return 403;
        return current.requestAccountDeletion(confirmUsername) ? 204 : 400;
    }

    @Override
    public int cancelAccountDeletion(String username) {
        log.trace("cancelAccountDeletion({})", username);
        MockData current = currentData();
        if (current == null) return 401;
        if (!current.getChannelDto().twitchUsername().equals(username)) return 403;
        current.cancelAccountDeletion();
        return 204;
    }

    @Override
    public InvitePageData invitePage() {
        log.trace("invitePage()");
        MockData current = currentData();
        return current == null ? null : current.invitePage();
    }

    @Override
    public ApiClient.Result<InvitePageData> regenerateInvite() {
        log.trace("regenerateInvite()");
        MockData current = currentData();
        if (current == null) return new ApiClient.Result<>(401, null);
        current.regenerateInvite();
        return new ApiClient.Result<>(200, current.invitePage());
    }

    // The key itself is never logged, only the provider.
    @Override
    public ApiKeysPageDto adminApiKeys(ApiKeyProvider provider) {
        log.trace("adminApiKeys({})", provider);
        return apiKeys.page(provider);
    }

    @Override
    public int adminAddApiKey(ApiKeyProvider provider, String apiKey) {
        log.trace("adminAddApiKey({})", provider);
        return apiKeys.add(provider, apiKey);
    }

    @Override
    public int adminDeleteApiKey(ApiKeyProvider provider, String keyId) {
        log.trace("adminDeleteApiKey({})", provider);
        return apiKeys.delete(provider, keyId);
    }

    @Override
    public int adminRefreshApiKeys(ApiKeyProvider provider) {
        log.trace("adminRefreshApiKeys({})", provider);
        return apiKeys.refresh();
    }

    // The secret is never logged.
    @Override
    public fr.enimaloc.catapult.common.dto.admin.OsuCredentialsData adminOsuCredentials() {
        log.trace("adminOsuCredentials()");
        return apiKeys.osu();
    }

    @Override
    public int adminSaveOsuCredentials(String clientId, String clientSecret) {
        log.trace("adminSaveOsuCredentials()");
        return apiKeys.saveOsu(clientId, clientSecret);
    }

    @Override
    public int adminDeleteOsuCredentials() {
        log.trace("adminDeleteOsuCredentials()");
        return apiKeys.deleteOsu();
    }

    // The secrets are never logged.
    @Override
    public fr.enimaloc.catapult.common.dto.admin.BungieCredentialsData adminBungieCredentials() {
        log.trace("adminBungieCredentials()");
        return apiKeys.bungie();
    }

    @Override
    public int adminSaveBungieCredentials(String clientId, String clientSecret, String apiKey) {
        log.trace("adminSaveBungieCredentials()");
        return apiKeys.saveBungie(clientId, clientSecret, apiKey);
    }

    @Override
    public int adminDeleteBungieCredentials() {
        log.trace("adminDeleteBungieCredentials()");
        return apiKeys.deleteBungie();
    }

    @Override
    public List<BattleNetAccountDto> adminBattleNetAccounts() {
        log.trace("adminBattleNetAccounts()");
        return battleNetAccounts.list();
    }

    @Override
    public int adminCreateBattleNetAccount(String email, String password) {
        log.trace("adminCreateBattleNetAccount()");
        return battleNetAccounts.create(email);
    }

    @Override
    public int adminSubmitBattleNetCode(UUID id, String code) {
        log.trace("adminSubmitBattleNetCode({})", id);
        return battleNetAccounts.submitCode(id, code);
    }

    @Override
    public int adminReauthBattleNetAccount(UUID id) {
        log.trace("adminReauthBattleNetAccount({})", id);
        return battleNetAccounts.reauth(id);
    }

    @Override
    public int adminPatchBattleNetAccount(UUID id, Map<String, Object> patch) {
        log.trace("adminPatchBattleNetAccount({}, {})", id, patch.keySet()); // never the password
        return battleNetAccounts.patch(id, patch);
    }

    @Override
    public int adminDeleteBattleNetAccount(UUID id) {
        log.trace("adminDeleteBattleNetAccount({})", id);
        return battleNetAccounts.delete(id);
    }

    @Override
    public List<BgsServiceDto> adminBgsMethods() {
        log.trace("adminBgsMethods()");
        return List.of(
                new BgsServiceDto("bgs.protocol.connection.v1.ConnectionService", "0x65446991", List.of(
                        new BgsMethodDto("KeepAlive", 5, "bgs.protocol.NoData", "bgs.protocol.NO_RESPONSE", true))),
                new BgsServiceDto("bgs.protocol.presence.v2.client.PresenceService", "0x138D200C", List.of(
                        new BgsMethodDto("Update", 6, "bgs.protocol.presence.v2.client.UpdateRequest",
                                "bgs.protocol.NoData", false))));
    }

    @Override
    public AdminCall<BgsCallResult> adminBgsCall(UUID id, BgsCallRequest request) {
        log.trace("adminBgsCall({})", id); // never the body
        List<BgsPushDto> pushes = List.of(new BgsPushDto(Instant.now(), "bgs.protocol.presence.v2.PresenceListener",
                        "OnPresenceStateUpdated", "states {\n  account_id: 1\n}\n", "0a020801"),
                new BgsPushDto(Instant.now(), "0xBCA72135", "1", null, "0800"));
        boolean known = request.service() != null;
        return new AdminCall<>(200, new BgsCallResult(0, 84, known ? "" : null, known ? "" : "0a01", pushes, null),
                null);
    }

    @Override
    public List<AnkamaAccountDto> adminAnkamaAccounts() {
        log.trace("adminAnkamaAccounts()");
        return ankamaAccounts.list();
    }

    @Override
    public AdminCall<AnkamaLoginStartDto> adminStartAnkamaLogin(UUID accountId) {
        log.trace("adminStartAnkamaLogin({})", accountId);
        return ankamaAccounts.startLogin(accountId);
    }

    @Override
    public AdminCall<AnkamaAccountDto> adminCompleteAnkamaLogin(UUID loginId, String redirectUrl) {
        log.trace("adminCompleteAnkamaLogin({})", loginId); // never the URL: it holds a one-time code
        return ankamaAccounts.completeLogin(loginId, redirectUrl);
    }

    @Override
    public AdminCall<Void> adminSubmitAnkamaCode(UUID id, String code) {
        log.trace("adminSubmitAnkamaCode({})", id);
        return ankamaAccounts.submitCode(id, code);
    }

    @Override
    public int adminResendAnkamaCode(UUID id) {
        log.trace("adminResendAnkamaCode({})", id);
        return ankamaAccounts.resendCode(id);
    }

    @Override
    public AdminCall<AnkamaAccountDto> adminPatchAnkamaAccount(UUID id, Map<String, Object> patch) {
        log.trace("adminPatchAnkamaAccount({}, {})", id, patch.keySet());
        return ankamaAccounts.patch(id, patch);
    }

    @Override
    public int adminDeleteAnkamaAccount(UUID id) {
        log.trace("adminDeleteAnkamaAccount({})", id);
        return ankamaAccounts.delete(id);
    }

    @Override
    public EpicAccountsDto adminEpicAccounts() {
        log.trace("adminEpicAccounts()");
        return epicAccounts.list();
    }

    @Override
    public AdminCall<EpicAccountDto> adminAddEpicAccount(String pasted, UUID accountId) {
        log.trace("adminAddEpicAccount({})", accountId); // never what was pasted: it holds a one-time code
        return epicAccounts.addOrReauth(pasted, accountId);
    }

    @Override
    public AdminCall<EpicAccountDto> adminPatchEpicAccount(UUID id, Map<String, Object> patch) {
        log.trace("adminPatchEpicAccount({}, {})", id, patch.keySet());
        return epicAccounts.patch(id, patch);
    }

    @Override
    public int adminDeleteEpicAccount(UUID id) {
        log.trace("adminDeleteEpicAccount({})", id);
        return epicAccounts.delete(id);
    }

    @Override
    public List<AccountDto> adminMinecraftAccounts() {
        log.trace("adminMinecraftAccounts()");
        return minecraftAccounts.list();
    }

    @Override
    public int adminPatchMinecraftAccount(UUID id, Map<String, Object> patch) {
        log.trace("adminPatchMinecraftAccount({}, {})", id, patch);
        return minecraftAccounts.patch(id, patch);
    }

    @Override
    public int adminDeleteMinecraftAccount(UUID id) {
        log.trace("adminDeleteMinecraftAccount({})", id);
        return minecraftAccounts.delete(id);
    }

    @Override
    public MinecraftDeviceCodeStart adminMinecraftDeviceCode() {
        log.trace("adminMinecraftDeviceCode()");
        return new MinecraftDeviceCodeStart(200, minecraftAccounts.deviceCode(), null);
    }

    @Override
    public ApiClient.Result<Map<String, Object>> adminCreateMinecraftAccount(String deviceCode) {
        log.trace("adminCreateMinecraftAccount()");
        return minecraftAccounts.create(deviceCode);
    }

    @Override
    public ApiClient.Result<Map<String, Object>> adminReauthMinecraftAccount(UUID id, String deviceCode) {
        log.trace("adminReauthMinecraftAccount({})", id);
        return minecraftAccounts.reauth(id, deviceCode);
    }

    @Override
    public List<TwDefinitionDto> adminTws() {
        log.trace("adminTws()");
        return tws.list();
    }

    @Override
    public TwDefinitionDto adminTw(String id) {
        log.trace("adminTw({})", id);
        return tws.find(id).orElse(null);
    }

    @Override
    public int adminCreateTw(String id, String label, int sortOrder) {
        log.trace("adminCreateTw({}, {}, {})", id, label, sortOrder);
        return tws.create(id, label, sortOrder);
    }

    @Override
    public int adminRebuildTws(TwRebuild mode) {
        log.trace("adminRebuildTws({})", mode);
        return tws.rebuild(mode.name());
    }

    @Override
    public fr.enimaloc.catapult.common.dto.admin.TwRebuildStatusDto adminTwRebuildStatus() {
        log.trace("adminTwRebuildStatus()");
        return tws.rebuildStatus();
    }

    @Override
    public int adminCancelTwRebuild() {
        log.trace("adminCancelTwRebuild()");
        return tws.cancelRebuild();
    }

    @Override
    public List<String> adminTwKeywords(String id) {
        log.trace("adminTwKeywords({})", id);
        return tws.keywords(id);
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.admin.TwDtddTopicDto> adminTwDtddTopics(String id) {
        log.trace("adminTwDtddTopics({})", id);
        return tws.dtddTopics(id);
    }

    @Override
    public int adminSetTwDtddTopics(String id, Map<String, String> minByTopic) {
        log.trace("adminSetTwDtddTopics({}, {})", id, minByTopic);
        return tws.setDtddTopics(id, minByTopic);
    }

    @Override
    public int adminAddTwKeyword(String id, String keyword) {
        log.trace("adminAddTwKeyword({}, {})", id, keyword);
        return tws.addKeyword(id, keyword);
    }

    @Override
    public int adminRemoveTwKeyword(String id, String keyword) {
        log.trace("adminRemoveTwKeyword({}, {})", id, keyword);
        return tws.removeKeyword(id, keyword);
    }

    @Override
    public TwKeywordTestDto adminTestTwKeyword(String id, String appId, String draftKeyword) {
        log.trace("adminTestTwKeyword({}, {}, {})", id, appId, draftKeyword);
        return tws.test(id, appId, draftKeyword);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.HelpContent help(String cardId, java.util.Locale locale) {
        log.trace("help({}, {})", cardId, locale);
        boolean french = "fr".equals(locale.getLanguage());
        return new fr.enimaloc.catapult.common.dto.HelpContent(
                (french ? "Aide : " : "Help: ") + cardId,
                french ? "<p>Texte d'aide de démonstration pour <strong>" + cardId + "</strong>.</p>"
                        : "<p>Sample help text for <strong>" + cardId + "</strong>.</p>");
    }

    /** Like Steam's login sending the popup back: the account is linked at once, then the popup's closing page. */
    @Override
    public String steamConnectUrl() {
        log.trace("steamConnectUrl()");
        MockData current = currentData();
        if (current == null || !current.isHasSteamProvider()) return null;
        current.steamConnect();
        publishSteamConnection(current);
        return "/connect/steam/close";
    }

    @Override
    public int steamDisconnect() {
        log.trace("steamDisconnect()");
        MockData current = currentData();
        if (current == null) return 401;
        current.steamDisconnect();
        publishSteamConnection(current);
        return NO_CONTENT;
    }

    /** The Steam card's events for {@code current}'s link, as ChannelEventRedisBridge relays catapult-api's. */
    private void publishSteamConnection(MockData current) {
        String username = current.getChannelDto().twitchUsername();
        boolean connected = current.isHasSteam();
        eventPublisher.publishEvent(new ChannelConnectionChangedEvent(username, "STEAM", connected));
        eventPublisher.publishEvent(new SteamConnectionStateEvent(username, connected,
                connected && current.isSteamRateLimited(), connected && current.isSteamOfflineMode(),
                connected && current.isSteamProfilePrivate()));
    }

    @Override
    public List<ChangelogSection> changelog() {
        log.trace("changelog()");
        return MOCK_CHANGELOG;
    }

    @Override
    public DegradedStatusDto degradedStatus() {
        log.trace("degradedStatus()");
        return degraded
                ? new DegradedStatusDto(true, List.of(
                        new DegradedEffectDto("app.polling.premium-interval-seconds", "60", "30"),
                        new DegradedEffectDto("app.polling.free-interval-seconds", "90", "60"),
                        new DegradedEffectDto("minecraft.friends-sync-interval-ms", "900000", "300000")))
                : new DegradedStatusDto(false, null);
    }

    @Override
    public fr.enimaloc.catapult.common.dto.emergency.EmergencyStatusDto emergencyStatus() {
        log.trace("emergencyStatus()");
        return emergency.status();
    }

    @Override
    public fr.enimaloc.catapult.common.dto.emergency.ChannelEmergencyDto channelEmergency(String username) {
        log.trace("channelEmergency({})", username);
        return emergency.channel(username, currentData().isBotEnabled());
    }

    @Override
    public int resumeChannelEmergency(String username) {
        log.trace("resumeChannelEmergency({})", username);
        emergency.resume(username);
        return NO_CONTENT;
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.emergency.EmergencyStopDto> adminEmergencyStops(boolean active) {
        log.trace("adminEmergencyStops({})", active);
        return emergency.stops(active);
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.emergency.EmergencyReportDto> adminEmergencyReports(int page) {
        log.trace("adminEmergencyReports({})", page);
        return emergency.reports(page);
    }

    @Override
    public int adminEmergencyStop(String provider) {
        log.trace("adminEmergencyStop({})", provider);
        return emergency.ownerStop(provider);
    }

    @Override
    public int adminEmergencyResume(String provider) {
        log.trace("adminEmergencyResume({})", provider);
        return emergency.ownerResume(provider);
    }

    /** The mock's catapult-api is always up. */
    @Override
    public boolean apiAvailable() {
        log.trace("apiAvailable()");
        return true;
    }

    private static final List<ChangelogSection> MOCK_CHANGELOG = List.of(
            new ChangelogSection("0.4.0", List.of(
                    new ChangelogSection.Entry("c0ffee1", "feat", "web", "link a Steam account from its card", false),
                    new ChangelogSection.Entry("c0ffee2", "feat", "api", "name the channel by login in its events", true),
                    new ChangelogSection.Entry("c0ffee3", "fix", "web", "keep a navbar's live states per stream", false),
                    new ChangelogSection.Entry("c0ffee4", "chore", "release", "0.4.0", false))),
            new ChangelogSection("0.3.9", List.of(
                    new ChangelogSection.Entry("bead001", "fix", null, "open an OBS widget on its owner's Twitchat branch", false),
                    new ChangelogSection.Entry("bead002", "perf", "web", "build each expanded message's format once", false))));

    /**
     * The custom bindings' live event, carrying the list as catapult-api's does: the dashboard applies it in place.
     * Without it, the page re-renders and closes the row being edited.
     */
    private void publishCustomBindings(String username) {
        CustomBindingsStateDto state = currentData().customBindings().state();
        eventPublisher.publishEvent(new CustomBindingsUpdatedEvent(username, state.bindings(),
                state.activeId() == null ? null : state.activeId().toString(), null, state.schedules()));
    }

    @Override
    public CustomBindingsStateDto customBindings(String username) {
        log.trace("customBindings({})", username);
        return currentData().customBindings().state();
    }

    @Override
    public CustomBindingSave<CustomBindingDto> createCustomBinding(String username, CustomBindingRequest request) {
        log.trace("createCustomBinding({})", username);
        CustomBindingSave<CustomBindingDto> result = currentData().customBindings().create(request);
        if (result.ok()) publishCustomBindings(username);
        return result;
    }

    @Override
    public CustomBindingSave<CustomBindingSaveResult> updateCustomBinding(String username, UUID id, CustomBindingRequest request) {
        log.trace("updateCustomBinding({}, {})", username, id);
        CustomBindingSave<CustomBindingSaveResult> result = currentData().customBindings().update(id, request);
        if (result.ok()) publishCustomBindings(username);
        return result;
    }

    @Override
    public CustomBindingSave<List<CustomBindingScheduleDto>> saveCustomBindingSchedules(String username, UUID id,
                                                                                      CustomBindingSchedulesRequest schedules) {
        log.trace("saveCustomBindingSchedules({}, {})", username, id);
        CustomBindingSave<List<CustomBindingScheduleDto>> result = currentData().customBindings()
                .saveSchedules(id, schedules.known(), schedules.slots());
        if (result.ok()) publishCustomBindings(username);
        return result;
    }

    @Override
    public int deleteCustomBinding(String username, UUID id) {
        log.trace("deleteCustomBinding({}, {})", username, id);
        MockCustomBindings store = currentData().customBindings();
        boolean wasActive = id.equals(store.state().activeId());
        int status = store.delete(id);
        if (status == NO_CONTENT) {
            if (wasActive) eventPublisher.publishEvent(new CustomBindingChangedEvent(username, null));
            publishCustomBindings(username);
        }
        return status;
    }

    @Override
    public ActivationOutcome activateCustomBinding(String username, UUID id) {
        log.trace("activateCustomBinding({}, {})", username, id);
        if (!currentData().customBindings().activate(id)) return ActivationOutcome.NOT_FOUND;
        eventPublisher.publishEvent(new CustomBindingChangedEvent(username, id.toString()));
        return ActivationOutcome.APPLIED;
    }

    @Override
    public int deactivateCustomBinding(String username) {
        log.trace("deactivateCustomBinding({})", username);
        currentData().customBindings().deactivate();
        eventPublisher.publishEvent(new CustomBindingChangedEvent(username, null));
        return NO_CONTENT;
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto> gameEventRules(String username, UUID bindingId) {
        log.trace("gameEventRules({}, {})", username, bindingId);
        return currentData().gameEvents().state(bindingId);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto> addGameEventRule(String username, UUID bindingId, fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest request) {
        log.trace("addGameEventRule({}, {})", username, bindingId);
        return currentData().gameEvents().add(bindingId, request);
    }

    @Override
    public int deleteGameEventRule(String username, UUID bindingId, UUID ruleId) {
        log.trace("deleteGameEventRule({}, {}, {})", username, bindingId, ruleId);
        return currentData().gameEvents().delete(bindingId, ruleId);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> gameEventRoutes(String username, UUID bindingId) {
        log.trace("gameEventRoutes({}, {})", username, bindingId);
        MockData data = currentData();
        return data.gameEvents().routes(bindingId, gameName(data, bindingId), eventDestinations(data));
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> setGameEventRoute(String username, UUID bindingId, fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest request) {
        log.trace("setGameEventRoute({}, {})", username, bindingId);
        MockData data = currentData();
        return data.gameEvents().setRoute(bindingId, gameName(data, bindingId), request, eventDestinations(data));
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> resetGameEventRoute(String username, UUID bindingId, fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest request) {
        log.trace("resetGameEventRoute({}, {})", username, bindingId);
        MockData data = currentData();
        return data.gameEvents().resetRoute(bindingId, request, eventDestinations(data));
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> defaultEventRoutes(String username) {
        log.trace("defaultEventRoutes({})", username);
        MockData data = currentData();
        return data.gameEvents().defaults(eventDestinations(data));
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> setDefaultEventRoute(String username, fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest request) {
        log.trace("setDefaultEventRoute({})", username);
        MockData data = currentData();
        return data.gameEvents().setDefault(request, eventDestinations(data));
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> resetDefaultEventRoute(String username, fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest request) {
        log.trace("resetDefaultEventRoute({})", username);
        MockData data = currentData();
        return data.gameEvents().resetDefault(request, eventDestinations(data));
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.GsiSetupDto> gsiSetup(String username) {
        log.trace("gsiSetup({})", username);
        return new CustomBindingSave<>(200, currentData().gameEvents().gsiSetup(), null);
    }

    @Override
    public int regenerateGsiToken(String username) {
        log.trace("regenerateGsiToken({})", username);
        currentData().gameEvents().regenerateGsiToken();
        return 204;
    }

    @Override
    public CustomBindingSave<String> gsiConfigFile(String username, String game) {
        log.trace("gsiConfigFile({}, {})", username, game);
        String file = currentData().gameEvents().gsiConfigFile(game);
        return file == null ? new CustomBindingSave<>(404, null, null) : new CustomBindingSave<>(200, file, null);
    }

    /** The card's game, named in the usages of a webhook; null for a card the mock does not hold. */
    private static String gameName(MockData data, UUID bindingId) {
        BindingDto binding = data.bindingById(bindingId.toString());
        return binding == null ? null : binding.sourceName();
    }

    /** The member's webhooks, their Twitchat widget (connected with OBS) and their enabled Twitchat actions. */
    private static MockGameEvents.Destinations eventDestinations(MockData data) {
        return new MockGameEvents.Destinations(data.webhooks().state(data.isPremium(), true).webhooks(),
                data.obsConnection() != null, type -> data.getTwitchatEvents().getOrDefault(type, List.of()).stream()
                .anyMatch(fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto::enabled));
    }

    @Override
    public fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto webhooks(String username) {
        log.trace("webhooks({})", username);
        MockData data = currentData();
        return data.webhooks().state(data.isPremium(), true);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto> createWebhook(String username, fr.enimaloc.catapult.common.dto.webhook.WebhookRequest request) {
        log.trace("createWebhook({})", username);
        MockData data = currentData();
        return data.webhooks().create(request, data.isPremium());
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.webhook.WebhookDto> updateWebhook(String username, UUID id, fr.enimaloc.catapult.common.dto.webhook.WebhookRequest request) {
        log.trace("updateWebhook({}, {})", username, id);
        return currentData().webhooks().update(id, request);
    }

    @Override
    public WebhookDeletion deleteWebhook(String username, UUID id) {
        log.trace("deleteWebhook({}, {})", username, id);
        return currentData().webhooks().delete(id);
    }

    @Override
    public CustomBindingSave<fr.enimaloc.catapult.common.dto.webhook.WebhookSecretDto> regenerateWebhookSecret(String username, UUID id) {
        log.trace("regenerateWebhookSecret({}, {})", username, id);
        return currentData().webhooks().regenerateSecret(id);
    }

    @Override
    public int testWebhook(String username, UUID id, fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest request) {
        log.trace("testWebhook({}, {})", username, id);
        return currentData().webhooks().test(id, request);
    }

    @Override
    public List<fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto> webhookDeliveries(String username, UUID id) {
        log.trace("webhookDeliveries({}, {})", username, id);
        return currentData().webhooks().deliveries(id);
    }

    @Override
    public ApiTokenStatusDto apiTokenStatus() {
        MockData current = currentData();
        return current == null ? null : current.customBindings().tokenStatus();
    }

    @Override
    public ApiClient.Result<ApiTokenCreatedDto> regenerateApiToken() {
        MockData current = currentData();
        return current == null ? new ApiClient.Result<>(401, null) : new ApiClient.Result<>(200, current.customBindings().regenerateToken());
    }

    @Override
    public int revokeApiToken() {
        MockData current = currentData();
        if (current == null) return 401;
        current.customBindings().revokeToken();
        return NO_CONTENT;
    }

    @Override
    public ApiTokenStatusDto readApiTokenStatus() {
        MockData current = currentData();
        return current == null ? null : current.customBindings().readTokenStatus();
    }

    @Override
    public ApiClient.Result<ApiTokenCreatedDto> regenerateReadApiToken() {
        MockData current = currentData();
        return current == null ? new ApiClient.Result<>(401, null)
                : new ApiClient.Result<>(200, current.customBindings().regenerateReadToken());
    }

    @Override
    public int revokeReadApiToken() {
        MockData current = currentData();
        if (current == null) return 401;
        current.customBindings().revokeReadToken();
        return NO_CONTENT;
    }
}
