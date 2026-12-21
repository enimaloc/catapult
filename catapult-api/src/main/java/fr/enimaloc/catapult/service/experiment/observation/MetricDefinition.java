package fr.enimaloc.catapult.service.experiment.observation;

/**
 * One metric an experiment compares its variants on.
 *
 * @param labelKey      the i18n key of its label in the admin
 * @param unit          shown after the value ("s", "" for a count)
 * @param lowerIsBetter which way is "best" when the admin marks the best value
 */
public record MetricDefinition(String key, String labelKey, String unit, Aggregation aggregation,
                               boolean lowerIsBetter) {

    public enum Aggregation { SUM, AVERAGE, MAX, LAST }
}
