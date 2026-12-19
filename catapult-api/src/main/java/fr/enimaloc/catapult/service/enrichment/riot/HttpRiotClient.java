package fr.enimaloc.catapult.service.enrichment.riot;

import fr.enimaloc.catapult.getter.riot.RiotApiKeyRotator;
import fr.enimaloc.catapult.getter.riot.RiotApiKeyRotator.Family;
import fr.enimaloc.catapult.service.ApiKeyHasher;
import fr.enimaloc.catapult.service.enrichment.EnrichmentUserAgent;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.Champion;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.Champions;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LeagueEntry;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LiveGame;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LolMatch;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LolSummoner;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.RiotAccountRef;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.TftMatch;
import fr.enimaloc.catapult.service.enrichment.riot.RiotPlatform.Cluster;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * {@link RiotClient} over {@code https://<platform|cluster>.api.riotgames.com}, with a key of the shared pool, and
 * Data Dragon ({@code ddragon.leagueoflegends.com}, no key). The key only travels in the {@code X-Riot-Token} header
 * (never in a URL), and no key or body is ever put in an exception message or a log. Redirects are never followed and
 * any 3xx is an error; a 2xx that is not JSON or not of the expected shape is an error, never "absent"; only Riot's
 * JSON "Data not found" 404 means "not found" (a "Resource not found" for a retired route is an error). The account
 * call picks a key of the pool: one Riot refuses (401) is set aside for that cluster, one it does not let use the
 * account routes (403) is kept off them, and the call is tried once more with another key. The calls by PUUID use the
 * key that resolved it (Riot encrypts its ids per key project): that key gone from the pool, or Riot's 400
 * "Exception decrypting", is a {@link RiotStaleIdException}; a 403 keeps the key off that game's routes only. A 429
 * pauses only the key's bucket on that host (the limiter's). Every request asks the {@link RiotRateLimiter} first;
 * the match routes and the league reads "now", read by the game events poller only, never wait for it (a delayed
 * slot is refused).
 */
@Component
public class HttpRiotClient implements RiotClient {

    static final String DDRAGON = "https://ddragon.leagueoflegends.com";
    static final String TOKEN_HEADER = "X-Riot-Token";
    static final String USER_AGENT = EnrichmentUserAgent.VALUE;
    static final int MAX_BYTES = 1024 * 1024;
    /** Data Dragon's champion list is about 160 kB in 2026. */
    static final int MAX_DDRAGON_BYTES = 4 * 1024 * 1024;
    private static final Duration PAUSE = Duration.ofSeconds(60);
    /** The longest pause a 429 can ask for: a larger Retry-After is not trusted. */
    private static final Duration MAX_PAUSE = Duration.ofMinutes(10);
    /** How long a refused key (401) is set aside on the cluster. */
    static final Duration REJECTED_FOR = Duration.ofHours(1);
    private static final Pattern VERSION = Pattern.compile("\\d{1,4}(\\.\\d{1,4}){1,3}");
    private static final Pattern LOCALE = Pattern.compile("[a-z]{2}_[A-Z]{2}");
    private static final Pattern MATCH_ID = Pattern.compile("[A-Z0-9]{2,8}_\\d{1,20}");

    private record Answer(int status, String retryAfter, String limitType, String appLimit, byte[] body,
                          boolean tooBig) {
    }

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final RestClient restClient;
    private final RiotApiKeyRotator keys;
    private final RiotRateLimiter limiter;

    @Autowired
    public HttpRiotClient(RestClient.Builder builder, RiotApiKeyRotator keys, RiotRateLimiter limiter) {
        this(builder.requestFactory(requestFactory()).build(), keys, limiter);
    }

    HttpRiotClient(RestClient restClient, RiotApiKeyRotator keys, RiotRateLimiter limiter) {
        this.restClient = restClient;
        this.keys = keys;
        this.limiter = limiter;
    }

