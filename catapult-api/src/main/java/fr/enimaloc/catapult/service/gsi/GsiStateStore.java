package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.service.account.ApiTokensChangedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

/**
 * The last state each game sent for each member, as the API shows it: without its {@code auth} block, kept even off
 * live, and forgotten {@code catapult.gsi.state-ttl-seconds} after its last payload. In memory, per instance: a
 * single instance is active at a time (split-brain guard), and a restart only waits for the next payload.
 *
 * <p>Each state kept is also pushed to the member's open streams of its game (at most
 * {@code catapult.gsi.streams-per-game}, the oldest closed beyond): off the ingest thread, one writer per stream,
 * so that a slow or gone client never holds the ingest; a stream that falls behind skips to the newest state.
 */
@Slf4j
@Component
public class GsiStateStore implements DisposableBean {

    /** The SSE event name of a state. */
    public static final String STATE_EVENT = "state";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Key(UUID userId, GsiGame game) {
    }

    private final Duration ttl;
    private final Clock clock;
    private final Map<Key, GsiState> states = new ConcurrentHashMap<>();
    private final Map<Key, Instant> accepted = new ConcurrentHashMap<>();
    private final List<BiConsumer<UUID, GsiState>> listeners = new CopyOnWriteArrayList<>();
    private final Map<Key, List<Stream>> streams = new ConcurrentHashMap<>();
    private final int streamsPerGame;
    private final Duration streamTimeout;
    private final Executor executor;

    @Autowired
    public GsiStateStore(GsiProperties properties) {
        this(properties, Clock.systemUTC());
    }

    GsiStateStore(GsiProperties properties, Clock clock) {
        this(properties, clock, Executors.newVirtualThreadPerTaskExecutor());
    }

    GsiStateStore(GsiProperties properties, Clock clock, Executor executor) {
        this.ttl = Duration.ofSeconds(properties.getStateTtlSeconds());
        this.streamsPerGame = Math.max(1, properties.getStreamsPerGame());
        this.streamTimeout = Duration.ofMinutes(Math.max(1, properties.getStreamTimeoutMinutes()));
        this.clock = clock;
        this.executor = executor;
    }

    /**
     * Keeps {@code state} as the member's last one for its game (without {@code auth}) and tells the listeners; a
     * state received before the one kept is dropped.
     */
    public void put(UUID userId, GsiState state) {
        GsiState kept = new GsiState(state.game(), withoutAuth(state.raw()), state.receivedAt());
        Key key = new Key(userId, state.game());
        GsiState current = states.compute(key, (k, previous) -> previous != null
                && previous.receivedAt().isAfter(kept.receivedAt()) ? previous : kept);
        if (current != kept) {
            // received before the one kept: older news
            return;
        }
        accepted.merge(key, kept.receivedAt(), (a, b) -> a.isAfter(b) ? a : b);
        List<Stream> open = streams.get(key);
        if (open != null && !open.isEmpty()) {
            // Serialized once, the same text written to every stream
            Pending pending = Pending.of(kept);
            open.forEach(stream -> stream.offer(pending));
        }
        for (BiConsumer<UUID, GsiState> listener : listeners) {
            try {
                listener.accept(userId, kept);
            } catch (RuntimeException e) {
                log.warn("A GSI state listener failed for {}: {}", userId, e.toString());
            }
        }
    }

    /** The member's last state of {@code game}; empty when none came in the last {@code state-ttl-seconds}. */
    public Optional<GsiState> latest(UUID userId, GsiGame game) {
        GsiState state = states.get(new Key(userId, game));
        return state == null || expired(state.receivedAt()) ? Optional.empty() : Optional.of(state);
    }

    /**
     * When the member's last payload of {@code game} was taken in; empty when none came in the last
     * {@code state-ttl-seconds} or since their GSI token changed.
     */
    public Optional<Instant> lastAccepted(UUID userId, GsiGame game) {
        Instant at = accepted.get(new Key(userId, game));
        return at == null || expired(at) ? Optional.empty() : Optional.of(at);
    }

