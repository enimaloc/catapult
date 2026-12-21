package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class XboxPresenceStateTest {

    private static final List<XboxActiveTitle> HALO = List.of(new XboxActiveTitle("1", "Halo"));

    private final java.time.Instant start = java.time.Instant.parse("2026-12-01T10:00:00Z");
    private final java.time.Instant[] now = {start};
    private final java.time.Clock clock = new java.time.Clock() {
        @Override
        public java.time.ZoneId getZone() {
            return java.time.ZoneOffset.UTC;
        }

        @Override
        public java.time.Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public java.time.Instant instant() {
            return now[0];
        }
    };
    private final XboxPresenceState state = new XboxPresenceState(clock);

    @Test
    void newStateIsNotServable() {
        assertThat(state.healthy()).isFalse();
        assertThat(state.cleanPresence()).isEmpty();
    }

    @Test
    void healthyAndStoredIsServable() {
        state.markHealthy();
        long generation = state.generation();
        state.storeIfUnchanged(generation, HALO);

        assertThat(state.cleanPresence()).contains(HALO);
    }

    @Test
    void realtimeEmptyPresenceIsServable() {
        state.markHealthy();
        state.markDirty();
        state.storeRealtime(List.of(), "rta-richpresence");

        assertThat(state.cleanPresence()).contains(List.of());
        assertThat(state.origin()).isEqualTo("rta-richpresence");
    }

    @Test
    void realtimePresenceExpiresLikeAnyOther() {
        state.markHealthy();
        state.storeRealtime(HALO, "rta-friend");

        now[0] = start.plus(XboxPresenceState.MAX_AGE);
        assertThat(state.cleanPresence()).isEmpty();
        assertThat(state.expiredPresence()).contains(HALO);
    }

    @Test
    void restStoreAfterRealtimeIsNotTrustedWhenEmpty() {
        state.markHealthy();
        state.storeRealtime(HALO, "rta-richpresence");
        state.markDirty();
        state.storeIfUnchanged(state.generation(), List.of());

        assertThat(state.cleanPresence()).isEmpty();
        assertThat(state.origin()).isEqualTo("rest");
    }

    @Test
    void realtimeStoreSupersedesAnOngoingRestRead() {
        state.markHealthy();
        long before = state.generation();
        state.storeRealtime(HALO, "rta-richpresence");
        state.storeIfUnchanged(before, List.of());

        // The REST answer was asked before the event: the event is newer and stays the one served
        assertThat(state.cleanPresence()).contains(HALO);
        assertThat(state.origin()).isEqualTo("rta-richpresence");
    }

    @Test
    void noGameIsNeverServable() {
        // Starting a game on a console already on signals nothing: "no game" must be read again each time
        state.markHealthy();
        state.storeIfUnchanged(state.generation(), List.of());

        assertThat(state.cleanPresence()).isEmpty();
        now[0] = start.plus(XboxPresenceState.MAX_AGE);
        assertThat(state.expiredPresence()).isEmpty();
    }

    @Test
    void eventMakesItDirty() {
        state.markHealthy();
        state.storeIfUnchanged(state.generation(), HALO);

        state.markDirty();

        assertThat(state.cleanPresence()).isEmpty();
    }

    @Test
    void eventDuringFetchKeepsDirty() {
        state.markHealthy();
        long generation = state.generation();
        state.markDirty();
        state.storeIfUnchanged(generation, HALO);

        assertThat(state.cleanPresence()).isEmpty();
    }

    @Test
    void unhealthyIsNeverServable() {
        state.markHealthy();
        state.storeIfUnchanged(state.generation(), HALO);

        state.markUnhealthy();
        assertThat(state.cleanPresence()).isEmpty();

        state.markHealthy();
        assertThat(state.cleanPresence()).isEmpty();

        state.storeIfUnchanged(state.generation(), HALO);
        assertThat(state.cleanPresence()).contains(HALO);
    }

    @Test
    void cleanPresenceExpiresAfterTenMinutes() {
        state.markHealthy();
        state.storeIfUnchanged(state.generation(), HALO);

        now[0] = start.plus(java.time.Duration.ofMinutes(9).plusSeconds(59));
        assertThat(state.cleanPresence()).contains(HALO);
        assertThat(state.expiredPresence()).isEmpty();

        now[0] = start.plus(java.time.Duration.ofMinutes(10));
        assertThat(state.cleanPresence()).isEmpty();
        assertThat(state.expiredPresence()).contains(HALO);
    }

    @Test
    void dirtyPresenceIsNotExpiredButDirty() {
        state.markHealthy();
        state.storeIfUnchanged(state.generation(), HALO);
        now[0] = start.plus(java.time.Duration.ofMinutes(11));

        state.markDirty();

        assertThat(state.expiredPresence()).isEmpty();
    }

    @Test
    void confirmUnchangedRestartsTheAge() {
        state.markHealthy();
        state.storeIfUnchanged(state.generation(), HALO);
        now[0] = start.plus(java.time.Duration.ofMinutes(10));

        state.confirmUnchanged(state.generation());

        assertThat(state.cleanPresence()).contains(HALO);
        now[0] = start.plus(java.time.Duration.ofMinutes(19));
        assertThat(state.cleanPresence()).contains(HALO);
    }

    @Test
    void confirmUnchangedAfterAnEventStaysDirty() {
        state.markHealthy();
        state.storeIfUnchanged(state.generation(), HALO);
        now[0] = start.plus(java.time.Duration.ofMinutes(10));
        long generation = state.generation();

        state.markDirty();
        state.confirmUnchanged(generation);

        assertThat(state.cleanPresence()).isEmpty();
        assertThat(state.expiredPresence()).isEmpty();
    }
}
