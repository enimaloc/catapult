package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class XboxPresenceStateTest {

    private static final List<XboxActiveTitle> HALO = List.of(new XboxActiveTitle("1", "Halo"));

    private final XboxPresenceState state = new XboxPresenceState();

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
}
