package fr.enimaloc.catapult.service.notification;

import fr.enimaloc.catapult.common.dto.binding.CustomBindingDto;
import fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse;
import fr.enimaloc.catapult.common.dto.channel.RetroAchievementsData;
import fr.enimaloc.catapult.common.dto.channel.BlizzardStatsData;
import fr.enimaloc.catapult.common.dto.channel.BungieAccountData;
import fr.enimaloc.catapult.common.dto.channel.RiotData;
import fr.enimaloc.catapult.common.dto.channel.FaceitData;
import fr.enimaloc.catapult.common.dto.channel.ChessData;
import fr.enimaloc.catapult.common.dto.channel.OsuAccountData;
import fr.enimaloc.catapult.common.dto.channel.HypixelData;
import fr.enimaloc.catapult.common.dto.channel.SupercellData;
import fr.enimaloc.catapult.common.dto.channel.SpeedrunData;
import fr.enimaloc.catapult.common.dto.connect.EpicLinkStateResponse;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingsStateDto;
import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingCurrentDto;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatDispatch;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetConfig;
import fr.enimaloc.catapult.common.event.ChannelEvents;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.binding.CustomBinding;
import fr.enimaloc.catapult.domain.binding.ExtensionSlotSetting;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.service.connections.ProviderConnectionsDto;
import fr.enimaloc.catapult.service.connections.SteamProfileDto;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * Typed convenience layer over {@link RedisEventPublisher} for per-channel domain events, whose wire
 * contract is {@link ChannelEvents}: each method names its event and builds its payload, so callers do
 * not have to remember either.
 *
 * <p>Channel: {@code catapult:events:channel:<ownerId>}, relayed by every catapult-web instance to the
 * dashboards following that channel. Every payload carries {@code channelId} and {@code channelLogin}
 * (the owner's Twitch login, lower case, read here): catapult-web keys its streams by login. An owner
 * that no longer exists publishes nothing.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChannelEventPublisher {

    private final RedisEventPublisher redisPublisher;
    private final UserAccountRepository userAccountRepository;
    private final GameBindingRepository gameBindingRepository;

    public void botToggled(UUID channelOwnerId, boolean enabled) {
        publish(channelOwnerId, ChannelEvents.BOT_TOGGLED, (id, login) -> new ChannelEvents.BotToggled(id, login, enabled));
    }

    public void streamStateChanged(UUID channelOwnerId, boolean isLive) {
        publish(channelOwnerId, ChannelEvents.STREAM_STATE_CHANGED,
                (id, login) -> new ChannelEvents.StreamStateChanged(id, login, isLive));
    }

    /** {@code game} now detected, with the channel's binding for it when it has one already; none clears it. */
    public void gameDetected(UUID channelOwnerId, DetectedGame game) {
        if (game == null) {
            gameCleared(channelOwnerId);
            return;
        }
        owner(channelOwnerId).ifPresent(owner -> {
            String bindingId = game.getSourceId() == null || game.getSourceType() == null ? null : gameBindingRepository
                    .findByUserAndSourceIdAndSourceType(owner, game.getSourceId(), game.getSourceType())
                    .map(binding -> binding.getId().toString())
                    .orElse(null);
            publish(owner, ChannelEvents.GAME_DETECTED, (id, login) -> new ChannelEvents.GameDetected(id, login, bindingId,
                    game.getSourceName(), game.getSourceType() == null ? null : game.getSourceType().name()));
        });
    }

    public void gameCleared(UUID channelOwnerId) {
        publish(channelOwnerId, ChannelEvents.GAME_CLEARED, ChannelEvents.GameCleared::new);
    }

    /** {@code binding}'s whole state, as the dashboard lists it. */
    public void bindingUpserted(UUID channelOwnerId, GameBinding binding) {
        BindingDto dto = toDto(binding);
        publish(channelOwnerId, ChannelEvents.BINDING_UPSERTED, (id, login) -> new ChannelEvents.BindingUpserted(id, login, dto));
    }

    public void bindingDeleted(UUID channelOwnerId, UUID bindingId) {
        publish(channelOwnerId, ChannelEvents.BINDING_DELETED,
                (id, login) -> new ChannelEvents.BindingDeleted(id, login, bindingId.toString()));
    }

    public void settingsUpdated(UUID channelOwnerId, UserSettings settings) {
        ChannelEvents.Settings dto = toDto(settings);
        publish(channelOwnerId, ChannelEvents.SETTINGS_UPDATED, (id, login) -> new ChannelEvents.SettingsUpdated(id, login, dto));
    }

    public void steamProfileChanged(UUID channelOwnerId, SteamProfileDto profile) {
        ChannelEvents.SteamProfile dto = toDto(profile);
        publish(channelOwnerId, ChannelEvents.STEAM_PROFILE_CHANGED,
                (id, login) -> new ChannelEvents.SteamProfileChanged(id, login, dto));
    }

    /**
     * The mapping of IGDB game {@code igdbId}, the one the channel plays, is now {@code current} (null: none), with
     * whether a proposal is pending on it ({@code hasPending}).
     */
    public void dtddMappingChanged(UUID channelOwnerId, String igdbId, DtddMappingCurrentDto current,
                                   boolean hasPending) {
        publish(channelOwnerId, ChannelEvents.DTDD_MAPPING_CHANGED,
                (id, login) -> new ChannelEvents.DtddMappingChanged(id, login, igdbId, current, hasPending));
    }

    public void connectionChanged(UUID channelOwnerId, ProviderConnectionsDto provider) {
        ChannelEvents.SteamProfile profile = provider.profile() == null ? null : toDto(provider.profile());
        publish(channelOwnerId, ChannelEvents.CONNECTION_CHANGED, (id, login) -> new ChannelEvents.ConnectionChanged(id, login,
                provider.provider(), provider.connected(), profile));
    }

    /** The channel's Minecraft link is now {@code status} ({@code NONE} once gone), for {@code minecraftName}. */
    public void minecraftLinkChanged(UUID channelOwnerId, String status, String minecraftName) {
        publish(channelOwnerId, ChannelEvents.MINECRAFT_LINK_CHANGED,
                (id, login) -> new ChannelEvents.MinecraftLinkChanged(id, login, status, minecraftName));
    }

    /**
     * The channel's Battle.net link is now {@code status} ({@code NONE} once gone), for {@code battleTag}, with the
     * bot {@code serviceAccountBattleTag}.
     */
    public void battleNetLinkChanged(UUID channelOwnerId, String status, String battleTag,
                                     String serviceAccountBattleTag) {
        publish(channelOwnerId, ChannelEvents.BATTLENET_LINK_CHANGED,
                (id, login) -> new ChannelEvents.BattleNetLinkChanged(id, login, status, battleTag,
                        serviceAccountBattleTag));
    }

    /** The channel's Ankama link is now {@code state} ({@code NONE} once gone). */
    public void publishAnkamaLinkChanged(UUID channelOwnerId, AnkamaLinkStateResponse state) {
        publish(channelOwnerId, ChannelEvents.ANKAMA_LINK_CHANGED,
                (id, login) -> new ChannelEvents.AnkamaLinkChanged(id, login, state.status(), state.nameTag(),
                        state.serviceAccountTag()));
    }

    /** The channel's Epic link is now {@code state} ({@code NONE} once gone). */
    public void publishEpicLinkChanged(UUID channelOwnerId, EpicLinkStateResponse state) {
        publish(channelOwnerId, ChannelEvents.EPIC_LINK_CHANGED,
                (id, login) -> new ChannelEvents.EpicLinkChanged(id, login, state.status(), state.displayName(),
                        state.serviceAccountName()));
    }

    /** The owner's speedrun.com settings now stand as {@code account} (names only, never the key). */
    public void speedrunAccountChanged(UUID channelOwnerId, SpeedrunData account) {
        publish(channelOwnerId, ChannelEvents.SPEEDRUN_ACCOUNT_CHANGED,
                (id, login) -> new ChannelEvents.SpeedrunAccountChanged(id, login, account));
    }

    /** The owner's Blizzard settings now stand as {@code account} (names only). */
    public void blizzardAccountChanged(UUID channelOwnerId, BlizzardStatsData account) {
        publish(channelOwnerId, ChannelEvents.BLIZZARD_ACCOUNT_CHANGED,
                (id, login) -> new ChannelEvents.BlizzardAccountChanged(id, login, account));
    }

    /** The owner's Bungie.net link now stands as {@code account} (names only, never a token). */
    public void bungieAccountChanged(UUID channelOwnerId, BungieAccountData account) {
        publish(channelOwnerId, ChannelEvents.BUNGIE_ACCOUNT_CHANGED,
                (id, login) -> new ChannelEvents.BungieAccountChanged(id, login, account));
    }

    /** The owner's Riot settings now stand as {@code account} (the Riot ID and platform only). */
    public void riotAccountChanged(UUID channelOwnerId, RiotData account) {
        publish(channelOwnerId, ChannelEvents.RIOT_ACCOUNT_CHANGED,
                (id, login) -> new ChannelEvents.RiotAccountChanged(id, login, account));
    }

    /** The owner's FACEIT settings now stand as {@code account} (the nickname only). */
    public void faceitAccountChanged(UUID channelOwnerId, FaceitData account) {
        publish(channelOwnerId, ChannelEvents.FACEIT_ACCOUNT_CHANGED,
                (id, login) -> new ChannelEvents.FaceitAccountChanged(id, login, account));
    }

    /** The owner's osu! link now stands as {@code account} (names only, never a token). */
    public void osuAccountChanged(UUID channelOwnerId, OsuAccountData account) {
        publish(channelOwnerId, ChannelEvents.OSU_ACCOUNT_CHANGED,
                (id, login) -> new ChannelEvents.OsuAccountChanged(id, login, account));
    }

    /** The owner's Hypixel settings now stand as {@code account} (the Minecraft name and UUID only). */
    public void hypixelAccountChanged(UUID channelOwnerId, HypixelData account) {
        publish(channelOwnerId, ChannelEvents.HYPIXEL_ACCOUNT_CHANGED,
                (id, login) -> new ChannelEvents.HypixelAccountChanged(id, login, account));
    }

    /** The owner's Supercell settings now stand as {@code account} (the player tags and names only). */
    public void supercellAccountChanged(UUID channelOwnerId, SupercellData account) {
        publish(channelOwnerId, ChannelEvents.SUPERCELL_ACCOUNT_CHANGED,
                (id, login) -> new ChannelEvents.SupercellAccountChanged(id, login, account));
    }

    /** The owner's RetroAchievements settings now stand as {@code account} (the name only, never the key). */
    public void retroAchievementsAccountChanged(UUID channelOwnerId, RetroAchievementsData account) {
        publish(channelOwnerId, ChannelEvents.RETROACHIEVEMENTS_ACCOUNT_CHANGED,
                (id, login) -> new ChannelEvents.RetroAchievementsAccountChanged(id, login, account));
    }

    /** The owner's chess accounts now stand as {@code account} (names only). */
    public void chessAccountChanged(UUID channelOwnerId, ChessData account) {
        publish(channelOwnerId, ChannelEvents.CHESS_ACCOUNT_CHANGED,
                (id, login) -> new ChannelEvents.ChessAccountChanged(id, login, account));
    }

    /** The channel's active custom binding is now {@code activeId}; null once deactivated. */
    public void customBindingChanged(UUID channelOwnerId, UUID activeId) {
        String active = activeId == null ? null : activeId.toString();
        publish(channelOwnerId, ChannelEvents.CUSTOM_BINDING_CHANGED,
                (id, login) -> new ChannelEvents.CustomBindingChanged(id, login, active));
    }

    /**
     * The channel's custom bindings were created, changed or deleted: {@code bindings} are all of them now, oldest
     * first, {@code activeId} the active one (null: none).
     */
    public void customBindingsUpdated(UUID channelOwnerId, List<CustomBinding> bindings, UUID activeId) {
        List<CustomBindingDto> dtos = bindings.stream().map(ChannelEventPublisher::toDto).toList();
        String active = activeId == null ? null : activeId.toString();
        publish(channelOwnerId, ChannelEvents.CUSTOM_BINDINGS_UPDATED,
                (id, login) -> new ChannelEvents.CustomBindingsUpdated(id, login, dtos, active));
    }

    /**
     * {@link #customBindingsUpdated} from the dashboard's state, its bindings' schedule slots with them: they changed
     * (edited, or suspended or resumed with premium).
     */
    public void customBindingSchedulesUpdated(UUID channelOwnerId, CustomBindingsStateDto state) {
        String active = state.activeId() == null ? null : state.activeId().toString();
        publish(channelOwnerId, ChannelEvents.CUSTOM_BINDINGS_UPDATED, (id, login) ->
                new ChannelEvents.CustomBindingsUpdated(id, login, state.bindings(), active, state.schedules()));
    }

    /** The recap of a raid on {@code channelOwnerId}'s channel, for their OBS dock. */
    public void raidRecapReceived(UUID channelOwnerId, String raider, boolean external, SessionRecap recap,
                                  boolean premiumHint) {
        List<ChannelEvents.RecapLine> lines = recap.lines().stream()
                .map(line -> new ChannelEvents.RecapLine(line.categoryName(), line.gameName(),
                        SessionRecap.format(line.duration())))
                .toList();
        String total = SessionRecap.format(recap.total());
        publish(channelOwnerId, ChannelEvents.RAID_RECAP_RECEIVED, (id, login) ->
                new ChannelEvents.RaidRecapReceived(id, login, raider, external, lines, total, premiumHint));
    }

    public void twitchatDispatch(UUID channelOwnerId, TwitchatDispatch dispatch) {
        redisPublisher.publishTwitchat(channelOwnerId, "twitchat.dispatch", dispatch);
    }

    public void twitchatWidgetSettingsUpdated(UUID channelOwnerId, TwitchatWidgetConfig config) {
        redisPublisher.publishTwitchat(channelOwnerId, "twitchat.widget.settings.updated", config);
    }

    private void publish(UUID channelOwnerId, String name, BiFunction<String, String, Object> payload) {
        owner(channelOwnerId).ifPresent(owner -> publish(owner, name, payload));
    }

    private void publish(UserAccount owner, String name, BiFunction<String, String, Object> payload) {
        String login = owner.getTwitchUsername() == null ? null : owner.getTwitchUsername().toLowerCase(Locale.ROOT);
        redisPublisher.publishChannel(owner.getId(), name, payload.apply(owner.getId().toString(), login));
    }

    private Optional<UserAccount> owner(UUID channelOwnerId) {
        Optional<UserAccount> owner = userAccountRepository.findById(channelOwnerId);
        if (owner.isEmpty()) log.debug("No channel event for {}: no such account", channelOwnerId);
        return owner;
    }

    static BindingDto toDto(GameBinding binding) {
        return new BindingDto(binding.getId().toString(), binding.getStatus().name(), binding.getSourceType().name(),
                binding.getSourceName(), binding.getTwitchGameId(), binding.getTwitchGameName(), binding.isIgnored(),
                binding.isCclEnabled(), Set.copyOf(binding.getCcls()), binding.isTwEnabled(), binding.isTwOverride(),
                Set.copyOf(binding.getTws()), null, ExtensionSlotSetting.toDtos(binding.getExtensionSlots()),
                binding.getTitle());
    }

    /** A custom binding as the API answers it, CCLs and TWs sorted. */
    public static CustomBindingDto toDto(CustomBinding binding) {
        return new CustomBindingDto(binding.getId(), binding.getName(), binding.getTwitchGameId(),
                binding.getTwitchGameName(), binding.getCcls().stream().sorted().toList(),
                binding.getTws().stream().sorted().toList(), binding.isUninterruptible(), binding.getTitle());
    }

    static ChannelEvents.Settings toDto(UserSettings s) {
        return new ChannelEvents.Settings(
                new ChannelEvents.Settings.Ccl(s.isCclFeatureEnabled(), Set.copyOf(s.getBlockedCcls())),
                new ChannelEvents.Settings.Tw(s.isTwFeatureEnabled(), Set.copyOf(s.getBlockedTws())),
                new ChannelEvents.Settings.NoGame(s.getNoGameTwitchGameId(), s.getNoGameTwitchGameName(),
                        Set.copyOf(s.getNoGameCcls()), s.isApplyDefaultOnStreamStart(), s.isApplyDefaultOnNoGame(),
                        s.isApplyDefaultOnStreamEnd()),
                new ChannelEvents.Settings.IncompleteFallback(s.getIncompleteFallbackTwitchGameId(),
                        s.getIncompleteFallbackTwitchGameName(), Set.copyOf(s.getIncompleteFallbackCcls())),
                new ChannelEvents.Settings.Raid(s.getRaidRestoreGameMinutes()),
                new ChannelEvents.Settings.Title(s.isTitleFeatureEnabled(), s.getTitleTemplate(), s.getNoGameTitle(),
                        s.getIncompleteFallbackTitle()));
    }

    static ChannelEvents.SteamProfile toDto(SteamProfileDto p) {
        return new ChannelEvents.SteamProfile(p.hasSteam(), p.profilePrivate(), p.offlineMode(), p.rateLimited(),
                p.ttlMinutes(), p.hasPersonalToken(), p.tokenShared());
    }
}
