package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;

import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The Catapult friend account's Real-Time Activity socket (variant {@link XboxPresenceVariant#FRIEND}): one socket,
 * opened with the friend account's token, follows the {@code richpresence} of every member who added it as a friend
 * and stores each event in that member's own {@link XboxPresenceState}. A subscription Xbox refuses (not a friend, or
 * the member's privacy) leaves that member on their own {@code /devices} socket. Single-use, like
 * {@link XboxRtaConnection}; {@code onClosed} is called once when it ends by itself.
 */
@Slf4j
public class XboxFriendConnection {

    public enum CloseCause { REMOTE_CLOSE, ERROR, IDLE }

    /**
     * Hears the socket's frames with the followed members each one concerns: a subscription, its answer and its
     * events concern one member; any other frame, and the socket's end, concern every member followed then.
     */
    public interface MemberTap {
        MemberTap NONE = new MemberTap() {
            @Override
            public void frame(Set<UUID> members, boolean sent, String text) {
            }

            @Override
            public void closed(Set<UUID> members, CloseCause cause) {
            }
        };

        void frame(Set<UUID> members, boolean sent, String text);

        void closed(Set<UUID> members, CloseCause cause);
    }

    private final XboxRtaConnection.Opener opener;
    private final ScheduledExecutorService scheduler;
    private final Duration pingInterval;
    private final Consumer<CloseCause> onClosed;
    private final MemberTap tap;
    private final Function<UUID, Optional<XboxPresenceState>> states;
    private final Set<String> excludedTitleIds;

    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean answeredSinceLastPing = new AtomicBoolean(true);
    private final AtomicInteger sequences = new AtomicInteger();
    /** Followed members and their xuid. */
    private final Map<UUID, String> followed = new ConcurrentHashMap<>();
    /** Subscription asked, by sequence, until Xbox answers it. */
    private final Map<Integer, UUID> pending = new ConcurrentHashMap<>();
    /** Confirmed subscription id of each followed member. */
    private final Map<UUID, Long> subscriptions = new ConcurrentHashMap<>();
    private volatile WebSocket socket;
    private volatile ScheduledFuture<?> pingTask;

    public XboxFriendConnection(XboxRtaConnection.Opener opener, ScheduledExecutorService scheduler,
                                Duration pingInterval, Consumer<CloseCause> onClosed, MemberTap tap,
                                Function<UUID, Optional<XboxPresenceState>> states, Set<String> excludedTitleIds) {
        this.opener = opener;
        this.scheduler = scheduler;
        this.pingInterval = pingInterval;
        this.onClosed = onClosed;
        this.tap = tap;
        this.states = states;
        this.excludedTitleIds = Set.copyOf(excludedTitleIds);
    }

    /** Opens the socket with the friend account's session; a failure is reported through {@code onClosed}. */
    public void start(XboxUserTokenService.XstsSession friendSession) {
        if (!started.compareAndSet(false, true)) {
            throw new IllegalStateException("An RTA connection is single-use");
        }
        String authorization = "XBL3.0 x=" + friendSession.userHash() + ";" + friendSession.token();
        CompletableFuture<WebSocket> opening;
        try {
            opening = opener.open(XboxRtaConnection.RTA_URI, authorization, new Reader());
        } catch (RuntimeException e) {
            opening = CompletableFuture.failedFuture(e);
        }
        opening.whenComplete((ws, error) -> {
            if (error != null) {
                end(CloseCause.ERROR);
                return;
            }
            socket = ws;
            if (closed.get()) {
                ws.abort();
                return;
            }
            // Members followed before the socket opened
            followed.forEach(this::subscribe);
            long millis = pingInterval.toMillis();
            pingTask = scheduler.scheduleAtFixedRate(this::pingTick, millis, millis, TimeUnit.MILLISECONDS);
        });
    }

    /** Follows the member's {@code richpresence}; a member already followed is left as is. */
    public void follow(UUID userId, String xuid) {
        if (followed.putIfAbsent(userId, xuid) == null && socket != null) {
            subscribe(userId, xuid);
        }
    }

    /** Stops following the member: their events are no longer stored. */
    public void unfollow(UUID userId) {
        followed.remove(userId);
        pending.values().removeIf(userId::equals);
        Long subscriptionId = subscriptions.remove(userId);
        if (subscriptionId != null) {
            send(userId, "[2," + sequences.incrementAndGet() + "," + subscriptionId + "]");
        }
    }

