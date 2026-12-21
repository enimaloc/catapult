package fr.enimaloc.catapult.service.experiment.observation;

import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentObservationSampleRepository;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The comparison table of one member's observed experiment: one row per variant, one column per metric the
 * experiment defines, its best values marked. The adapter computes the values from every variant's samples; this
 * only picks the best ones.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ObservationComparison {

    /** {@code failure} is an i18n key when the adapter could not compare, null otherwise. */
    public record ComparisonView(List<MetricDefinition> metrics, List<Row> rows, String failure) {}

    /** {@code best}: the metrics where this variant has the best value (ties all best, a lone value never). */
    public record Row(String variantKey, boolean effective, Map<String, Double> values, Set<String> best) {}

    private final ObservableExperiments adapters;
    private final ExperimentObservationSampleRepository samples;
    private final ExperimentService experiments;
    private final UserAccountRepository users;

    public ComparisonView compare(UUID userId, String experimentKey, Instant from, Instant to) {
        Optional<ObservableExperiment> adapter = adapters.of(experimentKey);
        if (adapter.isEmpty()) return new ComparisonView(List.of(), List.of(), null);
        List<MetricDefinition> metrics = adapter.get().metrics();
        Map<String, Map<String, Double>> values;
        try {
            List<ExperimentObservationSample> read =
                    samples.findByUserIdAndExperimentKeyAndAtBetweenOrderByAt(userId, experimentKey, from, to);
            values = adapter.get().compare(read);
        } catch (RuntimeException e) {
            log.warn("Comparison of {} for member {} failed: {}", experimentKey, userId, e.toString());
            return new ComparisonView(metrics, List.of(), "observation.compare.failed");
        }
        String effective = users.findById(userId)
                .flatMap(member -> experiments.getVariantKey(member, experimentKey))
                .orElse(null);

        List<String> variants = new ArrayList<>(new TreeSet<>(values.keySet()));
        variants.sort(Comparator.comparing((String v) -> !v.equals(effective)));
        List<Row> rows = new ArrayList<>();
        for (String variant : variants) {
            Map<String, Double> own = values.getOrDefault(variant, Map.of());
            Set<String> best = new HashSet<>();
            for (MetricDefinition metric : metrics) {
                if (isBest(metric, own.get(metric.key()), values)) best.add(metric.key());
            }
            rows.add(new Row(variant, variant.equals(effective), Map.copyOf(own), Set.copyOf(best)));
        }
        return new ComparisonView(metrics, rows, null);
    }

    private static boolean isBest(MetricDefinition metric, Double value, Map<String, Map<String, Double>> all) {
        if (value == null) return false;
        List<Double> present = all.values().stream()
                .map(v -> v.get(metric.key()))
                .filter(v -> v != null && !v.isNaN())
                .toList();
        if (present.size() < 2) return false;
        double best = metric.lowerIsBetter()
                ? present.stream().mapToDouble(Double::doubleValue).min().orElseThrow()
                : present.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
        return Double.compare(value, best) == 0;
    }
}
