package com.universaldocumentstudio.app.domain.ir

/**
 * Review policy for confidence aggregation.
 *
 * [lowConfidenceThreshold] is an explicitly uncalibrated product review policy, consistent with the
 * existing OCR review threshold. It is not calibrated accuracy and must not be presented as such.
 */
data class ConfidencePolicy(
    val lowConfidenceThreshold: Double = 0.60,
) {
    init {
        require(lowConfidenceThreshold.isFinite() && lowConfidenceThreshold in 0.0..1.0) {
            "lowConfidenceThreshold must be within 0.0..1.0"
        }
    }
}

/**
 * Conservative confidence summary for one element.
 *
 * [worstCritical] is the worst-case (minimum) comparable critical value, never their mean. It stays
 * [Confidence.Unknown] when any considered value is unknown or reported on a non-comparable scale,
 * so a strong field can never hide a critical low-confidence or unreported field.
 * [meanReportedNormalized] is informational only and is null whenever an unknown or non-comparable
 * value is present.
 */
data class AggregatedConfidence(
    val worstCritical: Confidence,
    val reportedCount: Int,
    val unknownOrNonComparableCount: Int,
    val meanReportedNormalized: Double?,
    /** True when the worst comparable value is below the uncalibrated review policy threshold. */
    val hasReportedLowConfidence: Boolean,
    /** True when confidence is low, unknown or non-comparable, so the element needs review. */
    val flaggedLowConfidence: Boolean,
) {
    /** True only when every considered value is reported, comparable and above the threshold. */
    val isTrustworthy: Boolean
        get() = !flaggedLowConfidence && unknownOrNonComparableCount == 0
}

/**
 * Aggregates element and per-field confidence without implying correctness.
 *
 * Critical fields are considered when any are marked critical; otherwise all fields are considered.
 * When an element exposes no fields, its element-level confidence is considered. A missing,
 * unknown or non-comparable critical value keeps the aggregate unknown and flags the element.
 */
object ConfidenceAggregator {
    fun aggregate(
        element: DocumentElement,
        policy: ConfidencePolicy = ConfidencePolicy(),
    ): AggregatedConfidence = aggregate(element.confidence, element.fieldConfidences, policy)

    fun aggregate(
        elementConfidence: Confidence?,
        fields: List<ConfidenceField> = emptyList(),
        policy: ConfidencePolicy = ConfidencePolicy(),
    ): AggregatedConfidence {
        val critical = fields.filter { it.isCritical }
        val considered: List<Confidence> = when {
            critical.isNotEmpty() -> critical.map { it.confidence }
            fields.isNotEmpty() -> fields.map { it.confidence }
            elementConfidence != null -> listOf(elementConfidence)
            else -> listOf(Confidence.Unknown)
        }

        val normalized = considered.mapNotNull { it.normalizedProbability }
        val unknownOrNonComparable = considered.count { it.normalizedProbability == null }

        val worst = when {
            unknownOrNonComparable > 0 -> Confidence.Unknown
            normalized.isEmpty() -> Confidence.Unknown
            else -> Confidence.Reported(
                value = normalized.min(),
                scale = ConfidenceScale.PROBABILITY_0_1,
            )
        }

        val mean = if (normalized.isNotEmpty() && unknownOrNonComparable == 0) {
            normalized.average()
        } else {
            null
        }
        val worstNormalized = worst.normalizedProbability
        val hasReportedLow =
            worstNormalized != null && worstNormalized < policy.lowConfidenceThreshold
        val flagged = unknownOrNonComparable > 0 || hasReportedLow

        return AggregatedConfidence(
            worstCritical = worst,
            reportedCount = normalized.size,
            unknownOrNonComparableCount = unknownOrNonComparable,
            meanReportedNormalized = mean,
            hasReportedLowConfidence = hasReportedLow,
            flaggedLowConfidence = flagged,
        )
    }
}
