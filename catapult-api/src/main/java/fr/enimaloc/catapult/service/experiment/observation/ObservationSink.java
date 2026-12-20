package fr.enimaloc.catapult.service.experiment.observation;

/** Where an adapter writes what a variant saw. */
public interface ObservationSink {

    /** Records one sample, the adapter's own JSON; dropped once the member left debug mode. */
    void sample(String payloadJson);

    /** Rate-limited or refused by the provider: the observation is suspended with that reason. */
    void suspend(String reason);
}
