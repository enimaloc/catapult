package fr.enimaloc.catapult.service;

import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsRefreshDto;
import fr.enimaloc.catapult.common.dto.InvitePageData;
import fr.enimaloc.catapult.common.dto.UserInfoResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import fr.enimaloc.catapult.service.http.ApiClient;
import fr.enimaloc.catapult.service.http.ApiError;
import fr.enimaloc.catapult.common.dto.*;
import fr.enimaloc.catapult.common.dto.admin.LearnedRateLimitCorrectionDto;
import fr.enimaloc.catapult.common.dto.admin.LearnedRateLimitDto;
import fr.enimaloc.catapult.common.dto.admin.AdminMemberDto;
import fr.enimaloc.catapult.common.dto.admin.AdminMembersPage;
import fr.enimaloc.catapult.common.dto.admin.AdminCclPage;
import fr.enimaloc.catapult.common.dto.admin.AdminNotificationCreateBody;
import fr.enimaloc.catapult.common.dto.admin.DtddProposalDto;
import fr.enimaloc.catapult.common.dto.admin.AdminMemberSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.FlagKeyDto;
import fr.enimaloc.catapult.common.dto.admin.GroupSummaryDto;
import fr.enimaloc.catapult.common.dto.admin.SocialLinkDto;
import fr.enimaloc.catapult.common.dto.admin.SocialLinkRequest;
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
import fr.enimaloc.catapult.common.dto.admin.BgsCallRequest;
import fr.enimaloc.catapult.common.dto.admin.BgsCallResult;
import fr.enimaloc.catapult.common.dto.admin.BgsServiceDto;
import fr.enimaloc.catapult.common.dto.admin.MinecraftDeviceCodeDto;
import fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.BattleNetLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.EpicLinkStateResponse;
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
import fr.enimaloc.catapult.common.dto.notification.NotificationSnapshotDto;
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
import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelListResponse;
import fr.enimaloc.catapult.common.dto.channel.ChannelPageData;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingStatusDto;
import fr.enimaloc.catapult.common.dto.channel.SearchResponse;
import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
import fr.enimaloc.catapult.common.dto.connect.LinkStateResponse;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatValidationError;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatSettingsResponse;
import fr.enimaloc.catapult.common.dto.debug.ClientExchangeBatch;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetConfig;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetAccessResponse;

public interface ApiService {
    TokenResponse exchangeCode(String code);
    ChannelListResponse channelList();
    ChannelPageData channelPage(String username, int page, String status, String source);
    int toggleBot(String username);
    int recheckGame(String username);
    int cclToggle(String username, String bindingId, boolean enabled);
    int ignoredToggle(String username, String bindingId, boolean ignored);
    /** The binding's game is now private on Steam, its streamer says (the admin's advice); catapult-api's status. */
    int steamPrivateAck(String username, String bindingId);
    /**
     * A game's own stream title, blank for the channel-wide one; catapult-api's answer (204, or 400/403/404), its
     * problem kept (a TEMPLATE_INVALID's problems, for the page to tell).
     */
    ApiClient.Result<Void> bindingTitle(String username, String bindingId, String title);
    int deleteBinding(String username, String bindingId);
    Object searchGames(String username, String q);
    int updateBinding(String username, String bindingId, String twitchGameId, String twitchGameName, java.util.Set<String> ccls);
    int saveTws(String bindingId, java.util.Set<String> tws);
    int resetTws(String bindingId);
    /** Why the caller's binding has its TWs, as the detection tells it now; null when it isn't theirs or catapult-api fails. */
    fr.enimaloc.catapult.common.dto.channel.TwDetailsDto twDetails(String bindingId);
    int resetBinding(String bindingId);
    int toggleTwEnabled(String bindingId, boolean enabled);
    int saveSteamToken(String username, String token, boolean shared);
    int steamTokenSharing(String username, boolean shared);
    int deleteSteamToken(String username);

    /**
     * Declares {@code speedrunName} as the channel owner's speedrun.com name; catapult-api's status: 400 when
     * speedrun.com does not know it, 503 when it cannot be asked.
     */
    int saveSpeedrunUsername(String username, String speedrunName);
    int deleteSpeedrunUsername(String username);
    /** Saves the owner's personal speedrun.com key (never logged); 400 when speedrun.com refuses it, 503 when unreachable. */
    int saveSpeedrunApiKey(String username, String apiKey);
    int deleteSpeedrunApiKey(String username);
    /**
     * Declares {@code raName} as the channel owner's RetroAchievements name; catapult-api's status: 400 when
     * RetroAchievements does not know it, 503 when it cannot be asked.
     */
    int saveRetroAchievementsUsername(String username, String raName);

    /**
     * Declares {@code nickname} as the channel owner's FACEIT nickname; catapult-api's status: 400 when malformed or
     * unknown to FACEIT, 503 when FACEIT cannot be asked.
     */
    int saveFaceitNickname(String username, String nickname);

    int deleteFaceitNickname(String username);

    /**
     * Declares {@code riotId} ({@code gameName#tagLine}) on the League of Legends {@code platform} as the channel
     * owner's; catapult-api's status: 400 when malformed or unknown to Riot, 503 when Riot cannot be asked.
     */
    int saveRiotAccount(String username, String riotId, String platform);

    int deleteRiotAccount(String username);
    int deleteRetroAchievementsUsername(String username);
    /** Saves the owner's personal RetroAchievements key (never logged); 400 when refused, 503 when unreachable. */
    int saveRetroAchievementsApiKey(String username, String apiKey);
    int deleteRetroAchievementsApiKey(String username);
    /** Sets the region of the owner's Battle.net account (400 for an unknown one, 404 without a Battle.net link). */
    int saveBlizzardRegion(String username, String region);
    /** Picks the imported World of Warcraft character {@code characterId} of {@code region} as the owner's main (400 when not one). */
    int saveBlizzardWowMain(String username, String region, long characterId);
    /** Forgets the owner's imported World of Warcraft characters and their main. */
    int deleteBlizzardWowCharacters(String username);
    /**
     * Declares {@code player} (a Minecraft name or UUID) as the channel owner's account for Hypixel; catapult-api's
     * status: 400 when malformed, unknown or never on Hypixel, 429 when their refreshes are spent, 503 when Hypixel
     * cannot be asked.
     */
    int saveHypixelAccount(String username, String player);

    int deleteHypixelAccount(String username);

    /**
     * Declares {@code tag} as the channel owner's player in the Supercell {@code game} ({@code clash-of-clans},
     * {@code clash-royale}, {@code brawl-stars}); catapult-api's status: 400 when the game is unknown or the tag
     * malformed or no player's, 429 when their refreshes are spent, 503 when Supercell cannot be asked.
     */
    int saveSupercellAccount(String username, String game, String tag);

    int deleteSupercellAccount(String username, String game);

