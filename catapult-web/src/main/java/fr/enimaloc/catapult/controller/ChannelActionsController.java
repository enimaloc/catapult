package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.channel.BindingTitleRequest;
import fr.enimaloc.catapult.common.dto.channel.CclSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.TitleSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.CclToggleRequest;
import fr.enimaloc.catapult.common.dto.channel.DeleteAccountRequest;
import fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto;
import fr.enimaloc.catapult.common.dto.channel.IgnoredToggleRequest;
import fr.enimaloc.catapult.common.dto.channel.IncompleteFallbackRequest;
import fr.enimaloc.catapult.common.dto.channel.NoGameSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.ObsSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.TwitchatBranchRequest;
import fr.enimaloc.catapult.common.dto.channel.ProposeRequest;
import fr.enimaloc.catapult.common.dto.channel.RaidSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.SaveBody;
import fr.enimaloc.catapult.common.dto.channel.SearchResponse;
import fr.enimaloc.catapult.common.dto.channel.BlizzardRegionRequest;
import fr.enimaloc.catapult.common.dto.channel.BlizzardWowMainRequest;
import fr.enimaloc.catapult.common.dto.channel.RetroAchievementsApiKeyRequest;
import fr.enimaloc.catapult.common.dto.channel.RetroAchievementsUsernameRequest;
import fr.enimaloc.catapult.common.dto.channel.FaceitNicknameRequest;
import fr.enimaloc.catapult.common.dto.channel.RiotAccountRequest;
import fr.enimaloc.catapult.common.dto.channel.ChessUsernameRequest;
import fr.enimaloc.catapult.common.dto.channel.SpeedrunApiKeyRequest;
import fr.enimaloc.catapult.common.dto.channel.SpeedrunUsernameRequest;
import fr.enimaloc.catapult.common.dto.channel.SteamTokenRequest;
import fr.enimaloc.catapult.common.dto.channel.SteamTokenSharingRequest;
import fr.enimaloc.catapult.common.dto.channel.TwitchExtensionsDto;
import fr.enimaloc.catapult.common.dto.channel.TwEnabledBody;
import fr.enimaloc.catapult.common.dto.channel.TwSettingsRequest;
import fr.enimaloc.catapult.common.dto.channel.UpdateBindingRequest;
import fr.enimaloc.catapult.common.dto.channel.ValidateRequest;
import fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.BattleNetLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.EpicLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.LinkStateResponse;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatSettingsResponse;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.http.ApiErrorText;
import fr.enimaloc.catapult.service.http.ApiClient;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Browser-facing mutation endpoints for the channel dashboard page. These exist because
 * the session JWT ApiClient authenticates with never reaches the browser (see ApiClient's
 * HttpSession lookup) — the browser can only call back into catapult-web itself, which
 * then forwards to catapult-api with the server-held JWT via ApiService. Each answers catapult-api's
 * outcome (see {@link ApiStatus}): 204 once done, its refusal or failure as is, 502 when unreachable,
 * so that the page can tell and put a switch back.
 */
@RestController
@RequiredArgsConstructor
public class ChannelActionsController {
    private final ApiService apiService;
    private final ApiErrorText errorText;

    @PostMapping("/channel/{username}/settings/bot")
    public ResponseEntity<Void> toggleBot(@PathVariable String username) {
        return ApiStatus.answer(apiService.toggleBot(username));
    }

    /**
     * Rechecks; the game now detected reaches the channel's streams as catapult-api's own event, on
     * every instance (never published from here: any member could then tell a channel's dashboards
     * anything, and only this instance's would hear it).
     */
    @PostMapping("/channel/{username}/game/recheck")
    public ResponseEntity<Void> recheckGame(@PathVariable String username) {
        return ApiStatus.answer(apiService.recheckGame(username));
    }

    @PostMapping("/channel/{username}/bindings/{bindingId}/ccl-toggle")
    public ResponseEntity<Void> cclToggle(@PathVariable String username, @PathVariable String bindingId,
                           @RequestBody CclToggleRequest body) {
        return ApiStatus.answer(apiService.cclToggle(username, bindingId, body.enabled()));
    }

