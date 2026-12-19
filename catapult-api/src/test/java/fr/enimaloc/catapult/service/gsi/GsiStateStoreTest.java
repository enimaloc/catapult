package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.service.account.ApiTokensChangedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/** The last state of each member's games, as the API shows it, and the streams it is pushed to. */
class GsiStateStoreTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant T0 = Instant.parse("2026-12-07T10:00:00Z");

    /** A clock moved by hand. */
    private static final class MovingClock extends Clock {
        Instant now = T0;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** Records each event it is sent, fails every send once {@code broken}, and remembers being completed. */
    private static final class RecordingEmitter extends SseEmitter {
        final List<String> sent = new ArrayList<>();
        final List<String> comments = new ArrayList<>();
        /** The data objects of the events sent, as given. */
        final List<Object> data = new ArrayList<>();
        boolean broken;
        boolean completed;
        Throwable failure;

        RecordingEmitter() {
            super(0L);
        }

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (broken) {
                throw new IOException("client gone");
            }
            List<ResponseBodyEmitter.DataWithMediaType> parts = List.copyOf(builder.build());
            String event = parts.stream().map(part -> String.valueOf(part.getData()))
                    .collect(Collectors.joining());
            if (event.startsWith(":")) {
                comments.add(event);
            } else {
                sent.add(event);
                data.add(parts.get(1).getData());
            }
        }

        @Override
        public synchronized void complete() {
            completed = true;
        }

        @Override
        public synchronized void completeWithError(Throwable ex) {
            failure = ex;
        }
    }

    private final MovingClock clock = new MovingClock();
    private final GsiProperties properties = new GsiProperties();
    private final GsiStateStore store = new GsiStateStore(properties, clock, Runnable::run);
    private final UUID member = UUID.randomUUID();

    private static GsiState state(GsiGame game, String json, Instant receivedAt) {
        return new GsiState(game, JSON.readTree(json), receivedAt);
    }

    private GsiState cs2(int kills, Instant receivedAt) {
        return state(GsiGame.CS2, "{\"provider\":{\"appid\":730},\"player\":{\"match_stats\":{\"kills\":" + kills
                + "}},\"auth\":{\"token\":\"gsi_secret\"}}", receivedAt);
    }

    @Test
    void latestIsKeptWithoutAuth() {
        store.put(member, cs2(3, T0));

        JsonNode raw = store.latest(member, GsiGame.CS2).orElseThrow().raw();
        assertThat(raw.has("auth")).isFalse();
        assertThat(raw.path("player").path("match_stats").path("kills").asInt()).isEqualTo(3);
    }

    @Test
    void stateExpiresAfterTtl() {
        store.put(member, cs2(3, T0));

        clock.now = T0.plusSeconds(properties.getStateTtlSeconds() - 1);
        assertThat(store.latest(member, GsiGame.CS2)).isPresent();
        clock.now = T0.plusSeconds(properties.getStateTtlSeconds());
        assertThat(store.latest(member, GsiGame.CS2)).isEmpty();
    }

    /** The card tells when a game last reported for as long as its state is kept, as GsiSetupDto says. */
    @Test
    void lastAcceptedExpiresWithTheState() {
        store.put(member, cs2(3, T0));

        clock.now = T0.plusSeconds(properties.getStateTtlSeconds() - 1);
        assertThat(store.lastAccepted(member, GsiGame.CS2)).contains(T0);
        clock.now = T0.plusSeconds(properties.getStateTtlSeconds());
        assertThat(store.lastAccepted(member, GsiGame.CS2)).isEmpty();
    }

    /** A new token: what the old one sent no longer tells whether the game is set up. */
    @Test
    void aNewGsiTokenForgetsWhenEachGameLastReported() {
        UUID other = UUID.randomUUID();
        store.put(member, cs2(3, T0));
        store.put(member, state(GsiGame.DOTA2, "{\"provider\":{\"appid\":570}}", T0));
        store.put(other, cs2(1, T0));

        store.onGsiTokenChanged(new GsiTokenChangedEvent(member));

        assertThat(store.lastAccepted(member, GsiGame.CS2)).isEmpty();
        assertThat(store.lastAccepted(member, GsiGame.DOTA2)).isEmpty();
        assertThat(store.lastAccepted(other, GsiGame.CS2)).contains(T0);
    }

    /** The view the API serves: the state without auth, plus receivedAt. */
    @Test
    void viewAddsReceivedAt() {
        store.put(member, cs2(3, T0));

        JsonNode view = GsiStateStore.view(store.latest(member, GsiGame.CS2).orElseThrow());
        assertThat(view.path("receivedAt").asString()).isEqualTo("2026-12-07T10:00:00Z");
        assertThat(view.has("auth")).isFalse();
        assertThat(view.path("provider").path("appid").asInt()).isEqualTo(730);
    }

    @Test
    void streamSendsCurrentThenUpdates() {
        store.put(member, cs2(1, T0));
        RecordingEmitter emitter = new RecordingEmitter();

        store.stream(member, GsiGame.CS2, emitter);
        assertThat(emitter.comments).containsExactly(":open\n\n");
        assertThat(emitter.sent).hasSize(1);
        assertThat(emitter.sent.getFirst()).startsWith("event:state\ndata:")
                .contains("\"kills\":1").contains("\"receivedAt\":\"2026-12-07T10:00:00Z\"")
                .doesNotContain("gsi_secret");

        store.put(member, cs2(2, T0.plusSeconds(1)));
        store.put(member, state(GsiGame.DOTA2, "{\"provider\":{\"appid\":570}}", T0.plusSeconds(2)));
        store.put(UUID.randomUUID(), cs2(9, T0.plusSeconds(2)));

        assertThat(emitter.sent).hasSize(2);
        assertThat(emitter.sent.get(1)).contains("\"kills\":2").contains("2026-12-07T10:00:01Z");
    }

    @Test
    void streamWithoutStateWaitsForTheFirstOne() {
        RecordingEmitter emitter = new RecordingEmitter();

        store.stream(member, GsiGame.CS2, emitter);
        assertThat(emitter.sent).isEmpty();

        store.put(member, cs2(1, T0));
        assertThat(emitter.sent).hasSize(1);
    }

    @Test
    void expiredStateIsNotSentOnConnection() {
        store.put(member, cs2(1, T0));
        clock.now = T0.plus(Duration.ofSeconds(properties.getStateTtlSeconds()));
        RecordingEmitter emitter = new RecordingEmitter();

        store.stream(member, GsiGame.CS2, emitter);

        assertThat(emitter.sent).isEmpty();
    }

    @Test
    void sixthStreamClosesTheOldest() {
        List<RecordingEmitter> emitters = new ArrayList<>();
        for (int i = 0; i < properties.getStreamsPerGame() + 1; i++) {
            RecordingEmitter emitter = new RecordingEmitter();
            emitters.add(emitter);
            store.stream(member, GsiGame.CS2, emitter);
        }

        store.put(member, cs2(1, T0));

        assertThat(emitters.getFirst().completed).isTrue();
        assertThat(emitters.getFirst().sent).isEmpty();
        assertThat(emitters.subList(1, emitters.size())).allSatisfy(emitter -> {
            assertThat(emitter.completed).isFalse();
            assertThat(emitter.sent).hasSize(1);
        });
    }

    /** The limit is per game: a Dota 2 stream does not close a CS2 one. */
    @Test
    void streamLimitIsPerGame() {
        RecordingEmitter cs2 = new RecordingEmitter();
        store.stream(member, GsiGame.CS2, cs2);
        for (int i = 0; i < properties.getStreamsPerGame(); i++) {
            store.stream(member, GsiGame.DOTA2, new RecordingEmitter());
        }

        assertThat(cs2.completed).isFalse();
    }

    @Test
    void deadStreamIsDroppedWithoutFailingThePut() {
        RecordingEmitter dead = new RecordingEmitter();
        RecordingEmitter alive = new RecordingEmitter();
        store.stream(member, GsiGame.CS2, dead);
        store.stream(member, GsiGame.CS2, alive);
        dead.broken = true;

        assertThatCode(() -> store.put(member, cs2(1, T0))).doesNotThrowAnyException();
        dead.broken = false;
        store.put(member, cs2(2, T0.plusSeconds(1)));

        assertThat(dead.sent).isEmpty();
        assertThat(alive.sent).hasSize(2);
        assertThat(store.streamCount(member, GsiGame.CS2)).isEqualTo(1);
    }

    @Test
    void heartbeatReachesEveryStream() {
        RecordingEmitter emitter = new RecordingEmitter();
        store.stream(member, GsiGame.CS2, emitter);

        store.heartbeat();

        assertThat(emitter.comments).containsExactly(":open\n\n", ":heartbeat\n\n");
        assertThat(emitter.sent).isEmpty();
    }

    @Test
    void completedStreamIsForgotten() {
        SseEmitter emitter = store.stream(member, GsiGame.CS2);
        assertThat(store.streamCount(member, GsiGame.CS2)).isEqualTo(1);

        store.closed(member, GsiGame.CS2, emitter);

        assertThat(store.streamCount(member, GsiGame.CS2)).isZero();
    }

    @Test
    void streamTimesOutAfterTheConfiguredLifetime() {
        assertThat(store.stream(member, GsiGame.CS2).getTimeout()).isEqualTo(Duration.ofMinutes(25).toMillis());

        properties.setStreamTimeoutMinutes(3);
        GsiStateStore shorter = new GsiStateStore(properties, clock, Runnable::run);
        assertThat(shorter.stream(member, GsiGame.CS2).getTimeout()).isEqualTo(Duration.ofMinutes(3).toMillis());
    }

    /** A token of the member revoked or regenerated: every stream of theirs, on every game, ends. */
    @Test
    void tokensChangedClosesEveryStreamOfTheMember() {
        RecordingEmitter cs2 = new RecordingEmitter();
        RecordingEmitter dota2 = new RecordingEmitter();
        RecordingEmitter other = new RecordingEmitter();
        UUID someoneElse = UUID.randomUUID();
        store.stream(member, GsiGame.CS2, cs2);
        store.stream(member, GsiGame.DOTA2, dota2);
        store.stream(someoneElse, GsiGame.CS2, other);

        store.onTokensChanged(new ApiTokensChangedEvent(member));

        assertThat(cs2.completed).isTrue();
        assertThat(dota2.completed).isTrue();
        assertThat(other.completed).isFalse();
        assertThat(store.streamCount(member, GsiGame.CS2)).isZero();
        assertThat(store.streamCount(member, GsiGame.DOTA2)).isZero();
        assertThat(store.streamCount(someoneElse, GsiGame.CS2)).isEqualTo(1);
        store.put(member, cs2(1, T0));
        assertThat(cs2.sent).isEmpty();
    }

    @Test
    void failedSendEndsTheStreamWithItsError() {
        RecordingEmitter dead = new RecordingEmitter();
        store.stream(member, GsiGame.CS2, dead);
        dead.broken = true;

        store.put(member, cs2(1, T0));

        assertThat(dead.failure).isInstanceOf(IOException.class);
    }

    /** The JSON of a state is written once, whatever the number of streams. */
    @Test
    void eachStateIsSerializedOnce() {
        RecordingEmitter first = new RecordingEmitter();
        RecordingEmitter second = new RecordingEmitter();
        store.stream(member, GsiGame.CS2, first);
        store.stream(member, GsiGame.CS2, second);

        store.put(member, cs2(1, T0));

        assertThat(first.data).hasSize(1);
        assertThat(first.data.getFirst()).isSameAs(second.data.getFirst());
    }
}
