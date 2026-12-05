package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GetterConfig;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEventPublisher;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookRepository;
import fr.enimaloc.catapult.service.ActivityLogService;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.emergency.EmergencyStopService;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.gameevents.GameEventDiff.DiffResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.Resolved;
import fr.enimaloc.catapult.service.gameevents.readers.PublisherReaders;
import fr.enimaloc.catapult.service.notification.TwitchatEventActionService;
import fr.enimaloc.catapult.service.notification.TwitchatWidgetSettingsService;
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
 * Reads the achievements and stats of the members live with a game detected, and sends what changed
 * (experiment {@value GameEventsGate#EXPERIMENT_KEY}): every 30 seconds for a premium member, every 2 minutes for
 * the others, only for a member with somewhere to send it. The first reading of a game sends nothing: it is the
 * reference the next ones are compared to. A new game, the end of the live or the bot turned off forget it.
 */
@Slf4j
@Component
public class GameEventsPoller {

    private static final Set<String> GAME_EVENT_WIRES = Set.of("achievement.unlocked", "stats.changed",
            "stats.threshold_crossed");
    private static final List<TwitchatNotificationEventType> GAME_EVENT_TYPES = List.of(
            TwitchatNotificationEventType.ACHIEVEMENT_UNLOCKED, TwitchatNotificationEventType.STAT_CHANGED,
            TwitchatNotificationEventType.STAT_THRESHOLD_CROSSED);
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
    private final WebhookRepository webhooks;
    private final TwitchatWidgetSettingsService widget;
    private final TwitchatEventActionService twitchatActions;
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
                            WebhookRepository webhooks, TwitchatWidgetSettingsService widget,
                            TwitchatEventActionService twitchatActions, GameEventSources sources, GameEventRuleService rules,
                            OutboundEventPublisher publisher, ActivityLogService activityLog,
                            GameEventsProperties properties, List<StatsReader> platformReaders,
                            PublisherReaders publisherReaders) {
        this(gameState, streams, users, premium, siteRole, gate, bindings, emergency, webhooks, widget,
                twitchatActions, sources, rules, publisher, activityLog, properties,
                concat(platformReaders, publisherReaders.all()), Executors.newVirtualThreadPerTaskExecutor(),
                Clock.systemUTC());
    }

    GameEventsPoller(GameStateService gameState, StreamStateService streams, UserAccountRepository users,
                     PremiumService premium, SiteRole siteRole, GameEventsGate gate, GameBindingRepository bindings,
                     EmergencyStopService emergency, WebhookRepository webhooks, TwitchatWidgetSettingsService widget,
                     TwitchatEventActionService twitchatActions, GameEventSources sources, GameEventRuleService rules,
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
        this.webhooks = webhooks;
        this.widget = widget;
        this.twitchatActions = twitchatActions;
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
                || !gate.rolledOut(user) || !hasDestination(user)) {
            sessions.remove(user.getId());
            nextCheck.put(user.getId(), clock.instant().plus(RECHECK));
            return;
        }
        String key = key(game);
        Session session = sessions.compute(user.getId(),
                (id, current) -> current != null && current.key.equals(key) ? current : new Session(key));
        Instant now = clock.instant();
        Duration cadence = Duration.ofSeconds(premium.isPremium(user) ? properties.getPremiumIntervalSeconds()
                : properties.getFreeIntervalSeconds());
        if (session.lastPoll != null && now.isBefore(session.lastPoll.plus(cadence))) {
            nextCheck.put(user.getId(), session.lastPoll.plus(cadence));
            return;
        }
        session.lastPoll = now;
        nextCheck.put(user.getId(), now.plus(cadence));
        if (session.targets == null) {
            session.targets = new EnumMap<>(ProviderKey.class);
            session.targets.putAll(resolve(user, game, readers));
            session.nextResolve = now.plus(RESOLVE_RETRY);
        } else if (!now.isBefore(session.nextResolve) && session.targets.size() < readers.size()) {
            // a provider not found at the start (an outage, a lookup refused) gets another chance
            List<StatsReader> missing = readers.stream()
                    .filter(reader -> !session.targets.containsKey(reader.provider())).toList();
            session.targets.putAll(resolve(user, game, missing));
            session.nextResolve = now.plus(RESOLVE_RETRY);
        }
        List<RuleSpec> specs = rules.rulesFor(user, game);
        String twitchId = binding.map(GameBinding::getTwitchGameId).orElse(null);
        String gameName = binding.map(b -> b.getTwitchGameName() != null ? b.getTwitchGameName() : b.getGameName())
                .orElse(game.getSourceName());
        for (Map.Entry<ProviderKey, Resolved> target : session.targets.entrySet()) {
            ProviderKey provider = target.getKey();
            GetterConfig.Provider stoppable = STOPPABLE.get(provider);
            if (stoppable != null && emergency.isStopped(user, stoppable)) {
                // what changed while it was stopped is not news: the next reading is a new reference
                session.snapshots.remove(provider);
                continue;
            }
            Set<String> notable = NotableStats.of(provider).stream().map(NotableStats.Stat::key)
                    .collect(Collectors.toSet());
            Set<String> ruleStats = specs.stream().filter(spec -> spec.provider() == provider)
                    .map(RuleSpec::statKey).filter(stat -> !notable.contains(stat)).collect(Collectors.toSet());
            ReadResult result = reader(provider).read(user, target.getValue(), ruleStats);
            if (!(result instanceof ReadResult.Ok ok)) {
                continue;
            }
            DiffResult diff = GameEventDiff.diff(provider, session.snapshots.get(provider), ok.snapshot(), notable,
                    specs, properties.getBurstLimit());
            session.snapshots.put(provider, ok.snapshot());
            if (diff.burst()) {
                activityLog.addEntry(user.getId(), "INFO", "Game events: more than " + properties.getBurstLimit()
                        + " achievements at once on " + provider.wire() + ", taken as the new reference");
                continue;
            }
            diff.events().forEach(event -> publish(user, twitchId, gameName, event));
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

    /** A webhook or a Twitchat action for at least one of the events. */
    private boolean hasDestination(UserAccount user) {
        // Provisional until the routes decide: reads the stored subscription, which no longer drives delivery.
        boolean webhook = webhooks.findByUserAndEnabledTrue(user).stream()
                .anyMatch(hook -> Webhook.ALL_EVENTS.equals(hook.getEvents())
                        || GAME_EVENT_WIRES.stream().anyMatch(hook.getEvents()::contains));
        return webhook || widget.isEnabled(user) && GAME_EVENT_TYPES.stream()
                .anyMatch(type -> !twitchatActions.enabledActions(user, type).isEmpty());
    }

    private void publish(UserAccount user, String twitchId, String gameName, GameEvent event) {
        String provider = event.provider().wire();
        switch (event) {
            case GameEvent.AchievementUnlocked unlocked -> {
                Achievement a = unlocked.achievement();
                publisher.achievementUnlocked(user, twitchId, gameName, provider, new OutboundData.AchievementInfo(
                        a.id(), a.name(), a.description(), a.iconUrl(), a.rarity(), a.points(), a.unlockedAt()), Targets.NONE);
            }
            case GameEvent.StatChanged changed ->
                    publisher.statChanged(user, twitchId, gameName, provider, delta(changed.key(), changed.before(),
                            changed.after()), Targets.NONE);
            case GameEvent.ThresholdCrossed crossed ->
                    publisher.thresholdCrossed(user, twitchId, gameName, provider,
                            delta(crossed.key(), crossed.before(), crossed.after()), crossed.threshold(),
                            crossed.direction() == RuleSpec.Direction.UP, Targets.NONE);
        }
    }

    private static OutboundData.StatDelta delta(String key, StatValue before, StatValue after) {
        return new OutboundData.StatDelta(key, after.name(), before.display(), after.display(), before.number(),
                after.number());
    }

    /** A member's game being read: its providers once resolved and their last readings. */
    private static final class Session {
        private final String key;
        private volatile Instant lastPoll;
        private volatile Map<ProviderKey, Resolved> targets;
        private volatile Instant nextResolve;
        private final Map<ProviderKey, Snapshot> snapshots = new ConcurrentHashMap<>();

        private Session(String key) {
            this.key = key;
        }
    }
}