    /** Unlinks the owner's Bungie.net account and forgets their Destiny 2 stats. */
    int deleteBungieLink(String username);
    /**
     * Declares {@code name} as the channel owner's account on chess site {@code site} ({@code chesscom} or
     * {@code lichess}); catapult-api's status: 400 when the site does not know it, 503 when it cannot be asked.
     */
    int saveChessUsername(String username, String site, String name);
    int deleteChessUsername(String username, String site);
    /** Unlinks the owner's osu! account and forgets their osu! stats. */
    int deleteOsuLink(String username);
    int refreshSteamProfileCache(String username);
    LinkStateResponse minecraftStatus(String username);
    int minecraftEnroll(String username, String name);
    int minecraftSync(String username);
    int minecraftDisconnect(String username);
    /** The logged-in member's own Battle.net link; null when logged out or catapult-api fails. */
    BattleNetLinkStateResponse battleNetStatus(String username);
    /** The logged-in member's own Ankama link; null when logged out or catapult-api fails. */
    AnkamaLinkStateResponse ankamaStatus(String username);
    /**
     * Links the member to the Ankama account {@code nameTag} ({@code Pseudo#1234}): catapult-api's status and, on a
     * refusal, its problem (a 409 carries the reason, {@code FULL} or {@code ALREADY_LINKED}); 401 when logged out,
     * 502 when unreachable.
     */
    ApiClient.Result<AnkamaLinkStateResponse> ankamaEnroll(String username, String nameTag);
    /** Has the Ankama bot send its invitation again; catapult-api's status, 401 when logged out, 502 when unreachable. */
    int ankamaResend(String username);
    /** Unlinks the member's Ankama account; catapult-api's status (204), 401 when logged out, 502 when unreachable. */
    int ankamaDisconnect(String username);
    /** The logged-in member's own Epic link; null when logged out or catapult-api fails. */
    EpicLinkStateResponse epicStatus(String username);
    /**
     * Has the Epic bot send its friend request again; catapult-api's status, 401 when logged out, 502 when
     * unreachable.
     */
    int epicResend(String username);
    /** Unlinks the member's Epic account; catapult-api's status (204), 401 when logged out, 502 when unreachable. */
    int epicDisconnect(String username);
    /** Unlinks the member's Battle.net account; catapult-api's status (204), 401 when logged out, 502 when unreachable. */
    int battleNetDisconnect(String username);
    /** Unlinks the channel's Xbox account; catapult-api's status (204; 403 not the owner), 502 when unreachable. */
    int xboxDisconnect(String username);
    /** The logged-in user's OBS connection; null when logged out or OBS isn't enabled. */
    TwitchatWidgetConfig obsConnection();
    /**
     * The OBS connection of the widget {@code token} (anonymous), on Twitchat branch "auto";
     * null when the token is unknown, the widget is off, or catapult-api is unreachable.
     */
    TwitchatWidgetConfig widgetObsConfig(UUID token);
    /**
     * The owner of the widget {@code token} and whether it is on (anonymous): catapult-api's status
     * (404 unknown), 502 when unreachable; the body only on a 200.
     */
    ApiClient.Result<TwitchatWidgetAccessResponse> widgetAccess(UUID token);
    /**
     * Records {@code batch}, the OBS and Twitchat exchanges seen by the page of {@code userId} (the logged-in member),
     * in their debug journal: catapult-api's status (204 recorded, 409 not in debug mode, 400 no batch or over its
     * limits), 401 without a member, 502 when unreachable.
     */
    ApiClient.Result<Void> postClientDebugExchanges(UUID userId, ClientExchangeBatch batch);
    /**
     * Records {@code batch}, the exchanges seen by the OBS widget {@code token} (anonymous), in its owner's debug
     * journal: catapult-api's status (as {@link #postClientDebugExchanges}, and 404 for no enabled widget), 502 when
     * unreachable.
     */
    ApiClient.Result<Void> postWidgetClientDebugExchanges(UUID token, ClientExchangeBatch batch);
    /** The channel's Twitchat widget settings (the owner's); null when refused or unreachable. */
    TwitchatSettingsResponse twitchatSettings(String username);
    /**
     * Replaces the OBS widget link's token: catapult-api's status (403 refused, 404...), 502 when
     * unreachable; the body carries the new settings on success, null otherwise.
     */
    ApiClient.Result<TwitchatSettingsResponse> regenerateTwitchatWidget(String username);
    int saveObsSettings(String username, boolean enabled, String host, Integer port, String password);
    /** "auto" or one of TwitchatData.SUPPORTED_BRANCHES. */
    int saveTwitchatBranch(String username, String branch);
    int saveCclSettings(String username, boolean enabled, java.util.Set<String> blockedCcls);
    int saveTwSettings(String username, boolean enabled, java.util.Set<String> blockedTws);
    UserSettingsDto channelSettings(String username);
    /** The binding of the game the channel plays now (the OBS dock's); null when there is none or on failure. */
    BindingDto currentBinding(String username);
    /** The logged-in streamer's enabled chat commands, to move to another chat bot; empty on failure. */
    java.util.List<fr.enimaloc.catapult.common.dto.chatcommand.EnabledChatCommandDto> enabledChatCommands();
    /**
     * {@code title}: the stream title sent with it, null to leave it as it is, blank to clear it; catapult-api's
     * answer, its problem kept (a TEMPLATE_INVALID's problems), 502 when unreachable.
     */
    ApiClient.Result<Void> saveNoGameSettings(String username, String twitchGameId, String twitchGameName, java.util.Set<String> ccls,
                             boolean applyOnStreamStart, boolean applyOnNoGame, boolean applyOnStreamEnd, String title);
    /** {@code title}: as the "no game" card's; answered as it is. */
    ApiClient.Result<Void> saveIncompleteFallbackSettings(String username, String twitchGameId, String twitchGameName,
                                       java.util.Set<String> ccls, String title);
    /** How recent (1..120 minutes) a game an outgoing raid puts back, null or 0 for off; catapult-api's status, 502 when unreachable. */
    int saveRaidSettings(String username, Integer restoreGameMinutes);
    /** A title field's text as it would be sent now; null when catapult-api refuses or can't be reached. */
    fr.enimaloc.catapult.common.dto.channel.TitlePreviewDto previewTitle(String username,
            fr.enimaloc.catapult.common.dto.channel.TitlePreviewRequest request);
    /**
     * Whether Catapult sets the stream title, and the channel-wide template; catapult-api's answer, its problem kept
     * (a TEMPLATE_INVALID's problems), 502 when unreachable.
     */
    ApiClient.Result<Void> saveTitleSettings(String username, boolean enabled, String template);
    /** The channel's installed and active Twitch extensions, for the layout menus; empty on failure. */
    fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto twitchExtensions(String username);
    /** Saves a game binding's extension layout (empty: keep); catapult-api's status (204, or 400/403/404). */
    int saveBindingExtensions(String username, String bindingId, java.util.List<fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto> slots);
    /** Saves a custom binding's extension layout; catapult-api's status (204, or 400/403/404). */
    int saveCustomBindingExtensions(String username, UUID id, java.util.List<fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto> slots);
    /** Saves the no-game fallback's extension layout; catapult-api's status. */
    int saveNoGameExtensions(String username, java.util.List<fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto> slots);
    /** Saves the incomplete-game fallback's extension layout; catapult-api's status. */
    int saveIncompleteFallbackExtensions(String username, java.util.List<fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto> slots);
    DtddMappingStatusDto dtddMappingStatus(String username);
    SearchResponse dtddSearch(String q);
    int dtddValidate(String igdbId);
    int dtddPropose(String igdbId, Long dtddId, String reason);
    /** The logged-in user's account id (the subject of their JWT); null when logged out. */
    java.util.UUID currentUserId();
    /** Whether the logged-in user is a Catapult admin; false when logged out. */
    boolean isAdmin();
    /** Every event's Twitchat payloads, by event name. */
    java.util.Map<String, java.util.List<TwitchatEventActionDto>> twitchatEvents(String username);
    /** Replaces an event's payloads; the validation errors, empty when saved. */
    java.util.List<TwitchatValidationError> saveTwitchatEvent(String username, String eventType, java.util.List<TwitchatEventActionDto> payloads);
    /** Sends payloads as edited, saved or not; the validation errors, empty when sent. */
    java.util.List<TwitchatValidationError> testTwitchatEvent(String username, String eventType, java.util.List<TwitchatEventActionDto> payloads);
    /** Runs the Catapult action behind a Twitchat button's token; false when used or expired. */
    boolean executeTwitchatAction(String token);

