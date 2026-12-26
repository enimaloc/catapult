package fr.enimaloc.catapult.api.channel;

import fr.enimaloc.catapult.api.ApiPaths;
import fr.enimaloc.catapult.api.ApiUserResolver;
import fr.enimaloc.catapult.common.dto.channel.BindingTitleRequest;
import fr.enimaloc.catapult.common.dto.emergency.ChannelEmergencyDto;
import fr.enimaloc.catapult.common.dto.channel.CclSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.CclToggleRequest;
import fr.enimaloc.catapult.common.dto.channel.DeleteAccountRequest;
import fr.enimaloc.catapult.common.dto.channel.IgnoredToggleRequest;
import fr.enimaloc.catapult.common.dto.channel.IncompleteFallbackRequest;
import fr.enimaloc.catapult.common.dto.channel.NoGameSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.ObsSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.RaidSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.TwitchatBranchRequest;
import fr.enimaloc.catapult.common.dto.channel.RetroAchievementsApiKeyRequest;
import fr.enimaloc.catapult.common.dto.channel.RetroAchievementsUsernameRequest;
import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.dto.channel.BlizzardRegionRequest;
import fr.enimaloc.catapult.common.dto.channel.BlizzardWowMainRequest;
import fr.enimaloc.catapult.common.dto.channel.ChessUsernameRequest;
import fr.enimaloc.catapult.common.dto.channel.SpeedrunApiKeyRequest;
import fr.enimaloc.catapult.common.dto.channel.SpeedrunUsernameRequest;
import fr.enimaloc.catapult.common.dto.channel.SteamTokenRequest;
import fr.enimaloc.catapult.common.dto.channel.SteamTokenSharingRequest;
import fr.enimaloc.catapult.common.dto.channel.TitleSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.TwSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.UpdateBindingRequest;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatSettingsBody;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatSettingsResponse;
import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.domain.twitchat.TwitchatWidgetSettings;
import fr.enimaloc.catapult.service.account.AccountService;
import fr.enimaloc.catapult.service.account.BotToggleService;
import fr.enimaloc.catapult.service.account.ChannelAccountActions;
import fr.enimaloc.catapult.service.account.ChannelSettingsService;
import fr.enimaloc.catapult.service.binding.ChannelDashboardActions;
import fr.enimaloc.catapult.service.binding.RaidRestoreGateService;
import fr.enimaloc.catapult.service.emergency.EmergencyStopService;
import fr.enimaloc.catapult.service.emergency.EmergencyViews;
import fr.enimaloc.catapult.service.title.StreamTitleService;
import fr.enimaloc.catapult.service.notification.TwitchatEventActionService;
import fr.enimaloc.catapult.service.notification.TwitchatEventDispatcher;
import fr.enimaloc.catapult.service.notification.TwitchatWidgetSettingsService;
import fr.enimaloc.catapult.service.retroachievements.RetroAchievementsAccountService;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.blizzard.BlizzardAccountService;
import fr.enimaloc.catapult.service.riot.RiotAccountService;
import fr.enimaloc.catapult.common.dto.channel.RiotAccountRequest;
import fr.enimaloc.catapult.service.faceit.FaceitAccountService;
import fr.enimaloc.catapult.common.dto.channel.FaceitNicknameRequest;
import fr.enimaloc.catapult.service.chess.ChessAccountService;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardRegion;
import fr.enimaloc.catapult.service.speedrun.SpeedrunAccountService;
import fr.enimaloc.catapult.service.steam.SteamPersonalTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a channel's dashboard changes: its bindings and settings ({@code @authz.canAccessChannel}, the owner or one of
 * its moderators) and its owner-only settings, Twitchat and account actions ({@code @authz.ownsChannel}). The raid
 * settings' experiment gate stays in the body. The rule sits on each handler, not on the class: a class-level one
 * would also guard {@link #onInvalidTwitchatPayloads}, which has no {@code userId}, and turn every refused Twitchat
 * payload into a 404.
 */
@Slf4j
@RestController
@RequestMapping(ApiPaths.USER)
@RequiredArgsConstructor
public class ApiChannelActionsController {

    private final ApiUserResolver userResolver;
    private final ChannelDashboardActions dashboardActions;
    private final BotToggleService botToggleService;
    private final ChannelSettingsService settingsService;
    private final SteamPersonalTokenService steamTokenService;
    private final AccountService accountService;
    private final ChannelAccountActions accountActions;
    private final TwitchatWidgetSettingsService twitchatWidgetSettingsService;
    private final TwitchatEventActionService twitchatEventActionService;
    private final TwitchatEventDispatcher twitchatEventDispatcher;
    private final EmergencyViews emergencyViews;
    private final EmergencyStopService emergencyStopService;
    private final SpeedrunAccountService speedrunAccountService;
    private final RetroAchievementsAccountService retroAchievementsAccountService;
    /** Absent unless {@code battlenet.enabled}: the Blizzard routes are then a 404. */
    private final Optional<BlizzardAccountService> blizzardAccountService;
    private final fr.enimaloc.catapult.service.bungie.BungieLinkService bungieLinkService;
    private final RiotAccountService riotAccountService;
    private final FaceitAccountService faceitAccountService;
    private final ChessAccountService chessAccountService;
    private final fr.enimaloc.catapult.service.osu.OsuLinkService osuLinkService;
    private final fr.enimaloc.catapult.service.hypixel.HypixelAccountService hypixelAccountService;
    private final fr.enimaloc.catapult.service.supercell.SupercellAccountService supercellAccountService;


    // ── Binding actions ───────────────────────────────────────────────────────

    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PutMapping("/bindings/{bindingId}/ccl-enabled")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void toggleCclEnabled(
            @PathVariable UUID userId,
            @PathVariable UUID bindingId,
            @RequestBody CclToggleRequest body) {

        dashboardActions.toggleCcl(userResolver.user(userId), bindingId, body.enabled());
    }

    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PutMapping("/bindings/{bindingId}/ignored")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void toggleIgnored(
            @PathVariable UUID userId,
            @PathVariable UUID bindingId,
            @RequestBody IgnoredToggleRequest body) {

        dashboardActions.toggleIgnored(userResolver.user(userId), bindingId, body.ignored());
    }

    /** The binding's game is now private on Steam, its streamer (or a moderator) says; a no-op on another's binding. */
    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PostMapping("/bindings/{bindingId}/steam-private-ack")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acknowledgeSteamPrivate(@PathVariable UUID userId, @PathVariable UUID bindingId) {
        dashboardActions.acknowledgeSteamPrivate(userResolver.user(userId), bindingId);
    }

    /** Blank or null: back to the channel-wide title; refused (403) outside the stream.title experiment. */
    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PutMapping("/bindings/{bindingId}/title")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setBindingTitle(
            @PathVariable UUID userId,
            @PathVariable UUID bindingId,
            @RequestBody BindingTitleRequest body) {

        dashboardActions.setTitle(userResolver.user(userId), bindingId, body.title());
    }

    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @DeleteMapping("/bindings/{bindingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBinding(
            @PathVariable UUID userId,
            @PathVariable UUID bindingId) {

        dashboardActions.delete(userResolver.user(userId), bindingId);
    }

    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PatchMapping("/bindings/{bindingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateBinding(
            @PathVariable UUID userId,
            @PathVariable UUID bindingId,
            @RequestBody UpdateBindingRequest body) {

        dashboardActions.update(userResolver.user(userId), bindingId, body);
    }

    // ── Settings ──────────────────────────────────────────────────────────────

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/settings/bot/toggle")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void toggleBot(
            @PathVariable UUID userId) {

        UserAccount user = userResolver.user(userId);
        botToggleService.setBotEnabled(user, !user.isBotEnabled());
    }

    /** The channel's bot state, its own emergency stops and the global ones on the providers it uses. */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @GetMapping("/emergency")
    public ChannelEmergencyDto emergency(
            @PathVariable UUID userId) {

        return emergencyViews.channel(userResolver.user(userId));
    }

    /** Lifts the channel's own stops and withdraws its reports; a global stop stays. */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/emergency/resume")
    public Map<String, Boolean> resumeEmergency(
            @PathVariable UUID userId) {

        UserAccount user = userResolver.user(userId);
        return Map.of("lifted", emergencyStopService.liftChannel(user, user.getTwitchUsername()));
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @GetMapping("/settings/twitchat")
    public TwitchatSettingsResponse getTwitchatSettings(
            @PathVariable UUID userId) {

        UserAccount channelUser = userResolver.user(userId);
        var settings = twitchatWidgetSettingsService.getOrCreate(channelUser);
        return twitchatResponse(channelUser, settings);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/twitchat")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveTwitchatSettings(
            @PathVariable UUID userId,
            @RequestBody TwitchatSettingsBody body) {

        UserAccount channelUser = userResolver.user(userId);
        twitchatWidgetSettingsService.updateSettings(channelUser, body.enabled(), body.obsHost(), body.obsPort(), body.obsPassword());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/obs")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveObsSettings(
            @PathVariable UUID userId,
            @RequestBody ObsSettingsRequest body) {

        UserAccount channelUser = userResolver.user(userId);
        twitchatWidgetSettingsService.updateSettings(channelUser, body.enabled(), body.host(), body.port(), body.password());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/twitchat/branch")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveTwitchatBranch(
            @PathVariable UUID userId,
            @RequestBody TwitchatBranchRequest body) {

        UserAccount channelUser = userResolver.user(userId);
        try {
            twitchatWidgetSettingsService.updateBranch(channelUser, body.branch());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/settings/twitchat/regenerate")
    public TwitchatSettingsResponse regenerateTwitchatToken(
            @PathVariable UUID userId) {

        UserAccount channelUser = userResolver.user(userId);
        var settings = twitchatWidgetSettingsService.regenerateToken(channelUser);
        return twitchatResponse(channelUser, settings);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @GetMapping("/twitchat-events")
    public Map<String, List<TwitchatEventActionDto>> twitchatEvents(
            @PathVariable UUID userId) {
        UserAccount channelUser = userResolver.user(userId);
        Map<String, List<TwitchatEventActionDto>> result = new LinkedHashMap<>();
        twitchatEventActionService.all(channelUser).forEach((type, actions) -> result.put(type.name(), actions.stream()
                .map(a -> new TwitchatEventActionDto(a.getAction(), a.getMode().name(), a.getDataJson(), a.isEnabled()))
                .toList()));
        return result;
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/twitchat-events/{eventType}/actions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveTwitchatEvent(
            @PathVariable UUID userId, @PathVariable String eventType,
            @RequestBody List<TwitchatEventActionDto> body) {
        UserAccount channelUser = userResolver.user(userId);
        twitchatEventActionService.replace(channelUser, parseEventType(eventType), body);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/twitchat-events/{eventType}/test")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void testTwitchatEvent(
            @PathVariable UUID userId, @PathVariable String eventType,
            @RequestBody List<TwitchatEventActionDto> body) {
        UserAccount channelUser = userResolver.user(userId);
        twitchatEventDispatcher.sendTest(channelUser, parseEventType(eventType), body);
    }

    private static TwitchatNotificationEventType parseEventType(String raw) {
        try {
            return TwitchatNotificationEventType.valueOf(raw);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown event type: " + raw);
        }
    }

    // ── Game detection ───────────────────────────────────────────────────────

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/game/recheck")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void recheckGame(
            @PathVariable UUID userId) {

        dashboardActions.recheckGame(userResolver.user(userId));
    }

    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PutMapping("/settings/ccl")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveCclSettings(
            @PathVariable UUID userId,
            @RequestBody CclSettingsRequest body) {

        settingsService.saveCcl(userResolver.user(userId), body);
    }

    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PutMapping("/settings/tws")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveTwSettings(
            @PathVariable UUID userId,
            @RequestBody TwSettingsRequest body) {

        settingsService.saveTws(userResolver.user(userId), body);
    }

    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PutMapping("/settings/no-game")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveNoGameSettings(
            @PathVariable UUID userId,
            @RequestBody NoGameSettingsRequest body) {

        settingsService.saveNoGame(userResolver.user(userId), body);
    }

    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PutMapping("/settings/incomplete-fallback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveIncompleteFallbackSettings(
            @PathVariable UUID userId,
            @RequestBody IncompleteFallbackRequest body) {

        settingsService.saveIncompleteFallback(userResolver.user(userId), body);
    }

    /** 0 or null turns it off; refused (403) while the channel isn't in the {@value RaidRestoreGateService#EXPERIMENT_KEY} experiment. */
    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PutMapping("/settings/raid")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveRaidSettings(
            @PathVariable UUID userId,
            @RequestBody RaidSettingsRequest body) {

        settingsService.saveRaid(userResolver.user(userId), body);
    }

    /** Refused (403) while the channel isn't in the {@value StreamTitleService#EXPERIMENT_KEY} experiment. */
    @PreAuthorize("@authz.canAccessChannel(#userId)")
    @PutMapping("/settings/title")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveTitleSettings(
            @PathVariable UUID userId,
            @RequestBody TitleSettingsRequest body) {

        settingsService.saveTitle(userResolver.user(userId), body);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/steam-personal-token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveSteamPersonalToken(
            @PathVariable UUID userId,
            @RequestBody SteamTokenRequest body) {

        steamTokenService.save(userResolver.user(userId), body);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/steam-personal-token/sharing")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateSteamTokenSharing(
            @PathVariable UUID userId,
            @RequestBody SteamTokenSharingRequest body) {

        steamTokenService.updateSharing(userResolver.user(userId), body.shared());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/steam-personal-token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSteamPersonalToken(
            @PathVariable UUID userId) {

        steamTokenService.delete(userResolver.user(userId));
    }

    /** 400 when speedrun.com does not know the name, 503 when it cannot be asked. */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/speedrun/username")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveSpeedrunUsername(
            @PathVariable UUID userId,
            @RequestBody SpeedrunUsernameRequest body) {

        speedrunAccountService.saveUsername(userResolver.user(userId), body.username());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/speedrun/username")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSpeedrunUsername(
            @PathVariable UUID userId) {

        speedrunAccountService.deleteUsername(userResolver.user(userId));
    }

    /** The key is in the body only; 400 when speedrun.com refuses it, 503 when it cannot be asked. */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/speedrun/api-key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveSpeedrunApiKey(
            @PathVariable UUID userId,
            @RequestBody SpeedrunApiKeyRequest body) {

        speedrunAccountService.saveApiKey(userResolver.user(userId), body.apiKey());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/speedrun/api-key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSpeedrunApiKey(
            @PathVariable UUID userId) {

        speedrunAccountService.deleteApiKey(userResolver.user(userId));
    }

    /** 400 for an unknown region, 404 without a Battle.net link (or without Battle.net on this instance). */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/blizzard/region")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveBlizzardRegion(
            @PathVariable UUID userId,
            @RequestBody BlizzardRegionRequest body) {

        blizzard().setRegion(userResolver.user(userId), body.region());
    }

    /** 400 when the region is unknown or the character is not one of the imported ones. */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/blizzard/wow-main")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveBlizzardWowMain(
            @PathVariable UUID userId,
            @RequestBody BlizzardWowMainRequest body) {

        BlizzardRegion region = BlizzardRegion.parse(body.region())
                .orElseThrow(() -> new ApiProblem(ErrorCode.BAD_REQUEST, "Unknown Blizzard region"));
        blizzard().setWowMain(userResolver.user(userId), region, body.characterId());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/blizzard/wow-characters")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBlizzardWowCharacters(
            @PathVariable UUID userId) {

        blizzard().deleteWowCharacters(userResolver.user(userId));
    }

    /** Unlinks the owner's Bungie.net account (nothing linked: nothing to do), and forgets their cached stats. */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/bungie")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBungieLink(
            @PathVariable UUID userId) {

        bungieLinkService.unlink(userResolver.user(userId));
    }

    /** Unlinks the owner's osu! account (nothing linked: nothing to do), and forgets their cached stats. */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/osu")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOsuLink(
            @PathVariable UUID userId) {

        osuLinkService.unlink(userResolver.user(userId));
    }

    /**
     * 400 for a malformed entry, an unknown Minecraft name or an account that never joined Hypixel; 429 when the
     * member's refreshes are spent (the check calls Hypixel); 503 when Hypixel or Mojang cannot be asked (down, or
     * the source off: no key in the pool).
     */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/hypixel/account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveHypixelAccount(
            @PathVariable UUID userId,
            @RequestBody fr.enimaloc.catapult.common.dto.channel.HypixelAccountRequest body) {

        hypixelAccountService.save(userResolver.user(userId), body == null ? null : body.player());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/hypixel/account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteHypixelAccount(
            @PathVariable UUID userId) {

        hypixelAccountService.delete(userResolver.user(userId));
    }

    /**
     * {@code game}: clash-of-clans, clash-royale or brawl-stars. 400 for an unknown game, a malformed tag or a tag no
     * player has in that game; 429 when the member's refreshes are spent (the check calls Supercell); 503 when
     * Supercell cannot be asked (down, or the source off: no key of that game in the pool).
     */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/supercell/{game}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveSupercellAccount(
            @PathVariable UUID userId,
            @PathVariable String game,
            @RequestBody fr.enimaloc.catapult.common.dto.channel.SupercellAccountRequest body) {

        supercellAccountService.save(userResolver.user(userId), game, body == null ? null : body.tag());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/supercell/{game}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSupercellAccount(
            @PathVariable UUID userId,
            @PathVariable String game) {

        supercellAccountService.delete(userResolver.user(userId), game);
    }

    private BlizzardAccountService blizzard() {
        return blizzardAccountService.orElseThrow(
                () -> new ApiProblem(ErrorCode.NOT_FOUND, "Blizzard settings are not available"));
    }

    /**
     * 400 for a malformed Riot ID, an unknown platform or a Riot ID Riot does not know; 503 when Riot cannot be asked
     * (down, the source off, or no key of the pool for the platform).
     */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/riot/account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveRiotAccount(
            @PathVariable UUID userId,
            @RequestBody RiotAccountRequest body) {

        riotAccountService.save(userResolver.user(userId), body.riotId(), body.platform());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/riot/account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRiotAccount(
            @PathVariable UUID userId) {

        riotAccountService.delete(userResolver.user(userId));
    }

    /**
     * 400 for a malformed nickname or one FACEIT does not know; 503 when FACEIT cannot be asked (down, the source
     * off, or no key in the pool).
     */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/faceit/nickname")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveFaceitNickname(
            @PathVariable UUID userId,
            @RequestBody FaceitNicknameRequest body) {

        faceitAccountService.save(userResolver.user(userId), body.nickname());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/faceit/nickname")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteFaceitNickname(
            @PathVariable UUID userId) {

        faceitAccountService.delete(userResolver.user(userId));
    }

    /** 400 when RetroAchievements does not know the name, 503 when it cannot be asked (or no key can ask it). */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/retroachievements/username")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveRetroAchievementsUsername(
            @PathVariable UUID userId,
            @RequestBody RetroAchievementsUsernameRequest body) {

        retroAchievementsAccountService.saveUsername(userResolver.user(userId), body.username());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/retroachievements/username")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRetroAchievementsUsername(
            @PathVariable UUID userId) {

        retroAchievementsAccountService.deleteUsername(userResolver.user(userId));
    }

    /** The key is in the body only; 400 when RetroAchievements refuses it or no name is declared, 503 when down. */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/retroachievements/api-key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveRetroAchievementsApiKey(
            @PathVariable UUID userId,
            @RequestBody RetroAchievementsApiKeyRequest body) {

        retroAchievementsAccountService.saveApiKey(userResolver.user(userId), body.apiKey());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/retroachievements/api-key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRetroAchievementsApiKey(
            @PathVariable UUID userId) {

        retroAchievementsAccountService.deleteApiKey(userResolver.user(userId));
    }

    /**
     * 400 when Chess.com does not know the name (or the account is closed), 429 when the member's refreshes
     * are spent, 503 when it cannot be asked.
     */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/chess/chesscom")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveChesscomUsername(
            @PathVariable UUID userId,
            @RequestBody ChessUsernameRequest body) {

        chessAccountService.saveChesscom(userResolver.user(userId), body.username());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/chess/chesscom")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteChesscomUsername(
            @PathVariable UUID userId) {

        chessAccountService.deleteChesscom(userResolver.user(userId));
    }

    /**
     * 400 when Lichess does not know the name (or the account is closed), 429 when the member's refreshes
     * are spent, 503 when it cannot be asked.
     */
    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PutMapping("/settings/chess/lichess")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveLichessUsername(
            @PathVariable UUID userId,
            @RequestBody ChessUsernameRequest body) {

        chessAccountService.saveLichess(userResolver.user(userId), body.username());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/settings/chess/lichess")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteLichessUsername(
            @PathVariable UUID userId) {

        chessAccountService.deleteLichess(userResolver.user(userId));
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @PostMapping("/deletion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(
            @PathVariable UUID userId,
            @RequestBody DeleteAccountRequest body) {

        accountActions.requestDeletion(userResolver.user(userId), body.confirmUsername());
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/deletion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelDeletion(
            @PathVariable UUID userId) {

        UserAccount channelUser = userResolver.user(userId);
        accountService.cancelAccountDeletion(channelUser);
    }

    @PreAuthorize("@authz.ownsChannel(#userId)")
    @DeleteMapping("/oauth-tokens/{provider}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnectProvider(
            @PathVariable UUID userId,
            @PathVariable String provider) {

        UserAccount channelUser = userResolver.user(userId);
        OAuthToken.Provider disconnected = OAuthToken.Provider.valueOf(provider.toUpperCase());
        accountActions.disconnect(channelUser, disconnected);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static TwitchatSettingsResponse twitchatResponse(UserAccount channel, TwitchatWidgetSettings settings) {
        return new TwitchatSettingsResponse(settings.isEnabled(), settings.getObsHost(), settings.getObsPort(),
                settings.getObsPasswordEncrypted() != null, channel.getWidgetToken().toString());
    }
}
