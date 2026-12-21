package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.debug.DebugExchange.Direction;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.debug.DebugExchangeRecorder;
import fr.enimaloc.catapult.service.debug.DebugMemberRegistry;
import fr.enimaloc.catapult.service.debug.RawExchange;
import fr.enimaloc.catapult.service.xbox.XboxLinkHolder;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import fr.enimaloc.catapult.simulation.SimulatedCalls;
import fr.enimaloc.catapult.simulation.SimulationGate;
import fr.enimaloc.catapult.site.SiteRole;
import fr.enimaloc.catapult.site.SiteRoleChangedEvent;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Keeps one Real-Time Activity socket open per member whose presence goes through it (bot on, account active and
 * real, Xbox linked, {@link XboxRealtimeGate} open), on the active site only. Each member's {@link XboxPresenceState}
 * outlives their sockets: a lost socket is reopened on the same state after a backoff, and the socket is renewed
 * before the member's XSTS token expires.
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty("xbox.enabled")
public class XboxRealtimePresence {

    static final Duration PING_INTERVAL = Duration.ofSeconds(60);
    static final Duration FIRST_BACKOFF = Duration.ofSeconds(30);
    static final Duration MAX_BACKOFF = Duration.ofMinutes(15);

    private final UserAccountRepository users;
    private final OAuthTokenRepository tokens;
    private final XboxUserTokenService tokenService;
    private final XboxRealtimeGate gate;
    private final SiteRole siteRole;
    private final ObjectProvider<SimulationGate> simulationGate;
    private final MeterRegistry meterRegistry;
    private final DebugMemberRegistry debugMembers;
    private final DebugExchangeRecorder debugRecorder;
    private final Clock clock;