    // --- admin: members (catapult-api refuses them to anyone but an admin) ---
    /** One page (50) of the members matching {@code q} (blank: all), and whether each one is live. */
    AdminMembersPage adminMembers(String q, int page);
    /** Up to 20 members matching {@code q}, for a picker; none for a blank one, null when unavailable. */
    List<AdminMemberDto> adminSearchMembers(String q);
    int adminToggleMemberBot(java.util.UUID memberId);
    int adminUnlinkMemberSteam(java.util.UUID memberId);
    /** Leaves the account inactive, without Twitch identity nor bot. */
    int adminUnlinkMemberTwitch(java.util.UUID memberId);
    /** Makes the member the account posting chat command replies, in place of the previous one. */
    int adminPromoteMemberToSystem(java.util.UUID memberId);
    int adminDeleteMember(java.util.UUID memberId);
    /** Grants the member premium until {@code until} (the last premium day); null means no end date. */
    int adminGrantMemberPremium(java.util.UUID memberId, java.time.LocalDate until);
    int adminRevokeMemberPremium(java.util.UUID memberId);
    // --- admin: a member's debug mode ---
    /** The member's debug mode; null when it was never on or catapult-api fails. */
    fr.enimaloc.catapult.common.dto.admin.MemberDebugStateDto memberDebug(java.util.UUID memberId);
    /** Turns the member's debug mode on; {@code revealSecrets} false masks the secrets in what is recorded. */
    int enableMemberDebug(java.util.UUID memberId, boolean revealSecrets, double replayRate);
    int disableMemberDebug(java.util.UUID memberId);
    /** Deletes everything recorded for the member. */
    int clearMemberDebug(java.util.UUID memberId);
    /** One page of the member's recorded exchanges, newest first; null when catapult-api fails. */
    AdminPage<fr.enimaloc.catapult.common.dto.admin.DebugExchangeSummaryDto> memberDebugExchanges(java.util.UUID memberId, DebugExchangeFilter filter, int page);
    fr.enimaloc.catapult.common.dto.admin.DebugExchangeDto memberDebugExchange(java.util.UUID memberId, java.util.UUID exchangeId);
    /** The services the member's exchanges were with, for the filter. */
    List<String> memberDebugServices(java.util.UUID memberId);
    /** The experiments observable on the member in debug mode; null when catapult-api fails. */
    fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto memberObservations(java.util.UUID memberId);
    /** Observes the variant beside the member's effective one; a 409's body says why it was refused. */
    ApiClient.Result<fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.Refusal> observeMemberVariant(
            java.util.UUID memberId, String experimentKey, String variantKey);
    int stopMemberObservation(java.util.UUID memberId, String experimentKey, String variantKey);
    int resumeMemberObservation(java.util.UUID memberId, String experimentKey, String variantKey);
    /** Forces the member's variant of the experiment (an observation of that same variant stops). */
    ApiClient.Result<fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto.Refusal> setMemberEffectiveVariant(
            java.util.UUID memberId, String experimentKey, java.util.UUID variantId);
    /** Whether the logged-in member is in debug mode, and their replay rate; null when catapult-api could not tell. */
    fr.enimaloc.catapult.common.dto.MyDebugDto myDebug();

    // --- a member's dry run (Catapult then changes nothing on their channel) ---
    /** Puts the member in dry run: catapult-api's status (409 already in it, 404 unknown member), 502 when unreachable. */
    int enableMemberDryRun(java.util.UUID memberId);
    /** Takes the member out of dry run (a no-op when not in it): catapult-api's status, 502 when unreachable. */
    int disableMemberDryRun(java.util.UUID memberId);
    /** Whether the logged-in member is in dry run, and since when; null when catapult-api could not tell or nobody is. */
    fr.enimaloc.catapult.common.dto.DryRunStateDto myDryRun();
    /** The logged-in member's own way out of dry run: catapult-api's status, 401 logged out, 502 when unreachable. */
    int disableMyDryRun();
    /**
     * The logged-in member's way back into the dry run they switched off: catapult-api's status (409 without that
     * right or already in it), 401 logged out, 502 when unreachable.
     */
    int enableMyDryRun();
    /** Copies the chosen parts of a member's data onto another member. */
    int adminMigrateMember(java.util.UUID memberId, java.util.UUID targetId,
                            boolean settings, boolean getters, boolean bindings);

    // --- admin: CCL, caches and data tabs (catapult-api refuses them to anyone but an admin) ---

    /** Twitch's CCLs and the IGDB descriptors they map to; null when catapult-api fails. */
    AdminCclPage adminCcl();
    /** Reloads the CCLs from Twitch: catapult-api's status (204), 502 when unreachable. */
    int adminRefreshCcl();
    /** Maps a CCL to IGDB descriptors: catapult-api's status (204; the mock's 404 for an unknown CCL), 502 when unreachable. */
    int adminSaveCclMappings(String cclId, java.util.Set<Long> igdbDescriptorIds);

    /** catapult-api's in-memory caches; null when it fails. */
    List<CacheSummaryDto> adminCaches();
    /** One page of a cache's entries matching {@code q} (all when blank); null when it fails or the cache is unknown. */
    AdminPage<CacheEntryDto> adminCacheEntries(String name, String q, int page);
    /** A cache entry and the record behind it; null when catapult-api fails. */
    CacheEntryDetailDto adminCacheEntry(String name, String key);
    /** Evicts a cache entry: catapult-api's status (204; 400 read-only cache; 404), 502 when unreachable. */
    int adminDeleteCacheEntry(String name, String key);

    /** The drops campaigns catapult-api last read from ttvdrops; null when catapult-api fails. */
    AdminDropsDto adminDrops();
    /** Refreshes the drops now: 200 with the outcome (a ttvdrops failure too), 409 while one runs, 502 unreachable. */
    AdminCall<AdminDropsRefreshDto> adminRefreshDrops();

