package fr.enimaloc.catapult.common.dto.admin;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The experiments that can be observed on a member in debug mode: for each, the member's effective variant, the
 * variants observed beside it, and the comparison of their metrics.
 */
public record MemberObservationsDto(List<ExperimentEntry> experiments) {

    /** {@code status} is the experiment's (only an ACTIVE one can be observed); {@code effectiveVariant} may be null. */
    public record ExperimentEntry(String key, String status, String effectiveVariant, List<VariantEntry> variants,
                                  ComparisonDto comparison) {}

    /** {@code suspendedReason}: why the provider stopped this observation, null while it runs or is not observed. */
    public record VariantEntry(String key, UUID variantId, boolean effective, boolean observed,
                               String suspendedReason) {}

    /** {@code failure}: an i18n key when the experiment could not compare its variants, null otherwise. */
    public record ComparisonDto(List<MetricDto> metrics, List<RowDto> rows, String failure) {}

    /** {@code aggregation}: SUM, AVERAGE, MAX or LAST. */
    public record MetricDto(String key, String labelKey, String unit, String aggregation, boolean lowerIsBetter) {}

    /** {@code best}: the metric keys where this variant has the best value. */
    public record RowDto(String variantKey, boolean effective, Map<String, Double> values, Set<String> best) {}

    /** catapult-api's 409 for an observation it refuses: {@code reason} is the i18n key that says why. */
    public record Refusal(String reason) {}

    /** The variant an admin makes the member's effective one. */
    public record EffectiveVariantRequest(UUID variantId) {}
}
