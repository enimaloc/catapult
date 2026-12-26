package fr.enimaloc.catapult.service.mock;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.HashMap;
import fr.enimaloc.catapult.common.dto.channel.DropDto;
import fr.enimaloc.catapult.common.dto.channel.ChessData;
import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import fr.enimaloc.catapult.common.dto.admin.AdminMemberDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelDto;
import fr.enimaloc.catapult.common.dto.channel.ChannelListResponse;
import fr.enimaloc.catapult.common.dto.channel.ChannelPageData;
import fr.enimaloc.catapult.common.dto.channel.ChannelUserDto;
import fr.enimaloc.catapult.common.dto.channel.ExtensionSlotDto;
import fr.enimaloc.catapult.common.dto.channel.GameDto;
import fr.enimaloc.catapult.common.dto.channel.MinecraftData;
import fr.enimaloc.catapult.common.dto.channel.ObsData;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatSettingsResponse;
import fr.enimaloc.catapult.common.dto.channel.TwitchatData;
import fr.enimaloc.catapult.common.dto.channel.PagedBindings;
import fr.enimaloc.catapult.common.dto.channel.BlizzardStatsData;
import fr.enimaloc.catapult.common.dto.channel.FaceitData;
import fr.enimaloc.catapult.common.dto.channel.BungieAccountData;
import fr.enimaloc.catapult.common.dto.channel.OsuAccountData;
import fr.enimaloc.catapult.common.dto.channel.HypixelData;
import fr.enimaloc.catapult.common.dto.channel.SupercellData;
import fr.enimaloc.catapult.common.dto.channel.RetroAchievementsData;
import fr.enimaloc.catapult.common.dto.channel.RiotData;
import fr.enimaloc.catapult.common.dto.channel.SpeedrunData;
import fr.enimaloc.catapult.common.dto.channel.SteamData;
import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
import fr.enimaloc.catapult.common.dto.channel.XboxData;
import fr.enimaloc.catapult.common.dto.channel.AnkamaData;
import fr.enimaloc.catapult.common.dto.channel.BattleNetData;
import fr.enimaloc.catapult.common.dto.channel.EpicData;
import fr.enimaloc.catapult.common.dto.connect.AnkamaLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.BattleNetLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.EpicLinkStateResponse;
import fr.enimaloc.catapult.common.dto.connect.LinkStateResponse;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEvents;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatWidgetConfig;
import fr.enimaloc.catapult.common.dto.InvitePageData;
import fr.enimaloc.catapult.common.dto.InviteRedemptionDto;
import lombok.Getter;
import lombok.Setter;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static fr.enimaloc.catapult.service.mock.MockPresets.AVAILABLE_CCLS;
import static fr.enimaloc.catapult.service.mock.MockPresets.AVAILABLE_TWS;

/**
 * One mock session's state: what the real catapult-api would hold for the logged-in channel.
 * Built by the mock login flow ({@link #fromJwt}, {@link #random}) and mutated by
 * {@link MockApiService} as the dashboard sends actions, or by the mock admin page.
 */
public class MockData {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Random RANDOM = new Random();
    private static final String[] RANDOM_NAME_PARTS = {
            "nova", "pixel", "comet", "ember", "quartz", "raven", "glitch", "vortex", "cinder", "haze"
    };
    private static final ObsData DEFAULT_OBS = new ObsData(false, "127.0.0.1", 4455, true);
    private static final LinkStateResponse MINECRAFT_UNLINKED = new LinkStateResponse("NONE", null, null);
    private static final BattleNetLinkStateResponse BATTLENET_UNLINKED = new BattleNetLinkStateResponse("NONE", null, null);
    private static final AnkamaLinkStateResponse ANKAMA_UNLINKED = new AnkamaLinkStateResponse("NONE", null, null);
    private static final String MOCK_ANKAMA_TAG = "MockStreamer#1234";
    private static final String MOCK_BOT_ANKAMA_TAG = "CatapultBot#4242";
    private static final EpicLinkStateResponse EPIC_UNLINKED = new EpicLinkStateResponse("NONE", null, null);
    private static final String MOCK_SPEEDRUN_KEY_OWNER = "MockRunner";
    private static final String MOCK_EPIC_NAME = "MockStreamer";
    private static final String MOCK_BOT_EPIC_NAME = "CatapultBot";
    private static final String MOCK_BATTLE_TAG = "MockStreamer#1234";
    private static final String MOCK_BOT_BATTLE_TAG = "CatapultBot#4242";
    static final Set<String> GUEST_STAR_STATES = Set.of("NEEDS_CONSENT", "READY");
    /** Twitch refuses a longer title. */
    private static final int MAX_TITLE_LENGTH = 140;

    /** A session's initial Steam state. */
    record SteamState(boolean connected, boolean personalToken, boolean tokenShared,
                      boolean profilePrivate, boolean rateLimited, boolean offlineMode) {}