    /** The repositories the data tab can browse; null when catapult-api fails. */
    List<RepoSummaryDto> adminDataRepos();
    /** One page of a repository's rows matching {@code q}; null when it fails or the repository is unknown. */
    AdminPage<Map<String, Object>> adminDataRows(String repo, String q, int page);
    /** One row, its collection relations included; null when it fails or there is no such row. */
    Map<String, Object> adminDataRow(String repo, String id);
    /** catapult-api's status (201; 400 invalid value), 502 when unreachable. */
    int adminCreateDataRow(String repo, Map<String, String> fields);
    /** catapult-api's status (200; 400 invalid value; 404), 502 when unreachable. */
    int adminUpdateDataRow(String repo, String id, Map<String, String> fields);
    /** catapult-api's status (204; 404; 409 still referenced), 502 when unreachable. */
    int adminDeleteDataRow(String repo, String id);

    // --- well-known files: served to anyone, edited from the admin page ---

    /** The file configured at {@code path}: catapult-api's answer (200 / 404), 502 when unreachable. */
    WellKnownContent wellKnown(WellKnownLocation location, String path);
    /** SchemaStore's schema for {@code path}; null when none or catapult-api fails. */
    String adminWellKnownSchema(String path);
    /** The configured well-known files; null when catapult-api fails. */
    List<WellKnownFileDto> adminWellKnownFiles();
    /** One configured file with its content; null when it fails or there is none. */
    WellKnownFileDetailDto adminWellKnownFile(long id);
    /** IANA's registry (live or catapult-api's bundled copy); null when catapult-api fails. */
    IanaRegistryDto adminIanaRegistry();
    /** catapult-api's status (201; 400 invalid; 409 path taken), 502 when unreachable. */
    int adminCreateWellKnownFile(WellKnownFileRequest request);
    /** catapult-api's status (200; 400; 404; 409), 502 when unreachable. */
    int adminUpdateWellKnownFile(long id, WellKnownFileRequest request);
    /** catapult-api's status (204; 404), 502 when unreachable. */
    int adminDeleteWellKnownFile(long id);

    // --- meta tags: added to every page, edited from the admin page ---

    /** The configured meta tags (read without the session, as every page shows them); null when catapult-api fails. */
    List<fr.enimaloc.catapult.common.dto.admin.MetaTagDto> metaTags();
    /** catapult-api's status (201; 400 invalid or reserved key; 409 key taken), 502 when unreachable. */
    int adminCreateMetaTag(fr.enimaloc.catapult.common.dto.admin.MetaTagRequest request);
    /** catapult-api's status (200; 400; 404; 409), 502 when unreachable. */
    int adminUpdateMetaTag(long id, fr.enimaloc.catapult.common.dto.admin.MetaTagRequest request);
    /** catapult-api's status (204; 404), 502 when unreachable. */
    int adminDeleteMetaTag(long id);

    // --- the gated platforms open to everyone: listed on the landing page ---

    /**
     * The gated platforms' ids ({@code battlenet}, {@code ankama}) whose experiment is fully enabled (read without the
     * session); null when catapult-api fails.
     */
    List<String> launchedPlatforms();

    // --- social links: shown in the footer of every page, edited from the admin page ---

    /** The visible social links in order (read without the session, as every page shows them); null when catapult-api fails. */
    List<SocialLinkDto> socialLinks();
    /** Every social link, hidden ones included; null when catapult-api fails. */
    List<SocialLinkDto> adminSocialLinks();
    /** catapult-api's status (201; 400 invalid link), 502 when unreachable. */
    int adminCreateSocialLink(SocialLinkRequest request);
    /** catapult-api's status (200; 400; 404), 502 when unreachable. */
    int adminUpdateSocialLink(long id, SocialLinkRequest request);
    /** catapult-api's status (204; 404), 502 when unreachable. */
    int adminDeleteSocialLink(long id);
    /** catapult-api's status (200; 400 ids not the exact set of links), 502 when unreachable. */
    int adminOrderSocialLinks(List<Long> ids);

    /** The logged-in member's premium status and what each tier gets; null when catapult-api fails. */
    PremiumStatusDto premiumStatus();

    // --- notifications and broadcasts ---

    /** The bell's content: the newest notifications and the unread count; null when catapult-api fails. */
    NotificationSnapshotDto notificationSnapshot();
    /** One page (20, newest first) of the logged-in user's notifications; null when catapult-api fails. */
    AdminPage<NotificationDto> notifications(int page);
    /** catapult-api's status (204; 404), 502 when unreachable. */
    int markNotificationRead(UUID id);
    /** catapult-api's status (204), 502 when unreachable. */
    int markAllNotificationsRead();
    /** The channels the logged-in member also receives notifications through, besides the site; null when catapult-api fails. */
    NotificationChannelsDto notificationChannels();
    /** Replaces those channels; catapult-api's status (204), 502 when unreachable. */
    int saveNotificationChannels(java.util.Set<NotificationChannel> channels);
    /** The new features (NewFeatures keys) the logged-in user has opened; null when catapult-api fails. */
    List<String> seenFeatures();
    /** catapult-api's status (204; 400 malformed key), 502 when unreachable. */
    int markFeatureSeen(String key);
    /** One page (20, newest first) of every notification sent; null when catapult-api fails. */
    AdminPage<AdminNotificationDto> adminNotifications(int page);
    /** catapult-api's status (201; 400 invalid), 502 when unreachable. */
    default int adminCreateNotification(AdminNotificationCreateBody body) {
        return adminSendNotification(body).status();
    }
    /**
     * {@link #adminCreateNotification} with, for an audience reached by one send ({@code EXPERIMENT} and
     * {@code CHAT_COMMANDS}), how many members were told; the count is null otherwise.
     */
    ApiClient.Result<Integer> adminSendNotification(AdminNotificationCreateBody body);
    /**
     * How many members an experiment's participants audience reaches (all of its variants when
     * {@code variantId} is null); null when unknown or catapult-api fails.
     */
    Long adminNotificationAudienceCount(UUID experimentId, UUID variantId);
    /** catapult-api's status (204; 404), 502 when unreachable. */
    int adminDeleteNotification(UUID id);
    /**
     * The sanitized HTML catapult-api renders for a Markdown body, with its status (200; 400 empty
     * body; 404 an older catapult-api without the route), 502 when unreachable or answered without HTML.
     */
    ApiClient.Result<String> adminPreviewNotification(String body);
    /**
     * A token logged in as the member {@code username}, which catapult-api mints for an admin, with its
     * status (200; 404 unknown; 403 not active, the admin themself or a system account); 502 when
     * unreachable or answered without a token.
     */
    ApiClient.Result<String> adminImpersonate(String username);
    /** The DTDD mapping proposals with {@code status} (PENDING, APPROVED, REJECTED), oldest first; null when catapult-api fails. */
    List<DtddProposalDto> adminDtddProposals(String status);
    /** catapult-api's status (204; 404 unknown; 409 already resolved), 502 when unreachable. */
    int adminApproveDtddProposal(UUID id);
    /** As {@link #adminApproveDtddProposal}; the reason is sent only when not blank. */
    int adminRejectDtddProposal(UUID id, String reason);
    /** One page of the admin game mappings, last changed first; null when catapult-api fails. */
    AdminPage<GameMappingDto> adminGameMappings(int page);
    /** One page of the detected games still missing a mapping, most streamers first; null when catapult-api fails. */
    AdminPage<DetectedGameDto> adminMissingGameMappings(int page);
    /** The games detected on {@code sourceType} matching {@code q} (20 at most); null when catapult-api fails. */
    List<DetectedGameDto> adminDetectedGames(String sourceType, String q);
    /** The Twitch categories matching {@code q}, with the box art as catapult-api returns it; null when catapult-api fails. */
    List<TwitchCategoryDto> adminSearchCategories(String q);
    /** The IGDB games matching {@code q} (name, release year, cover), for the mapping form's IGDB picker; null when catapult-api fails. */
    List<IgdbGameOption> adminSearchIgdbGames(String q);
    /** catapult-api's status (201; 400 MANUAL platform, missing ID or category; 409 already mapped) and result, 502 when unreachable. */
    ApiClient.Result<GameMappingResult> adminCreateGameMapping(GameMappingRequest request);
    /** catapult-api's status (200; 400 as for a creation; 404 unknown) and result, 502 when unreachable. */
    ApiClient.Result<GameMappingResult> adminUpdateGameMapping(UUID id, GameMappingRequest request);
    /** catapult-api's status (200; 404 unknown) and result (no mapping), 502 when unreachable. */
    ApiClient.Result<GameMappingResult> adminDeleteGameMapping(UUID id, boolean applyLive);
    /** The Battle.net game variants, by game then key; null when catapult-api fails. */
    List<BattleNetGameVariantDto> adminBattleNetGameVariants();
    /** catapult-api's status (201; 400 invalid; 409 key already used by the game) and variant, 502 when unreachable. */
    ApiClient.Result<BattleNetGameVariantDto> adminCreateBattleNetGameVariant(BattleNetGameVariantRequest request);
    /** catapult-api's status (200; 400 invalid or game/key changed; 404 unknown) and variant, 502 when unreachable. */
    ApiClient.Result<BattleNetGameVariantDto> adminUpdateBattleNetGameVariant(UUID id,
                                                                              BattleNetGameVariantRequest request);
    /** catapult-api's status (204; 404 unknown), 502 when unreachable. */
    ApiClient.Result<Void> adminDeleteBattleNetGameVariant(UUID id);

