package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.minecraft.MinecraftTokenService;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import fr.enimaloc.catapult.site.SiteRole;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;

/**
 * Keeps the Catapult friend account's socket ({@link XboxFriendConnection}) following the {@code richpresence} of
 * every member in variant {@link XboxPresenceVariant#FRIEND}, on the active site only. Without a friend account
 * ({@code xbox.friend-account-id}, the id of the Catapult account holding that Xbox link) nothing is opened and those
 * members are served by their own {@code /devices} socket, as in {@link XboxPresenceVariant#DEVICES}.
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty("xbox.enabled")
public class XboxFriendPresence {

    private final XboxRealtimePresence realtime;
    private final UserAccountRepository users;
    private final XboxUserTokenService tokenService;
    private final SiteRole siteRole;
    private final Optional<UUID> friendAccountId;

    private final ScheduledExecutorService pings = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "xbox-rta-friend-ping");
        thread.setDaemon(true);
        return thread;
    });
    private final HttpClient httpClient = HttpClient.newHttpClient();

    private XboxFriendConnection connection;
    private Instant renewAt;
    private Instant retryAt;
    private Duration backoff = XboxRealtimePresence.FIRST_BACKOFF;

    /** Builds the friend socket; tests swap in mocks. */
    interface ConnectionFactory {
        XboxFriendConnection create(Consumer<XboxFriendConnection.CloseCause> onClosed, XboxFriendConnection.MemberTap tap);
    }

    ConnectionFactory connectionFactory = (onClosed, tap) -> new XboxFriendConnection(
        XboxRtaConnection.Opener.http(httpClient), pings, XboxRealtimePresence.PING_INTERVAL, onClosed, tap,
        this::stateOf, excludedTitleIds());

    @Autowired
    public XboxFriendPresence(XboxRealtimePresence realtime, UserAccountRepository users,
                              XboxUserTokenService tokenService, SiteRole siteRole,
                              @Value("${xbox.friend-account-id:}") String friendAccountId) {
        this.realtime = realtime;
        this.users = users;
        this.tokenService = tokenService;
        this.siteRole = siteRole;
        this.friendAccountId = parse(friendAccountId);
    }

    private static Optional<UUID> parse(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(id.trim()));
        } catch (IllegalArgumentException e) {
            log.warn("A friend account id is not an id: the friend variant stays on /devices");
            return Optional.empty();
        }
    }

    /** A Minecraft service account to use as the friend account instead ({@code xbox.friend-minecraft-account-id}). */
    private Optional<UUID> friendMinecraftAccountId = Optional.empty();
    private MinecraftTokenService minecraftTokens;

    @Value("${xbox.friend-minecraft-account-id:}")
    void setFriendMinecraftAccountId(String id) {
        friendMinecraftAccountId = parse(id);
    }

    /** Absent when Minecraft is off: a Minecraft friend account then opens nothing. */
    @Autowired(required = false)
    void setMinecraftTokens(MinecraftTokenService minecraftTokens) {
        this.minecraftTokens = minecraftTokens;
    }

    /** Whether a friend account is set: without it, the friend variant works as the devices one. */
    public boolean configured() {
        return friendAccountId.isPresent() || friendMinecraftAccountId.isPresent();
    }

    @Scheduled(fixedDelayString = "${xbox.rta.reconcile-interval-ms:60000}")
    public synchronized void reconcile() {
        Map<UUID, String> members = realtime.membersIn(XboxPresenceVariant.FRIEND);
        if (!configured() || !siteRole.isActive() || members.isEmpty()) {
            close();
            return;
        }
        Instant now = Instant.now();
        if (connection != null && !connection.closed() && renewAt != null && !now.isBefore(renewAt)) {
            close();
        }
        if (connection == null || connection.closed()) {
            if (retryAt != null && now.isBefore(retryAt)) {
                return;
            }
            if (!open(now)) {
                return;
            }
        }
        for (UUID followed : connection.followed()) {
            if (!members.containsKey(followed)) {
                connection.unfollow(followed);
            }
        }
        members.forEach(connection::follow);
    }

    /** Writes the socket's frames in the debug log of each member they concern (the realtime presence checks the mode). */
    private XboxFriendConnection.MemberTap debugTap() {
        return new XboxFriendConnection.MemberTap() {
            @Override
            public void frame(Set<UUID> members, boolean sent, String text) {
                members.forEach(userId -> realtime.recordFriendFrame(userId, sent, text));
            }

            @Override
            public void closed(Set<UUID> members, XboxFriendConnection.CloseCause cause) {
                members.forEach(userId -> realtime.recordFriendClose(userId, cause));
            }
        };
    }

    /** The friend account's Xbox session, and when it expires (unknown: empty). */
    record FriendSession(XboxUserTokenService.XstsSession session, Optional<Instant> expiry) {}

    /** The friend account's session; empty without a friend account or a usable token. */
    Optional<FriendSession> friendSession() {
        if (friendMinecraftAccountId.isPresent()) {
            Optional<MinecraftTokenService.XboxLiveSession> live = minecraftTokens == null ? Optional.empty()
                : minecraftTokens.xboxLiveSession(friendMinecraftAccountId.get());
            return live.map(l -> new FriendSession(l.session(), Optional.ofNullable(l.notAfter())));
        }
        if (friendAccountId.isEmpty()) {
            return Optional.empty();
        }
        Optional<UserAccount> friend = users.findById(friendAccountId.get());
        return friend.flatMap(tokenService::getToken)
            .map(session -> new FriendSession(session, friend.flatMap(account -> tokenService.expiryOf(account.getId()))));
    }

    private boolean open(Instant now) {
        Optional<FriendSession> friend = friendSession();
        Optional<XboxUserTokenService.XstsSession> session = friend.map(FriendSession::session);
        Optional<Instant> expiry = friend.flatMap(FriendSession::expiry);
        if (session.isEmpty()) {
            log.warn("The Catapult friend account has no usable Xbox session: the friend variant stays on /devices");
            scheduleRetry(now);
            return false;
        }
        XboxFriendConnection[] self = new XboxFriendConnection[1];
        connection = connectionFactory.create(cause -> onClosed(self[0], cause), debugTap());
        self[0] = connection;
        renewAt = expiry.map(at -> at.minus(XboxUserTokenService.RENEW_BEFORE_EXPIRY)).orElse(null);
        connection.start(session.get());
        return true;
    }

    private synchronized void onClosed(XboxFriendConnection closed, XboxFriendConnection.CloseCause cause) {
        log.debug("Friend RTA socket ended: {}", cause);
        if (connection == closed) {
            scheduleRetry(Instant.now());
        }
    }

    private void scheduleRetry(Instant now) {
        retryAt = now.plus(backoff);
        Duration doubled = backoff.multipliedBy(2);
        backoff = doubled.compareTo(XboxRealtimePresence.MAX_BACKOFF) > 0 ? XboxRealtimePresence.MAX_BACKOFF : doubled;
    }

    private Optional<XboxPresenceState> stateOf(UUID userId) {
        return realtime.stateFor(userId);
    }

    private Set<String> excludedTitleIds() {
        return realtime.excludedTitleIds();
    }

    private synchronized void close() {
        if (connection != null) {
            connection.close();
            connection = null;
        }
        retryAt = null;
        backoff = XboxRealtimePresence.FIRST_BACKOFF;
    }

    @PreDestroy
    void shutdown() {
        close();
        pings.shutdownNow();
    }
}
