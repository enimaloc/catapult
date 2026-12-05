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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * Reads the achievements, stats and finished matches of the members live with a game detected, and sends what changed
 * (experiment {@value GameEventsGate#EXPERIMENT_KEY}): every 30 seconds for a premium member, every 2 minutes for
 * the others, only for a member with a route somewhere. Each event goes to the destinations of the card line that
 * produced it; a provider none of whose lines goes anywhere is not read. The first reading of a game sends nothing:
 * it is the reference the next ones are compared to, and only the matches finished after it are sent. A new game,
 * the end of the live or the bot turned off forget it.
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

    /** How long a member who does not qualify (not live, bot off...) waits before being checked again. */
    static final Duration RECHECK = Duration.ofMinutes(1);
    /** How many times a provider refused locally is read again at the next tick, per cadence; then it waits. */
    static final int LOCAL_RETRIES = 2;
    /** How long a provider not found for the game waits before being looked up again. */
    static final Duration RESOLVE_RETRY = Duration.ofMinutes(5);

    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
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
                            PublisherReaders publisherReaders) {
        this(gameState, streams, users, premium, siteRole, gate, bindings, emergency, routes, sources, rules,
                publisher, activityLog, properties,
                concat(platformReaders, publisherReaders.all()), Executors.newVirtualThreadPerTaskExecutor(),
                Clock.systemUTC());
    }

    GameEventsPoller(GameStateService gameState, StreamStateService streams, UserAccountRepository users,
                     PremiumService premium, SiteRole siteRole, GameEventsGate gate, GameBindingRepository bindings,
                     EmergencyStopService emergency, GameEventRouteService routes, GameEventSources sources,
                     GameEventRuleService rules,
                     OutboundEventPublisher publisher, ActivityLogService activityLog,
                     GameEventsProperties properties, List<StatsReader> readers, Executor executor, Clock clock) {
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
            return;
        }
        Map<UUID, DetectedGame> games = gameState.lastKnownGames();
        sessions.keySet().removeIf(id -> games.get(id) == null);
        nextCheck.keySet().removeIf(id -> games.get(id) == null);
        Instant now = clock.instant();
        games.forEach((userId, game) -> {
            if (game == null) {
                return;
            }
            Session current = sessions.get(userId);
            boolean newGame = current != null && !current.key.equals(key(game));
            Instant due = nextCheck.get(userId);
            if (!newGame && due != null && now.isBefore(due)) {
                return;
            }
            if (!inFlight.add(userId)) {
                return;
            }
            executor.execute(() -> {
                try {
                    users.findById(userId).ifPresent(user -> poll(user, game));
                } catch (RuntimeException e) {
                    log.warn("Game events: reading of {} failed: {}", userId, e.toString());
                } finally {
                    inFlight.remove(userId);
                }
            });
        });
    }

    /** One member: drops their session when they no longer qualify, reads them when their cadence is due. */
    void poll(UserAccount user, DetectedGame game) {
        Optional<GameBinding> binding = bindings.findByUserAndSourceIdAndSourceType(user, game.getSourceId(),
                game.getSourceType());
        if (!streams.isLive(user) || !user.isBotEnabled() || binding.map(GameBinding::isIgnored).orElse(false)
                || !gate.rolledOut(user) || !routes.hasAnyRoute(user)) {
            sessions.remove(user.getId());
            nextCheck.put(user.getId(), clock.instant().plus(RECHECK));
            return;
        }
        String key = key(game);
        Instant now = clock.instant();
        Session session = sessions.compute(user.getId(),
                (id, current) -> current != null && current.key.equals(key) ? current : new Session(key, now));
        Duration cadence = Duration.ofSeconds(premium.isPremium(user) ? properties.getPremiumIntervalSeconds()
                : properties.getFreeIntervalSeconds());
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
                activityLog.addEntry(user.getId(), "INFO", "Game events: more than "
                        + properties.getMatchBurstLimit() + " matches at once on " + provider.wire()
                        + ", taken as the new reference");
            }
            for (GameEvent event : diff.events()) {
                Targets targets = routing.targets(event);
                if (targets.isEmpty()) {
                    continue;
                }
                if (event instanceof GameEvent.MatchEnded ended && oneNewMatch) {
                    event = withRatingDelta(user, reader, target.getValue(), ended);
                }
                publish(user, twitchId, gameName, event, targets);
            }
        }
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

    /** A member's game being read: its providers once resolved and their last readings. */
    private static final class Session {
        private final String key;
        /** When the poller first saw this game: only the matches finished after it are news. */
        private final Instant startedAt;
        private volatile Instant lastPoll;
        private volatile Map<ProviderKey, Resolved> targets;
        private volatile Instant nextResolve;
        private final Map<ProviderKey, Snapshot> snapshots = new ConcurrentHashMap<>();
        /** The providers whose last reading held their matches. */
        private final Set<ProviderKey> matchesRead = ConcurrentHashMap.newKeySet();
        /** The providers whose last reading was refused before anything was sent: read again at the next tick. */
        private final Set<ProviderKey> retryNow = ConcurrentHashMap.newKeySet();
        /** The retries made since the last poll, by provider ({@link #LOCAL_RETRIES} at most). */
        private final Map<ProviderKey, Integer> retriesUsed = new ConcurrentHashMap<>();

        private Session(String key, Instant startedAt) {
            this.key = key;
            this.startedAt = startedAt;
        }
    }
}
