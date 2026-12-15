package com.universaldocumentstudio.app.data.preprocess

import com.universaldocumentstudio.app.domain.preprocess.DocumentQualityReport
import com.universaldocumentstudio.app.domain.preprocess.ImageProcessingEngineId
import com.universaldocumentstudio.app.domain.preprocess.PlannedOperation
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingOperation
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingParameters
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingPlan
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingPlanner
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingPlannerThresholds
import com.universaldocumentstudio.app.domain.preprocess.QualityReason
import com.universaldocumentstudio.app.domain.preprocess.SkippedOperation
import com.universaldocumentstudio.app.domain.preprocess.formatSignal
import kotlin.math.abs

/**
 * Signal-gated rule-based planner ported from the P0.11 baseline with typed parameters and
 * configurable provisional thresholds. It plans the smallest evidence-backed operation set,
 * records reasons for selected and skipped steps, and never forces preprocessing on GOOD input.
 */
class SignalPreprocessingPlanner(
    private val thresholds: PreprocessingPlannerThresholds = PreprocessingPlannerThresholds(),
) : PreprocessingPlanner {
    override val plannerId: ImageProcessingEngineId =
        ImageProcessingEngineId("signal-preprocessing-planner")

    override val plannerVersion: String = ENGINE_VERSION

    override fun plan(report: DocumentQualityReport): PreprocessingPlan {
        val signals = report.signals
        val operations = ArrayList<PlannedOperation>()
        val skipped = ArrayList<SkippedOperation>()
        val notes = ArrayList<String>()

        if (abs(signals.skewDegrees) > thresholds.minimumDeskewDegrees) {
            if (abs(signals.skewDegrees) <= thresholds.maximumRotationDeskewDegrees) {
                operations += PlannedOperation(
                    PreprocessingOperation.DESKEW,
                    "Baseline angle ${formatSignal(signals.skewDegrees, 2)} degrees exceeds the " +
                        "${formatSignal(thresholds.minimumDeskewDegrees, 2)} degree tolerance.",
                    PreprocessingParameters.Deskew(-signals.skewDegrees),
                )
            } else {
                skipped += SkippedOperation(
                    PreprocessingOperation.DESKEW,
                    "Skew ${formatSignal(signals.skewDegrees, 2)} degrees exceeds the " +
                        "${formatSignal(thresholds.maximumRotationDeskewDegrees, 1)} degree " +
                        "rotation limit; this needs perspective correction, not rotation.",
                )
            }
        } else {
            skipped += SkippedOperation(
                PreprocessingOperation.DESKEW,
                "Skew within tolerance (${formatSignal(signals.skewDegrees, 2)} degrees).",
            )
        }

        if (signals.illuminationSpread > thresholds.illuminationSpread ||
            signals.illuminationUniformity < thresholds.illuminationUniformityBelow
        ) {
            operations += PlannedOperation(
                PreprocessingOperation.ILLUMINATION_NORMALIZATION,
                "Background spread ${signals.illuminationSpread.toInt()} luma units " +
                    "(${(signals.illuminationUniformity * 100).toInt()}% uniformity).",
                PreprocessingParameters.IlluminationNormalization(
                    blockSize = thresholds.illuminationBlockSize,
                    targetBackground = thresholds.illuminationTargetBackground,
                ),
            )
        } else {
            skipped += SkippedOperation(
                PreprocessingOperation.ILLUMINATION_NORMALIZATION,
                "Illumination already even (spread ${signals.illuminationSpread.toInt()}).",
            )
        }

        if (signals.noiseSigma > thresholds.noiseDenoiseAbove) {
            operations += PlannedOperation(
                PreprocessingOperation.MEDIAN_DENOISE,
                "Noise estimate ${formatSignal(signals.noiseSigma, 1)} exceeds " +
                    "${formatSignal(thresholds.noiseDenoiseAbove, 1)} luma units.",
                PreprocessingParameters.MedianDenoise,
            )
        }

        if (signals.contrast < thresholds.contrastStretchBelow) {
            operations += PlannedOperation(
                PreprocessingOperation.CONTRAST_STRETCH,
                "Contrast ${signals.contrast.toInt()} below the " +
                    "${thresholds.contrastStretchBelow.toInt()} target.",
                PreprocessingParameters.ContrastStretch(
                    lowPercentile = thresholds.contrastLowPercentile,
                    highPercentile = thresholds.contrastHighPercentile,
                ),
            )
        } else {
            skipped += SkippedOperation(
                PreprocessingOperation.CONTRAST_STRETCH,
                "Contrast ${signals.contrast.toInt()} already sufficient; stretching would clip.",
            )
        }

        val sharpnessIsLow = signals.relativeSharpness < thresholds.unsharpBelowRelativeSharpness
        val noisy = signals.noiseSigma > thresholds.noiseDenoiseAbove
        if (sharpnessIsLow && !noisy) {
            operations += PlannedOperation(
                PreprocessingOperation.UNSHARP_MASK,
                "Relative sharpness ${formatSignal(signals.relativeSharpness, 4)} is below " +
                    "${formatSignal(thresholds.unsharpBelowRelativeSharpness, 2)} and noise is low.",
                PreprocessingParameters.UnsharpMask(thresholds.unsharpAmount),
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

        if (signals.contrast < thresholds.contrastStretchBelow) {
            notes +=
                "Sauvola binarization may be generated for the recognizer only; the grey " +
                    "variant remains the user-visible image."
        }
        if (signals.reasons.contains(QualityReason.LOW_RESOLUTION)) {
            notes +=
                "Resolution is low; no upscaling is planned because there is no evidence " +
                    "that interpolation restores text height information."
        }
        if (signals.reasons.contains(QualityReason.UNEVEN_ILLUMINATION) &&
            signals.illuminationUniformity < 0.5
        ) {
            notes +=
                "A strong shadow gradient may hide text; normalization can raise noise in dark " +
                    "regions and must be checked visually."
        }

        val recognitionBinarization =
            if (signals.contrast < thresholds.contrastStretchBelow) thresholds.binarization else null

        return PreprocessingPlan(
            operations = operations,
            skipped = skipped,
            recognitionBinarization = recognitionBinarization,
            notes = notes,
            sourceGrade = signals.grade,
            sourceReasons = signals.reasons,
            plannerId = plannerId,
            plannerVersion = plannerVersion,
        )
    }

    companion object {
        const val ENGINE_VERSION: String = "1"
    }
}