    /** The DTDD caches' sizes and stale entries, the keys' quotas and the bulk refetch; null when catapult-api fails. */
    DtddCachesSummaryDto adminDtddCaches();
    /** One page of the cached DTDD topics matching {@code q}, the oldest first; null when catapult-api fails. */
    AdminPage<DtddTopicsCacheEntryDto> adminDtddTopicsCache(String q, int page);
    /** One page of the cached DTDD titles matching {@code q}, the oldest first; null when catapult-api fails. */
    AdminPage<DtddGameCacheEntryDto> adminDtddGamesCache(String q, int page);
    /** One page of the cached DTDD searches matching {@code q}, the oldest first; null when catapult-api fails. */
    AdminPage<DtddSearchCacheEntryDto> adminDtddSearchesCache(String q, int page);
    /**
     * Fetches a cached DTDD entry again ({@code kind}: topics, games, searches; {@code key}: the title's ID or the
     * search's query): catapult-api's status (200; 400 not an ID; 404 not cached; 502 DTDD gave nothing; 503 DTDD
     * off), 502 when unreachable.
     */
    int adminRefetchDtddCache(String kind, String key);
    /**
     * Everything the DTDD caches keep about an entry ({@code kind}: topics, games, searches; {@code key}: the title's
     * ID or the search's query); null when it isn't cached or catapult-api fails.
     */
    DtddCacheEntryDetailDto adminDtddCacheEntry(String kind, String key);
    /** catapult-api's status (202; 409 one runs already; 503 DTDD off) and the refetch, 502 when unreachable. */
    ApiClient.Result<DtddRefetchJobDto> adminStartDtddRefetch();
    /** catapult-api's status (200) and the refetch asked to stop, 502 when unreachable. */
    ApiClient.Result<DtddRefetchJobDto> adminCancelDtddRefetch();

    /** The rate limits catapult-api learned from the platforms' 429s, hosts then their routes; null when it fails. */
    List<LearnedRateLimitDto> adminRateLimits();
    /**
     * Corrects a learned rate limit ({@code id}: the scope's): catapult-api's status (200; 400 an invalid correction;
     * 404 unknown), 502 when unreachable.
     */
    int adminCorrectRateLimit(String id, LearnedRateLimitCorrectionDto correction);
    /** Forgets what was learned and corrected of a rate limit: catapult-api's status (200; 404 unknown), 502 when unreachable. */
    int adminResetRateLimit(String id);

    /** The member groups, with their member counts; null when catapult-api fails. */
    List<GroupSummaryDto> adminGroups();
    /** catapult-api's status (201; 400 blank key; 409 key already used), 502 when unreachable. */
    int adminCreateGroup(String key, String name, String description);
    /** catapult-api's status (204; 404 unknown group), 502 when unreachable. */
    int adminRenameGroup(UUID id, String name, String description);
    /** catapult-api's status (204; 404 unknown group), 502 when unreachable. */
    int adminDeleteGroup(UUID id);
    /** catapult-api's status (204; 404 unknown group or Twitch username), 502 when unreachable. */
    int adminAddGroupMember(UUID id, String twitchUsername);

    /** The experiments with their variants and rule counts; null when catapult-api fails. */
    List<ExperimentSummaryDto> adminExperiments();
    /** One experiment's variants, rules and overrides; null when unknown or catapult-api fails. */
    ExperimentSettingsDto adminExperiment(UUID id);
    /** The targeting tag keys members carry, with their values; null when catapult-api fails. */
    List<FlagKeyDto> adminFlagKeys();
    /** {@code action} is activate, pause, end or reassign; catapult-api's status (204; 404 unknown; 409 refused by the status), 502 when unreachable. */
    int adminExperimentAction(UUID id, String action);
    /** Sets the variants' weights by variant id; catapult-api's status (204; 404 unknown), 502 when unreachable. */
    int adminExperimentWeights(UUID id, Map<UUID, Integer> weights);

