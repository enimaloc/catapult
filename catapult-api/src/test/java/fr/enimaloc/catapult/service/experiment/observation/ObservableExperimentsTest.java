package fr.enimaloc.catapult.service.experiment.observation;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ObservableExperimentsTest {

    static ObservableExperiment adapter(String key) {
        return new ObservableExperiment() {
            @Override public String experimentKey() { return key; }
            @Override public List<MetricDefinition> metrics() { return List.of(); }
            @Override public void start(UserAccount member, ObservedVariant variant, ObservationSink sink) { }
            @Override public void stop(UUID userId, String variantKey) { }
            @Override public Map<String, Map<String, Double>> compare(List<ExperimentObservationSample> samples) {
                return Map.of();
            }
        };
    }

    @Test
    void findsAnAdapterByKey() {
        ObservableExperiment xbox = adapter("xbox.realtime-presence");
        ObservableExperiments catalogue = new ObservableExperiments(List.of(xbox, adapter("other")));

        assertThat(catalogue.of("xbox.realtime-presence")).containsSame(xbox);
        assertThat(catalogue.of("missing")).isEmpty();
        assertThat(catalogue.all()).hasSize(2);
    }

    @Test
    void twoAdaptersForOneKey_failAtStartup() {
        assertThatThrownBy(() -> new ObservableExperiments(List.of(adapter("x"), adapter("x"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("x");
    }

    @Test
    void anAdapterHasNoConflictAndAcceptsEveryVariantByDefault() {
        ObservableExperiment x = adapter("x");

        assertThat(x.conflictsWith()).isEmpty();
        assertThat(x.validate(new UserAccount(), "b")).isEmpty();
    }
}
