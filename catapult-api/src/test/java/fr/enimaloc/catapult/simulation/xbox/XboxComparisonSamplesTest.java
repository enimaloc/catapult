package fr.enimaloc.catapult.simulation.xbox;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class XboxComparisonSamplesTest {

    @TempDir
    Path dir;

    private final Instant now = Instant.parse("2026-12-20T20:00:00Z");
    private final UUID account = UUID.randomUUID();

    private XboxComparisonSamples samples() {
        return new XboxComparisonSamples(dir.resolve("simulation.json.xbox-samples.jsonl"),
            Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void samplesSurviveARestart_andOldOnesArePurged() throws Exception {
        XboxComparisonSamples first = samples();
        first.record(new XboxComparisonSamples.Sample(now.minusSeconds(15L * 24 * 3600), account, "enabled", null, null, "rest"));
        first.record(new XboxComparisonSamples.Sample(now.minusSeconds(60), account, "enabled", "1", "Halo", "rest"));

        XboxComparisonSamples reloaded = samples();

        assertThat(reloaded.between(now.minusSeconds(30L * 24 * 3600), now))
            .extracting(XboxComparisonSamples.Sample::gameName).containsExactly("Halo");
        assertThat(Files.readAllLines(dir.resolve("simulation.json.xbox-samples.jsonl"))).hasSize(1);
    }

    @Test
    void theLastSourceOfACycleIsRemembered() {
        XboxComparisonSamples samples = samples();

        samples.onSource(account, "rest");
        samples.onSource(account, "rta-richpresence");

        assertThat(samples.takeSource(account)).isEqualTo("rta-richpresence");
        assertThat(samples.takeSource(account)).isEqualTo("unknown");
    }

    @Test
    void anUnreadableLineIsSkipped() throws Exception {
        Files.writeString(dir.resolve("simulation.json.xbox-samples.jsonl"), "not json\n");

        assertThat(samples().between(Instant.EPOCH, now)).isEmpty();
    }
}
