package fr.enimaloc.catapult.service.experiment.observation;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentObservationSampleRepository;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import static fr.enimaloc.catapult.service.experiment.observation.MetricDefinition.Aggregation.AVERAGE;
import static fr.enimaloc.catapult.service.experiment.observation.MetricDefinition.Aggregation.SUM;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ObservationComparisonTest {

    private static final String XBOX = "xbox.realtime-presence";
    private static final Instant FROM = Instant.parse("2026-12-21T09:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-21T10:00:00Z");
    private static final MetricDefinition LAG = new MetricDefinition("start-lag", "m.lag", "s", AVERAGE, true);
    private static final MetricDefinition SEEN = new MetricDefinition("seen", "m.seen", "", SUM, false);

    private final ExperimentObservationSampleRepository samples = mock(ExperimentObservationSampleRepository.class);
    private final ExperimentService experiments = mock(ExperimentService.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final UserAccount member = new UserAccount();
    private Function<List<ExperimentObservationSample>, Map<String, Map<String, Double>>> compare;
    private ObservationComparison comparison;

    @BeforeEach
    void setUp() {
        member.setId(UUID.randomUUID());
        when(users.findById(member.getId())).thenReturn(Optional.of(member));
        when(experiments.getVariantKey(member, XBOX)).thenReturn(Optional.of("enabled"));
        ObservableExperiment adapter = new ObservableExperiment() {
            @Override public String experimentKey() { return XBOX; }
            @Override public List<MetricDefinition> metrics() { return List.of(LAG, SEEN); }
            @Override public void start(UserAccount m, ObservedVariant v, ObservationSink s) { }
            @Override public void stop(UUID userId, String variantKey) { }
            @Override public Map<String, Map<String, Double>> compare(List<ExperimentObservationSample> s) {
                return compare.apply(s);
            }
        };
        comparison = new ObservationComparison(new ObservableExperiments(List.of(adapter)), samples, experiments, users);
    }

    private static Map<String, Double> values(Object... keyValues) {
        Map<String, Double> map = new HashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) map.put((String) keyValues[i], (Double) keyValues[i + 1]);
        return map;
    }

    private ObservationComparison.Row row(ObservationComparison.ComparisonView view, String variant) {
        return view.rows().stream().filter(r -> r.variantKey().equals(variant)).findFirst().orElseThrow();
    }

    @Test
    void marksTheBestValuePerMetric() {
        compare = s -> Map.of(
                "enabled", values("start-lag", 7.0, "seen", 3.0),
                "friend", values("start-lag", 2.0, "seen", 5.0),
                "peoplehub", values("start-lag", 380.0, "seen", 1.0));

        ObservationComparison.ComparisonView view = comparison.compare(member.getId(), XBOX, FROM, TO);

        assertThat(view.metrics()).containsExactly(LAG, SEEN);
        assertThat(view.failure()).isNull();
        assertThat(view.rows()).extracting(ObservationComparison.Row::variantKey)
                .containsExactly("enabled", "friend", "peoplehub");
        assertThat(row(view, "enabled").effective()).isTrue();
        assertThat(row(view, "friend").best()).containsExactlyInAnyOrder("start-lag", "seen");
        assertThat(row(view, "enabled").best()).isEmpty();
        assertThat(row(view, "peoplehub").values()).containsEntry("start-lag", 380.0);
    }

    @Test
    void tiesAreAllBest() {
        compare = s -> Map.of("enabled", values("start-lag", 1.0), "friend", values("start-lag", 1.0),
                "peoplehub", values("start-lag", 4.0));

        ObservationComparison.ComparisonView view = comparison.compare(member.getId(), XBOX, FROM, TO);

        assertThat(row(view, "enabled").best()).containsExactly("start-lag");
        assertThat(row(view, "friend").best()).containsExactly("start-lag");
        assertThat(row(view, "peoplehub").best()).isEmpty();
    }

    @Test
    void missingValueIsNeverBest() {
        compare = s -> Map.of("enabled", values("start-lag", 3.0), "friend", values(), "peoplehub",
                values("start-lag", 5.0));

        ObservationComparison.ComparisonView view = comparison.compare(member.getId(), XBOX, FROM, TO);

        assertThat(row(view, "friend").best()).isEmpty();
        assertThat(row(view, "friend").values()).doesNotContainKey("start-lag");
        assertThat(row(view, "enabled").best()).containsExactly("start-lag");
    }

    @Test
    void aLoneValueIsNotBest() {
        compare = s -> Map.of("enabled", values("start-lag", 3.0), "friend", values());

        ObservationComparison.ComparisonView view = comparison.compare(member.getId(), XBOX, FROM, TO);

        assertThat(row(view, "enabled").best()).isEmpty();
    }

    @Test
    void readsTheSamplesOfTheWindow() {
        List<ExperimentObservationSample> read = List.of(new ExperimentObservationSample());
        when(samples.findByUserIdAndExperimentKeyAndAtBetweenOrderByAt(member.getId(), XBOX, FROM, TO))
                .thenReturn(read);
        compare = s -> {
            assertThat(s).isSameAs(read);
            return Map.of();
        };

        assertThat(comparison.compare(member.getId(), XBOX, FROM, TO).rows()).isEmpty();
    }

    @Test
    void failingCompare_givesAnEmptyViewWithAReason() {
        compare = s -> { throw new IllegalStateException("boom"); };

        ObservationComparison.ComparisonView view = comparison.compare(member.getId(), XBOX, FROM, TO);

        assertThat(view.rows()).isEmpty();
        assertThat(view.failure()).isEqualTo("observation.compare.failed");
    }
}
