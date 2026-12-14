package com.universaldocumentstudio.app.spike.review

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Spike-only confidence model. It is deliberately separate from `domain.ir.Confidence`, whose
 * required `score` field cannot express an explicit unknown value. Document IR v1 semantics are not
 * changed by this spike.
 *
 * The scale is always recorded so a number is never presented out of context. P0.8 and P0.13 both
 * showed that engine confidence is not calibrated, so a reported value is evidence only.
 */
@Serializable
enum class ConfidenceScale {
    /** Reported in the closed interval 0.0..1.0. */
    PROBABILITY_0_1,

    /** Reported in the closed interval 0.0..100.0. */
    PERCENT_0_100,

    /** A raw, unbounded engine score (for example a logit) that cannot be thresholded directly. */
    LOGIT_UNBOUNDED,

    /** No documented scale. Reported values must not use this. */
    UNKNOWN,
}

/**
 * An engine confidence that is either explicitly unknown or a value with a documented scale.
 *
 * There is intentionally no "zero means unknown" fallback: when an engine reports nothing the model
 * stores [Unknown], not `0.0`, so aggregation and UI can never mistake absence for low confidence.
 */
@Serializable
sealed class Confidence {
    abstract val isKnown: Boolean

    /** Normalized to 0.0..1.0 when the scale permits comparison, otherwise null. */
    abstract val normalized: Double?

    @Serializable
    @SerialName("unknown")
    object Unknown : Confidence() {
        override val isKnown: Boolean get() = false
        override val normalized: Double? get() = null
    }

    @Serializable
    @SerialName("reported")
    data class Reported(
        val value: Double,
        val scale: ConfidenceScale,
    ) : Confidence() {
        init {
            require(value.isFinite()) { "Confidence value must be finite" }
            require(scale != ConfidenceScale.UNKNOWN) {
                "Reported confidence must declare a documented scale"
            }
            when (scale) {
                ConfidenceScale.PROBABILITY_0_1 ->
                    require(value in 0.0..1.0) { "Probability confidence must be in 0.0..1.0" }

                ConfidenceScale.PERCENT_0_100 ->
                    require(value in 0.0..100.0) { "Percent confidence must be in 0.0..100.0" }

                ConfidenceScale.LOGIT_UNBOUNDED,
                ConfidenceScale.UNKNOWN,
                -> Unit
            }
        }

        override val isKnown: Boolean get() = true

        override val normalized: Double?
            get() = when (scale) {
                ConfidenceScale.PROBABILITY_0_1 -> value
                ConfidenceScale.PERCENT_0_100 -> value / 100.0
                ConfidenceScale.LOGIT_UNBOUNDED,
                ConfidenceScale.UNKNOWN,
                -> null
            }
    }
}

/** How cautious the review surface is when deciding whether content needs attention. */
data class ConfidencePolicy(
    /** Below this normalized probability a reported value is treated as low confidence. */
    val lowConfidenceThreshold: Double = 0.60,
) {
    init {
        require(lowConfidenceThreshold in 0.0..1.0) {
            "lowConfidenceThreshold must be within 0.0..1.0"
        }
    }
}

/**
 * Per-item confidence summary.
 *
 * [worstCritical] is the worst-case (minimum) of the critical values, never their mean, and it stays
 * [Confidence.Unknown] when any critical value is unknown or reported on a non-comparable scale. This
 * is the aggregation rule that prevents a strong field from hiding a broken one. [meanReported] is
 * informational only and is null whenever an unknown/non-comparable value is present.
 */
data class ReviewItemConfidenceSummary(
    val worstCritical: Confidence,
    val reportedCount: Int,
    val unknownOrNonComparableCount: Int,
    val meanReportedNormalized: Double?,
    /** True when a reported, comparable critical value is below the policy threshold. */
    val hasReportedLowConfidence: Boolean,
    /** True when confidence is low, unknown or non-comparable, so the item needs review. */
    val flaggedLowConfidence: Boolean,
) {
    /** True only when every considered value is reported, comparable and above the low threshold. */
    val isTrustworthy: Boolean
        get() = !flaggedLowConfidence && unknownOrNonComparableCount == 0
}

object ConfidenceAggregator {
    /**
     * Summarizes the confidence that matters for review: the critical fields when any are marked
     * critical, otherwise every field. A missing, unknown or non-comparable critical value keeps the
     * aggregate unknown and flags the item for review.
     */
    fun summarize(
        item: ReviewItem,
        policy: ConfidencePolicy = ConfidencePolicy(),
    ): ReviewItemConfidenceSummary {
        val considered = item.effectiveConfidences()
        val normalized = considered.mapNotNull { it.normalized }
        val unknownOrNonComparable = considered.count { it.normalized == null }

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
        val worstNormalized = worst.normalized
        val hasReportedLow = worstNormalized != null && worstNormalized < policy.lowConfidenceThreshold
        val flagged = unknownOrNonComparable > 0 || hasReportedLow

        return ReviewItemConfidenceSummary(
            worstCritical = worst,
            reportedCount = normalized.size,
            unknownOrNonComparableCount = unknownOrNonComparable,
            meanReportedNormalized = mean,
            hasReportedLowConfidence = hasReportedLow,
            flaggedLowConfidence = flagged,
        )
    }
}
