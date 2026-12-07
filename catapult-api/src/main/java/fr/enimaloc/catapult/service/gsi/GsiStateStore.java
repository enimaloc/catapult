package fr.enimaloc.catapult.service.gsi;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * The last state each game sent for each member, as the API shows it: without its {@code auth} block, kept even off
 * live, and forgotten {@code catapult.gsi.state-ttl-seconds} after its last payload. In memory, per instance: a
 * single instance is active at a time (split-brain guard), and a restart only waits for the next payload.
 */
@Slf4j
@Component
public class GsiStateStore {

    private record Key(UUID userId, GsiGame game) {
    }

    private final Duration ttl;
    private final Clock clock;
    private final Map<Key, GsiState> states = new ConcurrentHashMap<>();
    private final Map<Key, Instant> accepted = new ConcurrentHashMap<>();
    private final List<BiConsumer<UUID, GsiState>> listeners = new CopyOnWriteArrayList<>();

    @Autowired
    public GsiStateStore(GsiProperties properties) {
        this(properties, Clock.systemUTC());
    }

    GsiStateStore(GsiProperties properties, Clock clock) {
        this.ttl = Duration.ofSeconds(properties.getStateTtlSeconds());
        this.clock = clock;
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

    /** Drops the expired states, so a member who stopped playing does not keep theirs in memory. */
    @Scheduled(fixedDelay = 60_000)
    public void purge() {
        states.values().removeIf(state -> expired(state.receivedAt()));
    }

    private boolean expired(Instant receivedAt) {
        return !clock.instant().isBefore(receivedAt.plus(ttl));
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
}
