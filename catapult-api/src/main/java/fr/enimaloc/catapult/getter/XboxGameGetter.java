package fr.enimaloc.catapult.getter;

import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.service.binding.SourceIdMigration;
import fr.enimaloc.catapult.service.debug.DetectionTrace;
import fr.enimaloc.catapult.service.metrics.ExternalApiObservations;
import fr.enimaloc.catapult.service.dryrun.DryRunRegistry;
import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;
import fr.enimaloc.catapult.service.xbox.XboxLinkHolder;
import fr.enimaloc.catapult.service.xbox.XboxPresenceDetails;
import fr.enimaloc.catapult.service.xbox.XboxPresenceSourceListener;
import fr.enimaloc.catapult.service.xbox.rta.XboxPresenceVariant;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import fr.enimaloc.catapult.service.xbox.rta.XboxPresenceState;
import fr.enimaloc.catapult.service.xbox.rta.XboxRealtimePresence;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Detects the current game through the Xbox Live presence API, with the user's
 * XSTS token (no service account: each user queries their own presence
 * with their own linked OAuth2 token).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty("xbox.enabled")
public class XboxGameGetter implements GameGetter, fr.enimaloc.catapult.service.xbox.rta.XboxPresenceReader {

    private static final String PRESENCE_URL = "https://userpresence.xboxlive.com/users/xuid({xuid})";
    /** The member's own presence through the social hub, read by variant {@link XboxPresenceVariant#PEOPLEHUB}. */
    static final String PEOPLEHUB_URL =
        "https://peoplehub.xboxlive.com/users/me/people/xuids({xuid})/decoration/presencedetail";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Titlehub (not officially documented): the title's type, which tells apps from games. */
    private static final String TITLE_DETAIL_URL = "https://titlehub.xboxlive.com/users/xuid({xuid})/titles/titleid({titleId})/decoration/detail";
    /**
     * Titles standing for the Xbox app/shell itself (not a game in progress): "Home" on console,
     * "Online" for the Xbox app on PC/mobile/companion. Their titleId varies by platform (unlike
     * {@link #titleIdBlacklist}, which only covers the console dashboard), so they are also filtered by name.
     */
    /** Xbox Live titleId of Minecraft (legacy Win32 build, with no Store Product ID); detected separately by {@link MinecraftPresenceGetter} when active. */
    private static final String MINECRAFT_XBOX_TITLE_ID = "1791712750";

    private final RestClient restClient;
    private final OAuthTokenRepository oAuthTokenRepository;
    private final XboxUserTokenService tokenService;
    private final ExternalApiObservations apiObservations;
    private final Optional<MinecraftPresenceGetter> minecraftPresenceGetter;
    private final XboxTitleDetailCache titleDetailCache;
    private final Optional<XboxRealtimePresence> realtimePresence;
    private final DryRunRegistry dryRuns;
    private final MeterRegistry meterRegistry;
    private final XboxProductIdLookup productIdLookup;
    private final SourceIdMigration sourceIdMigration;

    @Value("${xbox.title-id-blacklist:1626579248}")
    private String titleIdBlacklistRaw;

    private Set<String> titleIdBlacklist;

    @PostConstruct
    void init() {
        titleIdBlacklist = Arrays.stream(titleIdBlacklistRaw.split(","))
            .map(String::trim)
            .filter(id -> !id.isEmpty())
            .collect(Collectors.toCollection(HashSet::new));
        if (minecraftPresenceGetter.isPresent()) {
            titleIdBlacklist.add(MINECRAFT_XBOX_TITLE_ID);
        }
    }

    /** Whose link serves a member: their own outside the simulation. */
    private XboxLinkHolder linkHolder = XboxLinkHolder.SELF;