    /** Called with every state kept, on the thread that received it; a failing listener is logged and skipped. */
    public void onState(BiConsumer<UUID, GsiState> listener) {
        listeners.add(listener);
    }

    /**
     * A new stream of the member's states of {@code game}: the current state at once when there is one, then each
     * state kept. It ends after {@code stream-timeout-minutes} (an EventSource reconnects, its token and access
     * checked again), and when one of the member's tokens is revoked or replaced. Opening more than
     * {@code streams-per-game} closes the oldest. Called by the request that returns it (see
     * {@link #stream(UUID, GsiGame, SseEmitter)}).
     */
    public SseEmitter stream(UUID userId, GsiGame game) {
        return stream(userId, game, new SseEmitter(streamTimeout.toMillis()));
    }

    /**
     * Registers {@code emitter}. A comment is sent first, on the opening request's thread: Spring writes it, and so
     * the response's headers, once the request returns the emitter (ResponseBodyEmitter#initialize), before
     * anything written from the writer threads.
     */
    SseEmitter stream(UUID userId, GsiGame game, SseEmitter emitter) {
        Key key = new Key(userId, game);
        Stream stream = new Stream(key, emitter);
        emitter.onCompletion(() -> closed(stream));
        // Ended, not failed: the client reconnects
        emitter.onTimeout(stream::close);
        emitter.onError(e -> closed(stream));
        try {
            emitter.send(SseEmitter.event().comment("open"));
        } catch (IOException | IllegalStateException e) {
            emitter.complete();
            return emitter;
        }
        List<Stream> evicted = new ArrayList<>();
        streams.compute(key, (k, list) -> {
            List<Stream> kept = list == null ? new CopyOnWriteArrayList<>() : list;
            kept.add(stream);
            while (kept.size() > streamsPerGame) {
                evicted.add(kept.removeFirst());
            }
            return kept;
        });
        evicted.forEach(Stream::close);
        latest(userId, game).map(Pending::of).ifPresent(stream::offer);
        return emitter;
    }

    /** Forgets {@code emitter}'s stream, ended by its client or the container. */
    void closed(UUID userId, GsiGame game, SseEmitter emitter) {
        List<Stream> list = streams.get(new Key(userId, game));
        if (list != null) {
            list.stream().filter(stream -> stream.emitter == emitter).findFirst().ifPresent(this::closed);
        }
    }

    private void closed(Stream stream) {
        stream.dead.set(true);
        streams.computeIfPresent(stream.key, (k, list) -> {
            list.remove(stream);
            return list.isEmpty() ? null : list;
        });
    }

    /**
     * Ends every stream of the member, on every game, once the change of their tokens is committed: a stream
     * reopened before that would still be let in by the token being revoked.
     */
    @TransactionalEventListener(fallbackExecution = true)
    public void onTokensChanged(ApiTokensChangedEvent event) {
        List<Stream> ended = new ArrayList<>();
        streams.forEach((key, list) -> {
            if (key.userId().equals(event.userId())) {
                ended.addAll(list);
            }
        });
        ended.forEach(Stream::close);
    }

    /**
     * Forgets when each game of the member last reported once their new GSI token is committed: what came with the
     * previous one no longer tells whether the games are set up.
     */
    @TransactionalEventListener(fallbackExecution = true)
    public void onGsiTokenChanged(GsiTokenChangedEvent event) {
        accepted.keySet().removeIf(key -> key.userId().equals(event.userId()));
    }

    /** How many streams the member has open on {@code game}. */
    public int streamCount(UUID userId, GsiGame game) {
        List<Stream> list = streams.get(new Key(userId, game));
        return list == null ? 0 : list.size();
    }

    /** A comment to every open stream, under the usual 60 s read timeout of proxies, so that an idle one is kept. */
    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    public void heartbeat() {
        streams.values().forEach(list -> list.forEach(Stream::heartbeat));
    }

