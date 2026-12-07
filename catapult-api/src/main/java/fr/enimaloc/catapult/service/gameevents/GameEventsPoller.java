package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GetterConfig;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEventPublisher;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.service.ActivityLogService;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.emergency.EmergencyStopService;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.gameevents.GameEventDiff.DiffResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.Resolved;
import fr.enimaloc.catapult.service.gameevents.readers.PublisherReaders;
import fr.enimaloc.catapult.service.gsi.RecentMatchEnds;
import fr.enimaloc.catapult.service.premium.PremiumService;
import fr.enimaloc.catapult.site.SiteRole;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * Reads the achievements, stats and finished matches of the members live with a game detected, and sends what changed
 * (experiment {@value GameEventsGate#EXPERIMENT_KEY}): every 30 seconds for a premium member, every 2 minutes for
 * the others, only for a member with a route somewhere. Each event goes to the destinations of the card line that
 * produced it; a provider none of whose lines goes anywhere is not read. The first reading of a game sends nothing:
 * it is the reference the next ones are compared to, and only the matches finished after it are sent. A new game,
 * the end of the live or the bot turned off forget it, after a grace: for {@code match-grace-seconds} the matches
 * alone are still read, and those started before the session ended are sent (the last match of the stream).
 */
@Slf4j
@Component
public class GameEventsPoller {

    /** The fixed lines a reading can produce events for, resolved once per reading. */
    private static final List<EventLineKind> FIXED_LINES = List.of(EventLineKind.ACHIEVEMENTS,
            EventLineKind.NOTABLE_STATS, EventLineKind.MATCH_ENDED);
    /** The providers an admin can stop, by the detection provider that stops them. */
    private static final Map<ProviderKey, GetterConfig.Provider> STOPPABLE = Map.of(
            ProviderKey.STEAM, GetterConfig.Provider.STEAM, ProviderKey.XBOX, GetterConfig.Provider.XBOX,
            ProviderKey.BLIZZARD, GetterConfig.Provider.BATTLENET, ProviderKey.HYPIXEL, GetterConfig.Provider.MINECRAFT);

    private final GameStateService gameState;
    private final StreamStateService streams;
    private final UserAccountRepository users;
    private final PremiumService premium;
    private final SiteRole siteRole;
    private final GameEventsGate gate;
    private final GameBindingRepository bindings;
    private final EmergencyStopService emergency;
    private final GameEventRouteService routes;
    private final GameEventSources sources;
    private final GameEventRuleService rules;
    private final OutboundEventPublisher publisher;
    private final ActivityLogService activityLog;
    private final GameEventsProperties properties;
    private final List<StatsReader> readers;
    private final Executor executor;
    private final Clock clock;
    private final RecentMatchEnds recentEnds;

    /** How long a member who does not qualify (not live, bot off...) waits before being checked again. */
    static final Duration RECHECK = Duration.ofMinutes(1);
    /** How many times a provider refused locally is read again at the next tick, per cadence; then it waits. */
    static final int LOCAL_RETRIES = 2;
    /** How long a provider not found for the game waits before being looked up again. */
    static final Duration RESOLVE_RETRY = Duration.ofMinutes(5);

    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    /**
     * The sessions each member ended, while their matches are still read, each until its own end; beside a new
     * session, if any.
     */
    private final Map<UUID, List<Grace>> graces = new ConcurrentHashMap<>();
    /** When a member is next looked at: nothing, not even a query, runs for them before. */
    private final Map<UUID, Instant> nextCheck = new ConcurrentHashMap<>();
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();

    @Autowired
    public GameEventsPoller(GameStateService gameState, StreamStateService streams, UserAccountRepository users,
                            PremiumService premium, SiteRole siteRole, GameEventsGate gate,
                            GameBindingRepository bindings, EmergencyStopService emergency,
                            GameEventRouteService routes, GameEventSources sources, GameEventRuleService rules,
                            OutboundEventPublisher publisher, ActivityLogService activityLog,
                            GameEventsProperties properties, List<StatsReader> platformReaders,
                            PublisherReaders publisherReaders, RecentMatchEnds recentEnds) {
        this(gameState, streams, users, premium, siteRole, gate, bindings, emergency, routes, sources, rules,
                publisher, activityLog, properties,
                concat(platformReaders, publisherReaders.all()), Executors.newVirtualThreadPerTaskExecutor(),
                Clock.systemUTC(), recentEnds);
    }

    GameEventsPoller(GameStateService gameState, StreamStateService streams, UserAccountRepository users,
                     PremiumService premium, SiteRole siteRole, GameEventsGate gate, GameBindingRepository bindings,
                     EmergencyStopService emergency, GameEventRouteService routes, GameEventSources sources,
                     GameEventRuleService rules,
                     OutboundEventPublisher publisher, ActivityLogService activityLog,
                     GameEventsProperties properties, List<StatsReader> readers, Executor executor, Clock clock) {
        this(gameState, streams, users, premium, siteRole, gate, bindings, emergency, routes, sources, rules,
                publisher, activityLog, properties, readers, executor, clock, new RecentMatchEnds());
    }

    GameEventsPoller(GameStateService gameState, StreamStateService streams, UserAccountRepository users,
                     PremiumService premium, SiteRole siteRole, GameEventsGate gate, GameBindingRepository bindings,
                     EmergencyStopService emergency, GameEventRouteService routes, GameEventSources sources,
                     GameEventRuleService rules,
                     OutboundEventPublisher publisher, ActivityLogService activityLog,
                     GameEventsProperties properties, List<StatsReader> readers, Executor executor, Clock clock,
                     RecentMatchEnds recentEnds) {
        this.recentEnds = recentEnds;
        this.gameState = gameState;
        this.streams = streams;
        this.users = users;
        this.premium = premium;
        this.siteRole = siteRole;
        this.gate = gate;
        this.bindings = bindings;
        this.emergency = emergency;
        this.routes = routes;
        this.sources = sources;
        this.rules = rules;
        this.publisher = publisher;
        this.activityLog = activityLog;
        this.properties = properties;
        this.readers = List.copyOf(readers);
        this.executor = executor;
        this.clock = clock;
    }

    private static List<StatsReader> concat(List<StatsReader> first, List<StatsReader> second) {
        List<StatsReader> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    @Scheduled(fixedDelayString = "${catapult.game-events.tick-ms:5000}")
    public void tick() {
        if (!siteRole.isActive()) {
            sessions.clear();
            graces.clear();
            return;
        }
        Map<UUID, DetectedGame> games = gameState.lastKnownGames();
        Instant now = clock.instant();
        for (UUID id : List.copyOf(sessions.keySet())) {
            if (games.get(id) == null) {
                // the game is no longer detected: its matches are still read for a while
                Optional.ofNullable(sessions.remove(id)).ifPresent(ended -> startGrace(id, ended, now));
            }
        }
        for (UUID id : List.copyOf(graces.keySet())) {
            graces.computeIfPresent(id, (k, list) -> {
                list.removeIf(grace -> !now.isBefore(grace.until()));
                return list.isEmpty() ? null : list;
            });
        }
        nextCheck.keySet().removeIf(id -> games.get(id) == null);
        Set<UUID> members = new HashSet<>(graces.keySet());
        games.forEach((userId, game) -> {
            if (game != null) {
                members.add(userId);
            }
        });
        for (UUID userId : members) {
            DetectedGame game = games.get(userId);
            boolean sessionDue = game != null && sessionDue(userId, game, now);
            boolean graceDue = graces.getOrDefault(userId, List.of()).stream()
                    .anyMatch(grace -> grace.session().due(now));
            if (!sessionDue && !graceDue || !inFlight.add(userId)) {
                continue;
            }
            executor.execute(() -> {
                try {
                    users.findById(userId).ifPresent(user -> {
                        if (sessionDue) {
                            poll(user, game);
                        }
                        pollGraces(user);
                    });
                } catch (RuntimeException e) {
                    log.warn("Game events: reading of {} failed: {}", userId, e.toString());
                } finally {
                    inFlight.remove(userId);
                }
            });
        }
    }

    /** Whether the member's game is to be looked at now: a new game at once, else when their check is due. */
    private boolean sessionDue(UUID userId, DetectedGame game, Instant now) {
        Session current = sessions.get(userId);
        boolean newGame = current != null && !current.key.equals(key(game));
        Instant due = nextCheck.get(userId);
        return newGame || due == null || !now.isBefore(due);
    }

    /** One member: drops their session when they no longer qualify, reads them when their cadence is due. */
    void poll(UserAccount user, DetectedGame game) {
        Optional<GameBinding> binding = bindings.findByUserAndSourceIdAndSourceType(user, game.getSourceId(),
                game.getSourceType());
        String key = key(game);
        Instant now = clock.instant();
        boolean ignored = binding.map(GameBinding::isIgnored).orElse(false);
        if (!streams.isLive(user) || !user.isBotEnabled() || ignored || !gate.rolledOut(user)
                || !routes.hasAnyRoute(user)) {
            Session ended = sessions.remove(user.getId());
            // The live ended or the bot was turned off: the matches being played are still read a while. The
            // experiment closed, no destination left or this very card ignored: nothing more goes out.
            if (ended != null && !(ignored && ended.key.equals(key)) && gate.rolledOut(user)
                    && routes.hasAnyRoute(user)) {
                startGrace(user.getId(), ended, now);
            }
            nextCheck.put(user.getId(), now.plus(RECHECK));
            return;
        }
        Session current = sessions.get(user.getId());
        if (current != null && !current.key.equals(key) && sessions.remove(user.getId(), current)) {
            // a new game: the previous one's matches are still read a while, beside the new session
            startGrace(user.getId(), current, now);
        }
        Session session = sessions.computeIfAbsent(user.getId(), id -> new Session(key, game, now,
                graces.getOrDefault(id, List.of()).stream().map(grace -> grace.session().announced)
                        .reduce((first, last) -> last).orElseGet(ConcurrentHashMap::newKeySet)));
        Duration cadence = cadence(user);
        session.cadence = cadence;
        boolean due = session.lastPoll == null || !now.isBefore(session.lastPoll.plus(cadence));
        if (!due && session.retryNow.isEmpty()) {
            nextCheck.put(user.getId(), session.lastPoll.plus(cadence));
            return;
        }
        // Not due: only the providers refused locally last time (nothing sent) are read again, and this is no poll
        Set<ProviderKey> only = due ? null : Set.copyOf(session.retryNow);
        if (due) {
            session.lastPoll = now;
            session.retriesUsed.clear();
        }
        nextCheck.put(user.getId(), session.lastPoll.plus(cadence));
        if (due && session.targets == null) {
            session.targets = new EnumMap<>(ProviderKey.class);
            session.targets.putAll(resolve(user, game, readers));
            session.nextResolve = now.plus(RESOLVE_RETRY);
        } else if (due && !now.isBefore(session.nextResolve) && session.targets.size() < readers.size()) {
            // a provider not found at the start (an outage, a lookup refused) gets another chance
            List<StatsReader> missing = readers.stream()
                    .filter(reader -> !session.targets.containsKey(reader.provider())).toList();
            session.targets.putAll(resolve(user, game, missing));
            session.nextResolve = now.plus(RESOLVE_RETRY);
        }
        List<RuleSpec> specs = rules.rulesFor(user, game);
        Routing routing = routing(user, binding.orElse(null), specs);
        String twitchId = binding.map(GameBinding::getTwitchGameId).orElse(null);
        String gameName = binding.map(b -> b.getTwitchGameName() != null ? b.getTwitchGameName() : b.getGameName())
                .orElse(game.getSourceName());
        for (Map.Entry<ProviderKey, Resolved> target : session.targets.entrySet()) {
            ProviderKey provider = target.getKey();
            if (only != null && !only.contains(provider)) {
                continue;
            }
            if (only != null) {
                session.retriesUsed.merge(provider, 1, Integer::sum);
            }
            session.retryNow.remove(provider);
            GetterConfig.Provider stoppable = STOPPABLE.get(provider);
            if (stoppable != null && emergency.isStopped(user, stoppable)) {
                // what changed while it was stopped is not news: the next reading is a new reference
                session.snapshots.remove(provider);
                continue;
            }
            StatsReader reader = reader(provider);
            if (!routing.reads(reader, specs)) {
                // nowhere to send it: not read, and what changed meanwhile will not be news either
                session.snapshots.remove(provider);
                continue;
            }
            Set<String> notable = NotableStats.of(provider).stream().map(NotableStats.Stat::key)
                    .collect(Collectors.toSet());
            Set<String> ruleStats = specs.stream().filter(spec -> spec.provider() == provider)
                    .map(RuleSpec::statKey).filter(stat -> !notable.contains(stat)).collect(Collectors.toSet());
            boolean matches = routing.wantsMatches(reader);
            ReadResult result = reader.read(user, target.getValue(), ruleStats, matches);
            if (result instanceof ReadResult.Skipped skipped && skipped.refusedLocally()
                    && session.retriesUsed.getOrDefault(provider, 0) < LOCAL_RETRIES) {
                // nothing was sent (another reading held the slot, the share is spent): next tick, not a cadence later
                session.retryNow.add(provider);
                nextCheck.put(user.getId(), now);
            }
            if (!(result instanceof ReadResult.Ok ok)) {
                continue;
            }
            Snapshot before = session.snapshots.get(provider);
            if (matches && before != null && !session.matchesRead.contains(provider)) {
                // the previous reading had no matches: the ones played meanwhile are the reference, not news
                before = new Snapshot(before.unlocked(), before.stats(), ok.snapshot().matches());
            }
            DiffResult diff = GameEventDiff.diff(provider, before, ok.snapshot(), notable,
                    specs, properties.getBurstLimit(), properties.getMatchBurstLimit(), session.startedAt);
            session.snapshots.put(provider, ok.snapshot());
            if (matches) {
                session.matchesRead.add(provider);
            } else {
                session.matchesRead.remove(provider);
            }
            // A rating change read now belongs to a match only when it is the only new one
            boolean oneNewMatch = diff.events().stream().filter(GameEvent.MatchEnded.class::isInstance).count() == 1;
            if (diff.burst()) {
                activityLog.addEntry(user.getId(), "INFO", "Game events: more than " + properties.getBurstLimit()
                        + " achievements at once on " + provider.wire() + ", taken as the new reference");
                continue;
            }
            if (diff.matchBurst()) {
                logMatchBurst(user, provider);
            }
            for (GameEvent event : diff.events()) {
                Targets targets = routing.targets(event);
                if (targets.isEmpty()) {
                    continue;
                }
                if (event instanceof GameEvent.MatchEnded ended && !session.announced.add(announcedKey(ended))) {
                    continue;
                }
                if (event instanceof GameEvent.MatchEnded ended && oneNewMatch) {
                    event = withRatingDelta(user, reader, target.getValue(), ended);
                }
                publish(user, twitchId, gameName, event, targets);
            }
        }
    }

    private Duration cadence(UserAccount user) {
        return Duration.ofSeconds(premium.isPremium(user) ? properties.getPremiumIntervalSeconds()
                : properties.getFreeIntervalSeconds());
    }

    private void logMatchBurst(UserAccount user, ProviderKey provider) {
        activityLog.addEntry(user.getId(), "INFO", "Game events: more than " + properties.getMatchBurstLimit()
                + " matches at once on " + provider.wire() + ", taken as the new reference");
    }

    /**
     * {@code ended} goes on being read for its matches: only when one of its readings held them, the reference the
     * grace compares to (a provider whose matches were never read cannot tell a new one, it is left out). It takes
     * the place of a grace of the same game: one grace per game, never two reading the same matches.
     */
    private void startGrace(UUID userId, Session ended, Instant now) {
        if (ended.targets == null || ended.matchesRead.isEmpty()) {
            return;
        }
        Grace grace = new Grace(ended, now, now.plusSeconds(properties.getMatchGraceSeconds()));
        graces.compute(userId, (id, list) -> {
            List<Grace> all = list == null ? new CopyOnWriteArrayList<>() : list;
            all.removeIf(other -> other.session().key.equals(ended.key));
            all.add(grace);
            return all;
        });
    }

    private void dropGrace(UUID userId, Grace grace) {
        graces.computeIfPresent(userId, (id, list) -> {
            list.remove(grace);
            return list.isEmpty() ? null : list;
        });
    }

    /** A reading of each of the member's graces that is due. */
    void pollGraces(UserAccount user) {
        for (Grace grace : List.copyOf(graces.getOrDefault(user.getId(), List.of()))) {
            pollGrace(user, grace);
        }
    }

    /**
     * A reading of the member's ended session, at its cadence: only the providers with matches whose match line goes
     * somewhere, only their matches, and only the matches started before the session ended. Over after the grace,
     * when the experiment closes for them or their card is ignored; a provider stopped by an admin is not read again.
     * A provider a live session of the same game reads the matches of is read once more (the matches finished before
     * that session's reference), then left to that session.
     */
    private void pollGrace(UserAccount user, Grace grace) {
        Instant now = clock.instant();
        if (!now.isBefore(grace.until()) || !gate.rolledOut(user)) {
            dropGrace(user.getId(), grace);
            return;
        }
        Session session = grace.session();
        Session live = sessions.get(user.getId());
        Duration cadence = cadence(user);
        session.cadence = cadence;
        boolean due = session.lastPoll == null || !now.isBefore(session.lastPoll.plus(cadence));
        if (!due && session.retryNow.isEmpty()) {
            return;
        }
        Set<ProviderKey> only = due ? null : Set.copyOf(session.retryNow);
        if (due) {
            session.lastPoll = now;
            session.retriesUsed.clear();
        }
        // the card of the ended session, resolved as during the session
        GameBinding binding = bindings.findByUserAndSourceIdAndSourceType(user, session.game.getSourceId(),
                session.game.getSourceType()).orElse(null);
        if (binding != null && binding.isIgnored()) {
            dropGrace(user.getId(), grace);
            return;
        }
        Routing routing = routing(user, binding, List.of());
        String twitchId = binding == null ? null : binding.getTwitchGameId();
        String gameName = binding == null ? session.game.getSourceName()
                : binding.getTwitchGameName() != null ? binding.getTwitchGameName() : binding.getGameName();
        for (ProviderKey provider : List.copyOf(session.targets.keySet())) {
            if (only != null && !only.contains(provider)) {
                continue;
            }
            if (only != null) {
                session.retriesUsed.merge(provider, 1, Integer::sum);
            }
            session.retryNow.remove(provider);
            GetterConfig.Provider stoppable = STOPPABLE.get(provider);
            if (stoppable != null && emergency.isStopped(user, stoppable)) {
                // stopped by an admin: its grace is dropped
                session.targets.remove(provider);
                continue;
            }
            boolean handedOver = live != null && live.key.equals(session.key)
                    && live.snapshots.containsKey(provider) && live.matchesRead.contains(provider);
            StatsReader reader = reader(provider);
            Snapshot before = session.snapshots.get(provider);
            if (!routing.wantsMatches(reader) || before == null || !session.matchesRead.contains(provider)) {
                if (handedOver) {
                    session.targets.remove(provider);
                }
                continue;
            }
            Resolved target = session.targets.get(provider);
            ReadResult result = reader.readMatches(user, target);
            if (result instanceof ReadResult.Skipped skipped && skipped.refusedLocally()
                    && session.retriesUsed.getOrDefault(provider, 0) < LOCAL_RETRIES) {
                session.retryNow.add(provider);
            }
            if (handedOver && !session.retryNow.contains(provider)) {
                // its last reading: the live session reads the same matches from now on
                session.targets.remove(provider);
            }
            if (!(result instanceof ReadResult.Ok ok)) {
                continue;
            }
            // the session's matches go on as the reference; its achievements and stats are not compared any more
            DiffResult diff = GameEventDiff.diff(provider, new Snapshot(Map.of(), Map.of(), before.matches()),
                    new Snapshot(Map.of(), Map.of(), ok.snapshot().matches()), Set.of(), List.of(),
                    properties.getBurstLimit(), properties.getMatchBurstLimit(), session.startedAt);
            session.snapshots.put(provider, new Snapshot(before.unlocked(), before.stats(), ok.snapshot().matches()));
            if (diff.matchBurst()) {
                logMatchBurst(user, provider);
                continue;
            }
            List<GameEvent.MatchEnded> fresh = diff.events().stream()
                    .filter(GameEvent.MatchEnded.class::isInstance).map(GameEvent.MatchEnded.class::cast).toList();
            // as in the session: a rating change read now belongs to a match only when it is the only new one
            boolean oneNewMatch = fresh.size() == 1;
            List<GameEvent.MatchEnded> ended = fresh.stream()
                    .filter(event -> startedBefore(event.match(), grace.sessionEnd())).toList();
            for (GameEvent.MatchEnded event : ended) {
                Targets targets = routing.targets(event);
                if (targets.isEmpty() || !session.announced.add(announcedKey(event))) {
                    continue;
                }
                publish(user, twitchId, gameName, oneNewMatch ? withRatingDelta(user, reader, target, event)
                        : event, targets);
            }
        }
        if (session.targets.isEmpty()) {
            dropGrace(user.getId(), grace);
        }
    }

    private static String announcedKey(GameEvent.MatchEnded ended) {
        return ended.provider().wire() + ":" + ended.match().id();
    }

    /**
     * Whether {@code match} started before {@code end}: its start, else its end minus its duration, else its end
     * (a match of unknown length is only known to have started before the session ended when it ended before).
     */
    private static boolean startedBefore(Match match, Instant end) {
        Instant start = match.startedAt() != null ? match.startedAt()
                : match.durationSeconds() != null ? match.endedAt().minusSeconds(match.durationSeconds())
                : match.endedAt();
        return start.isBefore(end);
    }

    /** The match with the rating change read again now, as is when that read fails. */
    private static GameEvent.MatchEnded withRatingDelta(UserAccount user, StatsReader reader, Resolved target,
                                                        GameEvent.MatchEnded ended) {
        try {
            return reader.ratingDelta(user, target, ended.match())
                    // The summary may tell the change (+21 LP): built again from the merged detail
                    .map(delta -> new GameEvent.MatchEnded(ended.provider(),
                            MatchSummaries.withSummary(ended.provider(), ended.match().withDetail(delta)),
                            ended.origins()))
                    .orElse(ended);
        } catch (RuntimeException e) {
            log.debug("Game events: rating change of {} not read for {} ({})", reader.provider().wire(),
                    user.getId(), e.getClass().getSimpleName());
            return ended;
        }
    }

    private static String key(DetectedGame game) {
        return game.getSourceType() + ":" + game.getSourceId();
    }

    private Map<ProviderKey, Resolved> resolve(UserAccount user, DetectedGame game, List<StatsReader> readers) {
        GameEventSources.Coverage coverage = sources.coverage(game);
        String igdbId = coverage.igdbId();
        Map<ProviderKey, Resolved> targets = new EnumMap<>(ProviderKey.class);
        for (StatsReader reader : readers) {
            if (!coverage.providers().contains(reader.provider())) {
                continue;
            }
            try {
                reader.resolve(user, game, igdbId).ifPresent(target -> targets.put(reader.provider(), target));
            } catch (RuntimeException e) {
                log.debug("Game events: {} not resolved for {} ({})", reader.provider().wire(), user.getId(),
                        e.getClass().getSimpleName());
            }
        }
        return targets;
    }

    private StatsReader reader(ProviderKey provider) {
        return readers.stream().filter(reader -> reader.provider() == provider).findFirst().orElseThrow();
    }

    /** Where each line of the game read now goes: the card's fixed lines and each of its rules. */
    private Routing routing(UserAccount user, GameBinding binding, List<RuleSpec> specs) {
        GameBinding parent = binding == null || binding.parentSourceId() == null ? null
                : bindings.findByUserAndSourceIdAndSourceType(user, binding.parentSourceId(), binding.getSourceType())
                        .orElse(null);
        boolean incomplete = binding != null && binding.getStatus() == GameBinding.Status.INCOMPLETE;
        Map<EventLineKind, Targets> fixed = new EnumMap<>(EventLineKind.class);
        FIXED_LINES.forEach(kind -> fixed.put(kind, routes.resolve(user, binding, parent, incomplete, kind)));
        Map<UUID, Targets> byRule = new HashMap<>();
        specs.forEach(spec -> byRule.computeIfAbsent(spec.id(), routes::resolveRule));
        return new Routing(fixed, byRule);
    }

    private void publish(UserAccount user, String twitchId, String gameName, GameEvent event, Targets targets) {
        String provider = event.provider().wire();
        if (event instanceof GameEvent.MatchEnded ended && ended.provider() == ProviderKey.FACEIT
                && !recentEnds.claim(RecentMatchEnds.Source.FACEIT, user.getId(),
                        ended.match().detail().get("score"), clock.instant())) {
            log.debug("Game events: FACEIT match end {} of {} not published, GSI announced it already",
                    ended.match().id(), user.getId());
            return;
        }
        switch (event) {
            case GameEvent.AchievementUnlocked unlocked -> {
                Achievement a = unlocked.achievement();
                publisher.achievementUnlocked(user, twitchId, gameName, provider, new OutboundData.AchievementInfo(
                        a.id(), a.name(), a.description(), a.iconUrl(), a.rarity(), a.points(), a.unlockedAt()), targets);
            }
            case GameEvent.StatChanged changed ->
                    publisher.statChanged(user, twitchId, gameName, provider, delta(changed.key(), changed.before(),
                            changed.after()), targets);
            case GameEvent.ThresholdCrossed crossed ->
                    publisher.thresholdCrossed(user, twitchId, gameName, provider,
                            delta(crossed.key(), crossed.before(), crossed.after()), crossed.threshold(),
                            crossed.direction() == RuleSpec.Direction.UP, targets);
            case GameEvent.MatchEnded ended -> {
                Match m = ended.match();
                publisher.matchEnded(user, twitchId, gameName, provider, new OutboundData.MatchInfo(m.id(),
                        m.result(), m.endedAt(), m.durationSeconds(), m.summary(), m.detail()), targets);
            }
            // never read by a poll: the game pushes it, published the same way
            case GameEvent.LiveEvent live ->
                    publisher.liveEvent(user, twitchId, gameName, live.type(), live.summary(), live.detail(), targets);
        }
    }

    private static OutboundData.StatDelta delta(String key, StatValue before, StatValue after) {
        return new OutboundData.StatDelta(key, after.name(), before.display(), after.display(), before.number(),
                after.number());
    }

    /**
     * Where the lines of the game read now go, resolved once per reading: an event goes to the union of the
     * destinations of the lines it comes from.
     */
    private record Routing(Map<EventLineKind, Targets> fixed, Map<UUID, Targets> rules) {

        Targets targets(GameEvent event) {
            return event.origins().stream().map(this::targets).reduce(Targets.NONE, Targets::union);
        }

        private Targets targets(Origin origin) {
            return origin.line() == EventLineKind.RULE ? rules.getOrDefault(origin.ruleId(), Targets.NONE)
                    : fixed.getOrDefault(origin.line(), Targets.NONE);
        }

        /** Whether {@code reader}'s finished matches go somewhere this reading. */
        boolean wantsMatches(StatsReader reader) {
            return reader.producesMatches() && !targets(Origin.MATCH_ENDED).isEmpty();
        }

        /**
         * Whether a line {@code reader} can produce goes somewhere: its achievements or its matches when it has
         * some, its notable stats, or one of the game's rules on it.
         */
        boolean reads(StatsReader reader, List<RuleSpec> specs) {
            ProviderKey provider = reader.provider();
            return reader.producesAchievements() && !targets(Origin.ACHIEVEMENTS).isEmpty()
                    || wantsMatches(reader)
                    || !NotableStats.of(provider).isEmpty() && !targets(Origin.NOTABLE_STATS).isEmpty()
                    || specs.stream().anyMatch(spec -> spec.provider() == provider
                    && !targets(Origin.rule(spec.id())).isEmpty());
        }
    }

    /** A session ended at {@code sessionEnd} whose matches are read until {@code until}. */
    private record Grace(Session session, Instant sessionEnd, Instant until) {
    }

    /** A member's game being read: its providers once resolved and their last readings. */
    private static final class Session {
        private final String key;
        private final DetectedGame game;
        /** When the poller first saw this game: only the matches finished after it are news. */
        private final Instant startedAt;
        private volatile Instant lastPoll;
        /** The member's cadence at the last look, which tells when a grace is due without a query. */
        private volatile Duration cadence;
        private volatile Map<ProviderKey, Resolved> targets;
        private volatile Instant nextResolve;
        private final Map<ProviderKey, Snapshot> snapshots = new ConcurrentHashMap<>();
        /**
         * The matches sent (provider:id), shared with the session that follows while this one is in grace: a
         * match being played across a live restart is seen by both, and sent once.
         */
        private final Set<String> announced;
        /** The providers whose last reading held their matches. */
        private final Set<ProviderKey> matchesRead = ConcurrentHashMap.newKeySet();
        /** The providers whose last reading was refused before anything was sent: read again at the next tick. */
        private final Set<ProviderKey> retryNow = ConcurrentHashMap.newKeySet();
        /** The retries made since the last poll, by provider ({@link #LOCAL_RETRIES} at most). */
        private final Map<ProviderKey, Integer> retriesUsed = new ConcurrentHashMap<>();

        private Session(String key, DetectedGame game, Instant startedAt, Set<String> announced) {
            this.key = key;
            this.game = game;
            this.startedAt = startedAt;
            this.announced = announced;
        }

        /** Whether a reading is due at {@code now}: a cadence after the last one, or a local refusal to retry. */
        private boolean due(Instant now) {
            return lastPoll == null || cadence == null || !now.isBefore(lastPoll.plus(cadence)) || !retryNow.isEmpty();
        }
    }
}