    @Getter
    private ChannelDto channelDto;
    /** Nullable: no detected game while the session has no binding. */
    @Getter
    private GameDto gameDto;
    @Getter
    private List<BindingDto> binding;
    private UserSettingsDto userSettingsDto;
    /** The Guest Star guests on air (used once the consent is READY and the channel live). */
    private final List<String> guestStars = new ArrayList<>(List.of("MockGuest1", "MockGuest2"));
    /** The stream's title on the mock "Twitch", and the last one the mock "Catapult" sent (equal: not changed by hand). */
    @Getter
    private String streamTitle;
    private String lastSentTitle;
    /** The other channels the member moderates; {@link #getChannelList()} puts their own first. */
    @Getter
    private List<ChannelDto> moderatedChannels;
    @Getter
    private boolean hasSteamProvider;
    @Getter
    private boolean hasSteam;
    private final MockCustomBindings customBindings = new MockCustomBindings();
    private final MockGameEvents gameEvents = new MockGameEvents();
    private final MockWebhooks webhooks = new MockWebhooks(gameEvents);
    @Getter
    private boolean hasSteamPersonalToken;
    @Getter
    private boolean steamTokenShared;
    @Getter
    private boolean steamProfilePrivate;
    @Getter
    private boolean steamRateLimited;
    @Getter
    private boolean steamOfflineMode;
    /** Not reachable from the app's own UI — only the mock admin page edits this. */
    @Getter
    private long steamProfileCacheTtlMinutes = 15L;
    @Getter
    private boolean hasXboxProvider;
    @Getter
    private boolean hasXbox;
    @Getter
    private boolean hasMinecraftProvider;
    private LinkStateResponse minecraftLink;
    /** Battle.net is offered to every mock session; the quick-launch presets differ by their link. */
    private BattleNetLinkStateResponse battleNetLink = BATTLENET_UNLINKED;
    /** Ankama is offered to every mock session too, with the same presets. */
    private AnkamaLinkStateResponse ankamaLink = ANKAMA_UNLINKED;
    /** Epic is offered to every mock session too, with the same presets. */
    private EpicLinkStateResponse epicLink = EPIC_UNLINKED;
    /** The speedrun.com card is offered to every mock session: the name declared, whether a key is saved. */
    private String speedrunUsername;
    private boolean speedrunKeySaved;
    /** The RetroAchievements card is offered to every mock session too; the mock has a shared key. */
    /** The FACEIT nickname the mock session declared. */
    private String faceitNickname;
    private String retroAchievementsUsername;
    private boolean retroAchievementsKeySaved;
    /** The Riot ID the mock session declared ({@code gameName#tagLine}), and its platform. */
    private String riotId;
    private String riotPlatform;
    /** The chess card too: the Chess.com and the Lichess names declared. */
    private String chesscomUsername;
    private String lichessUsername;
    /** The Blizzard card too: a region and two imported World of Warcraft characters, the first the main. */
    static final List<String> BLIZZARD_REGIONS = List.of("eu", "us", "kr", "tw");
    private static final List<BlizzardStatsData.WowCharacterOption> MOCK_WOW_CHARACTERS = List.of(
            new BlizzardStatsData.WowCharacterOption("eu:1001", "Thrall — Draenor (80, Shaman)"),
            new BlizzardStatsData.WowCharacterOption("eu:1002", "Jaina — Archimonde (70, Mage)"));
    private String blizzardRegion = "eu";
    private List<BlizzardStatsData.WowCharacterOption> blizzardCharacters = MOCK_WOW_CHARACTERS;
    private String blizzardWowMain = "eu:1001";
    /** The Bungie card too: linked to a Steam Destiny 2 profile. */
    private boolean bungieLinked = true;
    /** The osu! card too: linked. */
    private boolean osuLinked = true;
    /** The Minecraft account the mock session declared for Hypixel (name, UUID). */
    private String hypixelName;
    private String hypixelUuid;
    /** The Supercell games of the card, and the player tag the mock session declared in each. */
    static final List<String> SUPERCELL_GAMES = List.of("clash-of-clans", "clash-royale", "brawl-stars");
    private final java.util.Map<String, String> supercellTags = new java.util.concurrent.ConcurrentHashMap<>();
    private ObsData obsData;
    private String obsPassword;
    private String twitchatBranch = TwitchatData.AUTO;
    /** The OBS widget link's token (/widget/obs/{token}); derived from the channel until regenerated. */
    @Getter
    private UUID widgetToken;
    @Setter
    @Getter
    private boolean botEnabled = true;
    /** Whether the member is a Catapult admin (ROLE_ADMIN in the real JWT); only the mock admin page sets it. */
    @Setter
    @Getter
    private boolean admin;
    /** The account's lifecycle as catapult-api keeps it: ACTIVE, or PENDING_DELETION since {@link #deletionRequestedAt}. */
    @Getter
    private String accountStatus = "ACTIVE";
    @Getter
    private Instant deletionRequestedAt;
    /** The member's invite code, replaced by "Regenerate"; people who used it are listed with it. */
    private String inviteCode = newInviteCode();
    private Instant inviteRegeneratedAt = Instant.now();
    private final List<InviteRedemptionDto> inviteRedemptions = List.of(
            new InviteRedemptionDto("4242", Instant.now().minus(3, ChronoUnit.DAYS)));
    /** The admin page's CCL, caches and data tabs, built on their first visit. */
    private MockAdminData adminData;
    /** Each Twitchat event's payloads; only STREAM_STARTED starts with one, a greeting. */
    @Getter
    private final Map<String, List<TwitchatEventActionDto>> twitchatEvents = defaultTwitchatEvents();