    /** Hears each read's source: the simulation's comparison, none outside it. */
    private volatile XboxPresenceSourceListener sourceListener;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSourceListener(XboxPresenceSourceListener sourceListener) {
        this.sourceListener = sourceListener;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setLinkHolder(XboxLinkHolder linkHolder) {
        this.linkHolder = linkHolder;
    }

    @Override
    public String name() {
        return "Xbox";
    }

    @Override
    public Optional<DetectedGame> getCurrentGame(UserAccount user) {
        UserAccount holder = linkHolder.holderOf(user);
        if (oAuthTokenRepository.findByUserAndProvider(holder, OAuthToken.Provider.XBOX).isEmpty()) {
            DetectionTrace.reason("no linked Xbox token");
            return Optional.empty();
        }
        Optional<XboxUserTokenService.XstsSession> token = tokenService.getToken(holder);
        if (token.isEmpty()) {
            DetectionTrace.reason("token refresh failed");
            return Optional.empty();
        }
        XboxUserTokenService.XstsSession session = token.get();
        List<XboxActiveTitle> active = activeTitles(user, session);
        List<String> skipped = new ArrayList<>();
        for (XboxActiveTitle title : active) {
            XboxTitleDetail detail = resolveTitleDetail(session, title.titleId());
            if (detail.isApp()) {
                log.debug("Skipping Xbox title {} ({}): Titlehub lists it as {}, not a game",
                    title.titleId(), title.titleName(), detail.type());
                skipped.add(title.titleId() + " (" + detail.type() + ")");
                continue;
            }
            if (detail.productId().isEmpty() && (title.titleName() == null || title.titleName().isBlank())) {
                // No Store id and no name: the raw titleId would match nothing and switch the channel to the
                // unknown-game category in the middle of a stream, so this pass is dropped instead
                log.warn("Xbox title {} has neither a Titlehub detail nor a name: detection skipped", title.titleId());
                throw DetectionTimeoutException.unidentified(name(), "title " + title.titleId());
            }
            String productId = detail.productId().orElse(title.titleId());
            adoptLegacyBinding(user, productId, title.titleId(), detail);
            return Optional.of(new DetectedGame(productId, GameBinding.SourceType.XBOX, title.titleName()));
        }
        if (active.isEmpty()) {
            DetectionTrace.reason("no active title");
        } else {
            DetectionTrace.reason("only apps are active");
            DetectionTrace.detail("skipped", skipped);
        }
        return Optional.empty();
    }

    /**
     * The member's active titles: from their realtime presence state when its socket is healthy and signalled no
     * change since the last read, else over REST. A fresh detection (asked for, or in dry run)
     * always reads over REST. A REST answer is stored in the state; a failed one is not, so it is asked again.
     */
    private List<XboxActiveTitle> activeTitles(UserAccount user, XboxUserTokenService.XstsSession session) {
        XboxPresenceVariant variant = variantOf(user);
        if (variant == XboxPresenceVariant.FRIEND && realtimePresence.map(r -> !r.friendAccountConfigured()).orElse(true)) {
            DetectionTrace.detail("friendAccount", "missing");
        }
        Optional<XboxPresenceState> state = realtimePresence.flatMap(realtime -> realtime.stateFor(user.getId()));
        // Debug mode only watches: it reads the presence the same way as without it
        boolean fresh = FreshDetection.required() || (dryRuns != null && dryRuns.isActive(user.getId()));
        if (state.isPresent() && !fresh) {
            Optional<List<XboxActiveTitle>> clean = state.get().cleanPresence();
            if (clean.isPresent()) {
                String origin = state.get().origin();
                presenceSource(user, "rest".equals(origin) ? "rta-cache" : origin);
                return clean.get();
            }
            Optional<List<XboxActiveTitle>> expired = state.get().expiredPresence();
            if (expired.isPresent()) {
                return reread(user, session, variant, state.get(), expired.get());
            }
        }
        String source = state.isEmpty() ? "rest-no-rta"
            : fresh ? "rest-fresh"
            : state.get().healthy() ? "rest" : "rest-no-rta";
        long generation = state.map(XboxPresenceState::generation).orElse(0L);
        presenceSource(user, restSource(source, variant));
        Optional<List<XboxActiveTitle>> fetched = fetchActiveTitles(user, session, variant);
        fetched.ifPresent(titles -> state.ifPresent(s -> s.storeIfUnchanged(generation, titles)));
        return fetched.orElse(List.of());
    }

    /**
     * Reads again a presence trusted for too long. Another game replaces it; no game, or a failed read, keeps it:
     * leaving a game always comes with an RTA event, so only that event may end it.
     */
    private List<XboxActiveTitle> reread(UserAccount user, XboxUserTokenService.XstsSession session,
                                         XboxPresenceVariant variant, XboxPresenceState state,
                                         List<XboxActiveTitle> cached) {
        long generation = state.generation();
        presenceSource(user, restSource("rest-expired", variant));
        Optional<List<XboxActiveTitle>> fetched = fetchActiveTitles(user, session, variant);
        if (fetched.isPresent() && !fetched.get().isEmpty()) {
            state.storeIfUnchanged(generation, fetched.get());
            return fetched.get();
        }
        if (fetched.isPresent()) {
            state.confirmUnchanged(generation);
        }
        DetectionTrace.detail("keptPresence", fetched.isPresent() ? "no title over REST" : "REST read failed");
        return cached;
    }

    /** The member's variant as their socket knows it; {@link XboxPresenceVariant#CONTROL} without one. */
    private XboxPresenceVariant variantOf(UserAccount user) {
        XboxPresenceVariant variant = realtimePresence.map(realtime -> realtime.variantFor(user.getId())).orElse(null);
        return variant == null ? XboxPresenceVariant.CONTROL : variant;
    }

    /** A REST read's source, naming peoplehub when it is the one read ({@code rest-peoplehub}, {@code rest-peoplehub-expired}...). */
    private static String restSource(String source, XboxPresenceVariant variant) {
        return variant == XboxPresenceVariant.PEOPLEHUB ? source.replaceFirst("^rest", "rest-peoplehub") : source;
    }

    private void presenceSource(UserAccount user, String source) {
        DetectionTrace.detail("presenceSource", source);
        XboxPresenceSourceListener listener = sourceListener;
        if (listener != null && user.getId() != null) {
            listener.onSource(user.getId(), source);
        }
        meterRegistry.counter("catapult.xbox.presence.source", "source", source).increment();
    }

    /** The presence's active titles over REST; empty when the call failed (a 503 or a 429 skips the whole detection). */
    @SuppressWarnings("unchecked")
    private Optional<List<XboxActiveTitle>> fetchActiveTitles(UserAccount user, XboxUserTokenService.XstsSession session,
                                                              XboxPresenceVariant variant) {
        boolean peoplehub = variant == XboxPresenceVariant.PEOPLEHUB;
        return apiObservations.observe("xbox", peoplehub ? "get_peoplehub_presence" : "get_presence", () -> {
            try {
                return Optional.of(presence(session, peoplehub));
            } catch (HttpServerErrorException.ServiceUnavailable | HttpClientErrorException.TooManyRequests e) {
                // An empty presence would read as "stopped playing": the whole detection is skipped instead
                throw DetectionTimeoutException.unavailable(name(), e);
            } catch (Exception e) {
                log.warn("Failed to fetch Xbox presence for user {}: {}", user.getId(), e.getMessage());
                return Optional.empty();
            }
        });
    }

    /** The member's active titles over REST, {@code peoplehub} or {@code userpresence}; throws what the call threw. */
    @SuppressWarnings("unchecked")
    private List<XboxActiveTitle> presence(XboxUserTokenService.XstsSession session, boolean peoplehub) {
        if (peoplehub) {
            Map<String, Object> response = restClient.get()
                .uri(PEOPLEHUB_URL, session.xuid())
                .header("Authorization", "XBL3.0 x=" + session.userHash() + ";" + session.token())
                .header("x-xbl-contract-version", "3")
                .header("Accept-Language", "en-US")
                .retrieve()
                .body(Map.class);
            return extractPeoplehubTitles(response);
        }
        Map<String, Object> response = restClient.get()
            .uri(PRESENCE_URL + "?level=all", session.xuid())
            .header("Authorization", "XBL3.0 x=" + session.userHash() + ";" + session.token())
            .header("x-xbl-contract-version", "3")
            .retrieve()
            .body(Map.class);
        return extractActiveTitles(response);
    }

    /** An observation's read (see {@link fr.enimaloc.catapult.service.xbox.rta.XboxPresenceReader}): no state is touched. */
    @Override
    public Read read(UserAccount user, XboxUserTokenService.XstsSession session, XboxPresenceVariant variant) {
        boolean peoplehub = variant == XboxPresenceVariant.PEOPLEHUB;
        return apiObservations.observe("xbox", peoplehub ? "observe_peoplehub_presence" : "observe_presence", () -> {
            try {
                return new Read.Titles(presence(session, peoplehub));
            } catch (HttpClientErrorException.TooManyRequests e) {
                return new Read.RateLimited();
            } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
                return new Read.Refused();
            } catch (Exception e) {
                log.debug("Observation read of the Xbox presence of user {} failed: {}", user.getId(), e.toString());
                return new Read.Unavailable();
            }
        });
    }