    /** What saving these weights would move; null when catapult-api fails. */
    ExperimentRebalanceDto adminExperimentWeightsPreview(UUID id, Map<UUID, Integer> weights);
    /** catapult-api's status (204; 404 unknown experiment), 502 when unreachable. */
    int adminAddExperimentRule(UUID id, ExperimentRuleRequest rule);
    /** catapult-api's status (204; 404 unknown experiment or rule), 502 when unreachable. */
    int adminDeleteExperimentRule(UUID id, UUID ruleId);
    /** catapult-api's status (204; 404 unknown experiment, Twitch username or variant of another experiment), 502 when unreachable. */
    int adminAddExperimentOverride(UUID id, ExperimentOverrideRequest override);
    /** catapult-api's status (204; 404 unknown experiment or override), 502 when unreachable. */
    int adminDeleteExperimentOverride(UUID id, UUID overrideId);
    /** One page (20) of the experiment's participants, filtered by variant (null = all) and login substring (null/blank = all), with every variant's count; null when unknown or catapult-api fails. */
    ExperimentAssignmentsDto adminExperimentAssignments(UUID id, UUID variantId, String q, int page);
    /** catapult-api's status (204; 400, 404, 409), 502 when unreachable. */
    int adminMoveExperimentAssignment(UUID id, UUID userId, UUID variantId);

    /** The whitelist, its entries, invitation settings and invites; null when catapult-api fails. */
    WhitelistPageDto adminWhitelist();
    /** Flips the whitelist; catapult-api's status (204), 502 when unreachable. */
    int adminToggleWhitelist();
    /** Adds a Twitch id (already listed changes nothing); catapult-api's status (204), 502 when unreachable. */
    int adminAddWhitelist(String twitchId);
    /** Removes a Twitch id (also an absent one); catapult-api's status (204), 502 when unreachable. */
    int adminDeleteWhitelist(String twitchId);
    /** Flips the invitations; catapult-api's status (204), 502 when unreachable. */
    int adminToggleInvites();
    /** Saves the invitation settings, a null cap meaning unlimited; catapult-api's status (204), 502 when unreachable. */
    int adminSaveInviteSettings(Integer globalMaxMembers, Integer defaultMaxUses, boolean defaultCanReinvite);
    /** Sets an invite's quota, null meaning the default; catapult-api's status (204), 502 when unreachable. */
    int adminSaveInviteQuota(UUID inviteId, Integer maxUses, Boolean canReinvite);

    /** One member, for the targeting view's header; null when unknown or catapult-api fails. */
    AdminMemberSummaryDto adminMember(UUID id);
    /** The member's custom flags and group keys; null when unknown or catapult-api fails. */
    MemberTargetingDto adminMemberTargeting(UUID id);
    /** Sets (or replaces) a custom flag; catapult-api's status (204; 400 blank key, 404 unknown member), 502 when unreachable. */
    int adminSetMemberFlag(UUID id, String key, String value);
    /** Deletes a custom flag; catapult-api's status (204, also for an absent flag; 404 unknown member), 502 when unreachable. */
    int adminDeleteMemberFlag(UUID id, String key);
    /** Adds the member to the group of that key; catapult-api's status (204; 404 unknown member or group), 502 when unreachable. */
    int adminAddMemberToGroup(UUID id, String groupKey);
    /** Removes the member from the group; catapult-api's status (204; 404 unknown group), 502 when unreachable. */
    int adminRemoveMemberFromGroup(UUID id, UUID groupId);
    /** catapult-api's status (202; 400 invalid; 429 rate-limited), 502 when unreachable. */
    int adminBroadcast(BroadcastRequestDto body);

    // --- account deletion ---

    /** The logged-in account as catapult-api validates it (status, deletion request time); null when it fails. */
    UserInfoResponse accountInfo();
    /**
     * Whether catapult-api still accepts the session's JWT: its status (2xx yes; 401/403 no), 502 when
     * unreachable, which tells nothing about the JWT.
     */
    int validateSession();
    /** Days between a deletion request and the account's removal; 7 when catapult-api gives none. */
    int accountDeletionDelayDays();
    /**
     * Asks for the channel's deletion: catapult-api's status (204; 400 when {@code confirmUsername} is not
     * the channel's, deleting nothing; 403 not the caller's channel), 502 when unreachable.
     */
    int deleteAccount(String username, String confirmUsername);
    /** Cancels a pending deletion: catapult-api's status (204), 502 when unreachable. */
    int cancelAccountDeletion(String username);

    // --- member invitations ---

    /** The member's invite code, link and redemptions (canInvite false without the right); null when catapult-api fails. */
    InvitePageData invitePage();
    /**
     * Replaces the member's invite code: catapult-api's status, with the page holding the new code (no body
     * from a catapult-api that answers 204), 502 when unreachable.
     */
    ApiClient.Result<InvitePageData> regenerateInvite();

    /** A provider's shared API keys, masked; null when catapult-api fails. */
    ApiKeysPageDto adminApiKeys(ApiKeyProvider provider);
    /** Adds a key (an already listed one changes nothing); catapult-api's status (204; 400 invalid format), 502 when unreachable. */
    int adminAddApiKey(ApiKeyProvider provider, String apiKey);
    /** Removes the key of that id; catapult-api's status (204; 404 unknown), 502 when unreachable. */
    int adminDeleteApiKey(ApiKeyProvider provider, String keyId);
    /** Reloads the provider's keys into its rotator; catapult-api's status (204), 502 when unreachable. */
    int adminRefreshApiKeys(ApiKeyProvider provider);

    /** The osu! OAuth application set on catapult-api (client id, never the secret); null when it fails. */
    fr.enimaloc.catapult.common.dto.admin.OsuCredentialsData adminOsuCredentials();
    /** Sets it (a blank secret keeps the one set); catapult-api's status (204; 400 malformed), 502 when unreachable. */
    int adminSaveOsuCredentials(String clientId, String clientSecret);
    /** Removes it (the osu! source and login go off); catapult-api's status (204), 502 when unreachable. */
    int adminDeleteOsuCredentials();

    /** The Bungie.net application set on catapult-api (client id, key masked, never the secret); null when it fails. */
    fr.enimaloc.catapult.common.dto.admin.BungieCredentialsData adminBungieCredentials();
    /** Sets it (a blank secret or key keeps the one set); catapult-api's status (204; 400 malformed), 502 when unreachable. */
    int adminSaveBungieCredentials(String clientId, String clientSecret, String apiKey);
    /** Removes it (the Bungie source and login go off); catapult-api's status (204), 502 when unreachable. */
    int adminDeleteBungieCredentials();

    /** The Minecraft service accounts; null when catapult-api fails (Minecraft disabled included). */
    List<AccountDto> adminMinecraftAccounts();
    /** PATCHes an account ({@code enabled}, {@code friendLimitReached}); catapult-api's status (200; 404 unknown), 502 when unreachable. */
    int adminPatchMinecraftAccount(UUID id, Map<String, Object> patch);
    /** Deletes an account; catapult-api's status (204; 409 while users are linked to it; 404 unknown), 502 when unreachable. */
    int adminDeleteMinecraftAccount(UUID id);
    /**
     * Starts a Microsoft device-code flow: status 200 with the code, else catapult-api's status and its
     * problem when it gave one (Microsoft's AADSTS answer is the {@code upstream} of a refusal), 502 when unreachable.
     */
    MinecraftDeviceCodeStart adminMinecraftDeviceCode();