    /**
     * @param steam     null when Steam isn't available to the channel
     * @param minecraft null when Minecraft isn't available to the channel
     * @param obs       null when OBS isn't available to the channel
     */
    MockData(ChannelDto channel, List<BindingDto> bindings, UserSettingsDto settings, List<ChannelDto> channels,
             SteamState steam, boolean hasXboxProvider, boolean hasXbox, LinkStateResponse minecraft, ObsData obs) {
        this.channelDto = channel;
        this.binding = bindings;
        // No binding (e.g. a random session that drew none) means no detected game either.
        this.gameDto = bindings.isEmpty() ? null : detectedGameOf(bindings.getFirst());
        this.userSettingsDto = settings;
        this.moderatedChannels = channels.stream().filter(c -> !c.id().equals(channel.id())).toList();
        this.hasSteamProvider = steam != null;
        if (steam != null) {
            this.hasSteam = steam.connected();
            this.hasSteamPersonalToken = steam.personalToken();
            this.steamTokenShared = steam.tokenShared();
            this.steamProfilePrivate = steam.profilePrivate();
            this.steamRateLimited = steam.rateLimited();
            this.steamOfflineMode = steam.offlineMode();
        }
        this.hasXboxProvider = hasXboxProvider;
        this.hasXbox = hasXbox;
        this.hasMinecraftProvider = minecraft != null;
        this.minecraftLink = minecraft;
        this.obsData = obs;
        this.widgetToken = UUID.nameUUIDFromBytes(("catapult-widget:" + channel.id()).getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, List<TwitchatEventActionDto>> defaultTwitchatEvents() {
        Map<String, List<TwitchatEventActionDto>> events = new LinkedHashMap<>();
        for (String event : TwitchatEvents.ALL) {
            events.put(event, "STREAM_STARTED".equals(event)
                    ? List.of(new TwitchatEventActionDto("CUSTOM_CHAT_MESSAGE", "FORM",
                    "{\"message\":\"Le bot Catapult est actif.\",\"style\":\"message\",\"icon\":\"live\",\"user\":{\"name\":\"Catapult\"},\"actions\":[]}", true))
                    : List.of());
        }
        return events;
    }

    public void setTwitchatEvent(String eventType, List<TwitchatEventActionDto> payloads) {
        twitchatEvents.put(eventType, List.copyOf(payloads));
    }

    // --- factories -----------------------------------------------------------------------------

    /**
     * Parses {@code jwt} as either a full custom config — a JSON object built by the mock login
     * form — or, for the quick-launch links, a single-digit index into {@link MockPresets}.
     * A malformed config falls back to preset "0" rather than failing the login.
     */
    public static MockData fromJwt(String jwt) {
        if (jwt != null && jwt.startsWith("{")) {
            try {
                return fromConfig(JSON.readValue(jwt, MockConfig.class));
            } catch (Exception e) {
                return fromJwt("0");
            }
        }
        int id = Integer.parseInt(jwt);
        List<ChannelDto> channels = MockPresets.CHANNELS;
        List<BindingDto> bindings = MockPresets.BINDINGS;
        MockData data = new MockData(
                channels.get(Math.min(id, channels.size() - 1)),
                List.of(bindings.get(Math.min(id, bindings.size() - 1))),
                MockPresets.DEFAULT_SETTINGS,
                id == 0 ? channels : List.of(),
                new SteamState(true, true, false, false, false, false),
                false, false, MINECRAFT_UNLINKED, DEFAULT_OBS);
        // The first preset is linked, the second one waits for its friend invitation, the others have no link.
        data.battleNetLink = switch (id) {
            case 0 -> new BattleNetLinkStateResponse("ACCEPTED", MOCK_BATTLE_TAG, MOCK_BOT_BATTLE_TAG);
            case 1 -> new BattleNetLinkStateResponse("PENDING", MOCK_BATTLE_TAG, MOCK_BOT_BATTLE_TAG);
            default -> BATTLENET_UNLINKED;
        };
        data.ankamaLink = switch (id) {
            case 0 -> new AnkamaLinkStateResponse("ACCEPTED", MOCK_ANKAMA_TAG, null);
            case 1 -> new AnkamaLinkStateResponse("PENDING", MOCK_ANKAMA_TAG, MOCK_BOT_ANKAMA_TAG);
            default -> ANKAMA_UNLINKED;
        };
        data.epicLink = switch (id) {
            case 0 -> new EpicLinkStateResponse("ACCEPTED", MOCK_EPIC_NAME, null);
            case 1 -> new EpicLinkStateResponse("PENDING", MOCK_EPIC_NAME, MOCK_BOT_EPIC_NAME);
            default -> EPIC_UNLINKED;
        };
        return data;
    }

    private static MockData fromConfig(MockConfig config) {
        ChannelDto channel = new ChannelDto(MockPresets.uuidOf(config.username), config.twitchId, config.username,
                config.avatarUrl, config.live);

        MockConfig.Binding b = config.binding;
        BindingDto binding = new BindingDto(MockPresets.uuidOf(b.sourceName).toString(), b.status, b.sourceType,
                b.sourceName, b.twitchGameId, b.twitchGameName, b.ignored, b.cclEnabled, Set.copyOf(b.ccls),
                b.twEnabled, b.twOverride, Set.copyOf(b.tws));

        UserSettingsDto settings = new UserSettingsDto(
                config.settings.cclFeatureEnabled, Set.copyOf(config.settings.blockedCcls),
                null, null, Set.of(), false, false, false,
                null, null, Set.of(),
                AVAILABLE_CCLS, config.settings.twFeatureEnabled, Set.copyOf(config.settings.blockedTws), AVAILABLE_TWS,
                // raid.restore-game and stream.title: the mock has no experiments, the settings are offered
                null, true, List.of(), List.of(), false, null, true, null, null, true, true, true,
                // stream.title.guest_stars: offered too, its consent as the config says
                GUEST_STAR_STATES.contains(config.guestStars) ? config.guestStars : "NEEDS_CONSENT",
                // the event messages' experiments: every one open, as the mock checks them (MockTemplates)
                MockTemplates.EVERY_EXPERIMENT);

        MockConfig.Steam steam = config.steam;
        MockData data = new MockData(channel, List.of(binding), settings, List.of(),
                new SteamState(steam.connected, steam.hasPersonalToken, steam.tokenShared,
                        steam.profilePrivate, steam.rateLimited, steam.offlineMode),
                true, config.xbox.connected,
                new LinkStateResponse(config.minecraft.status, config.minecraft.minecraftName,
                        config.minecraft.serviceAccountUsername),
                DEFAULT_OBS);
        data.setBotEnabled(config.botEnabled);
        return data;
    }

    /** The session of an admin impersonating {@code member} (see MockApiService#adminImpersonate): their channel, the defaults otherwise. */
    static MockData impersonating(AdminMemberDto member) {
        MockConfig config = new MockConfig();
        config.username = member.twitchUsername();
        config.twitchId = member.twitchId();
        config.avatarUrl = member.profileImageUrl();
        config.live = false;
        config.botEnabled = member.botEnabled();
        MockData data = fromConfig(config);
        data.channelDto = new ChannelDto(member.id(), member.twitchId(), member.twitchUsername(), member.profileImageUrl(), false);
        return data;
    }

    /**
     * A fresh, randomly-populated channel — for every mock login without a full JSON config, so
     * several mock sessions at once get distinct-looking data instead of the same preset.
     */
    public static MockData random() {
        return random(RANDOM);
    }

    /**
     * Same as {@link #random()}, but seeded from {@code seed} so the same session token always
     * regenerates the same channel (e.g. after a restart lost the in-memory sessions).
     */
    public static MockData randomFrom(String seed) {
        return random(new Random(seed.hashCode()));
    }

    private static MockData random(Random random) {
        String username = RANDOM_NAME_PARTS[random.nextInt(RANDOM_NAME_PARTS.length)]
                + "_" + Integer.toHexString(random.nextInt(0x10000));
        ChannelDto channel = new ChannelDto(new UUID(random.nextLong(), random.nextLong()),
                String.valueOf(10_000_000 + random.nextInt(90_000_000)), username, MockPresets.getDefaultAvatar(random),
                random.nextBoolean());

        boolean hasSteam = random.nextBoolean();
        boolean hasSteamPersonalToken = hasSteam && random.nextBoolean();
        // Draw order matters: randomFrom must keep regenerating the same session for a seed.
        List<BindingDto> bindings = MockPresets.BINDINGS.stream().filter(unused -> random.nextBoolean()).toList();
        boolean tokenShared = hasSteamPersonalToken && random.nextBoolean();
        boolean profilePrivate = hasSteam && random.nextBoolean();
        boolean rateLimited = hasSteam && random.nextBoolean();
        boolean offlineMode = hasSteam && random.nextBoolean();
        boolean hasXbox = random.nextBoolean();

        return new MockData(channel, bindings, MockPresets.DEFAULT_SETTINGS, List.of(),
                new SteamState(hasSteam, hasSteamPersonalToken, tokenShared, profilePrivate, rateLimited, offlineMode),
                true, hasXbox, MINECRAFT_UNLINKED, DEFAULT_OBS);
    }

    // --- reads ---------------------------------------------------------------------------------

    public MockAdminData getAdminData() {
        if (adminData == null) adminData = new MockAdminData(channelDto.id().toString());
        return adminData;
    }

    /** The member's custom bindings and personal API token. */
    MockCustomBindings customBindings() {
        return customBindings;
    }

    /** The member's game card event rules and where their events go. */
    MockGameEvents gameEvents() {
        return gameEvents;
    }

    /** The member's webhooks. */
    MockWebhooks webhooks() {
        return webhooks;
    }

    /** Whether the member has the premium features; only the mock admin page sets it. */
    public boolean isPremium() {
        return customBindings.isPremium();
    }

    public void setPremium(boolean premium) {
        customBindings.setPremium(premium);
    }

    public ChannelListResponse getChannelList() {
        return new ChannelListResponse(channelDto.twitchId(), withFirst(channelDto, moderatedChannels), true);
    }

    /** The dashboard as {@code username} sees it, bindings filtered by status and/or source. */
    public ChannelPageData getPage(String username, String status, String source) {
        List<BindingDto> bindings = binding.stream()
                // Like the API, the automatic filter also returns the bindings an admin mapping set.
                .filter(b -> status == null || status.equalsIgnoreCase(b.status())
                        || ("AUTO".equalsIgnoreCase(status) && "MAPPED".equals(b.status())))
                // The "with drops" filter (source DROPS): the mock's campaign runs on the first binding's category
                .filter(b -> source == null || source.equalsIgnoreCase(b.sourceType())
                        || "DROPS".equalsIgnoreCase(source) && drops().containsKey(b.twitchGameId()))
                .toList();
        // A moderated channel shows as itself; its dashboard otherwise reuses the member's data.
        ChannelDto shown = moderatedChannels.stream().filter(c -> c.twitchUsername().equals(username)).findFirst()
                .orElse(channelDto);
        return new ChannelPageData(
                userOf(shown), username, username.equals(channelDto.twitchUsername()),
                shown.live(), botEnabled, gameDto,
                new PagedBindings(0, bindings.isEmpty() ? 0 : 1, bindings.size(), bindings),
                AVAILABLE_CCLS, userSettingsDto.blockedCcls(), AVAILABLE_TWS, userSettingsDto.blockedTws(),
                status, source, steamData(), hasXboxProvider ? new XboxData(hasXbox) : null, minecraftData(), battleNetData(), obsData,
                obsData == null ? null : TwitchatData.of(twitchatBranch),
                username.equals(channelDto.twitchUsername()) ? customBindings.state() : null,
                // drops: the mock has no experiments, they are offered
                drops(), ankamaData(), epicData(), speedrunData(), retroAchievementsData(), blizzardStatsData(),
                bungieData(),
                riotData(), faceitData(), chessData(), osuData(), hypixelData(), supercellData(),
                // the mock has no experiments: webhooks are offered, premium shown as for custom bindings
                username.equals(channelDto.twitchUsername()) ? webhooks.state(isPremium(), true) : null,
                username.equals(channelDto.twitchUsername()) ? Boolean.TRUE : null);
    }

    /** The mock's one running drops campaign, on the first binding's category. */
    private Map<String, DropDto> drops() {
        Map<String, DropDto> drops = new HashMap<>();
        binding.stream().map(BindingDto::twitchGameId).filter(Objects::nonNull).findFirst().ifPresent(category ->
                drops.put(category, new DropDto("Mock Season", Instant.now().plus(Duration.ofDays(5)),
                        "https://www.twitch.tv/drops/campaigns")));
        return drops;
    }

    private SteamData steamData() {
        return !hasSteamProvider ? null : new SteamData(hasSteam, hasSteamPersonalToken, steamTokenShared,
                steamProfilePrivate, steamRateLimited, steamOfflineMode, steamProfileCacheTtlMinutes);
    }

    private MinecraftData minecraftData() {
        return !hasMinecraftProvider ? null : new MinecraftData(minecraftLink.status(), minecraftLink.minecraftName(),
                minecraftLink.serviceAccountUsername());
    }

    private AnkamaData ankamaData() {
        return new AnkamaData(ankamaLink.status(), ankamaLink.nameTag(), ankamaLink.serviceAccountTag());
    }

    /** The account used: the saved key's owner, else the declared name; the mock never finds a Twitch one. */
    public SpeedrunData speedrunData() {
        String source = speedrunKeySaved ? "api_key" : speedrunUsername != null ? "declared" : null;
        String name = speedrunKeySaved ? MOCK_SPEEDRUN_KEY_OWNER : speedrunUsername;
        return new SpeedrunData(speedrunUsername, speedrunKeySaved, false, speedrunKeySaved ? name : null, name,
                name == null ? null : "https://www.speedrun.com/users/" + name, source);
    }

    public void saveSpeedrunUsername(String name) {
        speedrunUsername = name;
    }

    public void deleteSpeedrunUsername() {
        speedrunUsername = null;
    }

    public void saveSpeedrunKey() {
        speedrunKeySaved = true;
    }

    public void deleteSpeedrunKey() {
        speedrunKeySaved = false;
    }

    public BlizzardStatsData blizzardStatsData() {
        return new BlizzardStatsData(!List.of("NONE", "REMOVED").contains(battleNetLink.status()), blizzardRegion,
                !blizzardCharacters.isEmpty(), blizzardCharacters, blizzardWowMain, true,
                blizzardCharacters.isEmpty() ? null : java.time.Instant.parse("2026-11-20T10:00:00Z"));
    }

    /** The Hypixel card: the mock has a key in its pool, so the card is usable. */
    public HypixelData hypixelData() {
        return new HypixelData(hypixelName, hypixelUuid, true);
    }

    public void saveHypixelAccount(String name, String uuid) {
        this.hypixelName = name;
        this.hypixelUuid = uuid;
    }

    /**
     * The Supercell card: like its Keys tab, the mock has a key for Clash of Clans only, so the two other games show
     * their stats as off. A declared player is named after its tag.
     */
    public SupercellData supercellData() {
        return new SupercellData(supercellGame("clash-of-clans", true), supercellGame("clash-royale", false),
                supercellGame("brawl-stars", false));
    }

    private SupercellData.Game supercellGame(String game, boolean available) {
        String tag = supercellTags.get(game);
        return new SupercellData.Game(tag, tag == null ? null : "Chief " + tag.substring(1), available);
    }

    public void saveSupercellAccount(String game, String tag) {
        supercellTags.put(game, tag);
    }

    public void deleteSupercellAccount(String game) {
        supercellTags.remove(game);
    }

    public void deleteHypixelAccount() {
        hypixelName = null;
        hypixelUuid = null;
    }

    public BungieAccountData bungieData() {
        return bungieLinked ? new BungieAccountData(true, "Simulated#0042", "steam", false, true,
                java.time.Instant.parse("2026-11-20T10:00:00Z")) : BungieAccountData.unlinked(true);
    }

    public void unlinkBungie() {
        bungieLinked = false;
    }

    public OsuAccountData osuData() {
        return osuLinked ? new OsuAccountData(true, "Simulated", false, true,
                java.time.Instant.parse("2026-11-20T10:00:00Z")) : OsuAccountData.unlinked(true);
    }

    public void unlinkOsu() {
        osuLinked = false;
    }

    public void saveBlizzardRegion(String region) {
        blizzardRegion = region;
    }

    /** Picks {@code key} as the main; false when it is not one of the imported characters. */
    public boolean saveBlizzardWowMain(String key) {
        if (blizzardCharacters.stream().noneMatch(c -> c.key().equals(key))) {
            return false;
        }
        blizzardWowMain = key;
        return true;
    }

    public void deleteBlizzardWowCharacters() {
        blizzardCharacters = List.of();
        blizzardWowMain = null;
    }

    /** The Riot card: the mock has a key in its pool, so the card is usable. */
    public RiotData riotData() {
        return new RiotData(riotId, riotId == null ? null : riotPlatform, true);
    }

    public void saveRiotAccount(String riotId, String platform) {
        this.riotId = riotId;
        this.riotPlatform = platform;
    }

    public void deleteRiotAccount() {
        riotId = null;
        riotPlatform = null;
    }

    /** The FACEIT card: the mock has a key in its pool, so the card is usable. */
    public FaceitData faceitData() {
        return new FaceitData(faceitNickname,
                faceitNickname == null ? null : "https://www.faceit.com/en/players/" + faceitNickname, true);
    }

    public void saveFaceitNickname(String nickname) {
        this.faceitNickname = nickname;
    }

    public void deleteFaceitNickname() {
        faceitNickname = null;
    }

    public ChessData chessData() {
        return new ChessData(chesscomUsername, lichessUsername);
    }

    /** Declares {@code name} on {@code site} ({@code chesscom}, lowercased as Chess.com does, or {@code lichess}). */
    public void saveChessUsername(String site, String name) {
        if ("chesscom".equals(site)) {
            chesscomUsername = name.toLowerCase(java.util.Locale.ROOT);
        } else {
            lichessUsername = name;
        }
    }

    public void deleteChessUsername(String site) {
        if ("chesscom".equals(site)) {
            chesscomUsername = null;
        } else {
            lichessUsername = null;
        }
    }

    public RetroAchievementsData retroAchievementsData() {
        return new RetroAchievementsData(retroAchievementsUsername,
                retroAchievementsUsername == null ? null
                        : "https://retroachievements.org/user/" + retroAchievementsUsername,
                retroAchievementsKeySaved, false, true);
    }

    public void saveRetroAchievementsUsername(String name) {
        retroAchievementsUsername = name;
    }

    public void deleteRetroAchievementsUsername() {
        retroAchievementsUsername = null;
    }

    public void saveRetroAchievementsKey() {
        retroAchievementsKeySaved = true;
    }

    public void deleteRetroAchievementsKey() {
        retroAchievementsKeySaved = false;
    }

    private EpicData epicData() {
        return new EpicData(epicLink.status(), epicLink.displayName(), epicLink.serviceAccountName());
    }

    private BattleNetData battleNetData() {
        return new BattleNetData(battleNetLink.status(), battleNetLink.battleTag(),
                battleNetLink.serviceAccountBattleTag());
    }

    public ChannelUserDto getChannelUser() {
        return userOf(channelDto);
    }

    private static ChannelUserDto userOf(ChannelDto channel) {
        return new ChannelUserDto(channel.id().toString(), channel.twitchId(), channel.twitchUsername(),
                channel.profileImageUrl());
    }

    public UserSettingsDto getUserSettings() {
        return userSettingsDto;
    }

    public LinkStateResponse getMinecraftLink() {
        return minecraftLink;
    }

    public BattleNetLinkStateResponse getBattleNetLink() {
        return battleNetLink;
    }

    public AnkamaLinkStateResponse getAnkamaLink() {
        return ankamaLink;
    }

    /** The streamer's {@code nameTag} is linked, its invitation sent: pending until they accept it. */
    public void ankamaEnroll(String nameTag) {
        ankamaLink = new AnkamaLinkStateResponse("PENDING", nameTag, MOCK_BOT_ANKAMA_TAG);
    }

    public void ankamaDisconnect() {
        ankamaLink = ANKAMA_UNLINKED;
    }

    public EpicLinkStateResponse getEpicLink() {
        return epicLink;
    }

    public void epicDisconnect() {
        epicLink = EPIC_UNLINKED;
    }

    public void battleNetDisconnect() {
        battleNetLink = BATTLENET_UNLINKED;
    }

    // --- binding mutations ---------------------------------------------------------------------

    public void setBindingCclEnabled(String bindingId, boolean enabled) {
        updateBinding(bindingId, b -> BindingCopy.of(b).cclEnabled(enabled).build());
    }

    /** Its streamer says the game is now private on Steam: the admin's advice no longer shows. */
    public void setBindingSteamPrivateDone(String bindingId) {
        updateBinding(bindingId, b -> BindingCopy.of(b).steamPrivateAdvice(false).build());
    }

    public void setBindingIgnored(String bindingId, boolean ignored) {
        updateBinding(bindingId, b -> BindingCopy.of(b).ignored(ignored).build());
    }

    public void setBindingTitle(String bindingId, String title) {
        updateBinding(bindingId, b -> BindingCopy.of(b).title(title).build());
    }

    public void deleteBinding(String bindingId) {
        binding = binding.stream().filter(b -> !b.id().equals(bindingId)).toList();
    }

    public void updateBindingGame(String bindingId, String twitchGameId, String twitchGameName, Set<String> ccls) {
        updateBinding(bindingId, b -> BindingCopy.of(b)
                .twitchGame(twitchGameId, twitchGameName).ccls(Set.copyOf(ccls)).build());
    }

    /** Custom trigger warnings override the channel-wide ones. */
    public void setBindingTws(String bindingId, Set<String> tws) {
        updateBinding(bindingId, b -> BindingCopy.of(b).tws(true, Set.copyOf(tws)).build());
    }

    public void resetBindingTws(String bindingId) {
        updateBinding(bindingId, b -> BindingCopy.of(b).tws(false, Set.of()).build());
    }

    public void resetBinding(String bindingId) {
        updateBinding(bindingId, b -> BindingCopy.of(b).ignored(false).cclEnabled(true).twEnabled(true)
                .tws(false, Set.of()).extensions(List.of()).title(null).build());
    }

    public void setBindingTwEnabled(String bindingId, boolean enabled) {
        updateBinding(bindingId, b -> BindingCopy.of(b).twEnabled(enabled).build());
    }

    public void setBindingExtensions(String bindingId, List<ExtensionSlotDto> slots) {
        updateBinding(bindingId, b -> BindingCopy.of(b).extensions(List.copyOf(slots)).build());
    }

    /** Applies {@code mapper} to the binding matching {@code bindingId}, leaving the others untouched. */
    private void updateBinding(String bindingId, UnaryOperator<BindingDto> mapper) {
        binding = binding.stream().map(b -> b.id().equals(bindingId) ? mapper.apply(b) : b).toList();
    }

    // --- settings mutations --------------------------------------------------------------------

    public void saveCclSettings(boolean enabled, Set<String> blockedCcls) {
        userSettingsDto = SettingsCopy.of(userSettingsDto).ccl(enabled, Set.copyOf(blockedCcls)).build();
    }

    public void saveTwSettings(boolean enabled, Set<String> blockedTws) {
        userSettingsDto = SettingsCopy.of(userSettingsDto).tw(enabled, Set.copyOf(blockedTws)).build();
    }

    public void saveNoGameSettings(String twitchGameId, String twitchGameName, Set<String> ccls,
                                   boolean applyOnStreamStart, boolean applyOnNoGame, boolean applyOnStreamEnd) {
        userSettingsDto = SettingsCopy.of(userSettingsDto)
                .noGame(twitchGameId, twitchGameName, Set.copyOf(ccls), applyOnStreamStart, applyOnNoGame, applyOnStreamEnd)
                .build();
    }

    public void saveNoGameExtensions(List<ExtensionSlotDto> slots) {
        userSettingsDto = SettingsCopy.of(userSettingsDto).noGameExtensions(List.copyOf(slots)).build();
    }

    public void saveIncompleteFallbackExtensions(List<ExtensionSlotDto> slots) {
        userSettingsDto = SettingsCopy.of(userSettingsDto).fallbackExtensions(List.copyOf(slots)).build();
    }

    public void saveRaidSettings(Integer restoreGameMinutes) {
        userSettingsDto = SettingsCopy.of(userSettingsDto).raid(restoreGameMinutes).build();
    }

    public void saveTitleSettings(boolean enabled, String template) {
        userSettingsDto = SettingsCopy.of(userSettingsDto).title(enabled, template).build();
    }

    public void saveNoGameTitle(String title) {
        userSettingsDto = SettingsCopy.of(userSettingsDto).noGameTitle(title).build();
    }

    public void saveIncompleteFallbackTitle(String title) {
        userSettingsDto = SettingsCopy.of(userSettingsDto).incompleteFallbackTitle(title).build();
    }

    public void saveIncompleteFallbackSettings(String twitchGameId, String twitchGameName, Set<String> ccls) {
        userSettingsDto = SettingsCopy.of(userSettingsDto)
                .incompleteFallback(twitchGameId, twitchGameName, Set.copyOf(ccls)).build();
    }

    // --- connections ---------------------------------------------------------------------------

    public void minecraftEnroll(String name) {
        minecraftLink = new LinkStateResponse("PENDING", name, null);
    }

    /** Simulates the invite being accepted in-game the moment it's checked — the mock has no game client to poll. */
    public void minecraftSync() {
        if (minecraftLink != null
                && ("PENDING".equals(minecraftLink.status()) || "REMOVED".equals(minecraftLink.status()))) {
            minecraftLink = new LinkStateResponse("ACCEPTED", minecraftLink.minecraftName(),
                    minecraftLink.serviceAccountUsername());
        }
    }

    public void minecraftDisconnect() {
        minecraftLink = MINECRAFT_UNLINKED;
    }

    /** Links a Steam account, as Steam's login sends the popup back: its diagnostics stay as they were. */
    public void steamConnect() {
        hasSteam = true;
    }

    /** Unlinks the Steam account, as catapult-api's disconnect: the personal token stays. */
    public void steamDisconnect() {
        hasSteam = false;
    }

    /** Links an Xbox account, as Microsoft's login sends the member back. */
    public void xboxConnect() {
        hasXbox = true;
    }

    public void xboxDisconnect() {
        hasXbox = false;
    }

    public void saveSteamToken(boolean shared) {
        hasSteamPersonalToken = true;
        steamTokenShared = shared;
    }

    public void setSteamTokenShared(boolean shared) {
        steamTokenShared = shared;
    }

    public void deleteSteamToken() {
        hasSteamPersonalToken = false;
        steamTokenShared = false;
    }

    /** Like catapult-api's page: the code, the link built on it (relative: the mock has no web URL) and who used it. */
    public InvitePageData invitePage() {
        return new InvitePageData(true, channelDto.id(), inviteCode,
                "/join?invite=" + inviteCode, inviteRegeneratedAt, inviteRedemptions);
    }

    public void regenerateInvite() {
        String previous = inviteCode;
        while (previous.equals(inviteCode)) inviteCode = newInviteCode();
        inviteRegeneratedAt = Instant.now();
    }

    /** Eight characters of the join page's alphabet, {@code [A-Z2-9]}. */
    private static String newInviteCode() {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ23456789";
        ThreadLocalRandom random = ThreadLocalRandom.current();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 8; i++) code.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return code.toString();
    }

    /** Mirrors catapult-api: only the channel's own name (case-insensitive) starts the deletion; false otherwise. */
    public boolean requestAccountDeletion(String confirmUsername) {
        if (!channelDto.twitchUsername().equalsIgnoreCase(confirmUsername)) return false;
        accountStatus = "PENDING_DELETION";
        deletionRequestedAt = Instant.now();
        return true;
    }

    public void cancelAccountDeletion() {
        accountStatus = "ACTIVE";
        deletionRequestedAt = null;
    }

    /** Mirrors catapult-api: blank host/port fall back to the defaults, a null password keeps the stored one. */
    public void saveObsSettings(boolean enabled, String host, Integer port, String password) {
        obsData = new ObsData(enabled,
                host == null || host.isBlank() ? DEFAULT_OBS.host() : host,
                port == null ? DEFAULT_OBS.port() : port,
                password != null || obsData != null && obsData.hasPassword());
        if (password != null) obsPassword = password;
    }

    /** Replaces the widget link's token: the old link stops resolving. */
    public void regenerateWidgetToken() {
        widgetToken = UUID.randomUUID();
    }

    /** What GET /api/internal/users/{userId}/settings/twitchat answers. */
    public TwitchatSettingsResponse twitchatSettings() {
        ObsData obs = obsData == null ? DEFAULT_OBS : obsData;
        return new TwitchatSettingsResponse(obs.connected(), obs.host(), obs.port(), obs.hasPassword(), widgetToken.toString());
    }

    /** Mirrors catapult-api: only "auto" or a supported branch. */
    public void saveTwitchatBranch(String branch) {
        if (!TwitchatData.isValid(branch)) {
            throw new IllegalArgumentException("Unknown Twitchat branch " + branch);
        }
        twitchatBranch = branch;
    }

    /**
     * What GET /api/internal/users/{userId}/obs would answer: null unless OBS is enabled. The presets' "has a password"
     * has no actual password behind it, so the password is null until one is saved.
     */
    public TwitchatWidgetConfig obsConnection() {
        return obsData == null || !obsData.connected() ? null
                : new TwitchatWidgetConfig(obsData.host(), obsData.port(), obsPassword, twitchatBranch);
    }

    // --- Guest Star ------------------------------------------------------------------------------

    /** The guests on air, in their order. */
    public List<String> getGuestStars() {
        return List.copyOf(guestStars);
    }

    /** Their names as {@code {{GUEST_STARS}}} shows them: none until the consent is READY, or off stream. */
    public Optional<String> guestStarNames() {
        if (!"READY".equals(userSettingsDto.titleGuestStars()) || !channelDto.live() || guestStars.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(String.join(", ", guestStars));
    }

    /** The consent, NEEDS_CONSENT or READY; anything else is ignored. */
    public void setGuestStarsState(String state) {
        if (GUEST_STAR_STATES.contains(state)) {
            userSettingsDto = SettingsCopy.of(userSettingsDto).guestStars(state).build();
        }
    }

    public void addGuestStar(String name) {
        if (name == null || name.isBlank() || guestStars.contains(name.strip())) return;
        guestStars.add(name.strip());
        followGuestStars();
    }

    public void removeGuestStar(String name) {
        if (guestStars.remove(name)) followGuestStars();
    }

    /** The streamer edits their title by hand: the guests no longer change it. */
    public void setStreamTitleByHand(String title) {
        streamTitle = title == null || title.isBlank() ? null : title.strip();
    }

    /**
     * The live update, as catapult-api does it: the channel-wide template rendered with the guests, sent only while
     * the title is still the one last sent (never changed by hand).
     */
    private void followGuestStars() {
        if (!Objects.equals(streamTitle, lastSentTitle)) return;
        String template = userSettingsDto.titleTemplate();
        if (template == null || template.isBlank()) return;
        String title = renderTitle(template);
        if (title.isEmpty()) return;
        streamTitle = title;
        lastSentTitle = title;
    }

    /** {@code template} with the mock's example game and its guests, trimmed and cut as Twitch would. */
    String renderTitle(String template) {
        String title = template.replace("{{GAME}}", MockApiService.PREVIEW_GAME)
                .replace("{{CATEGORY}}", MockApiService.PREVIEW_GAME)
                .replace("{{GUEST_STARS}}", guestStarNames().orElse(""))
                // The mock's guests are named by their login: mentioned by their name
                .replace("{{@GUEST_STARS}}", guestStarNames().map(names -> "@" + names.replace(", ", ", @")).orElse(""))
                .strip();
        return title.codePointCount(0, title.length()) > MAX_TITLE_LENGTH
                ? title.substring(0, title.offsetByCodePoints(0, MAX_TITLE_LENGTH)).strip() : title;
    }

    // --- admin-only mutators: no UI path reaches these, only the mock admin page ----------------

    public void setChannelLive(boolean live) {
        channelDto = new ChannelDto(channelDto.id(), channelDto.twitchId(), channelDto.twitchUsername(),
                channelDto.profileImageUrl(), live);
    }

    public void setChannelAvatarUrl(String avatarUrl) {
        channelDto = new ChannelDto(channelDto.id(), channelDto.twitchId(), channelDto.twitchUsername(),
                avatarUrl, channelDto.live());
    }

    /** What Catapult now sees running; {@code bindingId} is its binding's, null when it has none. */
    public void setDetectedGame(String bindingId, String sourceType, String sourceName) {
        gameDto = new GameDto(bindingId, sourceName, sourceType);
    }

    public void setProviders(boolean hasSteamProvider, boolean hasSteam, boolean hasXboxProvider, boolean hasXbox) {
        this.hasSteamProvider = hasSteamProvider;
        this.hasSteam = hasSteam;
        this.hasXboxProvider = hasXboxProvider;
        this.hasXbox = hasXbox;
    }

    public void setSteamDiagnostics(boolean profilePrivate, boolean rateLimited, boolean offlineMode, long cacheTtlMinutes) {
        this.steamProfilePrivate = profilePrivate;
        this.steamRateLimited = rateLimited;
        this.steamOfflineMode = offlineMode;
        this.steamProfileCacheTtlMinutes = cacheTtlMinutes;
    }

    /** The binding of that id, or null when there's none. */
    public BindingDto bindingById(String id) {
        return binding.stream().filter(b -> b.id().equals(id)).findFirst().orElse(null);
    }

    /** The first binding, or null when there's none. */
    public BindingDto getPrimaryBinding() {
        return binding.isEmpty() ? null : binding.getFirst();
    }

    /**
     * Replaces every binding at once, as the admin page edits them, {@code status} included
     * (which the dashboard never touches). A binding without an id gets one.
     */
    public void setBindings(List<BindingDto> bindings) {
        binding = bindings.stream()
                .map(b -> b.id() != null && !b.id().isBlank() ? b : new BindingDto(UUID.randomUUID().toString(), b.status(),
                        b.sourceType(), b.sourceName(), b.twitchGameId(), b.twitchGameName(), b.ignored(), b.cclEnabled(),
                        b.ccls(), b.twEnabled(), b.twOverride(), b.tws(), b.boxArtUrl(), b.extensions(), b.title(),
                        b.parentName(), b.parentBindingId()))
                .toList();
    }

    /** Adds a blank binding for the admin page to fill in: the UI has no "add binding" action. */
    public void setModeratedChannels(List<ChannelDto> channels) {
        moderatedChannels = List.copyOf(channels);
    }

    /** Adds a channel the member moderates, under a name no other channel of theirs has. */
    public void addModeratedChannel() {
        int n = moderatedChannels.size() + 1;
        while (hasChannelNamed("moderee_" + n)) n++;
        String username = "moderee_" + n;
        moderatedChannels = Stream.concat(moderatedChannels.stream(), Stream.of(new ChannelDto(MockPresets.uuidOf(username),
                String.valueOf(90_000_000 + n), username, MockPresets.getDefaultAvatar(), false))).toList();
    }

    private boolean hasChannelNamed(String username) {
        return channelDto.twitchUsername().equals(username)
                || moderatedChannels.stream().anyMatch(c -> c.twitchUsername().equals(username));
    }

    /**
     * Adds the WoW: Forever variant of World of Warcraft, as catapult-api lists a Battle.net variant: under the
     * channel's World of Warcraft binding when there is one.
     */
    public void addBattleNetVariant() {
        String parentId = binding.stream()
                .filter(b -> "BATTLENET".equals(b.sourceType()) && "World of Warcraft".equals(b.sourceName()))
                .map(BindingDto::id).findFirst().orElse(null);
        binding = Stream.concat(binding.stream(), Stream.of(new BindingDto(UUID.randomUUID().toString(), "MANUAL",
                "BATTLENET", "WoW: Forever", "18122", "World of Warcraft", false, true, Set.of(), true, false, Set.of(),
                null, List.of(), null, "World of Warcraft", parentId))).toList();
    }

    public void addBinding() {
        binding = Stream.concat(binding.stream(), Stream.of(new BindingDto(UUID.randomUUID().toString(), "MANUAL", "STEAM",
                "Nouveau jeu", "", "", false, true, Set.of(), true, false, Set.of()))).toList();
    }

    public void setSteamPersonalToken(boolean hasPersonalToken, boolean shared) {
        hasSteamPersonalToken = hasPersonalToken;
        steamTokenShared = hasPersonalToken && shared;
    }

    /** The Minecraft link as the admin page forces it: "NONE" unlinks, whatever the name. */
    public void setMinecraft(boolean provider, String status, String name, String serviceAccountUsername) {
        hasMinecraftProvider = provider;
        minecraftLink = status == null || "NONE".equals(status) ? MINECRAFT_UNLINKED
                : new LinkStateResponse(status, blankToNull(name), blankToNull(serviceAccountUsername));
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }

    // --- helpers -------------------------------------------------------------------------------

    private static GameDto detectedGameOf(BindingDto binding) {
        return new GameDto(binding.id(), binding.sourceName(), binding.sourceType());
    }

    private static List<ChannelDto> withFirst(ChannelDto first, List<ChannelDto> others) {
        List<ChannelDto> channels = new ArrayList<>(others);
        channels.addFirst(first);
        return channels;
    }

    /** Copy-and-modify for the immutable BindingDto. */
    private static final class BindingCopy {
        private final BindingDto from;
        private String twitchGameId;
        private String twitchGameName;
        private boolean ignored;
        private boolean cclEnabled;
        private Set<String> ccls;
        private boolean twEnabled;
        private boolean twOverride;
        private Set<String> tws;
        private List<ExtensionSlotDto> extensions;
        private String title;
        private boolean steamPrivateAdvice;

        private BindingCopy(BindingDto from) {
            this.from = from;
            this.twitchGameId = from.twitchGameId();
            this.twitchGameName = from.twitchGameName();
            this.ignored = from.ignored();
            this.cclEnabled = from.cclEnabled();
            this.ccls = from.ccls();
            this.twEnabled = from.twEnabled();
            this.twOverride = from.twOverride();
            this.tws = from.tws();
            this.extensions = from.extensions();
            this.title = from.title();
            this.steamPrivateAdvice = from.steamPrivateAdvice();
        }

        static BindingCopy of(BindingDto from) {
            return new BindingCopy(from);
        }

        BindingCopy twitchGame(String id, String name) {
            this.twitchGameId = id;
            this.twitchGameName = name;
            return this;
        }

        BindingCopy ignored(boolean ignored) {
            this.ignored = ignored;
            return this;
        }

        BindingCopy cclEnabled(boolean cclEnabled) {
            this.cclEnabled = cclEnabled;
            return this;
        }

        BindingCopy ccls(Set<String> ccls) {
            this.ccls = ccls;
            return this;
        }

        BindingCopy twEnabled(boolean twEnabled) {
            this.twEnabled = twEnabled;
            return this;
        }

        BindingCopy tws(boolean override, Set<String> tws) {
            this.twOverride = override;
            this.tws = tws;
            return this;
        }

        BindingCopy extensions(List<ExtensionSlotDto> extensions) {
            this.extensions = extensions;
            return this;
        }

        BindingCopy title(String title) {
            this.title = title;
            return this;
        }

        BindingCopy steamPrivateAdvice(boolean steamPrivateAdvice) {
            this.steamPrivateAdvice = steamPrivateAdvice;
            return this;
        }

        BindingDto build() {
            return new BindingDto(from.id(), from.status(), from.sourceType(), from.sourceName(), twitchGameId,
                    twitchGameName, ignored, cclEnabled, ccls, twEnabled, twOverride, tws, from.boxArtUrl(), extensions,
                    title, from.parentName(), from.parentBindingId(), steamPrivateAdvice);
        }
    }

    /** Copy-and-modify for the immutable UserSettingsDto, one settings card at a time. */
    private static final class SettingsCopy {
        private final UserSettingsDto from;
        private boolean cclEnabled;
        private Set<String> blockedCcls;
        private String noGameId;
        private String noGameName;
        private Set<String> noGameCcls;
        private boolean applyOnStreamStart;
        private boolean applyOnNoGame;
        private boolean applyOnStreamEnd;
        private String fallbackId;
        private String fallbackName;
        private Set<String> fallbackCcls;
        private boolean twEnabled;
        private Set<String> blockedTws;
        private Integer raidMinutes;
        private List<ExtensionSlotDto> noGameExtensions;
        private List<ExtensionSlotDto> fallbackExtensions;
        private boolean titleEnabled;
        private String titleTemplate;
        private String noGameTitle;
        private String incompleteFallbackTitle;
        private String guestStars;

        private SettingsCopy(UserSettingsDto from) {
            this.from = from;
            this.cclEnabled = from.cclFeatureEnabled();
            this.blockedCcls = from.blockedCcls();
            this.noGameId = from.noGameTwitchGameId();
            this.noGameName = from.noGameTwitchGameName();
            this.noGameCcls = from.noGameCcls();
            this.applyOnStreamStart = from.applyDefaultOnStreamStart();
            this.applyOnNoGame = from.applyDefaultOnNoGame();
            this.applyOnStreamEnd = from.applyDefaultOnStreamEnd();
            this.fallbackId = from.incompleteFallbackTwitchGameId();
            this.fallbackName = from.incompleteFallbackTwitchGameName();
            this.fallbackCcls = from.incompleteFallbackCcls();
            this.twEnabled = from.twFeatureEnabled();
            this.blockedTws = from.blockedTws();
            this.raidMinutes = from.raidRestoreGameMinutes();
            this.noGameExtensions = from.noGameExtensions();
            this.fallbackExtensions = from.incompleteFallbackExtensions();
            this.titleEnabled = Boolean.TRUE.equals(from.titleFeatureEnabled());
            this.titleTemplate = from.titleTemplate();
            this.noGameTitle = from.noGameTitle();
            this.incompleteFallbackTitle = from.incompleteFallbackTitle();
            this.guestStars = from.titleGuestStars();
        }

        SettingsCopy guestStars(String state) {
            this.guestStars = state;
            return this;
        }

        static SettingsCopy of(UserSettingsDto from) {
            return new SettingsCopy(from);
        }

        SettingsCopy ccl(boolean enabled, Set<String> blocked) {
            this.cclEnabled = enabled;
            this.blockedCcls = blocked;
            return this;
        }

        SettingsCopy tw(boolean enabled, Set<String> blocked) {
            this.twEnabled = enabled;
            this.blockedTws = blocked;
            return this;
        }

        SettingsCopy noGame(String id, String name, Set<String> ccls,
                            boolean onStreamStart, boolean onNoGame, boolean onStreamEnd) {
            this.noGameId = id;
            this.noGameName = name;
            this.noGameCcls = ccls;
            this.applyOnStreamStart = onStreamStart;
            this.applyOnNoGame = onNoGame;
            this.applyOnStreamEnd = onStreamEnd;
            return this;
        }

        SettingsCopy title(boolean enabled, String template) {
            this.titleEnabled = enabled;
            this.titleTemplate = template;
            return this;
        }

        SettingsCopy noGameTitle(String title) {
            this.noGameTitle = title;
            return this;
        }

        SettingsCopy incompleteFallbackTitle(String title) {
            this.incompleteFallbackTitle = title;
            return this;
        }

        SettingsCopy raid(Integer minutes) {
            this.raidMinutes = minutes;
            return this;
        }

        SettingsCopy incompleteFallback(String id, String name, Set<String> ccls) {
            this.fallbackId = id;
            this.fallbackName = name;
            this.fallbackCcls = ccls;
            return this;
        }

        SettingsCopy noGameExtensions(List<ExtensionSlotDto> slots) {
            this.noGameExtensions = slots;
            return this;
        }

        SettingsCopy fallbackExtensions(List<ExtensionSlotDto> slots) {
            this.fallbackExtensions = slots;
            return this;
        }

        UserSettingsDto build() {
            return new UserSettingsDto(cclEnabled, blockedCcls, noGameId, noGameName, noGameCcls,
                    applyOnStreamStart, applyOnNoGame, applyOnStreamEnd, fallbackId, fallbackName, fallbackCcls,
                    from.availableCcls(), twEnabled, blockedTws, from.availableTws(),
                    raidMinutes, from.raidRestoreGameAvailable(), noGameExtensions, fallbackExtensions,
                    titleEnabled, titleTemplate, from.titleAvailable(), noGameTitle, incompleteFallbackTitle,
                    from.titlePreviewAvailable(), from.titleConditionsAvailable(), from.titleDropsAvailable(),
                    guestStars, from.templateEventExperiments());
        }
    }
}
