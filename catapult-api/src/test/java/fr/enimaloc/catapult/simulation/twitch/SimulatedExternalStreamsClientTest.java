package fr.enimaloc.catapult.simulation.twitch;

import fr.enimaloc.catapult.service.stream.external.ExternalStream;
import fr.enimaloc.catapult.service.stream.external.HelixExternalStreamsClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SimulatedExternalStreamsClientTest {

    private static final Instant T = Instant.parse("2026-12-19T10:00:00Z");

    private HelixExternalStreamsClient real;
    private SimulatedExternalStreamsClient client;

    @BeforeEach
    void setUp() {
        real = mock(HelixExternalStreamsClient.class);
        client = new SimulatedExternalStreamsClient(real);
    }

    @Test
    void simulatedIdsComeFromMemoryWithoutTouchingHelix() {
        client.setLive(new ExternalStream("sim-ext-foo", "s1", "10", "Chess", T));

        assertThat(client.liveStreams(List.of("sim-ext-foo", "sim-ext-off"))).containsOnlyKeys("sim-ext-foo");
        verify(real, never()).liveStreams(org.mockito.ArgumentMatchers.anyCollection());
    }

    @Test
    void realIdsAreDelegatedToHelix() {
        ExternalStream stream = new ExternalStream("123", "s9", "20", "Go", T);
        when(real.liveStreams(List.of("123"))).thenReturn(Map.of("123", stream));

        assertThat(client.liveStreams(List.of("123"))).containsOnly(Map.entry("123", stream));
    }

    @Test
    void aMixedCallSplitsTheIds() {
        ExternalStream stream = new ExternalStream("123", "s9", "20", "Go", T);
        client.setLive(new ExternalStream("sim-ext-foo", "s1", "10", "Chess", T));
        when(real.liveStreams(List.of("123"))).thenReturn(Map.of("123", stream));

        assertThat(client.liveStreams(List.of("sim-ext-foo", "123"))).containsOnlyKeys("sim-ext-foo", "123");
        verify(real).liveStreams(List.of("123"));
    }
}
