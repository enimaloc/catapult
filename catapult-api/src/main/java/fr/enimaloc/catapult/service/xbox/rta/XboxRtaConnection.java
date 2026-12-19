package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxPresenceDetails;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * One Real-Time Activity socket for one member, subscribed to their presence. Single-use: once closed, build a new
 * one. It only feeds {@link XboxPresenceState}: the subscription's confirmation makes the state healthy, every change
 * or resync marks it dirty, and any loss makes it unhealthy. RTA sends no keepalive of its own, so the connection
 * pings every {@code pingInterval} and gives up when a whole interval passes without any answer.
 * <p>
 * {@code onClosed} is called once when the socket ends by itself (never after {@link #close()}).
 */
@Slf4j
public class XboxRtaConnection {

    static final URI RTA_URI = URI.create("wss://rta.xboxlive.com/connect");
    static final String SUBPROTOCOL = "rta.xboxlive.com.V2";
    private static final int SUBSCRIPTION_SEQUENCE = 1;

    public enum CloseCause { REMOTE_CLOSE, ERROR, IDLE, ACK_ERROR, ACK_TIMEOUT }

    /** Sees each text frame sent and received (never the {@code Authorization} header), for the debug log. */
    public interface FrameTap {
        FrameTap NONE = new FrameTap() {
            @Override
            public void sent(String text) {
            }

            @Override
            public void received(String text) {
            }
        };

        void sent(String text);

        void received(String text);
    }

    /** Opens a socket on {@code uri} with the {@code Authorization} header. */
    @FunctionalInterface
    public interface Opener {
        CompletableFuture<WebSocket> open(URI uri, String authorization, WebSocket.Listener listener);

        static Opener http(HttpClient client) {
            return (uri, authorization, listener) -> client.newWebSocketBuilder()
                .subprotocols(SUBPROTOCOL)
                .header("Authorization", authorization)
                .buildAsync(uri, listener);
        }
    }

    private final XboxPresenceState state;
    private final Opener opener;
    private final ScheduledExecutorService scheduler;
    private final Duration pingInterval;
    private final Consumer<CloseCause> onClosed;
    private final FrameTap tap;
    /** Whether the socket also follows the member's {@code /richpresence} (variant {@link XboxPresenceVariant#RICHPRESENCE}). */
    private final boolean richPresence;
    /** Titles never counted as a game in a {@code richpresence} event (the getter's blacklist). */
    private final Set<String> excludedTitleIds;

    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean answeredSinceLastPing = new AtomicBoolean(true);
    private volatile boolean subscribed;
    private volatile WebSocket socket;
    private volatile ScheduledFuture<?> pingTask;
    /** Monotonic time in nanoseconds (tests swap in their own). */
    java.util.function.LongSupplier nanoClock = System::nanoTime;
    /** When the last ping went out, or {@link Long#MIN_VALUE} before the first. */
    private volatile long lastPingAt = Long.MIN_VALUE;
    private final AtomicInteger sequences = new AtomicInteger(SUBSCRIPTION_SEQUENCE);
    private volatile String xuid;
    /** The sequence of the last {@code richpresence} subscription asked, -1 before any. */
    private volatile int richSequence = -1;
    /** The {@code richpresence} subscription's id once confirmed, -1 until then. */
    private volatile long richSubscriptionId = -1;
    /** Whether Xbox had no data for {@code richpresence} yet: asked again on the next {@code /devices} event. */
    private volatile boolean richRetry;

    public XboxRtaConnection(XboxPresenceState state, Opener opener, ScheduledExecutorService scheduler,
                             Duration pingInterval, Consumer<CloseCause> onClosed) {
        this(state, opener, scheduler, pingInterval, onClosed, FrameTap.NONE);
    }

    public XboxRtaConnection(XboxPresenceState state, Opener opener, ScheduledExecutorService scheduler,
                             Duration pingInterval, Consumer<CloseCause> onClosed, FrameTap tap) {
        this(state, opener, scheduler, pingInterval, onClosed, tap, false, Set.of());
    }

    public XboxRtaConnection(XboxPresenceState state, Opener opener, ScheduledExecutorService scheduler,
                             Duration pingInterval, Consumer<CloseCause> onClosed, FrameTap tap,
                             boolean richPresence, Set<String> excludedTitleIds) {
        this.richPresence = richPresence;
        this.excludedTitleIds = Set.copyOf(excludedTitleIds);
        this.tap = tap;
        this.state = state;
        this.opener = opener;
        this.scheduler = scheduler;
        this.pingInterval = pingInterval;
        this.onClosed = onClosed;
    }

    /** Opens the socket and subscribes; a failure is reported through {@code onClosed}, never thrown. */
    public void start(XboxUserTokenService.XstsSession session) {
        if (!started.compareAndSet(false, true)) {
            throw new IllegalStateException("An RTA connection is single-use");
        }
        String authorization = "XBL3.0 x=" + session.userHash() + ";" + session.token();
        CompletableFuture<WebSocket> opening;
        try {
            opening = opener.open(RTA_URI, authorization, new Reader());
        } catch (RuntimeException e) {
            opening = CompletableFuture.failedFuture(e);
        }
        opening.whenComplete((ws, error) -> {
            if (error != null) {
                log.debug("RTA socket could not open: {}", error.getClass().getSimpleName());
                end(CloseCause.ERROR);
                return;
            }
            socket = ws;
            if (closed.get()) {
                ws.abort();
                return;
            }
            xuid = session.xuid();
            send(RtaFrames.subscribe(SUBSCRIPTION_SEQUENCE, RtaFrames.presenceResource(session.xuid())));
            if (richPresence) {
                subscribeRichPresence();
            }
            long millis = pingInterval.toMillis();
            pingTask = scheduler.scheduleAtFixedRate(this::pingTick, millis, millis, TimeUnit.MILLISECONDS);
            if (closed.get()) {
                pingTask.cancel(false);
            }
        });
    }

    public void close() {
        if (closed.compareAndSet(false, true)) {
            shutdown();
        }
    }

    public boolean closed() {
        return closed.get();
    }

    private void pingTick() {
        if (closed.get()) {
            return;
        }
        if (!subscribed) {
            end(CloseCause.ACK_TIMEOUT);
            return;
        }
        long now = nanoClock.getAsLong();
        if (lastPingAt != Long.MIN_VALUE && now - lastPingAt < pingInterval.toNanos() / 2) {
            // A catch-up run after the ping thread was held up: the last ping had no time to be answered
            return;
        }
        if (!answeredSinceLastPing.getAndSet(false)) {
            end(CloseCause.IDLE);
            return;
        }
        lastPingAt = now;
        WebSocket ws = socket;
        if (ws != null) {
            ws.sendPing(ByteBuffer.allocate(0));
        }
    }

    private void send(String frame) {
        WebSocket ws = socket;
        if (ws == null) {
            return;
        }
        tapSafely(() -> tap.sent(frame));
        ws.sendText(frame, true)
            .whenComplete((sent, sendError) -> {
                if (sendError != null) {
                    end(CloseCause.ERROR);
                }
            });
    }

    private void subscribeRichPresence() {
        int sequence = sequences.incrementAndGet();
        richSequence = sequence;
        send(RtaFrames.subscribe(sequence, RtaFrames.richPresenceResource(xuid)));
    }

    private void handle(String text) {
        switch (RtaFrames.parse(text)) {
            case RtaFrames.SubscribeAck ack when ack.sequence() == SUBSCRIPTION_SEQUENCE -> {
                if (ack.status() == 0) {
                    subscribed = true;
                    state.markHealthy();
                    state.markDirty();
                } else {
                    log.warn("RTA refused the presence subscription (status {})", ack.status());
                    end(CloseCause.ACK_ERROR);
                }
            }
            case RtaFrames.SubscribeAck ack when ack.sequence() == richSequence -> onRichPresenceAck(ack);
            case RtaFrames.Event event when richSubscriptionId >= 0 && event.subscriptionId() == richSubscriptionId ->
                storeRichPresence(event.data());
            case RtaFrames.Event event -> onDevicesEvent();
            case RtaFrames.Resync resync -> state.markDirty();
            default -> log.debug("Ignoring RTA frame: {}", text.length() > 200 ? text.substring(0, 200) : text);
        }
    }

    /** A refused {@code richpresence} never ends the socket: {@code /devices} keeps working without it. */
    private void onRichPresenceAck(RtaFrames.SubscribeAck ack) {
        if (ack.status() == 0) {
            richRetry = false;
            richSubscriptionId = ack.subscriptionId();
            storeRichPresence(ack.data());
        } else if (ack.status() == RtaFrames.NO_RESOURCE_DATA) {
            // Xbox holds no rich presence yet (nothing running): asked again once a device signals a change
            richRetry = true;
        } else {
            log.warn("RTA refused the richpresence subscription (status {}): devices only", ack.status());
            richRetry = false;
        }
    }

    /**
     * A device went on or off. While {@code richpresence} is followed, its own events carry the change, so this one
     * reads nothing again; otherwise the presence is read again and a pending {@code richpresence} is asked again.
     */
    private void onDevicesEvent() {
        if (richSubscriptionId >= 0) {
            return;
        }
        state.markDirty();
        if (richRetry) {
            richRetry = false;
            subscribeRichPresence();
        }
    }

    /** Stores the titles a {@code richpresence} payload carries; one this cannot read only marks a change. */
    private void storeRichPresence(JsonNode data) {
        if (data == null || !data.isObject() || !(data.has("presenceDetails") || data.has("presenceState"))) {
            state.markDirty();
            return;
        }
        state.storeRealtime(XboxPresenceDetails.activeTitles(data.get("presenceDetails"), excludedTitleIds),
            "rta-richpresence");
    }

    /** The debug log never holds up nor breaks the socket. */
    private static void tapSafely(Runnable call) {
        try {
            call.run();
        } catch (RuntimeException e) {
            log.debug("RTA frame tap failed: {}", e.toString());
        }
    }

    /** The socket ended by itself: reported once, unless {@link #close()} came first. */
    private void end(CloseCause cause) {
        if (closed.compareAndSet(false, true)) {
            shutdown();
            onClosed.accept(cause);
        }
    }

    private void shutdown() {
        subscribed = false;
        state.markUnhealthy();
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
                    tapSafely(() -> tap.received(text));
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
        public CompletionStage<?> onPing(WebSocket webSocket, ByteBuffer message) {
            answeredSinceLastPing.set(true);
            return WebSocket.Listener.super.onPing(webSocket, message);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            end(CloseCause.REMOTE_CLOSE);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            log.debug("RTA socket failed: {}", error.getClass().getSimpleName());
            end(CloseCause.ERROR);
        }
    }
}
