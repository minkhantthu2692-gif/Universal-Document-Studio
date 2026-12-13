package com.universaldocumentstudio.app.spike.image

import kotlin.math.abs

/** Operations the planner can select. Each maps to one [PreprocessingOps] function. */
enum class PreprocessingOperation {
    DESKEW,
    ILLUMINATION_NORMALIZATION,
    MEDIAN_DENOISE,
    CONTRAST_STRETCH,
    UNSHARP_MASK,
}

data class PlannedOperation(
    val operation: PreprocessingOperation,
    val reason: String,
    val parameters: Map<String, Double> = emptyMap(),
)

data class SkippedOperation(val operation: PreprocessingOperation, val reason: String)

data class PreprocessingPlan(
    val operations: List<PlannedOperation>,
    val skipped: List<SkippedOperation>,
    /** Sauvola is offered only as a recognition input variant, never as a preview/export image. */
    val binarizationVariantRecommended: Boolean,
    val notes: List<String>,
)

/**
 * Signal-gated planner. It selects the smallest set of operations that measured signals justify,
 * records why each step was taken or skipped, and refuses combinations this spike has no evidence
 * for. It is not trained and no rule is applied to every document.
 */
object PreprocessingPlanner {
    private const val MIN_DESKEW_DEGREES = 0.5
    private const val MAX_ROTATION_DESKEW_DEGREES = 8.0
    private const val CONTRAST_STRETCH_BELOW = 55.0
    private const val NOISE_DENOISE_ABOVE = 5.5
    private const val UNSHARP_BELOW_RELATIVE_SHARPNESS = 0.15

    fun plan(signals: DocumentQualitySignals): PreprocessingPlan {
        val operations = ArrayList<PlannedOperation>()
        val skipped = ArrayList<SkippedOperation>()
        val notes = ArrayList<String>()

        if (abs(signals.skewDegrees) > MIN_DESKEW_DEGREES) {
            if (abs(signals.skewDegrees) <= MAX_ROTATION_DESKEW_DEGREES) {
                operations += PlannedOperation(
                    PreprocessingOperation.DESKEW,
                    "Baseline angle ${signals.skewDegrees} degrees exceeds the " +
                        "$MIN_DESKEW_DEGREES degree tolerance.",
                    mapOf("degrees" to -signals.skewDegrees),
                )
            } else {
                skipped += SkippedOperation(
                    PreprocessingOperation.DESKEW,
                    "Skew ${signals.skewDegrees} degrees exceeds the 8 degree rotation limit; " +
                        "this needs perspective correction, not rotation.",
                )
            }
        } else {
            skipped += SkippedOperation(
                PreprocessingOperation.DESKEW,
                "Skew within tolerance (${signals.skewDegrees} degrees).",
            )
        }

        if (signals.illuminationSpread > 42.0 || signals.illuminationUniformity < 0.75) {
            operations += PlannedOperation(
                PreprocessingOperation.ILLUMINATION_NORMALIZATION,
                "Background spread ${signals.illuminationSpread.toInt()} luma units " +
                    "(${(signals.illuminationUniformity * 100).toInt()}% uniformity).",
                mapOf("blockSize" to 32.0, "targetBackground" to 235.0),
            )
        } else {
            skipped += SkippedOperation(
                PreprocessingOperation.ILLUMINATION_NORMALIZATION,
                "Illumination already even (spread ${signals.illuminationSpread.toInt()}).",
            )
        }

        if (signals.noiseSigma > NOISE_DENOISE_ABOVE) {
            operations += PlannedOperation(
                PreprocessingOperation.MEDIAN_DENOISE,
                "Noise estimate ${"%.1f".format(signals.noiseSigma)} exceeds " +
                    "$NOISE_DENOISE_ABOVE luma units.",
                emptyMap(),
            )
        }

        if (signals.contrast < CONTRAST_STRETCH_BELOW) {
            operations += PlannedOperation(
                PreprocessingOperation.CONTRAST_STRETCH,
                "Contrast ${signals.contrast.toInt()} below the " +
                    "${CONTRAST_STRETCH_BELOW.toInt()} target.",
                mapOf("lowPercentile" to 2.0, "highPercentile" to 98.0),
            )
        } else {
            skipped += SkippedOperation(
                PreprocessingOperation.CONTRAST_STRETCH,
                "Contrast ${signals.contrast.toInt()} already sufficient; stretching would clip.",
            )
        }

        val sharpnessIsLow = signals.relativeSharpness < UNSHARP_BELOW_RELATIVE_SHARPNESS
        val noisy = signals.noiseSigma > NOISE_DENOISE_ABOVE
        if (sharpnessIsLow && !noisy) {
            operations += PlannedOperation(
                PreprocessingOperation.UNSHARP_MASK,
                "Relative sharpness ${"%.4f".format(signals.relativeSharpness)} is below " +
                    "$UNSHARP_BELOW_RELATIVE_SHARPNESS and noise is low.",
                mapOf("amount" to 0.6),
            )
        } else if (sharpnessIsLow && noisy) {
            skipped += SkippedOperation(
                PreprocessingOperation.UNSHARP_MASK,
                "Image is blurred but noisy; unsharp would amplify the noise after denoise.",
            )
        } else {
            skipped += SkippedOperation(
                PreprocessingOperation.UNSHARP_MASK,
                "Image is acceptably sharp; sharpening would damage thin Myanmar marks.",
            )
        }

        if (signals.contrast < CONTRAST_STRETCH_BELOW) {
            notes +=
                "Sauvola binarization may be generated for the recognizer only; the grey " +
                "variant remains the user-visible image."
        }
        if (signals.reasons.contains(QualityReason.LOW_RESOLUTION)) {
            notes +=
                "Resolution is low; no upscaling is planned because this spike has no evidence " +
                "that interpolation restores text height information."
        }
        if (signals.reasons.contains(QualityReason.UNEVEN_ILLUMINATION) &&
            signals.illuminationUniformity < 0.5
        ) {
            notes +=
                "A strong shadow gradient may hide text; normalization can raise noise in dark " +
                "regions and must be checked visually."
        }

        return PreprocessingPlan(
            operations = operations,
            skipped = skipped,
            binarizationVariantRecommended = signals.contrast < CONTRAST_STRETCH_BELOW,
            notes = notes,
        )
    }
}

