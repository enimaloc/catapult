package fr.enimaloc.catapult.service.twitch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fr.enimaloc.catapult.event.GuestStarConsentGrantedEvent;
import fr.enimaloc.catapult.service.gueststar.GuestStarEventSub;
import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.event.AccountCreatedEvent;
import fr.enimaloc.catapult.event.ChannelCategoryChangedEvent;
import fr.enimaloc.catapult.event.ChannelStateResyncedEvent;
import fr.enimaloc.catapult.event.ChannelCclChangedEvent;
import fr.enimaloc.catapult.event.ChannelRaidedInEvent;
import fr.enimaloc.catapult.event.ChannelRaidedOutEvent;
import fr.enimaloc.catapult.event.StreamOfflineEvent;
import fr.enimaloc.catapult.service.template.StreamTemplateStates;
import fr.enimaloc.catapult.event.StreamOnlineEvent;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.stream.StreamCatchUp;
import fr.enimaloc.catapult.service.stream.StreamSessionService;
import fr.enimaloc.catapult.service.debug.DebugContext;
import fr.enimaloc.catapult.service.debug.DebugRecording;
import fr.enimaloc.catapult.service.notification.CatapultCategoryChangeStateService;
import fr.enimaloc.catapult.event.outbound.OutboundEventPublisher;
import fr.enimaloc.catapult.simulation.CallKey;
import fr.enimaloc.catapult.simulation.SimulatedCalls;
import fr.enimaloc.catapult.simulation.SimulatedData;
import fr.enimaloc.catapult.simulation.SimulationGate;
import fr.enimaloc.catapult.site.SiteRole;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class TwitchEventSubService implements EventSubService {

    private static final String EVENTSUB_API = "https://api.twitch.tv/helix/eventsub/subscriptions";
    private static final String HELIX_CHANNELS_API = "https://api.twitch.tv/helix/channels";
    private static final String HELIX_STREAMS_API = "https://api.twitch.tv/helix/streams";

    private final OAuthTokenRepository oAuthTokenRepository;
    private final UserAccountRepository userAccountRepository;
    private final TwitchTokenService twitchTokenService;
    private final StreamStateService streamStateService;
    private final ApplicationEventPublisher eventPublisher;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final OutboundEventPublisher outboundEvents;
    private final CatapultCategoryChangeStateService categoryChangeStateService;

    @Value("${twitch.client-id:}")
    private String twitchClientId;

    private final Map<UUID, ChannelState> channelStates = new ConcurrentHashMap<>();
    private final Set<UUID> channelStateWarnedUsers = ConcurrentHashMap.newKeySet();
    private final EventSubConnections connections;

    private final DebugRecording debug;
    private final ObjectProvider<SimulationGate> simulationGate;
    private final SiteRole siteRole;
    private final StreamSessionService streamSessionService;
    private final StreamCatchUp streamCatchUp;
    /** The Guest Star subscriptions and notifications, through a provider: it depends back on the title services. */
    private final ObjectProvider<GuestStarEventSub> guestStarEventSub;
    private final StreamTemplateStates templateStates;

    public TwitchEventSubService(OAuthTokenRepository oAuthTokenRepository,
                                 UserAccountRepository userAccountRepository,
                                 TwitchTokenService twitchTokenService,
                                 StreamStateService streamStateService,
                                 ApplicationEventPublisher eventPublisher,
                                 RestClient restClient,
                                 ObjectMapper objectMapper,
                                 OutboundEventPublisher outboundEvents,
                                 CatapultCategoryChangeStateService categoryChangeStateService,
                                 DebugRecording debug,
                                 ObjectProvider<SimulationGate> simulationGate,
                                 SiteRole siteRole,
                                 StreamSessionService streamSessionService,
                                 StreamCatchUp streamCatchUp,
                                 ObjectProvider<GuestStarEventSub> guestStarEventSub,
                                 StreamTemplateStates templateStates) {
        this.oAuthTokenRepository = oAuthTokenRepository;
        this.userAccountRepository = userAccountRepository;
        this.twitchTokenService = twitchTokenService;
        this.streamStateService = streamStateService;
        this.eventPublisher = eventPublisher;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.outboundEvents = outboundEvents;
        this.categoryChangeStateService = categoryChangeStateService;
        this.debug = debug;
        this.simulationGate = simulationGate;
        this.siteRole = siteRole;
        this.streamSessionService = streamSessionService;
        this.streamCatchUp = streamCatchUp;
        this.guestStarEventSub = guestStarEventSub;
        this.templateStates = templateStates;
        this.connections = new EventSubConnections(
            "[EventSub]", "twitch-eventsub-watchdog", oAuthTokenRepository, this::handleMessage);
    }

    /** The Guest Star handler, or null when there is none (no bean, or no provider in a test). */
    private @Nullable GuestStarEventSub guestStars() {
        return guestStarEventSub == null ? null : guestStarEventSub.getIfAvailable();
    }

    /** The Guest Star consent was given: an active channel with the bot subscribes again, Guest Star included. */
    @EventListener
    public void onGuestStarConsent(GuestStarConsentGrantedEvent event) {
        userAccountRepository.findById(event.getUser().getId())
            .filter(account -> account.isBotEnabled() && account.getStatus() == UserAccount.Status.ACTIVE)
            .ifPresent(this::connect);
    }

    private record ChannelState(String categoryId, String categoryName, Set<String> cclIds) {}

    /** A channel's Twitch category: its id and display name. */
    public record CurrentCategory(String id, String name) {}

    /**
     * The category last seen on the member's channel (the Helix read at connect, then each {@code channel.update});
     * empty when none is known yet. A channel known to have no category answers a blank id.
     */
    public Optional<CurrentCategory> currentCategory(UUID userId) {
        ChannelState state = channelStates.get(userId);
        if (state == null) {
            return Optional.empty();
        }
        return Optional.of(new CurrentCategory(state.categoryId(), state.categoryName()));
    }

    /**
     * Reads the channel's category from Helix {@code /channels} (the read made at connect) and remembers it; empty
     * without a Twitch token or when the read fails. When the simulation keeps {@code channel.update} out, the
     * simulated data stand in for Helix, as at connect.
     */
    public Optional<CurrentCategory> fetchCurrentCategory(UserAccount user) {
        if (simulated(user, "channel.update")) {
            seedChannelStateIfAbsent(user);
            return currentCategory(user.getId());
        }
        Optional<OAuthToken> token = oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.TWITCH);
        if (token.isEmpty()) {
            return Optional.empty();
        }
        initChannelState(user, twitchTokenService.resolveAccessToken(token.get(), user));
        return currentCategory(user.getId());
    }

    @PostConstruct
    public void init() {
        if (!siteRole.isActive()) {
            log.info("[EventSub] Standby site — no EventSub connection opened");
            return;
        }
        for (UserAccount user : userAccountRepository.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)) {
            // One member failing must not leave the others without their EventSub connection
            try {
                connect(user);
            } catch (RuntimeException e) {
                log.warn("[EventSub] Could not connect user {}", user.getId(), e);
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        connections.shutdown("application shutdown");
    }

    @EventListener
    public void onAccountCreated(AccountCreatedEvent event) {
        connect(event.getUser());
    }

    /**
     * Under the simulation, the real connection only opens while one of the user's EventSub events is {@code REAL};
     * otherwise the channel's initial state comes from the simulated data and only injected events arrive. Without
     * it, a fictitious account of the mock profile is skipped.
     */
    public void connect(UserAccount user) {
        if (!siteRole.isActive()) {
            log.debug("[EventSub] Standby site — skipping connect for user {}", user.getId());
            return;
        }
        if (SimulationGate.ignoresFictitious(simulationGate, user)) {
            log.debug("User {} is a fictitious account and the simulation is off — skipping EventSub connect",
                user.getId());
            return;
        }
        disconnect(user);
        if (simulatedSubscriptions(user).size() == SUBSCRIPTIONS.size()) {
            log.debug("Every EventSub event of user {} is simulated — no real connection", user.getId());
            seedSimulatedState(user, true, true);
            return;
        }
        connections.allowReconnect(user);
        oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.TWITCH)
            .ifPresentOrElse(
                token -> connections.open(user, token),
                () -> log.debug("No Twitch token for user {} — skipping EventSub connect", user.getId())
            );
    }

    /**
     * Closes every EventSub socket and forbids reopening them, whether or not their user can still be looked up:
     * {@link #disconnect} per user needs the database, which may be what put the site on standby.
     */
    public void disconnectAll(String reason) {
        connections.closeAll(reason);
        channelStates.clear();
        channelStateWarnedUsers.clear();
    }

    public void disconnect(UserAccount user) {
        // Also cancels a reconnect already scheduled for a dropped socket
        connections.forbidReconnect(user);
        connections.close(user, "bot disabled");
        channelStates.remove(user.getId());
        channelStateWarnedUsers.remove(user.getId());
        streamStateService.clear(user);
    }

    /**
     * Hands a notification the simulation made up to the same handling as a real one, past the filter that drops
     * the real events of a simulated type. A {@code channel.update} needs the channel's previous state to tell a
     * change: when there is none yet, it is seeded from the simulated data first.
     *
     * @param subscriptionType the EventSub type ({@code stream.online}, {@code channel.update}…)
     * @param event            the notification's {@code payload.event}
     * @throws IllegalStateException outside the simulation
     */
    public void injectNotification(UserAccount user, String subscriptionType, JsonNode event) {
        SimulationGate gate = simulationGate.getIfAvailable();
        if (gate == null) {
            throw new IllegalStateException("EventSub notifications are only injected under the simulation");
        }
        if ("channel.update".equals(subscriptionType)) {
            seedChannelStateIfAbsent(user);
        }
        ObjectNode root = objectMapper.createObjectNode();
        root.putObject("metadata")
            .put("message_id", UUID.randomUUID().toString())
            .put("message_type", "notification")
            .put("message_timestamp", Instant.now().toString())
            .put("subscription_type", subscriptionType);
        ObjectNode payload = root.putObject("payload");
        payload.putObject("subscription").put("type", subscriptionType);
        payload.set("event", event);
        handle(user, null, root.toString(), false, true);
    }

    /**
     * Under the simulation, gives the channel a previous state from the simulated data when it has none yet, so the
     * next injected {@code channel.update} is told apart from it. Called before a change the simulated data will
     * already hold by the time its notification is injected. Does nothing outside the simulation.
     */
    public void seedChannelStateIfAbsent(UserAccount user) {
        SimulationGate gate = simulationGate.getIfAvailable();
        if (gate != null) {
            channelStates.computeIfAbsent(user.getId(), id -> channelState(gate.data(id)));
        }
    }

    // Package-private for testing
    void handleMessage(UserAccount user, OAuthToken token, String message, boolean reconnectSession) {
        handle(user, token, message, reconnectSession, false);
    }

    /** {@code token} is only read by the session messages: an injected notification has none. */
    private void handle(UserAccount user, @Nullable OAuthToken token, String message, boolean reconnectSession,
                        boolean injected) {
        DebugContext.runAs(user.getId(), () -> {
            debug.inbound(user.getId(), "twitch", "WS", EventSubConnections.WS_URI, message,
                () -> DebugRecording.eventSubOperation(message));
            dispatch(user, token, message, reconnectSession, injected);
        });
    }

    private void dispatch(UserAccount user, @Nullable OAuthToken token, String message, boolean reconnectSession,
                          boolean injected) {
        try {
            JsonNode root = objectMapper.readTree(message);
            String messageType = root.path("metadata").path("message_type").asText();
            switch (messageType) {
                case "session_welcome" -> {
                    if (!siteRole.isActive()) {
                        // A socket reopened past the standby (a scheduled reconnect): subscribe nothing, keep it shut
                        log.info("[EventSub] Standby site — closing the session just opened for user {}", user.getId());
                        connections.forbidReconnect(user);
                        connections.close(user, "standby");
                        return;
                    }
                    JsonNode session = root.path("payload").path("session");
                    String sessionId = session.path("id").asText();
                    long timeout = session.path("keepalive_timeout_seconds").asLong(EventSubConnections.DEFAULT_KEEPALIVE_SECONDS);
                    connections.onWelcome(user, timeout);
                    if (reconnectSession) {
                        // Reconnect via reconnect_url: Twitch carries subscriptions over,
                        // re-subscribing would only yield 409 Conflict noise.
                        log.info("EventSub session_welcome for user {} — reconnected, subscriptions carried over", user.getId());
                        connections.onSubscribed(user);
                    } else {
                        subscribe(user, token, sessionId);
                    }
                }
                case "session_reconnect" -> {
                    String reconnectUrl = root.path("payload").path("session").path("reconnect_url").asText();
                    log.info("EventSub session_reconnect for user {}", user.getId());
                    connections.followReconnect(user, token, reconnectUrl);
                }
                case "notification" -> {
                    String subscriptionType = root.path("metadata").path("subscription_type").asText();
                    if (!injected && simulatedNotification(user, subscriptionType, root.path("payload").path("event"))) {
                        log.debug("EventSub {} for user {} dropped — simulated", subscriptionType, user.getId());
                        return;
                    }
                    switch (subscriptionType) {
                        case "stream.online" -> {
                            JsonNode onlineEvent = root.path("payload").path("event");
                            boolean alreadyHandled = alreadyRecordedAsOngoing(user, onlineEvent);
                            // Before the stream is marked live (which announces it) and the online event: their
                            // messages read the state, and what the streamer set up beforehand is what it starts with
                            seedStreamState(user);
                            streamStateService.setLive(user, true);
                            if (alreadyHandled) {
                                log.debug("EventSub stream.online for user {} already handled — not published again",
                                    user.getId());
                            } else {
                                recordStreamStart(user, onlineEvent);
                                eventPublisher.publishEvent(new StreamOnlineEvent(this, user));
                            }
                            resyncGuestStars(user);
                        }
                        case "stream.offline" -> {
                            streamStateService.setLive(user, false);
                            recordStreamEnd(user);
                            templateStates.clear(user);
                            eventPublisher.publishEvent(new StreamOfflineEvent(this, user));
                        }
                        case "channel.update" -> handleChannelUpdate(user, root.path("payload").path("event"));
                        case "channel.raid" -> handleRaid(user, root.path("payload").path("event"),
                            root.path("metadata").path("message_timestamp").asText(""));
                        default -> {
                            GuestStarEventSub guestStars = guestStars();
                            if (guestStars != null && guestStars.handles(subscriptionType)) {
                                guestStars.onNotification(user, subscriptionType, root.path("payload").path("event"));
                            }
                        }
                    }
                }
                case "session_keepalive" -> log.trace("EventSub keepalive for user {}", user.getId());
                case "revocation" -> {
                    String revokedType = root.path("payload").path("subscription").path("type").asText("");
                    log.warn("EventSub subscription {} revoked for user {}", revokedType, user.getId());
                    GuestStarEventSub guestStars = guestStars();
                    if (guestStars != null) guestStars.onRevocation(user, revokedType);
                }
                default -> log.debug("Unhandled EventSub message type '{}' for user {}", messageType, user.getId());
            }
        } catch (Exception e) {
            log.error("Failed to parse EventSub message for user {}: {}", user.getId(), e.getMessage());
        }
    }

    /** Whether this stream is the one already remembered as ongoing (a catch-up got there first, or a redelivery). */
    private boolean alreadyRecordedAsOngoing(UserAccount user, JsonNode event) {
        String streamId = event.path("id").asText("");
        if (streamId.isBlank()) return false;
        try {
            return streamSessionService.find(user)
                .filter(s -> s.isOngoing() && streamId.equals(s.getStreamId())).isPresent();
        } catch (Exception e) {
            log.warn("Could not read the remembered stream for user {}: {}", user.getId(), e.getMessage());
            return false;
        }
    }

    /**
     * Remembers the stream that just started; a failure here must not stop the online event from being published.
     * Nothing is recorded without a stream id and a start time (injected or simulated events carry neither).
     */
    private void recordStreamStart(UserAccount user, JsonNode event) {
        String streamId = event.path("id").asText("");
        String startedAt = event.path("started_at").asText("");
        if (streamId.isBlank() || startedAt.isBlank()) {
            log.debug("EventSub stream.online for user {} has no stream id or start time — not remembered",
                user.getId());
            return;
        }
        try {
            streamSessionService.recordStart(user, streamId, Instant.parse(startedAt));
        } catch (Exception e) {
            log.warn("Could not remember the stream start for user {}: {}", user.getId(), e.getMessage());
        }
    }

    /** Remembers the stream that just ended; a failure here must not stop the offline event from being published. */
    private void recordStreamEnd(UserAccount user) {
        try {
            streamSessionService.recordEnd(user, Instant.now());
        } catch (Exception e) {
            log.warn("Could not remember the stream end for user {}: {}", user.getId(), e.getMessage());
        }
    }

    /**
     * One EventSub subscription on the user's channel: {@code conditionKey} names the condition holding their id,
     * {@code simulationKey} the call key setting its mode under the simulation.
     */
    private record Subscription(String type, String version, String conditionKey, CallKey simulationKey) {}

    private static final List<Subscription> SUBSCRIPTIONS = List.of(
        new Subscription("stream.online", "1", "broadcaster_user_id", SimulatedCalls.TWITCH_EVENTSUB_STREAM_ONLINE),
        new Subscription("stream.offline", "1", "broadcaster_user_id", SimulatedCalls.TWITCH_EVENTSUB_STREAM_OFFLINE),
        new Subscription("channel.update", "2", "broadcaster_user_id", SimulatedCalls.TWITCH_EVENTSUB_CHANNEL_UPDATE),
        // The streamer's outgoing raids only (no scope needed)
        new Subscription("channel.raid", "1", "from_broadcaster_user_id", SimulatedCalls.TWITCH_EVENTSUB_CHANNEL_RAID),
        // Incoming raids (no scope needed)
        new Subscription("channel.raid", "1", "to_broadcaster_user_id", SimulatedCalls.TWITCH_EVENTSUB_CHANNEL_RAID_IN)
    );

    /** Guest Star's types, each with the simulation key that keeps its real events out. */
    private static final Map<String, CallKey> GUEST_STAR_KEYS = Map.of(
        "channel.guest_star_session.begin", SimulatedCalls.TWITCH_EVENTSUB_GUEST_STAR_SESSION,
        "channel.guest_star_session.end", SimulatedCalls.TWITCH_EVENTSUB_GUEST_STAR_SESSION,
        "channel.guest_star_guest.update", SimulatedCalls.TWITCH_EVENTSUB_GUEST_STAR_GUEST);

    /** Whether the simulation is on and keeps the real events of {@code subscriptionType} out for the user. */
    private boolean simulated(UserAccount user, String subscriptionType) {
        CallKey guestStarKey = GUEST_STAR_KEYS.get(subscriptionType);
        if (guestStarKey != null) return SimulationGate.blocks(simulationGate, user.getId(), guestStarKey);
        return SUBSCRIPTIONS.stream()
            .filter(sub -> sub.type().equals(subscriptionType))
            .anyMatch(sub -> SimulationGate.blocks(simulationGate, user.getId(), sub.simulationKey()));
    }

    /**
     * Whether a real notification is kept out by the simulation. {@code channel.raid} has two subscriptions (outgoing
     * and incoming): the one the raid's direction belongs to decides.
     */
    private boolean simulatedNotification(UserAccount user, String subscriptionType, JsonNode event) {
        if ("channel.raid".equals(subscriptionType)) {
            boolean outgoing = event.path("from_broadcaster_user_id").asText().equals(user.getTwitchId());
            return SimulationGate.blocks(simulationGate, user.getId(), outgoing
                ? SimulatedCalls.TWITCH_EVENTSUB_CHANNEL_RAID : SimulatedCalls.TWITCH_EVENTSUB_CHANNEL_RAID_IN);
        }
        return simulated(user, subscriptionType);
    }

    /** The subscriptions the simulation keeps out for the user: none without it. */
    private Set<Subscription> simulatedSubscriptions(UserAccount user) {
        Set<Subscription> kept = new HashSet<>();
        for (Subscription sub : SUBSCRIPTIONS) {
            if (SimulationGate.blocks(simulationGate, user.getId(), sub.simulationKey())) {
                kept.add(sub);
            }
        }
        return kept;
    }

    /**
     * The initial state of what the simulation keeps out, taken from the simulated data rather than Helix: the
     * category (when {@code channel} is) and the stream's liveness (when {@code stream} is). A simulated live
     * channel is set live as the Helix stream lookup would, without a {@link StreamOnlineEvent}; a seeded category is
     * published as a {@link ChannelStateResyncedEvent}, as the Helix read is.
     */
    private void seedSimulatedState(UserAccount user, boolean channel, boolean stream) {
        SimulationGate gate = simulationGate.getIfAvailable();
        if (gate == null) return;
        SimulatedData data = gate.data(user.getId());
        if (channel) {
            seedChannelState(user, data);
        }
        if (stream && data.live()) {
            streamStateService.setLive(user, true);
        }
        // Stands in for the Helix read at connect: resynced the same way
        if (channel) {
            publishResynced(user);
        }
    }

    private void seedChannelState(UserAccount user, SimulatedData data) {
        channelStates.put(user.getId(), channelState(data));
    }

    private static ChannelState channelState(SimulatedData data) {
        return new ChannelState(data.currentCategoryId(), data.currentCategoryName(), new HashSet<>(data.ccls()));
    }

    private void subscribe(UserAccount user, OAuthToken token, String sessionId) {
        Set<Subscription> simulated = simulatedSubscriptions(user);
        String accessToken = twitchTokenService.resolveAccessToken(token, user);
        for (Subscription sub : SUBSCRIPTIONS) {
            if (simulated.contains(sub)) {
                continue;
            }
            String eventType = sub.type();
            try {
                postSubscription(accessToken, sub, user.getTwitchId(), sessionId);
                log.debug("Subscribed to {} for user {}", eventType, user.getId());
            } catch (HttpClientErrorException.TooManyRequests e) {
                log.warn("Twitch refused {} for user {}, opening a new session: {}", eventType, user.getId(), e.getMessage());
                connections.reopen(user, token);
                return;
            } catch (HttpClientErrorException.Unauthorized e) {
                log.debug("Token expired for user {}, refreshing", user.getId());
                String refreshed = twitchTokenService.refreshAccessToken(token, user);
                if (refreshed != null) {
                    accessToken = refreshed;
                    try {
                        postSubscription(refreshed, sub, user.getTwitchId(), sessionId);
                        log.debug("Subscribed to {} for user {} after token refresh", eventType, user.getId());
                    } catch (Exception retryEx) {
                        log.warn("Failed to subscribe to {} for user {} after refresh: {}", eventType, user.getId(), retryEx.getMessage());
                    }
                } else {
                    log.warn("Failed to subscribe to {} for user {}: token refresh failed", eventType, user.getId());
                }
            } catch (Exception e) {
                log.warn("Failed to subscribe to {} for user {}: {}", eventType, user.getId(), e.getMessage());
            }
        }
        subscribeGuestStars(user, accessToken, sessionId);
        connections.onSubscribed(user);
        boolean channelSimulated = simulated.contains("channel.update");
        boolean streamSimulated = simulated.contains("stream.online") && simulated.contains("stream.offline");
        boolean channelRead = !channelSimulated && initChannelState(user, accessToken);
        if (!streamSimulated) {
            initStreamState(user, accessToken);
        }
        seedSimulatedState(user, channelSimulated, streamSimulated);
        resyncGuestStars(user);
        // After the stream state, so a live that started or ended while the socket was down is settled first
        if (channelRead) {
            publishResynced(user);
        }
    }

    /**
     * Tells the listeners the category read at connect. A {@code channel.update} missed while the socket was down
     * (an API restart) is never replayed: this is not a change, so no {@link ChannelCategoryChangedEvent} nor
     * Twitchat notification.
     */
    private void publishResynced(UserAccount user) {
        ChannelState state = channelStates.get(user.getId());
        if (state != null) {
            eventPublisher.publishEvent(new ChannelStateResyncedEvent(this, user, state.categoryId(),
                state.categoryName()));
        }
    }

    private void handleChannelUpdate(UserAccount user, JsonNode event) {
        String newCategoryId = event.path("category_id").asText();
        String newCategoryName = event.path("category_name").asText();
        Set<String> newCcls = new HashSet<>();
        event.path("content_classification_labels").forEach(l -> newCcls.add(l.asText()));
        templateStates.recordChannelUpdate(user, event.path("title").asText(null), newCategoryId, newCategoryName,
            !newCcls.isEmpty());

        ChannelState previous = channelStates.put(user.getId(), new ChannelState(newCategoryId, newCategoryName, newCcls));
        if (previous == null) return;

        if (!newCategoryId.equals(previous.categoryId())) {
            eventPublisher.publishEvent(new ChannelCategoryChangedEvent(this, user, newCategoryId, newCategoryName));
            // Sole producer of the "Catapult changed your category" notification: TwitchServiceImpl
            // only records the marker, so one logical change yields exactly one notification.
            Optional<CatapultCategoryChangeStateService.SelfChange> selfSet =
                    categoryChangeStateService.consumeIfMatches(user, newCategoryId);
            // Twitch does not say who changed it: anything Catapult did not set is external (streamer, mod, other bot)
            log.info("Twitch category changed for user {} — {} ({}) -> {} ({}), by {}", user.getId(),
                previous.categoryName(), previous.categoryId(), newCategoryName, newCategoryId,
                selfSet.isPresent() ? "Catapult" : "an external source");
            if (selfSet.isPresent()) {
                outboundEvents.categoryChangedByCatapult(user, newCategoryId, newCategoryName,
                        selfSet.get().previousGameId(), previous.categoryName());
            } else {
                outboundEvents.categoryChangedManually(user, newCategoryId, newCategoryName, previous.categoryName());
            }
        }
        if (!newCcls.equals(previous.cclIds())) {
            eventPublisher.publishEvent(new ChannelCclChangedEvent(this, user, List.copyOf(newCcls)));
        }
    }

    /**
     * A raid on or from the streamer's channel, dated by its EventSub message, else by its reception: an outgoing
     * one becomes a {@link ChannelRaidedOutEvent}, an incoming one a {@link ChannelRaidedInEvent}; any other is
     * ignored.
     */
    private void handleRaid(UserAccount user, JsonNode event, String messageTimestamp) {
        if (!event.path("from_broadcaster_user_id").asText().equals(user.getTwitchId())) {
            if (event.path("to_broadcaster_user_id").asText().equals(user.getTwitchId())) {
                eventPublisher.publishEvent(new ChannelRaidedInEvent(this, user,
                    event.path("from_broadcaster_user_id").asText(""),
                    event.path("from_broadcaster_user_login").asText(""),
                    event.path("from_broadcaster_user_name").asText(""), messageInstant(messageTimestamp)));
            }
            return;
        }
        ChannelState state = channelStates.get(user.getId());
        eventPublisher.publishEvent(new ChannelRaidedOutEvent(this, user, state == null ? null : state.categoryId(),
            event.path("from_broadcaster_user_name").asText(""), event.path("to_broadcaster_user_id").asText(""),
            messageInstant(messageTimestamp)));
    }

    private static Instant messageInstant(String messageTimestamp) {
        try {
            return Instant.parse(messageTimestamp);
        } catch (DateTimeParseException e) {
            return Instant.now();
        }
    }

    /** Reads the channel once from Helix to seed the stream state; a failure is only logged. */
    private void seedStreamState(UserAccount user) {
        try {
            if (simulated(user, "channel.update")) return;
            oAuthTokenRepository.findByUserAndProvider(user, OAuthToken.Provider.TWITCH)
                .ifPresent(token -> initChannelState(user, twitchTokenService.resolveAccessToken(token, user), true));
        } catch (RuntimeException e) {
            log.warn("Could not read the channel of user {} at go-live: {}", user.getId(), e.getMessage());
        }
    }

    /** Reads the channel's state from Helix and remembers it; {@code false} when nothing could be read. */
    private boolean initChannelState(UserAccount user, String accessToken) {
        return initChannelState(user, accessToken, false);
    }

    /** {@code goingLive}: the stream state is seeded before the stream is marked live, not recorded as an update. */
    private boolean initChannelState(UserAccount user, String accessToken, boolean goingLive) {
        try {
            String raw = restClient.get()
                .uri(HELIX_CHANNELS_API + "?broadcaster_id=" + user.getTwitchId())
                .header("Authorization", "Bearer " + accessToken)
                .header("Client-ID", twitchClientId)
                .retrieve()
                .body(String.class);
            JsonNode response = objectMapper.readTree(raw);
            if (response == null || !response.has("data") || response.path("data").isEmpty()) return false;

            JsonNode data = response.path("data").get(0);
            String categoryId = data.path("game_id").asText();
            String categoryName = data.path("game_name").asText();
            Set<String> cclIds = new HashSet<>();
            for (JsonNode label : data.path("content_classification_labels")) {
                if (label.path("is_enabled").asBoolean()) {
                    cclIds.add(label.path("id").asText());
                }
            }
            channelStates.put(user.getId(), new ChannelState(categoryId, categoryName, cclIds));
            if (goingLive) {
                templateStates.seedGoLive(user, data.path("title").asText(null), categoryId, categoryName,
                    !cclIds.isEmpty());
            } else {
                templateStates.recordChannelUpdate(user, data.path("title").asText(null), categoryId, categoryName,
                    !cclIds.isEmpty());
            }
            channelStateWarnedUsers.remove(user.getId());
            log.debug("Initialized channel state for user {}: category={}, ccls={}", user.getId(), categoryId, cclIds);
            return true;
        } catch (Exception e) {
            if (channelStateWarnedUsers.add(user.getId())) {
                log.warn("Failed to initialize channel state for user {}: {}", user.getId(), e.getMessage(), e);
            }
            return false;
        }
    }

    private void initStreamState(UserAccount user, String accessToken) {
        try {
            String raw = restClient.get()
                .uri(HELIX_STREAMS_API + "?user_id=" + user.getTwitchId())
                .header("Authorization", "Bearer " + accessToken)
                .header("Client-ID", twitchClientId)
                .retrieve()
                .body(String.class);
            JsonNode response = objectMapper.readTree(raw);
            if (response == null || !response.has("data")) return;
            JsonNode stream = response.path("data").path(0);
            if (stream.isMissingNode()) {
                streamCatchUp.reconcile(user, Optional.empty());
            } else {
                Optional<StreamCatchUp.LiveStream> live = parseLiveStream(stream);
                if (live.isPresent()) {
                    streamCatchUp.reconcile(user, live);
                } else {
                    log.debug("Live stream of user {} has no usable id or start time — no catch-up", user.getId());
                    streamStateService.restoreLive(user, true);
                }
            }
            log.debug("Initialized stream state for user {}: live={}", user.getId(), !stream.isMissingNode());
        } catch (Exception e) {
            log.warn("Failed to initialize stream state for user {}: {}", user.getId(), e.getMessage(), e);
        }
    }

    private Optional<StreamCatchUp.LiveStream> parseLiveStream(JsonNode stream) {
        String id = stream.path("id").asText("");
        String startedAt = stream.path("started_at").asText("");
        if (id.isBlank() || startedAt.isBlank()) return Optional.empty();
        try {
            StreamCatchUp.GoLive seed = new StreamCatchUp.GoLive(stream.path("title").asText(null),
                stream.path("game_id").asText(""), stream.path("game_name").asText(""),
                stream.path("is_mature").asBoolean(false));
            return Optional.of(new StreamCatchUp.LiveStream(id, Instant.parse(startedAt), seed));
        } catch (java.time.format.DateTimeParseException e) {
            return Optional.empty();
        }
    }

    /** The Guest Star subscriptions (beta) of a followed channel: a refusal is logged and stops nothing else. */
    private void subscribeGuestStars(UserAccount user, String accessToken, String sessionId) {
        GuestStarEventSub guestStars = guestStars();
        if (guestStars == null) return;
        for (GuestStarEventSub.Spec spec : guestStars.subscriptionsFor(user)) {
            // Kept out by the simulation: its events are injected instead
            if (simulated(user, spec.type())) continue;
            try {
                postSubscription(accessToken, spec.type(), spec.version(), spec.condition(), sessionId);
                log.debug("Subscribed to {} for user {}", spec.type(), user.getId());
            } catch (Exception e) {
                log.warn("Failed to subscribe to {} for user {}: {}", spec.type(), user.getId(), e.getMessage());
            }
        }
    }

    /** The Guest Star guests read again; a failure is only logged. */
    private void resyncGuestStars(UserAccount user) {
        GuestStarEventSub guestStars = guestStars();
        if (guestStars == null) return;
        try {
            guestStars.resync(user);
        } catch (RuntimeException e) {
            log.warn("Could not read the Guest Star guests of user {}: {}", user.getId(), e.getMessage());
        }
    }

    private void postSubscription(String accessToken, Subscription sub, String twitchId, String sessionId) {
        postSubscription(accessToken, sub.type(), sub.version(), Map.of(sub.conditionKey(), twitchId), sessionId);
    }

    private void postSubscription(String accessToken, String type, String version, Map<String, String> condition,
                                  String sessionId) {
        restClient.post()
            .uri(EVENTSUB_API)
            .header("Authorization", "Bearer " + accessToken)
            .header("Client-ID", twitchClientId)
            .header("Content-Type", "application/json")
            .body(Map.of(
                "type", type,
                "version", version,
                "condition", condition,
                "transport", Map.of("method", "websocket", "session_id", sessionId)
            ))
            .retrieve()
            .toBodilessEntity();
    }
}
