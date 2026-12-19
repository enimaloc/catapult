package fr.enimaloc.catapult.common.event;

import fr.enimaloc.catapult.common.dto.binding.CustomBindingDto;
import fr.enimaloc.catapult.common.dto.binding.CustomBindingScheduleDto;
import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.channel.DtddMappingCurrentDto;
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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The wire contract of catapult-api's per-channel events: published on {@code catapult:events:channel:{ownerId}}
 * as an envelope {@code {name, data, ts}}, {@code data} being one of the records below, and relayed by every
 * catapult-web instance to the browsers following that channel.
 * <p>
 * Each payload names its channel twice: {@code channelId} (the owner's account id, as in the Redis channel's
 * name) and {@code channelLogin} (the owner's Twitch login, lower case), which is what catapult-web keys its
 * streams by.
 */
public final class ChannelEvents {

    /** The Redis channel prefix, followed by the owner's account id. */
    public static final String REDIS_PREFIX = "catapult:events:channel:";

    public static final String BOT_TOGGLED = "bot.toggled";
    public static final String STREAM_STATE_CHANGED = "stream.state.changed";
    public static final String GAME_DETECTED = "game.detected";
    public static final String GAME_CLEARED = "game.cleared";
    public static final String BINDING_UPSERTED = "binding.upserted";
    public static final String BINDING_DELETED = "binding.deleted";
    public static final String SETTINGS_UPDATED = "settings.updated";
    public static final String STEAM_PROFILE_CHANGED = "steam.profile.changed";
    public static final String CONNECTION_CHANGED = "connection.changed";
    public static final String DTDD_MAPPING_CHANGED = "dtdd.mapping.changed";
    public static final String MINECRAFT_LINK_CHANGED = "minecraft.link.changed";
    public static final String BATTLENET_LINK_CHANGED = "battlenet.link.changed";
    public static final String ANKAMA_LINK_CHANGED = "ankama.link.changed";
    public static final String EPIC_LINK_CHANGED = "epic.link.changed";
    public static final String SPEEDRUN_ACCOUNT_CHANGED = "speedrun.account.changed";
    public static final String RETROACHIEVEMENTS_ACCOUNT_CHANGED = "retroachievements.account.changed";
    public static final String BLIZZARD_ACCOUNT_CHANGED = "blizzard.account.changed";
    public static final String BUNGIE_ACCOUNT_CHANGED = "bungie.account.changed";
    public static final String RIOT_ACCOUNT_CHANGED = "riot.account.changed";
    public static final String FACEIT_ACCOUNT_CHANGED = "faceit.account.changed";
    public static final String CHESS_ACCOUNT_CHANGED = "chess.account.changed";
    public static final String OSU_ACCOUNT_CHANGED = "osu.account.changed";
    public static final String HYPIXEL_ACCOUNT_CHANGED = "hypixel.account.changed";
    public static final String SUPERCELL_ACCOUNT_CHANGED = "supercell.account.changed";
    public static final String CUSTOM_BINDING_CHANGED = "custom.binding.changed";
    public static final String CUSTOM_BINDINGS_UPDATED = "custom.bindings.updated";
    public static final String RAID_RECAP_RECEIVED = "raid.recap.received";

    /**
     * Not a per-channel event: {@link NotificationDeliveryPending} names many members at once, so it has its
     * own Redis channel (same envelope) instead of one {@code catapult:events:channel:{ownerId}} each.
     */
    public static final String NOTIFICATION_DELIVERY_REDIS_CHANNEL = "catapult:events:notification-delivery";
    public static final String NOTIFICATION_DELIVERY_PENDING = "notification.delivery.pending";

    private ChannelEvents() {
    }

    /**
     * The channel was raided by {@code raider} (their Twitch display name), whose stream is summed up in
     * {@code lines}: the owner's alone, shown by their OBS dock when no Twitchat is there to show it.
     * {@code external} when the raider isn't a member (the recap is then approximate); {@code premiumHint} when a
     * free member gets the one-line preview and premium is visible to them.
     */
    public record RaidRecapReceived(String channelId, String channelLogin, String raider, boolean external,
                                    List<RecapLine> lines, String total, boolean premiumHint) {}

    /** One Twitch category of a raider's stream, with the game detected on it (null for none) and its duration. */
    public record RecapLine(String category, String game, String duration) {}

    /** The bot was switched on or off. */
    public record BotToggled(String channelId, String channelLogin, boolean enabled) {}

    /** The channel went live or offline. */
    public record StreamStateChanged(String channelId, String channelLogin, boolean isLive) {}

    /**
     * A game is now detected; {@code bindingId} is the channel's binding for it, null while it has none yet
     * (a {@link BindingUpserted} follows once it is created).
     */
    public record GameDetected(String channelId, String channelLogin, String bindingId,
                               String sourceName, String sourceType) {}

    /** No game is detected any more. */
    public record GameCleared(String channelId, String channelLogin) {}

    /** A binding was created or changed: its whole state. */
    public record BindingUpserted(String channelId, String channelLogin, BindingDto binding) {}

    /** A binding was deleted. */
    public record BindingDeleted(String channelId, String channelLogin, String bindingId) {}

    /** The channel's settings changed: each panel's whole state. */
    public record SettingsUpdated(String channelId, String channelLogin, Settings settings) {}

    /** The channel's Steam profile, as the dashboard reads it, changed. */
    public record SteamProfileChanged(String channelId, String channelLogin, SteamProfile profile) {}

    /** A provider was connected or disconnected; {@code profile} only for a Steam account still connected. */
    public record ConnectionChanged(String channelId, String channelLogin, String provider, boolean connected,
                                    SteamProfile profile) {}

    /**
     * The DoesTheDogDie mapping of IGDB game {@code igdbId}, the one the channel plays, changed: the mapping now
     * ({@code current}, null when it has none) and whether a proposal is pending on it. The last three are null
     * from a catapult-api that predates them: the dashboard then reads the mapping again.
     */
    public record DtddMappingChanged(String channelId, String channelLogin, String igdbId, DtddMappingCurrentDto current,
                                     Boolean hasPending) {}

    /** The channel's Minecraft link changed: its status ({@code NONE} once gone) and player name. */
    public record MinecraftLinkChanged(String channelId, String channelLogin, String status, String minecraftName) {}

    /**
     * The channel's Battle.net link changed: its status ({@code NONE} once gone), the streamer's BattleTag and the
     * BattleTag of the bot it is linked to (both null once gone).
     */
    public record BattleNetLinkChanged(String channelId, String channelLogin, String status, String battleTag,
                                       String serviceAccountBattleTag) {}

    /**
     * The channel's Ankama link changed: its status ({@code NONE} once gone), the streamer's {@code name#tag} and the
     * {@code name#tag} of the bot it is linked to (the latter only while the link waits for the streamer).
     */
    public record AnkamaLinkChanged(String channelId, String channelLogin, String status, String nameTag,
                                    String serviceAccountTag) {}

    /**
     * The channel's Epic link changed: its status ({@code NONE} once gone), the streamer's display name and the
     * display name of the bot it is linked to (the latter only while the link waits for the streamer).
     */
    public record EpicLinkChanged(String channelId, String channelLogin, String status, String displayName,
                                  String serviceAccountName) {}

    /**
     * The owner's speedrun.com settings changed: {@code account} is how the settings card stands now. It carries
     * names only, never the personal API key.
     */
    public record SpeedrunAccountChanged(String channelId, String channelLogin, SpeedrunData account) {}

    /**
     * The owner's Blizzard settings changed: {@code account} is how the settings card stands now (names only, no
     * token is ever held).
     */
    public record BlizzardAccountChanged(String channelId, String channelLogin, BlizzardStatsData account) {}

    /** The owner's Bungie.net link changed: {@code account} is how the card stands now (names only, never a token). */
    public record BungieAccountChanged(String channelId, String channelLogin, BungieAccountData account) {}
    /** The owner's Riot settings changed: {@code account} is how the settings card stands now (no secret). */
    public record RiotAccountChanged(String channelId, String channelLogin, RiotData account) {}
    /** The owner's FACEIT settings changed: {@code account} is how the settings card stands now (no secret). */
    public record FaceitAccountChanged(String channelId, String channelLogin, FaceitData account) {}

    /** The owner's osu! link changed: {@code account} is how the card stands now (names only, never a token). */
    public record OsuAccountChanged(String channelId, String channelLogin, OsuAccountData account) {}

    /** The owner's Hypixel settings changed: {@code account} is how the settings card stands now (no secret). */
    public record HypixelAccountChanged(String channelId, String channelLogin, HypixelData account) {}
    /** The owner's Supercell settings changed: {@code account} is how the settings card stands now (no secret). */
    public record SupercellAccountChanged(String channelId, String channelLogin, SupercellData account) {}

    /**
     * The owner's RetroAchievements settings changed: {@code account} is how the settings card stands now. It
     * carries the name only, never the personal API key.
     */
    public record RetroAchievementsAccountChanged(String channelId, String channelLogin,
                                                  RetroAchievementsData account) {}

    /** The owner's chess accounts changed: {@code account} is how the settings card stands now (names only). */
    public record ChessAccountChanged(String channelId, String channelLogin, ChessData account) {}

    /**
     * New notifications wait to be sent to these members' Twitchat: whichever catapult-web instance holds one
     * of their Twitchat pages or OBS widgets open asks catapult-api to flush them. Published on
     * {@link #NOTIFICATION_DELIVERY_REDIS_CHANNEL}, at most a few hundred ids per message.
     */
    public record NotificationDeliveryPending(List<UUID> userIds) {}

    /** The channel's active custom binding changed: {@code activeId} is the one now active, null once deactivated. */
    public record CustomBindingChanged(String channelId, String channelLogin, String activeId) {}

    /**
     * The channel's custom bindings were created, changed or deleted: all of them now, oldest first, and the active
     * one ({@code activeId}, null when none is). {@code bindings} is null from a catapult-api that predates it: the
     * dashboard then reloads their list. {@code schedules}: each binding's slots by id, when they changed (null:
     * the dashboard keeps the ones it shows).
     */
    public record CustomBindingsUpdated(String channelId, String channelLogin, List<CustomBindingDto> bindings,
                                        String activeId, Map<UUID, List<CustomBindingScheduleDto>> schedules) {

        public CustomBindingsUpdated(String channelId, String channelLogin, List<CustomBindingDto> bindings,
                                     String activeId) {
            this(channelId, channelLogin, bindings, activeId, null);
        }
    }

    /** A channel's Steam profile state, as the dashboard shows it. */
    public record SteamProfile(boolean hasSteam, boolean profilePrivate, boolean offlineMode, boolean rateLimited,
                               Long ttlMinutes, boolean hasPersonalToken, boolean tokenShared) {}

    /** A channel's settings, one record per settings panel. */
    public record Settings(Ccl ccl, Tw tw, NoGame noGame, IncompleteFallback incompleteFallback, Raid raid,
                           Title title) {

        public record Ccl(boolean enabled, Set<String> blockedCcls) {}

        public record Tw(boolean enabled, Set<String> blockedTws) {}

        public record NoGame(String twitchGameId, String twitchGameName, Set<String> ccls,
                             boolean applyOnStreamStart, boolean applyOnNoGame, boolean applyOnStreamEnd) {}

        public record IncompleteFallback(String twitchGameId, String twitchGameName, Set<String> ccls) {}

        /** {@code restoreGameMinutes}: how recent a game an outgoing raid puts back; null when off. */
        public record Raid(Integer restoreGameMinutes) {}

        /**
         * {@code template}: the channel-wide stream title (its variables as typed), {@code noGame} and
         * {@code incompleteFallback} the fallbacks' own; each null when none.
         */
        public record Title(boolean enabled, String template, String noGame, String incompleteFallback) {

            /** Without the fallbacks' own titles. */
            public Title(boolean enabled, String template) {
                this(enabled, template, null, null);
            }
        }
    }
}
