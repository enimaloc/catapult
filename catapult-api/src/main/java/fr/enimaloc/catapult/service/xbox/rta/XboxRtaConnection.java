package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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

    public XboxRtaConnection(XboxPresenceState state, Opener opener, ScheduledExecutorService scheduler,
                             Duration pingInterval, Consumer<CloseCause> onClosed) {
        this(state, opener, scheduler, pingInterval, onClosed, FrameTap.NONE);
    }

    public XboxRtaConnection(XboxPresenceState state, Opener opener, ScheduledExecutorService scheduler,
                             Duration pingInterval, Consumer<CloseCause> onClosed, FrameTap tap) {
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
            String subscription = RtaFrames.subscribe(SUBSCRIPTION_SEQUENCE, RtaFrames.presenceResource(session.xuid()));
            tapSafely(() -> tap.sent(subscription));
            ws.sendText(subscription, true)
                .whenComplete((sent, sendError) -> {
                    if (sendError != null) {
                        end(CloseCause.ERROR);
                    }
                });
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
            case RtaFrames.Event event -> state.markDirty();
            case RtaFrames.Resync resync -> state.markDirty();
            default -> log.debug("Ignoring RTA frame: {}", text.length() > 200 ? text.substring(0, 200) : text);
        }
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
