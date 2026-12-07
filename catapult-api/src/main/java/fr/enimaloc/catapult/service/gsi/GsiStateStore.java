package fr.enimaloc.catapult.service.gsi;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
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
        if (open != null) {
            open.forEach(stream -> stream.offer(kept));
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

    /** When the member's last payload of {@code game} was taken in, however long ago (since this instance started). */
    public Optional<Instant> lastAccepted(UUID userId, GsiGame game) {
        return Optional.ofNullable(accepted.get(new Key(userId, game)));
    }

    /** Called with every state kept, on the thread that received it; a failing listener is logged and skipped. */
    public void onState(BiConsumer<UUID, GsiState> listener) {
        listeners.add(listener);
    }

    /**
     * A new stream of the member's states of {@code game}, never timed out: the current state at once when there
     * is one, then each state kept. Opening more than {@code streams-per-game} closes the oldest. Called by the
     * request that returns it (see {@link #stream(UUID, GsiGame, SseEmitter)}).
     */
    public SseEmitter stream(UUID userId, GsiGame game) {
        return stream(userId, game, new SseEmitter(0L));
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
        emitter.onTimeout(() -> closed(stream));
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
        latest(userId, game).ifPresent(stream::offer);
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

    /**
     * One open stream and what it has not written yet: the newest state not sent (an older one is skipped) and a
     * heartbeat, written by one task at a time on the executor.
     */
    private final class Stream {
        private final Key key;
        private final SseEmitter emitter;
        private final AtomicReference<GsiState> pending = new AtomicReference<>();
        private final AtomicBoolean heartbeat = new AtomicBoolean();
        private final AtomicBoolean writing = new AtomicBoolean();
        private final AtomicBoolean dead = new AtomicBoolean();
        /** Written by the writer task only, one at a time. */
        private Instant lastSent;

        Stream(Key key, SseEmitter emitter) {
            this.key = key;
            this.emitter = emitter;
        }

        void offer(GsiState state) {
            pending.accumulateAndGet(state, (current, next) -> current != null
                    && current.receivedAt().isAfter(next.receivedAt()) ? current : next);
            schedule();
        }

        void heartbeat() {
            heartbeat.set(true);
            schedule();
        }

        /** Closed by a newer stream of the same member and game. */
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
                    GsiState state = pending.getAndSet(null);
                    if (state == null) {
                        break;
                    }
                    if (lastSent != null && !state.receivedAt().isAfter(lastSent)) {
                        continue;
                    }
                    // Serialized here, written as is: one line of JSON, so one data line
                    emitter.send(SseEmitter.event().name(STATE_EVENT).data(JSON.writeValueAsString(view(state))));
                    lastSent = state.receivedAt();
                }
            } catch (IOException | RuntimeException e) {
                // Gone (the container reports it, onError) or completed meanwhile: forgotten, never retried
                closed(this);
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
