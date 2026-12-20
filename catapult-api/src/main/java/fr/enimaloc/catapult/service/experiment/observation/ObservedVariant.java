package fr.enimaloc.catapult.service.experiment.observation;

/** A variant being sampled: the member's effective one, or one running in observation beside it. */
public record ObservedVariant(String variantKey, boolean effective) {
}
