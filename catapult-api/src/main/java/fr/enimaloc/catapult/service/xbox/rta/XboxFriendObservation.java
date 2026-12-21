package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.http.HttpClient;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The friend account's socket for experiment observations: it follows the {@code richpresence} of the members whose
 * variant {@link XboxPresenceVariant#FRIEND} is observed, into each observation's own state. Separate from
 * {@link XboxFriendPresence}'s socket, which feeds the members' real states: an observation never writes there. Opened
 * with the first member followed, closed with the last; a lost socket is opened again at the next reconcile.
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty("xbox.enabled")
public class XboxFriendObservation {

    private record Followed(String xuid, XboxPresenceState state) {}

    /** Builds the socket; tests swap in mocks. */
    interface ConnectionFactory {
        XboxFriendConnection create(Consumer<XboxFriendConnection.CloseCause> onClosed,
                                    XboxFriendConnection.MemberTap tap,
                                    Function<UUID, Optional<XboxPresenceState>> states);
    }

    private final XboxFriendPresence friends;
    private final XboxRealtimePresence realtime;
    private final Map<UUID, Followed> followed = new ConcurrentHashMap<>();
    private final ScheduledExecutorService pings = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "xbox-rta-friend-observation-ping");
        thread.setDaemon(true);
        return thread;
    });
    private final HttpClient httpClient = HttpClient.newHttpClient();

    ConnectionFactory connectionFactory;

    private XboxFriendConnection connection;
    private Instant renewAt;

    public XboxFriendObservation(XboxFriendPresence friends, XboxRealtimePresence realtime) {
        this.friends = friends;
        this.realtime = realtime;
        this.connectionFactory = (onClosed, tap, states) -> new XboxFriendConnection(
            XboxRtaConnection.Opener.http(httpClient), pings, XboxRealtimePresence.PING_INTERVAL, onClosed, tap, states,
            realtime.excludedTitleIds());
    }

    /** Follows the member's richpresence into {@code state}; without a friend session the state stays unhealthy. */
    public synchronized void follow(UUID userId, String xuid, XboxPresenceState state) {
        followed.put(userId, new Followed(xuid, state));
        if (ensureOpen()) {
            connection.follow(userId, xuid);
        }
    }

    public synchronized void unfollow(UUID userId) {
        if (followed.remove(userId) == null) return;
        if (connection != null) {
            connection.unfollow(userId);
        }
        if (followed.isEmpty()) {
            close();
        }
    }

    @Scheduled(fixedDelayString = "${xbox.rta.reconcile-interval-ms:60000}")
    public synchronized void reconcile() {
        if (followed.isEmpty()) {
            close();
            return;
        }
        if (connection != null && !connection.closed() && renewAt != null && !Instant.now().isBefore(renewAt)) {
            close();
        }
        boolean reopened = connection == null || connection.closed();
        if (ensureOpen() && reopened) {
            followed.forEach((userId, f) -> connection.follow(userId, f.xuid()));
        }
    }

    /** True when a socket is open (or opening); opens one with the friend account's session if needed. */
    private boolean ensureOpen() {
        if (connection != null && !connection.closed()) return true;
        Optional<XboxFriendPresence.FriendSession> session = friends.friendSession();
        if (session.isEmpty()) {
            log.debug("No friend session: the observed friend variants read nothing from the friend account");
            return false;
        }
        XboxFriendConnection[] self = new XboxFriendConnection[1];
        connection = connectionFactory.create(cause -> onClosed(self[0], cause), tap(), this::stateOf);
        self[0] = connection;
        renewAt = session.get().expiry().map(at -> at.minus(XboxUserTokenService.RENEW_BEFORE_EXPIRY)).orElse(null);
        connection.start(session.get().session());
        return true;
    }

    private synchronized void onClosed(XboxFriendConnection closed, XboxFriendConnection.CloseCause cause) {
        log.debug("Friend observation socket ended: {}", cause);
        if (connection == closed) {
            followed.values().forEach(f -> f.state().markUnhealthy());
        }
    }

    private Optional<XboxPresenceState> stateOf(UUID userId) {
        return Optional.ofNullable(followed.get(userId)).map(Followed::state);
    }

    private XboxFriendConnection.MemberTap tap() {
        return new XboxFriendConnection.MemberTap() {
            @Override
            public void frame(Set<UUID> members, boolean sent, String text) {
                members.forEach(userId -> realtime.recordObservedFrame(userId, "friend", sent, text));
            }

            @Override
            public void closed(Set<UUID> members, XboxFriendConnection.CloseCause cause) {
                members.forEach(userId -> realtime.recordObservedClose(userId, "friend", cause.name()));
            }
        };
    }

    private void close() {
        if (connection != null) {
            connection.close();
            connection = null;
        }
        renewAt = null;
    }

    @PreDestroy
    synchronized void shutdown() {
        close();
        pings.shutdownNow();
    }
}
