package fr.enimaloc.catapult.service.experiment.observation;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The observable experiments, by experiment key. */
@Component
public class ObservableExperiments {

    private final Map<String, ObservableExperiment> byKey = new LinkedHashMap<>();

    public ObservableExperiments(List<ObservableExperiment> adapters) {
        for (ObservableExperiment adapter : adapters) {
            if (byKey.putIfAbsent(adapter.experimentKey(), adapter) != null) {
                throw new IllegalStateException("Two observation adapters for experiment " + adapter.experimentKey());
            }
        }
    }

    public Optional<ObservableExperiment> of(String experimentKey) {
        return Optional.ofNullable(byKey.get(experimentKey));
    }

    public List<ObservableExperiment> all() {
        return List.copyOf(byKey.values());
    }
}
