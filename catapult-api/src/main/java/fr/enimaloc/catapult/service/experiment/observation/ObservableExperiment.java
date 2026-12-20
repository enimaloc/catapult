package fr.enimaloc.catapult.service.experiment.observation;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * An experiment whose variants can run side by side on a member in debug mode. One bean per experiment: it runs a
 * variant in observation (measuring only, never acting on the member's live) and defines the metrics that compare
 * the variants.
 */
public interface ObservableExperiment {

    String experimentKey();

    /** The metrics this experiment compares its variants on. */
    List<MetricDefinition> metrics();

    /** Experiments that cannot be observed on the same member at the same time as this one. */
    default Set<String> conflictsWith() {
        return Set.of();
    }

    /** Empty when allowed, else the refusal reason (an i18n key the admin shows). */
    default Optional<String> validate(UserAccount member, String variantKey) {
        return Optional.empty();
    }

    /**
     * Starts sampling the variant (observed or effective); samples go to the sink. An observed variant must never
     * write to Twitch, the chat, webhooks, Twitchat, OBS or the member's effective detection state.
     */
    void start(UserAccount member, ObservedVariant variant, ObservationSink sink);

    void stop(UUID userId, String variantKey);

    /** Metric values by variant key, from the samples of every variant (effective included). */
    Map<String, Map<String, Double>> compare(List<ExperimentObservationSample> samples);
}