    /** The member's games in a peoplehub answer: {@code people[0].presenceDetails}, see {@link XboxPresenceDetails}. */
    private List<XboxActiveTitle> extractPeoplehubTitles(Map<String, Object> response) {
        if (response == null) {
            return List.of();
        }
        JsonNode people = JSON.valueToTree(response).get("people");
        if (people == null || !people.isArray() || people.isEmpty()) {
            return List.of();
        }
        return XboxPresenceDetails.activeTitles(people.get(0).get("presenceDetails"), titleIdBlacklist);
    }

    @SuppressWarnings("unchecked")
    private List<XboxActiveTitle> extractActiveTitles(Map<String, Object> response) {
        List<XboxActiveTitle> active = new ArrayList<>();
        if (response == null) return active;
        List<Map<String, Object>> devices = (List<Map<String, Object>>) response.get("devices");
        if (devices == null) return active;

        for (Map<String, Object> device : devices) {
            List<Map<String, Object>> titles = (List<Map<String, Object>>) device.get("titles");
            if (titles == null) continue;
            for (Map<String, Object> title : titles) {
                String titleName = (String) title.get("name");
                String state = (String) title.get("state");
                if (titleName == null || XboxPresenceDetails.DASHBOARD_TITLE_NAMES.contains(titleName)) continue;
                if (!"Active".equals(state)) continue;
                String titleId = String.valueOf(title.get("id"));
                if (titleIdBlacklist.contains(titleId)) continue;
                active.add(new XboxActiveTitle(titleId, titleName));
            }
        }
        return active;
    }

