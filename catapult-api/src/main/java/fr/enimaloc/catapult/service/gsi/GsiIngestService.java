package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEventPublisher;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.debug.DebugRecording;
import fr.enimaloc.catapult.service.gameevents.GameEvent;
import fr.enimaloc.catapult.service.gameevents.GameEventRouteService;
import fr.enimaloc.catapult.service.gameevents.GameEventsGate;
import fr.enimaloc.catapult.service.gameevents.Match;
import fr.enimaloc.catapult.service.gameevents.Origin;
import fr.enimaloc.catapult.site.SiteRole;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.TimeMeter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Takes in the payloads CS2 and Dota 2 post to {@code /api/gsi} (Game State Integration) and turns them into live
 * events. In order: the body is read as JSON; its {@code auth} token (any string under {@code auth} is taken,
 * {@code token} first) is held to {@code catapult.gsi.payloads-per-second} before it is even looked up, then names
 * the member; {@code provider.appid} names the game; the payload must come from the member's own game client (their
 * linked Steam account); the state is then kept for the API, even off live, and compared with the previous ones;
 * only then does eligibility decide whether the events go out (instance active, live, bot on, experiment
 * {@code game-events}, this very game detected, its card not ignored). In the usual case no database is read: the
 * member's account and rollout are kept {@link #MEMBER_TTL}, the token's owner by {@link GsiTokenService}.
 * <p>
 * The payloads of a member are compared one at a time (a lock per member), each with the previous ones of its
 * game: the last whose {@code player} block was the member's own, and the last of their client whatever it showed
 * (spectating a teammate after dying never replaces the first). Every own-client payload moves these references
 * on, eligible or not, so a member going live is not told what happened before. They are forgotten
 * {@code catapult.gsi.state-ttl-seconds} after the last payload: the next one is a new reference.
 * <p>
 * For a member in debug mode, each payload taken in after authentication is recorded (service {@code gsi}, its
 * outcome as operation, and as error when it was ignored), then each event with its fate: sent, without
 * destination, or not sent because the member is not live. Debug observes only.
 */
@Slf4j
@Service
public class GsiIngestService {

    /** What became of a payload. */
    public enum Outcome {
        ACCEPTED, UNREADABLE, UNKNOWN_TOKEN, RATE_LIMITED, UNKNOWN_GAME, FOREIGN_PLAYER, NOT_LIVE, BOT_OFF,
        EXPERIMENT_CLOSED, GAME_NOT_DETECTED, CARD_IGNORED, STANDBY
    }

    static final String SERVICE = "gsi";
    /** How long a member's account and rollout are trusted: a payload comes every second or so. */
    static final Duration MEMBER_TTL = Duration.ofSeconds(30);
    /** The most token rate limits kept at once; the least recently used goes first. */
    static final int MAX_BUCKETS = 10_000;

    private record Key(UUID userId, GsiGame game) {
    }

    /** The previous payloads of a member's game the next one is compared with. */
    private static final class Track {
        JsonNode own;
        JsonNode any;
        Instant matchStartedAt;
        Instant lastAt;
    }

    /** A member as read from the database, with their rollout once it is needed (both kept a while). */
    private static final class Member {
        final UserAccount user;
        final Instant loadedAt;
        Boolean rolledOut;

        Member(UserAccount user, Instant loadedAt) {
            this.user = user;
            this.loadedAt = loadedAt;
        }
    }

    /** Whether the events of a payload go out, and the member's card of the game when they do. */
    private record Eligibility(Outcome outcome, GameBinding binding, DetectedGame detected) {
    }

