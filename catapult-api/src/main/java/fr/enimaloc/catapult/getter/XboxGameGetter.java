package fr.enimaloc.catapult.getter;

import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.service.debug.DetectionTrace;
import fr.enimaloc.catapult.service.metrics.ExternalApiObservations;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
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

/**
 * Detects the current game through the Xbox Live presence API, with the user's
 * XSTS token (no service account: each user queries their own presence
 * with their own linked OAuth2 token).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty("xbox.enabled")
public class XboxGameGetter implements GameGetter {

    private static final String PRESENCE_URL = "https://userpresence.xboxlive.com/users/xuid({xuid})";
    /** Titlehub (not officially documented): the only source of the Store Product ID IGDB expects, since the presence's titleId is not that identifier. */
    private static final String TITLE_DETAIL_URL = "https://titlehub.xboxlive.com/users/xuid({xuid})/titles/titleid({titleId})/decoration/detail";
    /**
     * Titles standing for the Xbox app/shell itself (not a game in progress): "Home" on console,
     * "Online" for the Xbox app on PC/mobile/companion. Their titleId varies by platform (unlike
     * {@link #titleIdBlacklist}, which only covers the console dashboard), so they are also filtered by name.
     */
    private static final Set<String> DASHBOARD_TITLE_NAMES = Set.of("Home", "Online");
    /** Xbox Live titleId of Minecraft (legacy Win32 build, with no Store Product ID); detected separately by {@link MinecraftPresenceGetter} when active. */
    private static final String MINECRAFT_XBOX_TITLE_ID = "1791712750";

    private final RestClient restClient;
    private final OAuthTokenRepository oAuthTokenRepository;
    private final XboxUserTokenService tokenService;
    private final ExternalApiObservations apiObservations;
    private final Optional<MinecraftPresenceGetter> minecraftPresenceGetter;
    private final XboxTitleDetailCache titleDetailCache;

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

    @Override
    public String name() {
        return "Xbox";
    }

    @Override
    public Optional<DetectedGame> getCurrentGame(UserAccount user) {
        if (oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.XBOX).isEmpty()) {
            DetectionTrace.reason("no linked Xbox token");
            return Optional.empty();
        }
        Optional<XboxUserTokenService.XstsSession> token = tokenService.getToken(user);
        if (token.isEmpty()) {
            DetectionTrace.reason("token refresh failed");
            return Optional.empty();
        }
        XboxUserTokenService.XstsSession session = token.get();
        List<TitlePresence> active = fetchActiveTitles(user, session);
        List<String> skipped = new ArrayList<>();
        for (TitlePresence title : active) {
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

    @SuppressWarnings("unchecked")
    private List<TitlePresence> fetchActiveTitles(UserAccount user, XboxUserTokenService.XstsSession session) {
        return apiObservations.observe("xbox", "get_presence", () -> {
            try {
                Map<String, Object> response = restClient.get()
                    .uri(PRESENCE_URL + "?level=all", session.xuid())
                    .header("Authorization", "XBL3.0 x=" + session.userHash() + ";" + session.token())
                    .header("x-xbl-contract-version", "3")
                    .retrieve()
                    .body(Map.class);
                return extractActiveTitles(response);
            } catch (HttpServerErrorException.ServiceUnavailable e) {
                // An empty presence would read as "stopped playing": the whole detection is skipped instead
                throw DetectionTimeoutException.unavailable(name(), e);
            } catch (Exception e) {
                log.warn("Failed to fetch Xbox presence for user {}: {}", user.getId(), e.getMessage());
                return List.of();
            }
        });
    }

    @SuppressWarnings("unchecked")
    private List<TitlePresence> extractActiveTitles(Map<String, Object> response) {
        List<TitlePresence> active = new ArrayList<>();
        if (response == null) return active;
        List<Map<String, Object>> devices = (List<Map<String, Object>>) response.get("devices");
        if (devices == null) return active;

        for (Map<String, Object> device : devices) {
            List<Map<String, Object>> titles = (List<Map<String, Object>>) device.get("titles");
            if (titles == null) continue;
            for (Map<String, Object> title : titles) {
                String titleName = (String) title.get("name");
                String state = (String) title.get("state");
                if (titleName == null || DASHBOARD_TITLE_NAMES.contains(titleName)) continue;
                if (!"Active".equals(state)) continue;
                String titleId = String.valueOf(title.get("id"));
                if (titleIdBlacklist.contains(titleId)) continue;
                active.add(new TitlePresence(titleId, titleName));
            }
        }
        return active;
    }

    /**
     * A title's Titlehub detail: its type ("Game", "App"...) and its Store Product ID (the format IGDB expects),
     * from {@link XboxTitleDetailCache} when a recent answer is known, else in one call. Falls back to an empty
     * detail (not cached) if the call fails, except on a 503.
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
                return extractTitleDetail(response);
            } catch (HttpServerErrorException.ServiceUnavailable e) {
                // Falling back to the titleId would read as a game change: the whole detection is skipped instead
                throw DetectionTimeoutException.unavailable(name(), e);
            } catch (Exception e) {
                log.warn("Failed to fetch Xbox title detail for titleId {}: {}", titleId, e.getMessage());
                return XboxTitleDetail.EMPTY;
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
        Optional<String> productId = Optional.empty();
        Map<String, Object> detail = (Map<String, Object>) first.get("detail");
        if (detail != null) {
            List<Map<String, Object>> availabilities = (List<Map<String, Object>>) detail.get("availabilities");
            if (availabilities != null && !availabilities.isEmpty()) {
                Object availabilityId = availabilities.getFirst().get("AvailabilityId");
                if (availabilityId != null) productId = Optional.of(String.valueOf(availabilityId));
            }
        }
        return new XboxTitleDetail(typeName, productId);
    }

    private record TitlePresence(String titleId, String titleName) {}
}