    public Set<UUID> followed() {
        return Set.copyOf(followed.keySet());
    }

    public void close() {
        if (closed.compareAndSet(false, true)) {
            shutdown();
        }
    }

    public boolean closed() {
        return closed.get();
    }

    private void subscribe(UUID userId, String xuid) {
        int sequence = sequences.incrementAndGet();
        pending.put(sequence, userId);
        send(userId, RtaFrames.subscribe(sequence, RtaFrames.richPresenceResource(xuid)));
    }

    private void send(UUID userId, String frame) {
        WebSocket ws = socket;
        if (ws == null || closed.get()) {
            return;
        }
        try {
            tap.frame(Set.of(userId), true, frame);
        } catch (RuntimeException e) {
            log.debug("RTA frame tap failed: {}", e.toString());
        }
        ws.sendText(frame, true).whenComplete((sent, error) -> {
            if (error != null) {
                end(CloseCause.ERROR);
            }
        });
    }

    private void handle(String text) {
        switch (RtaFrames.parse(text)) {
            case RtaFrames.SubscribeAck ack -> {
                UUID userId = pending.remove(ack.sequence());
                if (userId == null || !followed.containsKey(userId)) {
                    return;
                }
                if (ack.status() == 0) {
                    subscriptions.put(userId, ack.subscriptionId());
                    store(userId, ack.data());
                } else if (ack.status() == RtaFrames.NO_RESOURCE_DATA) {
                    // Nothing running yet: released, so the next reconcile (every minute) asks again
                    followed.remove(userId);
                } else {
                    // Not a friend, or hidden by the member's privacy: their own /devices socket still serves them
                    log.debug("RTA refused a friend's richpresence (status {})", ack.status());
                }
            }
            case RtaFrames.Event event -> subscriptions.entrySet().stream()
                .filter(entry -> entry.getValue() == event.subscriptionId())
                .map(Map.Entry::getKey)
                .findFirst()
                .ifPresent(userId -> store(userId, event.data()));
            default -> log.debug("Ignoring friend RTA frame: {}", text.length() > 200 ? text.substring(0, 200) : text);
        }
    }

    /** The followed members a received frame concerns, read before {@link #handle} settles the subscription. */
    private Set<UUID> concerned(String text) {
        UUID one = switch (RtaFrames.parse(text)) {
            case RtaFrames.SubscribeAck ack -> pending.get(ack.sequence());
            case RtaFrames.Event event -> subscriptions.entrySet().stream()
                .filter(entry -> entry.getValue() == event.subscriptionId())
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(null);
            default -> null;
        };
        return one != null ? Set.of(one) : followed();
    }

    private void store(UUID userId, JsonNode data) {
        states.apply(userId).ifPresent(state -> RichPresencePayload.store(state, data, excludedTitleIds, "rta-friend"));
    }

    private void pingTick() {
        if (closed.get()) {
            return;
        }
        if (!answeredSinceLastPing.getAndSet(false)) {
            end(CloseCause.IDLE);
            return;
        }
        WebSocket ws = socket;
        if (ws != null) {
            ws.sendPing(ByteBuffer.allocate(0));
        }
    }

    private void end(CloseCause cause) {
        if (closed.compareAndSet(false, true)) {
            shutdown();
            try {
                tap.closed(followed(), cause);
            } catch (RuntimeException e) {
                log.debug("RTA frame tap failed: {}", e.toString());
            }
            onClosed.accept(cause);
        }
    }

    private void shutdown() {
        ScheduledFuture<?> task = pingTask;
        if (task != null) {
            task.cancel(false);
        }
        WebSocket ws = socket;
        if (ws != null) {
            ws.abort();
        }
    }

    private final class Reader implements WebSocket.Listener {
        private final StringBuilder buffer = new StringBuilder();

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            answeredSinceLastPing.set(true);
            buffer.append(data);
            if (last) {
                String text = buffer.toString();
                buffer.setLength(0);
                if (!closed.get()) {
                    try {
                        tap.frame(concerned(text), false, text);
                    } catch (RuntimeException e) {
                        log.debug("RTA frame tap failed: {}", e.toString());
                    }
                    handle(text);
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPong(WebSocket webSocket, ByteBuffer message) {
            answeredSinceLastPing.set(true);
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            end(CloseCause.REMOTE_CLOSE);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            end(CloseCause.ERROR);
        }
    }
}