    private final Map<UUID, Member> members = new ConcurrentHashMap<>();
    private final ScheduledExecutorService pings = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "xbox-rta-ping");
        thread.setDaemon(true);
        return thread;
    });
    private final HttpClient httpClient = HttpClient.newHttpClient();

    private volatile Set<String> excludedTitleIds = Set.of("1626579248");

    /** Builds a member's socket; tests swap in mocks. */
    interface ConnectionFactory {
        XboxRtaConnection create(XboxPresenceState state, Consumer<XboxRtaConnection.CloseCause> onClosed,
                                 XboxRtaConnection.FrameTap tap, boolean richPresence);
    }

    ConnectionFactory connectionFactory = (state, onClosed, tap, richPresence) -> new XboxRtaConnection(state,
        XboxRtaConnection.Opener.http(httpClient), pings, PING_INTERVAL, onClosed, tap, richPresence,
        excludedTitleIds);

    /** The getter's blacklist, also kept out of a {@code richpresence} event. */
    @org.springframework.beans.factory.annotation.Value("${xbox.title-id-blacklist:1626579248}")
    void setExcludedTitleIds(String raw) {
        excludedTitleIds = java.util.Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(id -> !id.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    }

    @Autowired
    public XboxRealtimePresence(UserAccountRepository users, OAuthTokenRepository tokens,
                                XboxUserTokenService tokenService, XboxRealtimeGate gate, SiteRole siteRole,
                                ObjectProvider<SimulationGate> simulationGate, MeterRegistry meterRegistry,
                                DebugMemberRegistry debugMembers, DebugExchangeRecorder debugRecorder) {
        this(users, tokens, tokenService, gate, siteRole, simulationGate, meterRegistry, debugMembers, debugRecorder,
            Clock.systemUTC());
    }

    XboxRealtimePresence(UserAccountRepository users, OAuthTokenRepository tokens,
                         XboxUserTokenService tokenService, XboxRealtimeGate gate, SiteRole siteRole,
                         ObjectProvider<SimulationGate> simulationGate, MeterRegistry meterRegistry,
                         DebugMemberRegistry debugMembers, DebugExchangeRecorder debugRecorder, Clock clock) {
        this.debugMembers = debugMembers;
        this.debugRecorder = debugRecorder;
        this.users = users;
        this.tokens = tokens;
        this.tokenService = tokenService;
        this.gate = gate;
        this.siteRole = siteRole;
        this.simulationGate = simulationGate;
        this.meterRegistry = meterRegistry;
        this.clock = clock;
        Gauge.builder("catapult.xbox.rta.connections", members,
                m -> m.values().stream().filter(Member::open).count())
            .description("Open Xbox realtime activity sockets")
            .register(meterRegistry);
    }

    /** Whether the Catapult friend account is set ({@code xbox.friend-account-id}), read by the getter's trace. */
    @org.springframework.beans.factory.annotation.Value("${xbox.friend-account-id:}")
    void setFriendAccountId(String id) {
        friendLinkConfigured = id != null && !id.isBlank();
    }

    /** Or a Minecraft service account as the friend account ({@code xbox.friend-minecraft-account-id}). */
    @org.springframework.beans.factory.annotation.Value("${xbox.friend-minecraft-account-id:}")
    void setFriendMinecraftAccountId(String id) {
        friendMinecraftConfigured = id != null && !id.isBlank();
    }

    private volatile boolean friendLinkConfigured;
    private volatile boolean friendMinecraftConfigured;

    public boolean friendAccountConfigured() {
        return friendLinkConfigured || friendMinecraftConfigured;
    }

    /** The titles never counted as a game (the getter's blacklist). */
    public Set<String> excludedTitleIds() {
        return excludedTitleIds;
    }

    /** The members of {@code variant} whose socket opened, with their xuid. */
    public Map<UUID, String> membersIn(XboxPresenceVariant variant) {
        Map<UUID, String> result = new java.util.HashMap<>();
        members.forEach((id, member) -> {
            if (member.variant == variant && member.xuid != null) {
                result.put(id, member.xuid);
            }
        });
        return Map.copyOf(result);
    }

    /** The member's variant as of the last reconcile; {@link XboxPresenceVariant#CONTROL} without a socket. */
    public XboxPresenceVariant variantFor(UUID userId) {
        Member member = members.get(userId);
        return member == null ? XboxPresenceVariant.CONTROL : member.variant;
    }

    /** The member's presence state while their presence goes through a socket, healthy or not. */
    public Optional<XboxPresenceState> stateFor(UUID userId) {
        return Optional.ofNullable(members.get(userId)).map(Member::state);
    }

    @Scheduled(fixedDelayString = "${xbox.rta.reconcile-interval-ms:60000}")
    public synchronized void reconcile() {
        if (!siteRole.isActive()) {
            closeAll();
            return;
        }
        Map<UUID, XboxPresenceVariant> variants = new java.util.HashMap<>();
        Map<UUID, UserAccount> target = users.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE).stream()
            .filter(user -> {
                if (!eligible(user)) {
                    return false;
                }
                XboxPresenceVariant variant = gate.variantOf(user);
                variants.put(user.getId(), variant);
                return variant != XboxPresenceVariant.CONTROL;
            })
            .collect(Collectors.toMap(UserAccount::getId, user -> user, (a, b) -> a));

        for (UUID userId : Set.copyOf(members.keySet())) {
            if (!target.containsKey(userId)) {
                Member gone = members.remove(userId);
                if (gone != null) {
                    gone.close();
                }
            }
        }

        Instant now = clock.instant();
        target.values().forEach(user -> {
            Member member = members.computeIfAbsent(user.getId(), id -> new Member());
            XboxPresenceVariant variant = variants.get(user.getId());
            if (member.variant != variant) {
                // A socket serves one variant: what it follows changes with it
                member.close();
                member.clearRetry();
                member.variant = variant;
            }
            keepOpen(user, member, now);
        });
    }

    @EventListener
    public void onSiteRoleChanged(SiteRoleChangedEvent event) {
        if (event.isActive()) {
            reconcile();
        } else {
            closeAll();
        }
    }

    public synchronized void closeAll() {
        members.values().forEach(Member::close);
        members.clear();
    }

    @PreDestroy
    void shutdown() {
        closeAll();
        pings.shutdownNow();
    }

    /**
     * A real member, or a fictitious account that borrows another's Xbox link (the simulation's comparison), whose
     * presence call is real and whose link holder has an Xbox token.
     */
    private boolean eligible(UserAccount user) {
        UserAccount holder = linkHolder.holderOf(user);
        boolean borrows = !holder.getId().equals(user.getId());
        return (borrows || !SimulationGate.isFictitious(user))
            && !SimulationGate.blocks(simulationGate, user.getId(), SimulatedCalls.XBOX_PRESENCE)
            && tokens.findByUserAndProvider(holder, OAuthToken.Provider.XBOX).isPresent();
    }

    /** Whose link serves a member: their own outside the simulation. */
    private XboxLinkHolder linkHolder = XboxLinkHolder.SELF;

    @Autowired(required = false)
    public void setLinkHolder(XboxLinkHolder linkHolder) {
        this.linkHolder = linkHolder;
    }

    private void keepOpen(UserAccount user, Member member, Instant now) {
        if (member.open()) {
            if (member.state.healthy()) {
                member.resetBackoff();
            }
            if (member.renewAt == null || now.isBefore(member.renewAt)) {
                return;
            }
            member.close();
            countReconnect("token_renewal");
        } else if (member.waitsUntil(now)) {
            return;
        }

        UserAccount holder = linkHolder.holderOf(user);
        Optional<XboxUserTokenService.XstsSession> session = tokenService.getToken(holder);
        if (session.isEmpty()) {
            member.scheduleRetry(now);
            return;
        }
        XboxRtaConnection[] self = new XboxRtaConnection[1];
        XboxRtaConnection connection = connectionFactory.create(member.state,
            cause -> onClosed(member, self[0], cause), debugTap(user.getId()),
            member.variant == XboxPresenceVariant.RICHPRESENCE);
        self[0] = connection;
        member.connection = connection;
        member.xuid = session.get().xuid();
        member.clearRetry();
        member.renewAt = tokenService.expiryOf(holder.getId())
            .map(expiry -> expiry.minus(XboxUserTokenService.RENEW_BEFORE_EXPIRY))
            .orElse(null);
        connection.start(session.get());
    }

    private void onClosed(Member member, XboxRtaConnection connection, XboxRtaConnection.CloseCause cause) {
        countReconnect(cause.name().toLowerCase(java.util.Locale.ROOT));
        // Called on a socket or ping thread: it must not wait for a reconcile (which may be refreshing tokens)
        if (member.connection == connection) {
            member.scheduleRetry(clock.instant());
        }
    }

    /**
     * Records a frame of the friend account's socket that concerns the member, in their debug log while they are in
     * debug mode: {@code rta.friend.subscribe} / {@code rta.friend.unsubscribe} sent, then the answers and events
     * named as on the member's own socket, under {@code rta.friend.}.
     */
    public void recordFriendFrame(UUID userId, boolean sent, String text) {
        String operation = sent
            ? (text.startsWith("[2,") ? "rta.friend.unsubscribe" : "rta.friend.subscribe")
            : "rta.friend." + operationOf(text).substring("rta.".length());
        recordFrame(userId, sent ? Direction.OUT : Direction.IN, operation, text);
    }

    /**
     * A socket for an experiment observation: it feeds {@code state}, a state of the observation's own, never the
     * member's (which {@link #stateFor} serves to the detection).
     */
    XboxRtaConnection observationConnection(XboxPresenceState state, Consumer<XboxRtaConnection.CloseCause> onClosed,
                                            XboxRtaConnection.FrameTap tap, boolean richPresence) {
        return connectionFactory.create(state, onClosed, tap, richPresence);
    }

    /**
     * Records a frame of an observation's socket in the member's debug log while they are in debug mode, under
     * {@code rta.observe.<variant>.}: {@code subscribe} sent, then the answers and events as on their own socket.
     */
    public void recordObservedFrame(UUID userId, String variantKey, boolean sent, String text) {
        String prefix = "rta.observe." + variantKey + ".";
        String operation = sent
            ? prefix + (text.startsWith("[2,") ? "unsubscribe" : "subscribe")
            : prefix + operationOf(text).substring("rta.".length());
        recordFrame(userId, sent ? Direction.OUT : Direction.IN, operation, text);
    }

    /** Records in the member's debug log that the friend account's socket ended, and why. */
    /** Records that an observation's socket ended, under {@code rta.observe.<variant>.closed}. */
    public void recordObservedClose(UUID userId, String variantKey, String cause) {
        recordFrame(userId, Direction.IN, "rta.observe." + variantKey + ".closed", cause);
    }

    public void recordFriendClose(UUID userId, XboxFriendConnection.CloseCause cause) {
        recordFrame(userId, Direction.IN, "rta.friend.closed", cause.name());
    }

    private void recordFrame(UUID userId, Direction direction, String operation, String text) {
        if (debugMembers.modeOf(userId).isEmpty()) {
            return;
        }
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        RawExchange raw = new RawExchange(clock.instant(), "WS", XboxRtaConnection.RTA_URI, null,
            direction == Direction.OUT ? body : null, null, null, direction == Direction.IN ? body : null, null, 0);
        debugRecorder.record(userId, direction, raw, operation, false, "xbox");
    }

    /** Records the member's frames in their debug log while they are in debug mode. */
    private XboxRtaConnection.FrameTap debugTap(UUID userId) {
        return new XboxRtaConnection.FrameTap() {
            @Override
            public void sent(String text) {
                record(Direction.OUT, () -> "rta.subscribe", text);
            }

            @Override
            public void received(String text) {
                record(Direction.IN, () -> operationOf(text), text);
            }

            private void record(Direction direction, java.util.function.Supplier<String> operationOf, String text) {
                if (debugMembers.modeOf(userId).isEmpty()) {
                    return;
                }
                recordFrame(userId, direction, operationOf.get(), text);
            }
        };
    }

    /**
     * Names a frame received for the debug log: {@code rta.ack} (the subscription confirmed), {@code rta.ack.refused},
     * {@code rta.event} (a presence change), {@code rta.resync}, or {@code rta.frame} for any other.
     */
    static String operationOf(String text) {
        return switch (RtaFrames.parse(text)) {
            case RtaFrames.SubscribeAck ack -> ack.status() == 0 ? "rta.ack" : "rta.ack.refused";
            case RtaFrames.Event event -> "rta.event";
            case RtaFrames.Resync resync -> "rta.resync";
            case RtaFrames.Other other -> "rta.frame";
        };
    }

    private void countReconnect(String cause) {
        meterRegistry.counter("catapult.xbox.rta.reconnects", "cause", cause).increment();
    }

    private static final class Member {
        private final XboxPresenceState state = new XboxPresenceState();
        /** Only touched by reconcile, which holds the manager's lock; read by the getter. */
        private volatile XboxPresenceVariant variant;
        /** The member's xuid, known once a socket opened for them. */
        private volatile String xuid;
        private volatile XboxRtaConnection connection;
        /** Only touched by reconcile, which holds the manager's lock. */
        private Instant renewAt;
        /** Retry fields: also written from socket threads, so guarded by the member itself. */
        private Instant retryAt;
        private Duration backoff = FIRST_BACKOFF;

        XboxPresenceState state() {
            return state;
        }

        boolean open() {
            XboxRtaConnection current = connection;
            return current != null && !current.closed();
        }

        synchronized boolean waitsUntil(Instant now) {
            return retryAt != null && now.isBefore(retryAt);
        }

        synchronized void clearRetry() {
            retryAt = null;
        }

        synchronized void resetBackoff() {
            backoff = FIRST_BACKOFF;
        }

        synchronized void scheduleRetry(Instant now) {
            retryAt = now.plus(backoff);
            Duration doubled = backoff.multipliedBy(2);
            backoff = doubled.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : doubled;
        }

        void close() {
            XboxRtaConnection current = connection;
            connection = null;
            if (current != null) {
                current.close();
            }
            state.markUnhealthy();
        }
    }
}