    /** The transport: never follows a redirect, 5 s to connect, 10 s to read. */
    static HttpClient httpClient() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    static ClientHttpRequestFactory requestFactory() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient());
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }

    // --- Riot API ---

    @Override
    public RiotAccountRef accountByRiotId(Cluster cluster, String gameName, String tagLine) {
        Cluster host = cluster.accountCluster();
        String tried = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            // the key is one that serves the member's cluster, even when another cluster's host answers
            String key = keys.nextKey(cluster, Family.ACCOUNT)
                    .orElseThrow(() -> new RiotUnavailableException("no usable Riot API key serves this cluster"));
            if (key.equals(tried)) {
                break;
            }
            tried = key;
            String template = host.host() + "/riot/account/v1/accounts/by-riot-id/{name}/{tag}";
            String bucket = bucket(key, template);
            Answer answer = send(bucket, template, key, MAX_BYTES, true, gameName, tagLine);
            limiter.learn(bucket, answer.appLimit());
            if (answer.status() == 401) {
                keys.onKeyRejected(key, cluster, REJECTED_FOR);
                continue;
            }
            if (answer.status() == 403) {
                keys.onForbidden(key, Family.ACCOUNT);
                continue;
            }
            JsonNode json = object(interpret(bucket, answer));
            if (!json.path("puuid").isString() || text(json.path("puuid")) == null) {
                throw garbled();
            }
            String name = text(json.path("gameName"));
            String tag = text(json.path("tagLine"));
            return new RiotAccountRef(json.get("puuid").asString(), name == null ? gameName : name,
                    tag == null ? tagLine : tag, ApiKeyHasher.id(key));
        }
        throw new RiotUnavailableException("no usable Riot API key now");
    }

    @Override
    public LolSummoner lolSummoner(RiotPlatform platform, String puuid, String keyId) {
        JsonNode json = object(personal(platform, Family.LOL, keyId,
                platform.host() + "/lol/summoner/v4/summoners/by-puuid/{puuid}", puuid));
        if (!json.path("summonerLevel").isNumber()) {
            throw garbled();
        }
        return new LolSummoner(json.get("summonerLevel").asInt(), integer(json.path("profileIconId")));
    }

    @Override
    public List<LeagueEntry> lolLeague(RiotPlatform platform, String puuid, String keyId) {
        return entries(personal(platform, Family.LOL, keyId,
                platform.host() + "/lol/league/v4/entries/by-puuid/{puuid}", puuid));
    }

    @Override
    public Optional<LiveGame> lolActiveGame(RiotPlatform platform, String puuid, String keyId) {
        JsonNode json;
        try {
            json = object(personal(platform, Family.LOL, keyId,
                    platform.host() + "/lol/spectator/v5/active-games/by-summoner/{puuid}", puuid));
        } catch (RiotNotFoundException e) {
            return Optional.empty();
        }
        if (!json.path("participants").isArray()) {
            throw garbled();
        }
        Integer champion = null;
        for (JsonNode participant : json.get("participants")) {
            if (puuid.equals(text(participant.path("puuid")))) {
                champion = integer(participant.path("championId"));
            }
        }
        Instant started = json.path("gameStartTime").isNumber() && json.get("gameStartTime").asLong() > 0
                ? Instant.ofEpochMilli(json.get("gameStartTime").asLong()) : null;
        return Optional.of(new LiveGame(text(json.path("gameMode")), text(json.path("gameType")),
                integer(json.path("gameQueueConfigId")), champion, started,
                json.path("gameLength").isNumber() ? json.get("gameLength").asLong() : null));
    }

    @Override
    public List<LeagueEntry> lolLeagueNow(RiotPlatform platform, String puuid, String keyId) {
        return entries(personal(platform.cluster(), Family.LOL, keyId,
                platform.host() + "/lol/league/v4/entries/by-puuid/{puuid}", false, puuid));
    }

    @Override
    public List<LeagueEntry> tftLeagueNow(RiotPlatform platform, String puuid, String keyId) {
        return entries(personal(platform.cluster(), Family.TFT, keyId,
                platform.host() + "/tft/league/v1/by-puuid/{puuid}", false, puuid));
    }

    @Override
    public List<LeagueEntry> tftLeague(RiotPlatform platform, String puuid, String keyId) {
        return entries(personal(platform, Family.TFT, keyId,
                platform.host() + "/tft/league/v1/by-puuid/{puuid}", puuid));
    }

    @Override
    public List<String> lolMatchIds(Cluster cluster, String puuid, int count, String keyId) {
        return matchIds(personal(cluster, Family.LOL, keyId,
                cluster.host() + "/lol/match/v5/matches/by-puuid/{puuid}/ids?count={count}", false, puuid, count));
    }

    @Override
    public Optional<LolMatch> lolMatch(Cluster cluster, String matchId, String puuid, String keyId) {
        Optional<JsonNode> found = match(cluster, Family.LOL, keyId,
                cluster.host() + "/lol/match/v5/matches/{matchId}", matchId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        JsonNode info = found.get().path("info");
        Optional<JsonNode> member = participant(info, puuid);
        if (member.isEmpty()) {
            return Optional.empty();
        }
        JsonNode p = member.get();
        if (!p.path("win").isBoolean()) {
            throw garbled();
        }
        Instant start = epochMillis(info.path("gameStartTimestamp"));
        Instant end = epochMillis(info.path("gameEndTimestamp"));
        Integer duration = null;
        if (info.path("gameDuration").isNumber()) {
            long raw = info.get("gameDuration").asLong();
            // Before patch 11.20, without gameEndTimestamp, Riot gave the duration in milliseconds
            duration = (int) (end == null ? raw / 1000 : raw);
        }
        String id = text(found.get().path("metadata").path("matchId"));
        return Optional.of(new LolMatch(id == null ? matchId : id, integer(info.path("queueId")), start, end, duration,
                text(p.path("championName")), p.path("kills").asInt(0), p.path("deaths").asInt(0),
                p.path("assists").asInt(0),
                p.path("totalMinionsKilled").asInt(0) + p.path("neutralMinionsKilled").asInt(0),
                p.get("win").asBoolean()));
    }

    @Override
    public List<String> tftMatchIds(Cluster cluster, String puuid, int count, String keyId) {
        return matchIds(personal(cluster, Family.TFT, keyId,
                cluster.host() + "/tft/match/v1/matches/by-puuid/{puuid}/ids?count={count}", false, puuid, count));
    }

    @Override
    public Optional<TftMatch> tftMatch(Cluster cluster, String matchId, String puuid, String keyId) {
        Optional<JsonNode> found = match(cluster, Family.TFT, keyId,
                cluster.host() + "/tft/match/v1/matches/{matchId}", matchId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        JsonNode info = found.get().path("info");
        Optional<JsonNode> member = participant(info, puuid);
        if (member.isEmpty()) {
            return Optional.empty();
        }
        Integer duration = info.path("game_length").isNumber() ? (int) info.get("game_length").asDouble() : null;
        Instant start = epochMillis(info.path("gameCreation"));
        Instant ended = epochMillis(info.path("game_datetime"));
        if (start == null && ended != null && duration != null) {
            start = ended.minusSeconds(duration);
        }
        String id = text(found.get().path("metadata").path("match_id"));
        return Optional.of(new TftMatch(id == null ? matchId : id, integer(info.path("queue_id")), start, duration,
                integer(member.get().path("placement"))));
    }

    private static List<String> matchIds(JsonNode json) {
        if (!json.isArray()) {
            throw garbled();
        }
        List<String> ids = new ArrayList<>();
        for (JsonNode id : json) {
            String value = text(id);
            if (value == null || !MATCH_ID.matcher(value).matches()) {
                throw garbled();
            }
            ids.add(value);
        }
        return ids;
    }

    /** A match by its id, never waiting for the limiter; empty when Riot does not know it. */
    private Optional<JsonNode> match(Cluster cluster, Family family, String keyId, String template, String matchId) {
        if (matchId == null || !MATCH_ID.matcher(matchId).matches()) {
            throw new IllegalArgumentException("not a Riot match id");
        }
        try {
            JsonNode json = object(personal(cluster, family, keyId, template, false, matchId));
            if (!json.path("info").isObject() || !json.path("info").path("participants").isArray()) {
                throw garbled();
            }
            return Optional.of(json);
        } catch (RiotNotFoundException e) {
            return Optional.empty();
        }
    }

    private static Optional<JsonNode> participant(JsonNode info, String puuid) {
        for (JsonNode participant : info.get("participants")) {
            if (puuid.equals(text(participant.path("puuid")))) {
                return Optional.of(participant);
            }
        }
        return Optional.empty();
    }

    private static Instant epochMillis(JsonNode node) {
        return node.isNumber() && node.asLong() > 0 ? Instant.ofEpochMilli(node.asLong()) : null;
    }

    private List<LeagueEntry> entries(JsonNode json) {
        if (!json.isArray()) {
            throw garbled();
        }
        List<LeagueEntry> entries = new ArrayList<>();
        for (JsonNode entry : json) {
            if (!entry.isObject() || text(entry.path("queueType")) == null) {
                throw garbled();
            }
            entries.add(new LeagueEntry(entry.get("queueType").asString(), text(entry.path("tier")),
                    text(entry.path("rank")), entry.path("leaguePoints").asInt(0), entry.path("wins").asInt(0),
                    entry.path("losses").asInt(0)));
        }
        return entries;
    }

    // --- Data Dragon ---

    @Override
    public String latestVersion() {
        JsonNode json = ddragon(DDRAGON + "/api/versions.json", MAX_BYTES);
        if (!json.isArray() || json.isEmpty()) {
            throw garbled();
        }
        String version = text(json.get(0));
        if (version == null || !VERSION.matcher(version).matches()) {
            throw garbled();
        }
        return version;
    }

    @Override
    public Champions champions(String version, String locale) {
        if (!VERSION.matcher(version).matches() || !LOCALE.matcher(locale).matches()) {
            throw new IllegalArgumentException("not a Data Dragon version or locale");
        }
        JsonNode json = object(ddragon(DDRAGON + "/cdn/" + version + "/data/" + locale + "/champion.json",
                MAX_DDRAGON_BYTES));
        JsonNode data = json.path("data");
        if (!data.isObject() || data.isEmpty()) {
            throw garbled();
        }
        Map<String, Champion> byKey = new HashMap<>();
        for (JsonNode champion : data.values()) {
            String key = text(champion.path("key"));
            String id = text(champion.path("id"));
            if (key == null || id == null) {
                throw garbled();
            }
            String name = text(champion.path("name"));
            byKey.put(key, new Champion(id, name == null ? id : name));
        }
        return new Champions(version, byKey);
    }

    /** The URL of a champion's square image on Data Dragon. */
    public static String championIconUrl(String version, String championId) {
        return DDRAGON + "/cdn/" + version + "/img/champion/" + championId + ".png";
    }

    // --- HTTP ---

    /**
     * GET by PUUID with the key that resolved it. That key gone from the pool is a stale id; refused (401) there or
     * kept off the game's routes, an outage or a forbidden route; nothing is sent then.
     */
    private JsonNode personal(RiotPlatform platform, Family family, String keyId, String template, Object... vars) {
        return personal(platform.cluster(), family, keyId, template, true, vars);
    }

    /** As above, on the routes of {@code cluster}; {@code wait} false never waits for the limiter. */
    private JsonNode personal(Cluster cluster, Family family, String keyId, String template, boolean wait,
                              Object... vars) {
        String key = keys.keyFor(keyId, cluster)
                .orElseThrow(() -> new RiotStaleIdException("the key that resolved this PUUID left the pool"));
        if (keys.blocked(key, cluster)) {
            throw new RiotUnavailableException("the Riot API key of this PUUID is refused for now");
        }
        if (keys.forbidden(key, family)) {
            throw new RiotForbiddenException("the Riot API key may not use these routes");
        }
        String bucket = bucket(key, template);
        Answer answer = send(bucket, template, key, MAX_BYTES, wait, vars);
        limiter.learn(bucket, answer.appLimit());
        if (answer.status() == 401) {
            keys.onKeyRejected(key, cluster, REJECTED_FOR);
            throw new RiotUnavailableException("Riot refused the API key");
        }
        if (answer.status() == 403) {
            keys.onForbidden(key, family);
            throw new RiotForbiddenException("the Riot API key may not use these routes");
        }
        return interpret(bucket, answer);
    }

    private static String bucket(String key, String template) {
        return ApiKeyHasher.id(key) + "@" + host(template);
    }

    private JsonNode ddragon(String url, int maxBytes) {
        return interpret("ddragon", send("ddragon", url, null, maxBytes, true));
    }

    /** The host of a template: its scheme and authority (the bucket's region), before any variable. */
    private static String host(String template) {
        int slash = template.indexOf('/', "https://".length());
        return slash < 0 ? template : template.substring(0, slash);
    }

    /**
     * Charges the limiter (waiting a little when {@code wait}, never otherwise), then sends; the key is only ever put
     * in the {@code X-Riot-Token} header.
     */
    private Answer send(String bucket, String template, String key, int maxBytes, boolean wait, Object... vars) {
        if (!(wait ? limiter.acquire(bucket) : limiter.tryAcquire(bucket))) {
            throw new RiotUnavailableException.NotSent("the Riot rate limit does not allow a request now");
        }
        if (key != null) {
            keys.onCall(key);
        }
        try {
            RestClient.RequestHeadersSpec<?> request = restClient.get().uri(template, vars)
                    .header(HttpHeaders.ACCEPT, "application/json").header(HttpHeaders.USER_AGENT, USER_AGENT);
            if (key != null) {
                request = request.header(TOKEN_HEADER, key);
            }
            return request.exchange((req, res) -> {
                int status = res.getStatusCode().value();
                HttpHeaders headers = res.getHeaders();
                String retryAfter = headers.getFirst(HttpHeaders.RETRY_AFTER);
                String limitType = headers.getFirst("X-Rate-Limit-Type");
                String appLimit = headers.getFirst("X-App-Rate-Limit");
                if (status != 404 && status != 400 && !res.getStatusCode().is2xxSuccessful()) {
                    return new Answer(status, retryAfter, limitType, appLimit, null, false);
                }
                byte[] body = readLimited(res.getBody(), maxBytes);
                return new Answer(status, retryAfter, limitType, appLimit, body, body == null);
            });
        } catch (RestClientException e) {
            throw new RiotUnavailableException("the Riot request failed");
        }
    }

    /** At most {@code max} bytes; null when there are more. */
    static byte[] readLimited(InputStream in, int max) throws IOException {
        byte[] bytes = in.readNBytes(max + 1);
        return bytes.length > max ? null : bytes;
    }

    private JsonNode interpret(String bucket, Answer answer) {
        int status = answer.status();
        if (status == 429) {
            limiter.pause(bucket, retryAfter(answer.retryAfter()));
            throw new RiotUnavailableException("Riot rate limit hit (429)");
        }
        if (answer.tooBig()) {
            throw new RiotUnavailableException("the Riot answer is too big");
        }
        if (status == 404) {
            JsonNode body = parseOrNull(answer.body());
            if (body != null && body.path("status").path("status_code").asInt(0) == 404
                    && message(body).startsWith("Data not found")) {
                throw new RiotNotFoundException("Riot does not know it");
            }
            throw new RiotUnavailableException("Riot answered 404 without a recognised body");
        }
        if (status == 400) {
            JsonNode body = parseOrNull(answer.body());
            if (body != null && message(body).contains("Exception decrypting")) {
                throw new RiotStaleIdException("Riot cannot decrypt this id with this key");
            }
            throw new RiotUnavailableException("Riot answered 400");
        }
        if (status < 200 || status >= 300) {
            throw new RiotUnavailableException("Riot answered " + status);
        }
        JsonNode json = parseOrNull(answer.body());
        if (json == null) {
            throw new RiotUnavailableException("the Riot answer is not JSON");
        }
        return json;
    }

    private static String message(JsonNode body) {
        String message = text(body.path("status").path("message"));
        return message == null ? "" : message;
    }

    private JsonNode parseOrNull(byte[] body) {
        if (body == null || body.length == 0) {
            return null;
        }
        try {
            return mapper.readTree(body);
        } catch (JacksonException e) {
            return null;
        }
    }

    static Duration retryAfter(String header) {
        try {
            long seconds = header == null ? 0 : Long.parseLong(header.trim());
            if (seconds <= 0) {
                return PAUSE;
            }
            return seconds > MAX_PAUSE.toSeconds() ? MAX_PAUSE : Duration.ofSeconds(seconds);
        } catch (NumberFormatException e) {
            return PAUSE;
        }
    }

    // --- mapping ---

    private static RiotUnavailableException garbled() {
        return new RiotUnavailableException("the Riot answer does not have the expected shape");
    }

    private static JsonNode object(JsonNode node) {
        if (!node.isObject() || node.isEmpty()) {
            throw garbled();
        }
        return node;
    }

    private static String text(JsonNode node) {
        return node != null && node.isString() && !node.asString().isBlank() ? node.asString() : null;
    }

    private static Integer integer(JsonNode node) {
        return node.isNumber() ? node.asInt() : null;
    }
}