/** Result of applying a plan: a grey variant plus an optional recognition-only binary variant. */
data class PreprocessedVariant(
    val image: LumaImage,
    val applied: List<PreprocessingOperation>,
    val binarizedForRecognition: LumaImage?,
) {
    init {
        require(applied.size == applied.distinct().size) { "each operation is applied at most once" }
    }
}

object PreprocessingPipeline {
    fun apply(image: LumaImage, plan: PreprocessingPlan): PreprocessedVariant {
        var current = image
        val applied = ArrayList<PreprocessingOperation>(plan.operations.size)
        plan.operations.forEach { planned ->
            current = when (planned.operation) {
                PreprocessingOperation.DESKEW -> {
                    val degrees = planned.parameters["degrees"] ?: 0.0
                    PreprocessingOps.rotateClockwise(current, degrees)
                }
                PreprocessingOperation.ILLUMINATION_NORMALIZATION -> {
                    val blockSize = planned.parameters["blockSize"]?.toInt() ?: 32
                    val target = planned.parameters["targetBackground"]?.toInt() ?: 235
                    PreprocessingOps.normalizeIllumination(current, blockSize, target)
                }
                PreprocessingOperation.MEDIAN_DENOISE -> PreprocessingOps.medianDenoise(current)
                PreprocessingOperation.CONTRAST_STRETCH -> {
                    val low = planned.parameters["lowPercentile"] ?: 2.0
                    val high = planned.parameters["highPercentile"] ?: 98.0
                    PreprocessingOps.percentileStretch(current, low, high)
                }
                PreprocessingOperation.UNSHARP_MASK -> {
                    val amount = planned.parameters["amount"] ?: 0.6
                    PreprocessingOps.unsharpMask(current, amount)
                }
            }
            applied += planned.operation
        }
        return PreprocessedVariant(
            image = current,
            applied = applied,
            binarizedForRecognition =
                if (plan.binarizationVariantRecommended) PreprocessingOps.sauvolaBinarize(current) else null,
        )
    }
}