    @PostMapping("/channel/{username}/bindings/{bindingId}/steam-private-ack")
    public ResponseEntity<Void> steamPrivateAck(@PathVariable String username, @PathVariable String bindingId) {
        return ApiStatus.answer(apiService.steamPrivateAck(username, bindingId));
    }

    @PostMapping("/channel/{username}/bindings/{bindingId}/ignored-toggle")
    public ResponseEntity<Void> ignoredToggle(@PathVariable String username, @PathVariable String bindingId,
                               @RequestBody IgnoredToggleRequest body) {
        return ApiStatus.answer(apiService.ignoredToggle(username, bindingId, body.ignored()));
    }

    @PostMapping("/channel/{username}/bindings/{bindingId}/title")
    public ResponseEntity<?> bindingTitle(@PathVariable String username, @PathVariable String bindingId,
                                          @RequestBody BindingTitleRequest body) {
        return ApiStatus.answer(apiService.bindingTitle(username, bindingId, body.title()), errorText);
    }

    @PostMapping("/channel/{username}/bindings/{bindingId}/delete")
    public ResponseEntity<Void> deleteBinding(@PathVariable String username, @PathVariable String bindingId) {
        return ApiStatus.answer(apiService.deleteBinding(username, bindingId));
    }

    @GetMapping("/channel/{username}/games/search")
    public Object searchGames(@PathVariable String username, @RequestParam(defaultValue = "") String q) {
        return apiService.searchGames(username, q);
    }

    @PostMapping("/channel/{username}/bindings/{bindingId}")
    public ResponseEntity<Void> updateBinding(@PathVariable String username, @PathVariable String bindingId,
                               @RequestBody UpdateBindingRequest body) {
        return ApiStatus.answer(apiService.updateBinding(username, bindingId, body.twitchGameId(), body.twitchGameName(), body.ccls()));
    }

    // Unlike the sibling binding endpoints above, the upstream ApiChannelTwController on
    // catapult-api is binding-scoped, not username-scoped, so these routes don't take
    // {username}.
    @PostMapping("/channel/bindings/{bindingId}/tws")
    public ResponseEntity<Void> saveTws(@PathVariable String bindingId, @RequestBody SaveBody body) {
        return ApiStatus.answer(apiService.saveTws(bindingId, body.tws()));
    }

    @PostMapping("/channel/bindings/{bindingId}/tws/reset")
    public ResponseEntity<Void> resetTws(@PathVariable String bindingId) {
        return ApiStatus.answer(apiService.resetTws(bindingId));
    }

    @PostMapping("/channel/bindings/{bindingId}/reset")
    public ResponseEntity<Void> resetBinding(@PathVariable String bindingId) {
        return ApiStatus.answer(apiService.resetBinding(bindingId));
    }

    @PostMapping("/channel/bindings/{bindingId}/tw-enabled")
    public ResponseEntity<Void> toggleTwEnabled(@PathVariable String bindingId, @RequestBody TwEnabledBody body) {
        return ApiStatus.answer(apiService.toggleTwEnabled(bindingId, body.enabled()));
    }

    /** Answered with catapult-api's status: the account's deletion is the one action the page must not guess at. */
    @PostMapping("/channel/{username}/settings/delete-account")
    public ResponseEntity<Void> deleteAccount(@PathVariable String username, @RequestBody DeleteAccountRequest body) {
        return ApiStatus.answer(apiService.deleteAccount(username, body.confirmUsername()));
    }

    @PostMapping("/channel/{username}/settings/cancel-deletion")
    public ResponseEntity<Void> cancelDeletion(@PathVariable String username) {
        return ApiStatus.answer(apiService.cancelAccountDeletion(username));
    }

    @PostMapping("/channel/{username}/settings/steam-personal-token")
    public ResponseEntity<Void> saveSteamToken(@PathVariable String username, @RequestBody SteamTokenRequest body) {
        return ApiStatus.answer(apiService.saveSteamToken(username, body.token(), body.shared()));
    }