    private final GsiTokenService tokens;
    private final GsiStateStore store;
    private final UserAccountRepository users;
    private final SiteRole siteRole;
    private final GameEventsGate gate;
    private final StreamStateService streams;
    private final GameStateService gameState;
    private final GameBindingRepository bindings;
    private final GameEventRouteService routes;
    private final OutboundEventPublisher publisher;
    private final DebugRecording debug;
    private final Map<GsiGame, GsiDiffer> differs;
    private final RecentMatchEnds recentEnds;
    private final JsonMapper json;
    private final Clock clock;
    private final int payloadsPerSecond;
    private final Duration ttl;
    private final TimeMeter time;
    /** By token hash, least recently used first. */
    private final Map<String, Bucket> buckets = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
            return size() > MAX_BUCKETS;
        }
    };
    private final Map<UUID, Member> members = new ConcurrentHashMap<>();
    /** One per member who ever sent a payload: never removed, so two threads always share the same one. */
    private final Map<UUID, Object> locks = new ConcurrentHashMap<>();
    private final Map<Key, Track> tracks = new ConcurrentHashMap<>();

    @Autowired
    public GsiIngestService(GsiTokenService tokens, GsiStateStore store, GsiProperties properties,
                            UserAccountRepository users, SiteRole siteRole, GameEventsGate gate,
                            StreamStateService streams, GameStateService gameState, GameBindingRepository bindings,
                            GameEventRouteService routes, OutboundEventPublisher publisher, DebugRecording debug,
                            Cs2Differ cs2, Dota2Differ dota2, RecentMatchEnds recentEnds, JsonMapper json) {
        this(tokens, store, properties, users, siteRole, gate, streams, gameState, bindings, routes, publisher, debug,
                cs2, dota2, recentEnds, json, Clock.systemUTC());
    }

    GsiIngestService(GsiTokenService tokens, GsiStateStore store, GsiProperties properties,
                     UserAccountRepository users, SiteRole siteRole, GameEventsGate gate,
                     StreamStateService streams, GameStateService gameState, GameBindingRepository bindings,
                     GameEventRouteService routes, OutboundEventPublisher publisher, DebugRecording debug,
                     Cs2Differ cs2, Dota2Differ dota2, RecentMatchEnds recentEnds, JsonMapper json,
                     Clock clock) {
        this.tokens = tokens;
        this.store = store;
        this.users = users;
        this.siteRole = siteRole;
        this.gate = gate;
        this.streams = streams;
        this.gameState = gameState;
        this.bindings = bindings;
        this.routes = routes;
        this.publisher = publisher;
        this.debug = debug;
        this.differs = new EnumMap<>(Map.of(GsiGame.CS2, cs2, GsiGame.DOTA2, dota2));
        this.recentEnds = recentEnds;
        this.json = json;
        this.clock = clock;
        this.payloadsPerSecond = properties.getPayloadsPerSecond();
        this.ttl = Duration.ofSeconds(properties.getStateTtlSeconds());
        this.time = new TimeMeter() {
            @Override
            public long currentTimeNanos() {
                Instant now = clock.instant();
                return now.getEpochSecond() * 1_000_000_000L + now.getNano();
            }

            @Override
            public boolean isWallClockBased() {
                return true;
            }
        };
    }

    /** Takes in one payload, {@code body} as posted (already bounded by the caller). */
    public Outcome receive(byte[] body) {
        JsonNode root;
        try {
            root = body == null || body.length == 0 ? null : json.readTree(body);
        } catch (JacksonException e) {
            return Outcome.UNREADABLE;
        }
        if (!(root instanceof ObjectNode payload)) {
            return Outcome.UNREADABLE;
        }
        Optional<String> token = token(payload);
        if (token.isEmpty()) {
            return Outcome.UNKNOWN_TOKEN;
        }
        // Limited by token before it is looked up: a forgotten configuration or a stranger is held back too
        if (!bucket(GsiTokenService.hash(token.get())).tryConsume(1)) {
            return Outcome.RATE_LIMITED;
        }
        GsiTokenService.Authentication authentication = tokens.identify(token.get());
        if (authentication.limited()) {
            return Outcome.RATE_LIMITED;
        }
        Optional<UUID> member = authentication.member();
        if (member.isEmpty()) {
            return Outcome.UNKNOWN_TOKEN;
        }
        UUID userId = member.get();
        JsonNode state = GsiStateStore.withoutAuth(payload);
        Optional<GsiGame> game = GsiGame.ofAppId(text(payload.path("provider").path("appid")));
        String slug = game.map(GsiGame::slug).orElse("unknown");
        if (game.isEmpty()) {
            return recorded(userId, slug, state, Outcome.UNKNOWN_GAME);
        }
        Optional<Member> account = member(userId, clock.instant());
        if (account.isEmpty()) {
            // deleted since its token was cached
            return Outcome.UNKNOWN_TOKEN;
        }
        Member known = account.get();
        GsiDiffer differ = differs.get(game.get());
        String steamId = known.user.getSteamId();
        if (!differ.isOwnClient(state, steamId)) {
            // another client's game is not the member's: not shown by the API either
            return recorded(userId, slug, state, Outcome.FOREIGN_PLAYER);
        }
        synchronized (locks.computeIfAbsent(userId, id -> new Object())) {
            // Read under the lock: the states of a member are kept in the order they are compared
            Instant now = clock.instant();
            store.put(userId, new GsiState(game.get(), state, now));
            if (!siteRole.isActive()) {
                return recorded(userId, slug, state, Outcome.STANDBY);
            }
            List<GameEvent> events = compare(new Key(userId, game.get()), differ, state, steamId, now);
            Eligibility eligibility = eligibility(known, game.get());
            recorded(userId, slug, state, eligibility.outcome());
            if (eligibility.outcome() == Outcome.ACCEPTED) {
                publish(known.user, slug, eligibility, events);
            } else if (eligibility.outcome() == Outcome.NOT_LIVE) {
                events.forEach(event -> recordEvent(userId, slug, event, "not_live"));
            }
            return eligibility.outcome();
        }
    }

    /** The member as ingest needs them, read again from the database at most every {@link #MEMBER_TTL}. */
    private Optional<Member> member(UUID userId, Instant now) {
        Member known = members.get(userId);
        if (known != null && now.isBefore(known.loadedAt.plus(MEMBER_TTL))) {
            return Optional.of(known);
        }
        Optional<UserAccount> user = users.findById(userId);
        if (user.isEmpty()) {
            members.remove(userId);
            return Optional.empty();
        }
        Member loaded = new Member(user.get(), now);
        members.put(userId, loaded);
        return Optional.of(loaded);
    }

    /** The events of {@code state} against the member's previous payloads of the game, which it then becomes. */
    private List<GameEvent> compare(Key key, GsiDiffer differ, JsonNode state, String steamId, Instant now) {
        Track track = tracks.computeIfAbsent(key, k -> new Track());
        if (track.lastAt != null && expired(track.lastAt, now)) {
            track.own = null;
            track.any = null;
            track.matchStartedAt = null;
        }
        List<GameEvent> events = differ.diff(track.own, track.any, state, steamId, track.matchStartedAt);
        if (events.stream().anyMatch(GsiIngestService::startsMatch)) {
            track.matchStartedAt = now;
        } else if (differ.isNewMatch(track.any, state)) {
            track.matchStartedAt = null;
        }
        track.any = state;
        if (differ.isOwnPlayer(state, steamId)) {
            track.own = state;
        }
        track.lastAt = now;
        return events;
    }

    private static boolean startsMatch(GameEvent event) {
        return event instanceof GameEvent.LiveEvent live && live.type() == OutboundEventType.MATCH_STARTED;
    }

    /** In memory first (live, bot), then the rollout, read once per {@link #MEMBER_TTL}, then the card. */
    private Eligibility eligibility(Member member, GsiGame game) {
        UserAccount user = member.user;
        if (!streams.isLive(user)) {
            return new Eligibility(Outcome.NOT_LIVE, null, null);
        }
        if (!user.isBotEnabled()) {
            return new Eligibility(Outcome.BOT_OFF, null, null);
        }
        if (member.rolledOut == null) {
            member.rolledOut = gate.rolledOut(user);
        }
        if (!member.rolledOut) {
            return new Eligibility(Outcome.EXPERIMENT_CLOSED, null, null);
        }
        DetectedGame detected = gameState.lastKnownGames().get(user.getId());
        if (detected == null || detected.getSourceType() != GameBinding.SourceType.STEAM
                || !game.appId().equals(detected.getSourceId())) {
            return new Eligibility(Outcome.GAME_NOT_DETECTED, null, null);
        }
        GameBinding binding = bindings.findByUserAndSourceIdAndSourceType(user, game.appId(),
                GameBinding.SourceType.STEAM).orElse(null);
        if (binding != null && binding.isIgnored()) {
            return new Eligibility(Outcome.CARD_IGNORED, binding, detected);
        }
        return new Eligibility(Outcome.ACCEPTED, binding, detected);
    }

    /** Sends each event to the destinations of its card line; an event without any is not sent. */
    private void publish(UserAccount user, String slug, Eligibility eligibility, List<GameEvent> events) {
        if (events.isEmpty()) {
            return;
        }
        GameBinding binding = eligibility.binding();
        GameBinding parent = binding == null || binding.parentSourceId() == null ? null
                : bindings.findByUserAndSourceIdAndSourceType(user, binding.parentSourceId(), binding.getSourceType())
                        .orElse(null);
        boolean incomplete = binding != null && binding.getStatus() == GameBinding.Status.INCOMPLETE;
        String twitchId = binding == null ? null : binding.getTwitchGameId();
        String gameName = binding == null ? eligibility.detected().getSourceName()
                : binding.getTwitchGameName() != null ? binding.getTwitchGameName() : binding.getGameName();
        Map<EventLineKind, Targets> lines = new EnumMap<>(EventLineKind.class);
        for (GameEvent event : events) {
            Targets targets = event.origins().stream().map(Origin::line).filter(line -> line != EventLineKind.RULE)
                    .map(line -> lines.computeIfAbsent(line,
                            kind -> routes.resolve(user, binding, parent, incomplete, kind)))
                    .reduce(Targets.NONE, Targets::union);
            if (targets.isEmpty()) {
                recordEvent(user.getId(), slug, event, "no_destination");
                continue;
            }
            if (event instanceof GameEvent.MatchEnded ended && GsiGame.CS2.slug().equals(slug)
                    && !mayAnnounce(user, ended)) {
                recordEvent(user.getId(), slug, event, "already_announced");
                continue;
            }
            try {
                send(user, twitchId, gameName, event, targets);
                recordEvent(user.getId(), slug, event, "sent");
            } catch (RuntimeException e) {
                log.warn("GSI event {} of {} could not be sent: {}", type(event), user.getId(), e.toString());
                recordEvent(user.getId(), slug, event, "failed");
            }
        }
    }

    /**
     * Whether this CS2 end may go out: not when FACEIT already announced the same score a moment ago; else it is
     * claimed for GSI. An end without a readable score always goes out.
     */
    private boolean mayAnnounce(UserAccount user, GameEvent.MatchEnded ended) {
        return recentEnds.claim(RecentMatchEnds.Source.GSI, user.getId(), ended.match().detail().get("score"),
                clock.instant());
    }

    private void send(UserAccount user, String twitchId, String gameName, GameEvent event, Targets targets) {
        switch (event) {
            case GameEvent.LiveEvent live ->
                    publisher.liveEvent(user, twitchId, gameName, live.type(), live.summary(), live.detail(), targets);
            case GameEvent.MatchEnded ended -> {
                Match m = ended.match();
                publisher.matchEnded(user, twitchId, gameName, ended.provider().wire(), new OutboundData.MatchInfo(
                        m.id(), m.result(), m.endedAt(), m.durationSeconds(), m.summary(), m.detail()), targets);
            }
            default -> log.debug("GSI produced an event it does not send: {}", event);
        }
    }

    private static OutboundEventType type(GameEvent event) {
        return event instanceof GameEvent.LiveEvent live ? live.type() : OutboundEventType.MATCH_ENDED;
    }

    private static String summary(GameEvent event) {
        return switch (event) {
            case GameEvent.LiveEvent live -> live.summary();
            case GameEvent.MatchEnded ended -> ended.match().summary();
            default -> null;
        };
    }

    /** Records the payload for a member in debug mode, then hands back {@code outcome}. */
    private Outcome recorded(UUID userId, String slug, JsonNode state, Outcome outcome) {
        if (debug.anyMemberInDebug()) {
            debug.inbound(userId, SERVICE, "POST", uri(slug), state == null ? null : state.toString(),
                    outcome == Outcome.ACCEPTED ? null : outcome.name(),
                    () -> SERVICE + "." + outcome.name().toLowerCase(Locale.ROOT));
        }
        return outcome;
    }

    private void recordEvent(UUID userId, String slug, GameEvent event, String fate) {
        if (debug.anyMemberInDebug()) {
            debug.inbound(userId, SERVICE, "POST", uri(slug), summary(event), null,
                    () -> SERVICE + ".event." + type(event).wireName() + "." + fate);
        }
    }

    private static URI uri(String slug) {
        return URI.create(SERVICE + "://" + slug);
    }

    /** The token under {@code auth}: its {@code token} field, else its first string field. */
    private static Optional<String> token(ObjectNode payload) {
        JsonNode auth = payload.path("auth");
        if (auth.path("token").isString()) {
            return Optional.of(auth.path("token").asString());
        }
        return auth.isObject() ? auth.values().stream().filter(JsonNode::isString).map(JsonNode::asString)
                .findFirst() : Optional.empty();
    }

    private Bucket bucket(String tokenHash) {
        synchronized (buckets) {
            return buckets.computeIfAbsent(tokenHash, hash -> Bucket.builder()
                    .addLimit(Bandwidth.builder().capacity(payloadsPerSecond)
                            .refillGreedy(payloadsPerSecond, Duration.ofSeconds(1)).build())
                    .withCustomTimePrecision(time)
                    .build());
        }
    }

    private boolean expired(Instant lastAt, Instant now) {
        return !now.isBefore(lastAt.plus(ttl));
    }

    /** Forgets the previous payloads of the games no longer played, and the members read long ago. */
    @Scheduled(fixedDelay = 60_000)
    public void purge() {
        Instant now = clock.instant();
        members.values().removeIf(member -> !now.isBefore(member.loadedAt.plus(MEMBER_TTL)));
        for (Key key : List.copyOf(tracks.keySet())) {
            synchronized (locks.computeIfAbsent(key.userId(), id -> new Object())) {
                tracks.computeIfPresent(key, (k, track) -> track.lastAt == null || expired(track.lastAt, now)
                        ? null : track);
            }
        }
    }

    private static String text(JsonNode node) {
        return node.isValueNode() && !node.isNull() ? node.asString() : null;
    }
}
