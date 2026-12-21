package fr.enimaloc.catapult.simulation.xbox;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class XboxComparisonReportTest {

    private static final Instant T0 = Instant.parse("2026-12-20T20:00:00Z");
    private final List<XboxComparisonSamples.Sample> samples = new ArrayList<>();
    private final UUID devices = UUID.randomUUID();
    private final UUID rich = UUID.randomUUID();
    private final UUID peoplehub = UUID.randomUUID();

    private void at(int minute, UUID account, String variant, String gameId) {
        samples.add(new XboxComparisonSamples.Sample(T0.plusSeconds(minute * 60L), account, variant, gameId,
            gameId == null ? null : "Game " + gameId, "rest"));
    }

    private void cycle(int minute, String devicesGame, String richGame, String peoplehubGame) {
        at(minute, devices, "enabled", devicesGame);
        at(minute, rich, "richpresence", richGame);
        at(minute, peoplehub, "peoplehub", peoplehubGame);
    }

    @Test
    void startSeenFirstByRichpresence_lagsOthers() {
        cycle(0, null, null, null);
        cycle(1, null, "halo", null);
        cycle(2, null, "halo", "halo");
        cycle(4, "halo", "halo", "halo");

        XboxComparisonReport.Report report = XboxComparisonReport.of(samples, "enabled");

        assertThat(report.transitions()).singleElement().satisfies(t -> {
            assertThat(t.kind()).isEqualTo("start");
            assertThat(t.gameId()).isEqualTo("halo");
            assertThat(t.firstSeen()).isEqualTo(T0.plusSeconds(60));
            assertThat(t.lagSecondsByVariant())
                .containsEntry("richpresence", 0L).containsEntry("peoplehub", 60L).containsEntry("enabled", 180L);
        });
    }

    @Test
    void flapCountedOnce() {
        cycle(0, "halo", "halo", "halo");
        cycle(1, null, "halo", "halo");
        cycle(2, null, "halo", "halo");
        cycle(3, "halo", "halo", "halo");

        XboxComparisonReport.Report report = XboxComparisonReport.of(samples, "enabled");

        assertThat(report.byVariant().get("enabled").flaps()).isEqualTo(1);
        assertThat(report.byVariant().get("richpresence").flaps()).isZero();
    }

    @Test
    void overhangMeasuredAgainstTheEarliestEnd() {
        cycle(0, "halo", "halo", "halo");
        cycle(1, "halo", null, "halo");
        cycle(5, "halo", null, null);
        cycle(41, null, null, null);

        XboxComparisonReport.Report report = XboxComparisonReport.of(samples, "enabled");

        assertThat(report.byVariant().get("richpresence").overhangSeconds()).isZero();
        assertThat(report.byVariant().get("peoplehub").overhangSeconds()).isEqualTo(240);
        // Seen 40 min after the earliest end: past the 15 min window, counted as never seen in time
        assertThat(report.transitions()).filteredOn(t -> t.kind().equals("end")).first()
            .satisfies(t -> assertThat(t.lagSecondsByVariant()).containsEntry("enabled", null));
        assertThat(report.byVariant().get("enabled").overhangSeconds()).isEqualTo(15 * 60);
    }

    @Test
    void neverSeenIsNull_andUnavailableSamplesAreCountedNotRead() {
        cycle(0, null, null, null);
        cycle(1, null, "halo", null);
        samples.add(new XboxComparisonSamples.Sample(T0.plusSeconds(120), devices, "enabled", null, null, "unavailable"));
        cycle(3, null, null, null);

        XboxComparisonReport.Report report = XboxComparisonReport.of(samples, "enabled");

        assertThat(report.transitions()).filteredOn(t -> t.kind().equals("start")).singleElement()
            .satisfies(t -> assertThat(t.lagSecondsByVariant()).containsEntry("enabled", null).containsEntry("peoplehub", null));
        assertThat(report.byVariant().get("enabled").unavailable()).isEqualTo(1);
        assertThat(report.referenceVariant()).isEqualTo("enabled");
    }

    @Test
    void aVariantThatMissesAWholeSession_isNullThere_andOnTimeOnTheNextOne() {
        cycle(0, null, null, null);
        cycle(1, "halo", null, "halo");
        cycle(4, null, null, null);
        cycle(20, null, "halo", null);
        cycle(21, "halo", "halo", "halo");

        XboxComparisonReport.Report report = XboxComparisonReport.of(samples, "enabled");

        assertThat(report.transitions()).hasSize(3);
        assertThat(report.transitions().get(0).lagSecondsByVariant()).containsEntry("richpresence", null);
        assertThat(report.transitions().get(1).lagSecondsByVariant()).containsEntry("richpresence", null);
        assertThat(report.transitions().get(2).firstSeen()).isEqualTo(T0.plusSeconds(20 * 60));
        assertThat(report.transitions().get(2).lagSecondsByVariant())
            .containsEntry("richpresence", 0L).containsEntry("enabled", 60L).containsEntry("peoplehub", 60L);
        // It never showed the game, so it never showed it too long
        assertThat(report.byVariant().get("richpresence").overhangSeconds()).isZero();
    }

    @Test
    void unidentifiedCyclesAreSkippedNotEnds() {
        cycle(0, "halo", "halo", "halo");
        samples.add(new XboxComparisonSamples.Sample(T0.plusSeconds(60), devices, "enabled", null, null, "unidentified"));
        cycle(2, "halo", "halo", "halo");

        XboxComparisonReport.Report report = XboxComparisonReport.of(samples, "enabled");

        assertThat(report.transitions()).isEmpty();
        assertThat(report.byVariant().get("enabled").unavailable()).isEqualTo(1);
    }
}