    @PostMapping("/channel/{username}/settings/steam-personal-token/sharing")
    public ResponseEntity<Void> steamTokenSharing(@PathVariable String username, @RequestBody SteamTokenSharingRequest body) {
        return ApiStatus.answer(apiService.steamTokenSharing(username, body.shared()));
    }

    @PostMapping("/channel/{username}/settings/steam-personal-token/delete")
    public ResponseEntity<Void> deleteSteamToken(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteSteamToken(username));
    }

    // The member's speedrun.com account. catapult-api answers 400 for a name or key speedrun.com refuses and 503
    // when it cannot be asked: the page tells them apart by status. The key only ever travels in these bodies.

    @PostMapping("/channel/{username}/settings/speedrun/username")
    public ResponseEntity<Void> saveSpeedrunUsername(@PathVariable String username,
                                                     @RequestBody SpeedrunUsernameRequest body) {
        return ApiStatus.answer(apiService.saveSpeedrunUsername(username, body.username()));
    }

    @PostMapping("/channel/{username}/settings/speedrun/username/delete")
    public ResponseEntity<Void> deleteSpeedrunUsername(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteSpeedrunUsername(username));
    }

    @PostMapping("/channel/{username}/settings/speedrun/api-key")
    public ResponseEntity<Void> saveSpeedrunApiKey(@PathVariable String username,
                                                   @RequestBody SpeedrunApiKeyRequest body) {
        return ApiStatus.answer(apiService.saveSpeedrunApiKey(username, body.apiKey()));
    }

    @PostMapping("/channel/{username}/settings/speedrun/api-key/delete")
    public ResponseEntity<Void> deleteSpeedrunApiKey(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteSpeedrunApiKey(username));
    }

    // The member's FACEIT nickname: 400 for a malformed or unknown nickname, 503 when FACEIT cannot be asked.

    @PostMapping("/channel/{username}/settings/faceit/nickname")
    public ResponseEntity<Void> saveFaceitNickname(@PathVariable String username,
                                                   @RequestBody FaceitNicknameRequest body) {
        return ApiStatus.answer(apiService.saveFaceitNickname(username, body.nickname()));
    }

    @PostMapping("/channel/{username}/settings/faceit/nickname/delete")
    public ResponseEntity<Void> deleteFaceitNickname(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteFaceitNickname(username));
    }

    // The member's RetroAchievements account, answered like speedrun.com's: 400 for a name or key RetroAchievements
    // refuses, 503 when it cannot be asked. The key only ever travels in these bodies.

    @PostMapping("/channel/{username}/settings/retroachievements/username")
    public ResponseEntity<Void> saveRetroAchievementsUsername(@PathVariable String username,
                                                              @RequestBody RetroAchievementsUsernameRequest body) {
        return ApiStatus.answer(apiService.saveRetroAchievementsUsername(username, body.username()));
    }

    @PostMapping("/channel/{username}/settings/retroachievements/username/delete")
    public ResponseEntity<Void> deleteRetroAchievementsUsername(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteRetroAchievementsUsername(username));
    }

    @PostMapping("/channel/{username}/settings/retroachievements/api-key")
    public ResponseEntity<Void> saveRetroAchievementsApiKey(@PathVariable String username,
                                                            @RequestBody RetroAchievementsApiKeyRequest body) {
        return ApiStatus.answer(apiService.saveRetroAchievementsApiKey(username, body.apiKey()));
    }

    @PostMapping("/channel/{username}/settings/retroachievements/api-key/delete")
    public ResponseEntity<Void> deleteRetroAchievementsApiKey(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteRetroAchievementsApiKey(username));
    }

    // The member's Riot ID: 400 for a malformed or unknown Riot ID or platform, 503 when Riot cannot be asked.

    @PostMapping("/channel/{username}/settings/riot/account")
    public ResponseEntity<Void> saveRiotAccount(@PathVariable String username,
                                                @RequestBody RiotAccountRequest body) {
        return ApiStatus.answer(apiService.saveRiotAccount(username, body.riotId(), body.platform()));
    }

    @PostMapping("/channel/{username}/settings/riot/account/delete")
    public ResponseEntity<Void> deleteRiotAccount(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteRiotAccount(username));
    }

    // The member's chess accounts (Chess.com, Lichess), answered like RetroAchievements': 400 for a name the site does
    // not know, 503 when it cannot be asked. Only these two sites are relayed.

    @PostMapping("/channel/{username}/settings/chess/{site:chesscom|lichess}")
    public ResponseEntity<Void> saveChessUsername(@PathVariable String username, @PathVariable String site,
                                                  @RequestBody ChessUsernameRequest body) {
        return ApiStatus.answer(apiService.saveChessUsername(username, site, body.username()));
    }

    @PostMapping("/channel/{username}/settings/chess/{site:chesscom|lichess}/delete")
    public ResponseEntity<Void> deleteChessUsername(@PathVariable String username, @PathVariable String site) {
        return ApiStatus.answer(apiService.deleteChessUsername(username, site));
    }

    // The member's Blizzard settings: 400 for an unknown region or a character that is not an imported one, 404 without a
    // Battle.net link. Importing the characters is a login (/oauth2/authorization/battlenet-stats), not a route here.

    @PostMapping("/channel/{username}/settings/blizzard/region")
    public ResponseEntity<Void> saveBlizzardRegion(@PathVariable String username,
                                                   @RequestBody BlizzardRegionRequest body) {
        return ApiStatus.answer(apiService.saveBlizzardRegion(username, body.region()));
    }

    @PostMapping("/channel/{username}/settings/blizzard/wow-main")
    public ResponseEntity<Void> saveBlizzardWowMain(@PathVariable String username,
                                                    @RequestBody BlizzardWowMainRequest body) {
        return ApiStatus.answer(apiService.saveBlizzardWowMain(username, body.region(), body.characterId()));
    }

    @PostMapping("/channel/{username}/settings/blizzard/wow-characters/delete")
    public ResponseEntity<Void> deleteBlizzardWowCharacters(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteBlizzardWowCharacters(username));
    }

    // The member's Minecraft account for Hypixel: 400 for a malformed or unknown name or an account that never joined
    // Hypixel, 429 when their refreshes are spent, 503 when Hypixel cannot be asked.

    @PostMapping("/channel/{username}/settings/hypixel/account")
    public ResponseEntity<Void> saveHypixelAccount(@PathVariable String username,
                                                   @RequestBody fr.enimaloc.catapult.common.dto.channel.HypixelAccountRequest body) {
        return ApiStatus.answer(apiService.saveHypixelAccount(username, body == null ? null : body.player()));
    }

    // The member's Supercell player tag in one game (clash-of-clans, clash-royale, brawl-stars): 400 for an unknown game,
    // a malformed tag or a tag no player has, 429 when their refreshes are spent, 503 when Supercell cannot be asked.

    @PostMapping("/channel/{username}/settings/supercell/{game}")
    public ResponseEntity<Void> saveSupercellAccount(@PathVariable String username, @PathVariable String game,
            @RequestBody fr.enimaloc.catapult.common.dto.channel.SupercellAccountRequest body) {
        return ApiStatus.answer(apiService.saveSupercellAccount(username, game, body == null ? null : body.tag()));
    }

    @PostMapping("/channel/{username}/settings/supercell/{game}/delete")
    public ResponseEntity<Void> deleteSupercellAccount(@PathVariable String username, @PathVariable String game) {
        return ApiStatus.answer(apiService.deleteSupercellAccount(username, game));
    }

    @PostMapping("/channel/{username}/settings/hypixel/account/delete")
    public ResponseEntity<Void> deleteHypixelAccount(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteHypixelAccount(username));
    }

    // Unlinking Bungie.net; linking is a login (/oauth2/authorization/bungie), not a route here.
    @PostMapping("/channel/{username}/settings/bungie/delete")
    public ResponseEntity<Void> deleteBungieLink(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteBungieLink(username));
    }

    // Unlinking osu!; linking is a login (/oauth2/authorization/osu), not a route here.
    @PostMapping("/channel/{username}/settings/osu/delete")
    public ResponseEntity<Void> deleteOsuLink(@PathVariable String username) {
        return ApiStatus.answer(apiService.deleteOsuLink(username));
    }

    @PostMapping("/channel/{username}/steam/refresh-profile-cache")
    public ResponseEntity<Void> refreshSteamProfileCache(@PathVariable String username) {
        return ApiStatus.answer(apiService.refreshSteamProfileCache(username));
    }

    // The Minecraft link is the logged-in member's own (catapult-api reads it from the JWT, not from the
    // path): it is only reached from their own channel, never through another channel they moderate.

    @GetMapping("/channel/{username}/minecraft")
    public ResponseEntity<LinkStateResponse> minecraftStatus(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ResponseEntity.ok(apiService.minecraftStatus(username));
    }

    @PostMapping("/channel/{username}/minecraft/enroll")
    public ResponseEntity<Void> minecraftEnroll(@PathVariable String username, @RequestBody java.util.Map<String, String> body) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        String name = body == null ? null : body.get("name");
        if (name == null || name.isBlank()) return ResponseEntity.badRequest().build();
        return ApiStatus.answer(apiService.minecraftEnroll(username, name.trim()));
    }

    @PostMapping("/channel/{username}/minecraft/sync")
    public ResponseEntity<Void> minecraftSync(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ApiStatus.answer(apiService.minecraftSync(username));
    }

    @PostMapping("/channel/{username}/minecraft/disconnect")
    public ResponseEntity<Void> minecraftDisconnect(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ApiStatus.answer(apiService.minecraftDisconnect(username));
    }

    // Like Minecraft's, the member's own link. Linking is catapult-api's OAuth flow, not a call from here.

    @GetMapping("/channel/{username}/battlenet")
    public ResponseEntity<BattleNetLinkStateResponse> battleNetStatus(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ResponseEntity.ok(apiService.battleNetStatus(username));
    }

    @PostMapping("/channel/{username}/battlenet/disconnect")
    public ResponseEntity<Void> battleNetDisconnect(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ApiStatus.answer(apiService.battleNetDisconnect(username));
    }

    // The Ankama link is the member's own too; linking is a typed Pseudo#tag, relayed like Minecraft's name.

    @GetMapping("/channel/{username}/ankama")
    public ResponseEntity<AnkamaLinkStateResponse> ankamaStatus(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ResponseEntity.ok(apiService.ankamaStatus(username));
    }

    /**
     * Answers 204 once linked, else catapult-api's refusal; a 409 carries its reason ({@code FULL} or
     * {@code ALREADY_LINKED}) as {@code {"reason": ...}}, for the card to tell them apart.
     */
    @PostMapping("/channel/{username}/ankama/enroll")
    public ResponseEntity<java.util.Map<String, String>> ankamaEnroll(@PathVariable String username,
                                                                       @RequestBody java.util.Map<String, String> body) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        String nameTag = body == null ? null : body.get("nameTag");
        if (nameTag == null || nameTag.isBlank()) return ResponseEntity.badRequest().build();
        ApiClient.Result<AnkamaLinkStateResponse> result = apiService.ankamaEnroll(username, nameTag.trim());
        if (result.status() == HttpStatus.CONFLICT.value() && result.error() != null) {
            String reason = result.error().property("reason", String.class);
            if (reason != null) return ResponseEntity.status(HttpStatus.CONFLICT).body(java.util.Map.of("reason", reason));
        }
        ResponseEntity<Void> answer = ApiStatus.answer(result.status());
        return ResponseEntity.status(answer.getStatusCode()).build();
    }

    @PostMapping("/channel/{username}/ankama/resend")
    public ResponseEntity<Void> ankamaResend(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ApiStatus.answer(apiService.ankamaResend(username));
    }

    @PostMapping("/channel/{username}/ankama/disconnect")
    public ResponseEntity<Void> ankamaDisconnect(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ApiStatus.answer(apiService.ankamaDisconnect(username));
    }

    // The Epic link is the member's own too. Linking is catapult-api's OAuth flow, like Battle.net's; the bot's
    // request can be sent again, like Ankama's invitation.

    @GetMapping("/channel/{username}/epic")
    public ResponseEntity<EpicLinkStateResponse> epicStatus(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ResponseEntity.ok(apiService.epicStatus(username));
    }

    @PostMapping("/channel/{username}/epic/resend")
    public ResponseEntity<Void> epicResend(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ApiStatus.answer(apiService.epicResend(username));
    }

    @PostMapping("/channel/{username}/epic/disconnect")
    public ResponseEntity<Void> epicDisconnect(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ApiStatus.answer(apiService.epicDisconnect(username));
    }

    @PostMapping("/channel/{username}/xbox/disconnect")
    public ResponseEntity<Void> xboxDisconnect(@PathVariable String username) {
        if (!ownChannel(username)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ApiStatus.answer(apiService.xboxDisconnect(username));
    }

    /** Whether {@code username} is the logged-in member's own channel. */
    private static boolean ownChannel(String username) {
        String login = ApiClient.currentLogin();
        return login != null && login.equalsIgnoreCase(username);
    }

    @PostMapping("/channel/{username}/settings/obs")
    public ResponseEntity<Void> saveObsSettings(@PathVariable String username, @RequestBody ObsSettingsRequest body) {
        return ApiStatus.answer(apiService.saveObsSettings(username, body.enabled(), body.host(), body.port(), body.password()));
    }

    @PostMapping("/channel/{username}/settings/twitchat/branch")
    public ResponseEntity<Void> saveTwitchatBranch(@PathVariable String username, @RequestBody TwitchatBranchRequest body) {
        return ApiStatus.answer(apiService.saveTwitchatBranch(username, body.branch()));
    }

    /**
     * Replaces the OBS widget link: the new link built on its token, for the page to show it in place
     * (204 when catapult-api tells no token), else catapult-api's status, 502 when unreachable.
     */
    @PostMapping("/channel/{username}/settings/twitchat/regenerate")
    public ResponseEntity<WidgetLinks> regenerateTwitchatWidget(@PathVariable String username) {
        ApiClient.Result<TwitchatSettingsResponse> result = apiService.regenerateTwitchatWidget(username);
        String token = result.ok() && result.body() != null ? result.body().widgetToken() : null;
        if (token == null) {
            return ResponseEntity.status(ApiStatus.answer(result.status()).getStatusCode()).build();
        }
        // The token is a capability: in the link only, never logged. The chat bots' links carry the read-only
        // personal token instead (ModelFiller#summaryUrl): regenerating the widget leaves them as they are.
        return ResponseEntity.ok(new WidgetLinks(ModelFiller.absoluteUrl("/widget/obs/" + token)));
    }

    /** The OBS widget's link, carrying the widget's token. */
    public record WidgetLinks(String widgetUrl) {}

    @PostMapping("/channel/{username}/settings/ccl")
    public ResponseEntity<Void> saveCclSettings(@PathVariable String username, @RequestBody CclSettingsRequest body) {
        return ApiStatus.answer(apiService.saveCclSettings(username, body.cclEnabled(), body.blockedCcls()));
    }

    @PostMapping("/channel/{username}/settings/tws")
    public ResponseEntity<Void> saveTwSettings(@PathVariable String username, @RequestBody TwSettingsRequest body) {
        return ApiStatus.answer(apiService.saveTwSettings(username, body.enabled(), body.blockedTws()));
    }

    @PostMapping("/channel/{username}/settings/no-game")
    public ResponseEntity<?> saveNoGameSettings(@PathVariable String username, @RequestBody NoGameSettingsRequest body) {
        return ApiStatus.answer(apiService.saveNoGameSettings(username, body.twitchGameId(), body.twitchGameName(), body.ccls(),
                body.applyOnStreamStart(), body.applyOnNoGame(), body.applyOnStreamEnd(), body.title()), errorText);
    }

    @GetMapping("/channel/{username}/twitch/extensions")
    public TwitchExtensionsDto twitchExtensions(@PathVariable String username) {
        return apiService.twitchExtensions(username);
    }

    @PostMapping("/channel/{username}/bindings/{bindingId}/extensions")
    public ResponseEntity<Void> saveBindingExtensions(@PathVariable String username, @PathVariable String bindingId,
                                                      @RequestBody List<ExtensionSlotDto> body) {
        return ApiStatus.answer(apiService.saveBindingExtensions(username, bindingId, body));
    }

    @PostMapping("/channel/{username}/settings/no-game/extensions")
    public ResponseEntity<Void> saveNoGameExtensions(@PathVariable String username, @RequestBody List<ExtensionSlotDto> body) {
        return ApiStatus.answer(apiService.saveNoGameExtensions(username, body));
    }

    @PostMapping("/channel/{username}/settings/incomplete-fallback/extensions")
    public ResponseEntity<Void> saveIncompleteFallbackExtensions(@PathVariable String username,
                                                                 @RequestBody List<ExtensionSlotDto> body) {
        return ApiStatus.answer(apiService.saveIncompleteFallbackExtensions(username, body));
    }

    @PostMapping("/channel/{username}/settings/raid")
    public ResponseEntity<Void> saveRaidSettings(@PathVariable String username, @RequestBody RaidSettingsRequest body) {
        return ApiStatus.answer(apiService.saveRaidSettings(username, body.restoreGameMinutes()));
    }

    /** The title the field's text would send now; 502 when catapult-api refuses or can't be reached. */
    @PostMapping("/channel/{username}/title/preview")
    public ResponseEntity<fr.enimaloc.catapult.common.dto.channel.TitlePreviewDto> previewTitle(
            @PathVariable String username, @RequestBody fr.enimaloc.catapult.common.dto.channel.TitlePreviewRequest body) {
        var preview = apiService.previewTitle(username, body);
        return preview == null ? ResponseEntity.status(HttpStatus.BAD_GATEWAY).build() : ResponseEntity.ok(preview);
    }

    @PostMapping("/channel/{username}/settings/title")
    public ResponseEntity<?> saveTitleSettings(@PathVariable String username, @RequestBody TitleSettingsRequest body) {
        return ApiStatus.answer(apiService.saveTitleSettings(username, body.enabled(), body.template()), errorText);
    }

    @PostMapping("/channel/{username}/settings/incomplete-fallback")
    public ResponseEntity<?> saveIncompleteFallbackSettings(@PathVariable String username, @RequestBody IncompleteFallbackRequest body) {
        return ApiStatus.answer(apiService.saveIncompleteFallbackSettings(username, body.twitchGameId(),
                body.twitchGameName(), body.ccls(), body.title()), errorText);
    }

    // Unlike the sibling channel endpoints above, the upstream ApiChannelDtddMappingController
    // on catapult-api is globally scoped, not username-scoped, so these routes don't take
    // {username}.
    @GetMapping("/channel/dtdd-mapping/search")
    public SearchResponse dtddSearch(@RequestParam(defaultValue = "") String q) {
        return apiService.dtddSearch(q);
    }

    @PostMapping("/channel/dtdd-mapping/validate")
    public ResponseEntity<Void> dtddValidate(@RequestBody ValidateRequest body) {
        return ApiStatus.answer(apiService.dtddValidate(body.igdbId()));
    }

    @PostMapping("/channel/dtdd-mapping/propose")
    public ResponseEntity<Void> dtddPropose(@RequestBody ProposeRequest body) {
        return ApiStatus.answer(apiService.dtddPropose(body.igdbId(), body.dtddId(), body.reason()));
    }
}