    @Override
    public void destroy() {
        if (executor instanceof ExecutorService service) {
            service.shutdownNow();
        }
    }

    /** Drops the expired states, so a member who stopped playing does not keep theirs in memory. */
    @Scheduled(fixedDelay = 60_000)
    public void purge() {
        states.values().removeIf(state -> expired(state.receivedAt()));
        accepted.values().removeIf(this::expired);
    }

    private boolean expired(Instant receivedAt) {
        return !clock.instant().isBefore(receivedAt.plus(ttl));
    }

    /** What the API serves of {@code state}: the payload as kept (without {@code auth}) plus {@code receivedAt}. */
    public static ObjectNode view(GsiState state) {
        ObjectNode view = state.raw() instanceof ObjectNode object ? object.deepCopy()
                : JsonNodeFactory.instance.objectNode();
        view.put("receivedAt", state.receivedAt().toString());
        return view;
    }

    /** {@code raw} without its {@code auth} block (the member's token), copied only when it has one. */
    static JsonNode withoutAuth(JsonNode raw) {
        if (raw instanceof ObjectNode object && object.has("auth")) {
            ObjectNode copy = object.deepCopy();
            copy.remove("auth");
            return copy;
        }
        return raw;
    }

    /** A state to send: when it was received, and its event's data (the {@link #view}, as JSON). */
    private record Pending(Instant receivedAt, String data) {
        static Pending of(GsiState state) {
            return new Pending(state.receivedAt(), JSON.writeValueAsString(view(state)));
        }
    }

    /**
     * One open stream and what it has not written yet: the newest state not sent (an older one is skipped) and a
     * heartbeat, written by one task at a time on the executor.
     */
    private final class Stream {
        private final Key key;
        private final SseEmitter emitter;
        private final AtomicReference<Pending> pending = new AtomicReference<>();
        private final AtomicBoolean heartbeat = new AtomicBoolean();
        private final AtomicBoolean writing = new AtomicBoolean();
        private final AtomicBoolean dead = new AtomicBoolean();
        /** Written by the writer task only, one at a time. */
        private Instant lastSent;

        Stream(Key key, SseEmitter emitter) {
            this.key = key;
            this.emitter = emitter;
        }

        void offer(Pending state) {
            pending.accumulateAndGet(state, (current, next) -> current != null
                    && current.receivedAt().isAfter(next.receivedAt()) ? current : next);
            schedule();
        }

        void heartbeat() {
            heartbeat.set(true);
            schedule();
        }

        /** Closed by a newer stream of the same member and game, its lifetime, or a change of the member's tokens. */
        void close() {
            closed(this);
            try {
                emitter.complete();
            } catch (RuntimeException e) {
                // ended by the container meanwhile
            }
        }

        private void schedule() {
            if (dead.get() || !writing.compareAndSet(false, true)) {
                return;
            }
            try {
                executor.execute(this::write);
            } catch (RuntimeException e) {
                // shutting down
                writing.set(false);
            }
        }

        private void write() {
            try {
                while (!dead.get()) {
                    if (heartbeat.getAndSet(false)) {
                        emitter.send(SseEmitter.event().comment("heartbeat"));
                        continue;
                    }
                    Pending state = pending.getAndSet(null);
                    if (state == null) {
                        break;
                    }
                    if (lastSent != null && !state.receivedAt().isAfter(lastSent)) {
                        continue;
                    }
                    // One line of JSON, so one data line
                    emitter.send(SseEmitter.event().name(STATE_EVENT).data(state.data()));
                    lastSent = state.receivedAt();
                }
            } catch (IOException | RuntimeException e) {
                // Gone or completed meanwhile: forgotten, never retried, and ended with its error
                closed(this);
                try {
                    emitter.completeWithError(e);
                } catch (RuntimeException ignored) {
                    // already ended
                }
            } finally {
                writing.set(false);
            }
            // Offered after the loop's last look, before writing was released
            if (!dead.get() && (pending.get() != null || heartbeat.get())) {
                schedule();
            }
        }
    }
}