    /**
     * Moves the member's binding stored under an id older versions used for this title (a Titlehub AvailabilityId,
     * or the raw titleId) to {@code sourceId}, so the change of identifier keeps their settings.
     */
    private void adoptLegacyBinding(UserAccount user, String sourceId, String titleId, XboxTitleDetail detail) {
        List<String> legacy = new ArrayList<>(detail.availabilityIds());
        legacy.add(titleId);
        try {
            sourceIdMigration.adopt(user, GameBinding.SourceType.XBOX, sourceId, legacy);
        } catch (RuntimeException e) {
            log.warn("Could not move the legacy Xbox binding of user {} to {}: {}", user.getId(), sourceId,
                e.getMessage());
        }
    }

    /**
     * A title's detail: its Titlehub type ("Game", "App"...) and its Store Product ID (the format IGDB expects),
     * from {@link XboxTitleDetailCache} when a recent answer is known, else in one call each. Without a type (not
     * cached) if Titlehub fails, except on a 503; skips the detection when the Store cannot answer.
     */
    private XboxTitleDetail resolveTitleDetail(XboxUserTokenService.XstsSession session, String titleId) {
        Optional<XboxTitleDetail> cached = titleDetailCache.get(titleId);
        if (cached.isPresent()) {
            return cached.get();
        }
        XboxTitleDetail fetched = fetchTitleDetail(session, titleId);
        titleDetailCache.put(titleId, fetched);
        return fetched;
    }

    @SuppressWarnings("unchecked")
    private XboxTitleDetail fetchTitleDetail(XboxUserTokenService.XstsSession session, String titleId) {
        return apiObservations.observe("xbox", "get_title_detail", () -> {
            try {
                Map<String, Object> response = restClient.get()
                    .uri(TITLE_DETAIL_URL, session.xuid(), titleId)
                    .header("Authorization", "XBL3.0 x=" + session.userHash() + ";" + session.token())
                    .header("x-xbl-contract-version", "2")
                    .header("Accept-Language", "en-US") // Required by Titlehub (400 without a valid locale); determines no displayed content.
                    .retrieve()
                    .body(Map.class);
                XboxTitleDetail titlehub = extractTitleDetail(response);
                if (titlehub.isApp()) {
                    return titlehub;
                }
                return new XboxTitleDetail(titlehub.type(), lookupProductId(titleId), titlehub.availabilityIds());
            } catch (HttpServerErrorException.ServiceUnavailable | HttpClientErrorException.TooManyRequests e) {
                // Falling back to the titleId would read as a game change: the whole detection is skipped instead
                throw DetectionTimeoutException.unavailable(name(), e);
            } catch (DetectionTimeoutException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Failed to fetch Xbox title detail for titleId {}: {}", titleId, e.getMessage());
                // Not cached (no type): the Store still names the product, so the binding does not change
                return new XboxTitleDetail(null, lookupProductId(titleId), List.of());
            }
        });
    }

    @SuppressWarnings("unchecked")
    private XboxTitleDetail extractTitleDetail(Map<String, Object> response) {
        if (response == null) return XboxTitleDetail.EMPTY;
        List<Map<String, Object>> titles = (List<Map<String, Object>>) response.get("titles");
        if (titles == null || titles.isEmpty()) return XboxTitleDetail.EMPTY;
        Map<String, Object> first = titles.getFirst();
        Object type = first.get("type");
        String typeName = type == null ? null : String.valueOf(type);
        List<String> availabilityIds = new ArrayList<>();
        Map<String, Object> detail = (Map<String, Object>) first.get("detail");
        if (detail != null) {
            List<Map<String, Object>> availabilities = (List<Map<String, Object>>) detail.get("availabilities");
            if (availabilities != null) {
                for (Map<String, Object> availability : availabilities) {
                    Object availabilityId = availability.get("AvailabilityId");
                    if (availabilityId != null) availabilityIds.add(String.valueOf(availabilityId));
                }
            }
        }
        return new XboxTitleDetail(typeName, Optional.empty(), List.copyOf(availabilityIds));
    }

    /**
     * The title's Store Product ID, empty when the Store has none (its titleId then stands for it). A failed lookup
     * skips the detection: falling back to the titleId for one pass would read as a change of game.
     */
    private Optional<String> lookupProductId(String titleId) {
        try {
            return productIdLookup.productIdOf(titleId);
        } catch (RuntimeException e) {
            log.warn("Xbox Store lookup failed for titleId {}: {}", titleId, e.getMessage());
            throw DetectionTimeoutException.unavailable(name(), e);
        }
    }
}