    /** A device-code start: the code when {@code status} is 200, else null and catapult-api's problem (may be null). */
    record MinecraftDeviceCodeStart(int status, MinecraftDeviceCodeDto code, ApiError error) {}
    /**
     * Polls the device code to enrol a new account:
     * 202 while it isn't confirmed yet, 200 with the account once it is, else the error; 502 when unreachable.
     */
    ApiClient.Result<Map<String, Object>> adminCreateMinecraftAccount(String deviceCode);
    /** Polls the device code to re-authenticate the account, answered like {@link #adminCreateMinecraftAccount}. */
    ApiClient.Result<Map<String, Object>> adminReauthMinecraftAccount(UUID id, String deviceCode);

    /** The Battle.net bot accounts; null when catapult-api fails (Battle.net disabled included). */
    List<BattleNetAccountDto> adminBattleNetAccounts();
    /**
     * Stores a bot account and starts its first login: catapult-api's status (202; 400 refused), 502 when unreachable.
     * The credentials travel in the request body only.
     */
    int adminCreateBattleNetAccount(String email, String password);
    /** Submits the 2FA code of a login waiting for one: 202; 409 when none is waiting; 404 unknown; 502 when unreachable. */
    int adminSubmitBattleNetCode(UUID id, String code);
    /** Re-runs the account's login: 202; 409 while a login is running; 404 unknown; 502 when unreachable. */
    int adminReauthBattleNetAccount(UUID id);
    /** PATCHes a bot ({@code fillOrder}, {@code enabled}, {@code password}, {@code friendLimitReached}): 200; 409; 404; 502. */
    int adminPatchBattleNetAccount(UUID id, Map<String, Object> patch);
    /** Deletes a bot account: 204; 404 unknown; 502 when unreachable. */
    int adminDeleteBattleNetAccount(UUID id);

    /** The BGS services and methods an admin's free call can name; null when they can't be read. */
    List<BgsServiceDto> adminBgsMethods();

    /** An admin's free BGS call on a bot's ready session (409 busy or no session, 400 invalid body). */
    AdminCall<BgsCallResult> adminBgsCall(UUID id, BgsCallRequest request);

    /**
     * An admin call's HTTP status, its body on a 2xx (null when it has none) and the {@code {"error": message}} text
     * catapult-api answered a refusal with (null when it gave none).
     */
    record AdminCall<T>(int status, T body, String error) {
        public boolean ok() {
            return status >= 200 && status < 300;
        }
    }

    /** The Ankama bot pool; null when it can't be read (Ankama disabled in catapult-api, or unreachable). */
    List<AnkamaAccountDto> adminAnkamaAccounts();

    /** Starts an Ankama login: a new bot, or {@code accountId}'s re-authentication; the URL the admin opens. */
    AdminCall<AnkamaLoginStartDto> adminStartAnkamaLogin(UUID accountId);

    /** Finishes the login {@code loginId} with the address the admin pasted (it holds a one-time code: never logged). */
    AdminCall<AnkamaAccountDto> adminCompleteAnkamaLogin(UUID loginId, String redirectUrl);

    AdminCall<Void> adminSubmitAnkamaCode(UUID id, String code);

    int adminResendAnkamaCode(UUID id);

    AdminCall<AnkamaAccountDto> adminPatchAnkamaAccount(UUID id, Map<String, Object> patch);

    int adminDeleteAnkamaAccount(UUID id);

    /** The Epic bot pool with the page that gives a bot's code; null when it can't be read (Epic disabled in catapult-api, or unreachable). */
    EpicAccountsDto adminEpicAccounts();

    /**
     * Adds an Epic bot, or logs {@code accountId} in again, from what the admin pasted from Epic's code page (it holds a
     * one-time authorization code: never logged). A refusal carries catapult-api's message.
     */
    AdminCall<EpicAccountDto> adminAddEpicAccount(String pasted, UUID accountId);

    AdminCall<EpicAccountDto> adminPatchEpicAccount(UUID id, Map<String, Object> patch);

    int adminDeleteEpicAccount(UUID id);

    /** The trigger warning definitions, by sort order; null when catapult-api fails. */
    List<TwDefinitionDto> adminTws();
    /** One definition; null when unknown or when catapult-api fails. */
    TwDefinitionDto adminTw(String id);
    /** Creates a definition; catapult-api's status (201), 502 when unreachable. */
    int adminCreateTw(String id, String label, int sortOrder);
    /** Starts a background rebuild of the mappings; catapult-api's status (202; 503 when trigger warnings are off), 502 when unreachable. */
    int adminRebuildTws(TwRebuild mode);
    /** The TWs' recalculation running or last run; null when catapult-api fails. */
    fr.enimaloc.catapult.common.dto.admin.TwRebuildStatusDto adminTwRebuildStatus();
    /** Asks the running recalculation to stop: catapult-api's status (200; 503 TWs disabled), 502 when unreachable. */
    int adminCancelTwRebuild();
    /** A definition's Steam keywords, sorted; null when unknown or when catapult-api fails. */
    List<String> adminTwKeywords(String id);
    /** A TW's DTDD topics with their least severe level and the levels known for each; null when catapult-api fails. */
    List<fr.enimaloc.catapult.common.dto.admin.TwDtddTopicDto> adminTwDtddTopics(String id);
    /**
     * Replaces a TW's DTDD topics, each with its least severe level ({@code minByTopic}: null or blank, any):
     * catapult-api's status (204), 502 when unreachable.
     */
    int adminSetTwDtddTopics(String id, Map<String, String> minByTopic);
    /** Adds a keyword (already there changes nothing); catapult-api's status (204), 502 when unreachable. */
    int adminAddTwKeyword(String id, String keyword);
    /** Removes a keyword (also an absent one); catapult-api's status (204), 502 when unreachable. */
    int adminRemoveTwKeyword(String id, String keyword);
    /** Tries the definition's saved Steam signals, and the draft keyword, on a Steam app; null on failure. */
    TwKeywordTestDto adminTestTwKeyword(String id, String appId, String draftKeyword);

    /** A card's help in {@code locale}'s language (catapult-api's own message bundles, HTML); null when catapult-api fails. */
    fr.enimaloc.catapult.common.dto.HelpContent help(String cardId, java.util.Locale locale);

    /**
     * Where the member's Steam-linking popup goes: Steam's OpenID login as catapult-api prepared it (the mock
     * links at once and answers its closing page); null when logged out or catapult-api fails.
     */
    String steamConnectUrl();
    /** Unlinks the member's Steam account; catapult-api's status (204), 502 when unreachable. */
    int steamDisconnect();
    /** catapult-api's public changelog, newest version first; null when it can't give it. */
    List<fr.enimaloc.catapult.dto.changelog.ChangelogSection> changelog();
    /** Whether catapult-api runs degraded, with the properties it changes; null when it can't say. */
    DegradedStatusDto degradedStatus();

    /** The active global emergency stops, for the banner; null when catapult-api can't say. */
    fr.enimaloc.catapult.common.dto.emergency.EmergencyStatusDto emergencyStatus();

