package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.common.dto.gameevents.GameEventProviders;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderKeyTest {

    @Test
    void gsiIsTolerated() {
        assertThat(ProviderKey.GSI.wire()).isEqualTo("gsi");
        assertThat(ProviderKey.fromWire("gsi")).contains(ProviderKey.GSI);
        assertThat(NotableStats.of(ProviderKey.GSI)).isEmpty();
        assertThat(NotableStats.name(ProviderKey.GSI, "kills")).isEqualTo("kills");
        // every provider iterates without failing; GSI stays out of the sources an admin picks
        Arrays.stream(ProviderKey.values()).forEach(NotableStats::of);
        assertThat(GameEventProviders.known("gsi")).isFalse();
        assertThat(ProviderKey.GSI.polled()).isFalse();
        assertThat(Arrays.stream(ProviderKey.values()).filter(key -> key != ProviderKey.GSI))
                .allMatch(ProviderKey::polled);
    }
}