    /** The channel's bot state, own stops and the global ones on its providers (owner only); null when refused or down. */
    fr.enimaloc.catapult.common.dto.emergency.ChannelEmergencyDto channelEmergency(String username);

    /** Lifts the channel's own emergency stops (owner only); catapult-api's status, 502 when unreachable. */
    int resumeChannelEmergency(String username);
    /** The emergency stops for the admin tab: the active ones, or (not {@code active}) the history; null when it fails. */
    List<fr.enimaloc.catapult.common.dto.emergency.EmergencyStopDto> adminEmergencyStops(boolean active);

    /** One page of the emergency reports, newest first; null when catapult-api fails. */
    List<fr.enimaloc.catapult.common.dto.emergency.EmergencyReportDto> adminEmergencyReports(int page);

    /** Stops a provider ({@code ALL}: every one) instance-wide until resumed; catapult-api's status, 502 when unreachable. */
    int adminEmergencyStop(String provider);

    /** Lifts the stops of a provider ({@code ALL}: every one); catapult-api's status, 502 when unreachable. */
    int adminEmergencyResume(String provider);

    /** Whether catapult-api answers and reports itself up (its health, asked without the session's bearer). */
    boolean apiAvailable();

    /** The owner's custom bindings; null when catapult-api fails or refuses (experiment closed to the channel). */
    fr.enimaloc.catapult.common.dto.binding.CustomBindingsStateDto customBindings(String username);
    /** Creates one; catapult-api's status (201, or 400/403/409) with the created binding on success. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.binding.CustomBindingDto> createCustomBinding(
            String username, fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest request);
    /** Saves an edit; catapult-api's status with how re-applying the active binding went on success. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.binding.CustomBindingSaveResult> updateCustomBinding(
            String username, UUID id, fr.enimaloc.catapult.common.dto.binding.CustomBindingRequest request);
    /**
     * Replaces the binding's schedule slots; the saved slots, or the refusal code (premium required, invalid, stale:
     * the slots are no longer those the list was edited from).
     */
    CustomBindingSave<java.util.List<fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto>> saveCustomBindingSchedules(
            String username, UUID id, fr.enimaloc.catapult.common.dto.binding.CustomBindingSchedulesRequest schedules);

    /** {@link #saveCustomBindingSchedules(String, UUID, fr.enimaloc.catapult.common.dto.binding.CustomBindingSchedulesRequest)}, unchecked. */
    default CustomBindingSave<java.util.List<fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto>> saveCustomBindingSchedules(
            String username, UUID id, java.util.List<fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleRequest> slots) {
        return saveCustomBindingSchedules(username, id,
                new fr.enimaloc.catapult.common.dto.binding.CustomBindingSchedulesRequest(null, slots));
    }
    /** catapult-api's status (204), 502 when unreachable. */
    int deleteCustomBinding(String username, UUID id);
    /** Makes the binding the active one, applying its category on Twitch. */
    ActivationOutcome activateCustomBinding(String username, UUID id);
    /** catapult-api's status (204), 502 when unreachable. */
    int deactivateCustomBinding(String username);

    /** A game card's event rules and the stats they can follow; catapult-api's status (403 closed, 404 unknown). */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto> gameEventRules(String username, UUID bindingId);
    /** Adds a rule to a game card; catapult-api's status (201, or 400/403/404/409) with the saved rule. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto> addGameEventRule(String username, UUID bindingId, fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest request);
    /** Deletes a rule of a game card; catapult-api's status. */
    int deleteGameEventRule(String username, UUID bindingId, UUID ruleId);
    /** Where a game card's events go, line by line; catapult-api's status (403 closed, 404 unknown card). */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> gameEventRoutes(String username, UUID bindingId);
    /** Ticks or unticks one destination of a card's line; catapult-api's status (400/403/404) with the new state. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> setGameEventRoute(String username, UUID bindingId, fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest request);
    /** Puts a card's fixed line back on its default; catapult-api's status with the new state. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> resetGameEventRoute(String username, UUID bindingId, fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest request);
    /** Where the events of every game (ALL_GAMES) and of an incomplete game (INCOMPLETE) go by default. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> defaultEventRoutes(String username);
    /** Ticks or unticks one destination of a default line; catapult-api's status with the new defaults. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> setDefaultEventRoute(String username, fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest request);
    /** Puts a default line back (INCOMPLETE follows ALL_GAMES again, ALL_GAMES sends nowhere). */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto> resetDefaultEventRoute(String username, fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest request);
    /** The owner's Game State Integration setup: token and last reception per game; 403 when the experiment is closed. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.gameevents.GsiSetupDto> gsiSetup(String username);
    /** Gives the owner a new Game State Integration token (the old file stops working); catapult-api's status. */
    int regenerateGsiToken(String username);
    /** The configuration file of a game ("cs2", "dota2"), made with the owner's token; catapult-api's status. */
    CustomBindingSave<String> gsiConfigFile(String username, String game);
    /** The owner's webhooks; null when catapult-api fails or refuses (experiment closed to the channel). */
    fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto webhooks(String username);
    /** Creates one; catapult-api's status (201, or 400/403/409) with the webhook and its secret, shown once. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto> createWebhook(String username, fr.enimaloc.catapult.common.dto.webhook.WebhookRequest request);
    /** Saves an edit (a null URL keeps the saved one); catapult-api's status with the saved webhook. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.webhook.WebhookDto> updateWebhook(String username, UUID id, fr.enimaloc.catapult.common.dto.webhook.WebhookRequest request);
    /** catapult-api's status (204), 502 when unreachable; a 409 says which cards still use the webhook. */
    WebhookDeletion deleteWebhook(String username, UUID id);
    /** A new signing secret, shown once. */
    CustomBindingSave<fr.enimaloc.catapult.common.dto.webhook.WebhookSecretDto> regenerateWebhookSecret(String username, UUID id);
    /** Queues a test delivery; catapult-api's status (202), 502 when unreachable. */
    int testWebhook(String username, UUID id, fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest request);
    /** The webhook's latest deliveries, newest first; null when catapult-api fails or refuses. */
    List<fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto> webhookDeliveries(String username, UUID id);
    /** Whether the logged-in member has a personal API token; null when catapult-api fails or refuses. */
    fr.enimaloc.catapult.common.dto.account.ApiTokenStatusDto apiTokenStatus();
    /** Replaces the personal API token; the body carries the new one, shown once, never logged or kept. */
    ApiClient.Result<fr.enimaloc.catapult.common.dto.account.ApiTokenCreatedDto> regenerateApiToken();
    /** catapult-api's status (204), 502 when unreachable. */
    int revokeApiToken();
    /** Whether the logged-in member has a read-only personal API token; null when catapult-api fails or refuses. */
    fr.enimaloc.catapult.common.dto.account.ApiTokenStatusDto readApiTokenStatus();
    /** Replaces the read-only personal API token; the body carries the new one, shown once, never logged or kept. */
    ApiClient.Result<fr.enimaloc.catapult.common.dto.account.ApiTokenCreatedDto> regenerateReadApiToken();
    /** catapult-api's status (204), 502 when unreachable. */
    int revokeReadApiToken();
}
