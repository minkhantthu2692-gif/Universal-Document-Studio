package com.universaldocumentstudio.app.domain.preprocess

import java.util.Locale
import kotlin.math.abs

/**
 * Immutable 8-bit grayscale image used by the pure-Kotlin quality/preprocessing engines.
 *
 * Pixels are row-major, one unsigned byte per pixel. Every preprocessing operation returns a new
 * image; the source instance is never mutated.
 */
class GrayscaleImage private constructor(
    val width: Int,
    val height: Int,
    private val luma: ByteArray,
) {
    init {
        require(width > 0) { "width must be positive" }
        require(height > 0) { "height must be positive" }
        require(luma.size == width * height) { "pixel buffer does not match dimensions" }
    }

    fun pixelAt(x: Int, y: Int): Int {
        require(x in 0 until width) { "x out of bounds" }
        require(y in 0 until height) { "y out of bounds" }
        return luma[y * width + x].toInt() and 0xFF
    }

    fun copyPixels(): ByteArray = luma.copyOf()

    fun contentEquals(other: GrayscaleImage): Boolean =
        width == other.width && height == other.height && luma.contentEquals(other.luma)

    /** Internal read-only view used by engine implementations; callers must not mutate it. */
    internal fun lumaBytesReadOnly(): ByteArray = luma

    companion object {
        fun ofLuma(width: Int, height: Int, luma: IntArray): GrayscaleImage {
            require(luma.size == width * height) { "pixel buffer does not match dimensions" }
            return GrayscaleImage(
                width,
                height,
                ByteArray(luma.size) { luma[it].coerceIn(0, 255).toByte() },
            )
        }

        fun ofBytes(width: Int, height: Int, luma: ByteArray): GrayscaleImage {
            require(luma.size == width * height) { "pixel buffer does not match dimensions" }
            return GrayscaleImage(width, height, luma.copyOf())
        }

        internal fun fromOwnedBytes(width: Int, height: Int, luma: ByteArray): GrayscaleImage =
            GrayscaleImage(width, height, luma)
    }
}

/** Operations the planner can select, listed in canonical pipeline order. */
enum class PreprocessingOperation {
    DESKEW,
    ILLUMINATION_NORMALIZATION,
    MEDIAN_DENOISE,
    CONTRAST_STRETCH,
    UNSHARP_MASK,
}

/** Typed, bounded parameters for one preprocessing operation. */
sealed interface PreprocessingParameters {
    data class Deskew(val degrees: Double) : PreprocessingParameters {
        init {
            require(degrees.isFinite()) { "deskew degrees must be finite" }
            require(abs(degrees) <= MAX_DESKEW_DEGREES) {
                "deskew degrees must be within +/-$MAX_DESKEW_DEGREES"
            }
        }

        companion object {
            const val MAX_DESKEW_DEGREES: Double = 8.0
        }
    }

    data class IlluminationNormalization(
        val blockSize: Int = 32,
        val targetBackground: Int = 235,
    ) : PreprocessingParameters {
        init {
            require(blockSize >= 8) { "blockSize must be at least 8" }
            require(targetBackground in 1..255) { "targetBackground must be within 1..255" }
        }
    }

    data object MedianDenoise : PreprocessingParameters

    data class ContrastStretch(
        val lowPercentile: Double = 2.0,
        val highPercentile: Double = 98.0,
    ) : PreprocessingParameters {
        init {
            require(lowPercentile.isFinite() && highPercentile.isFinite()) {
                "percentiles must be finite"
            }
            require(lowPercentile in 0.0..100.0 && highPercentile in 0.0..100.0) {
                "percentiles must be within 0..100"
            }
            require(lowPercentile < highPercentile) { "percentiles must be ordered" }
        }
    }

    data class UnsharpMask(val amount: Double = 0.6) : PreprocessingParameters {
        init {
            require(amount.isFinite()) { "amount must be finite" }
            require(amount in 0.0..MAX_UNSHARP_AMOUNT) {
                "amount must be within 0..$MAX_UNSHARP_AMOUNT"
            }
        }

        companion object {
            const val MAX_UNSHARP_AMOUNT: Double = 2.0
        }
    }
}

data class BinarizationParameters(
    val window: Int = 25,
    val k: Double = 0.2,
    val dynamicRange: Double = 128.0,
) {
    init {
        require(window >= 3 && window % 2 == 1) { "window must be an odd number >= 3" }
        require(k.isFinite() && k in 0.0..1.0) { "k must be within 0..1" }
        require(dynamicRange.isFinite() && dynamicRange > 0.0) {
            "dynamicRange must be finite and positive"
        }
    }
}

/** Configurable provisional thresholds for the rule-based planner (P0.11 defaults). */
data class PreprocessingPlannerThresholds(
    val minimumDeskewDegrees: Double = 0.5,
    val maximumRotationDeskewDegrees: Double = 8.0,
    val contrastStretchBelow: Double = 55.0,
    val noiseDenoiseAbove: Double = 5.5,
    val unsharpBelowRelativeSharpness: Double = 0.15,
    val illuminationSpread: Double = 42.0,
    val illuminationUniformityBelow: Double = 0.75,
    val illuminationBlockSize: Int = 32,
    val illuminationTargetBackground: Int = 235,
    val contrastLowPercentile: Double = 2.0,
    val contrastHighPercentile: Double = 98.0,
    val unsharpAmount: Double = 0.6,
    val binarization: BinarizationParameters = BinarizationParameters(),
) {
    init {
        require(minimumDeskewDegrees.isFinite() && minimumDeskewDegrees >= 0.0) {
            "minimumDeskewDegrees must be finite and non-negative"
        }
        require(maximumRotationDeskewDegrees.isFinite() &&
            maximumRotationDeskewDegrees >= minimumDeskewDegrees) {
            "maximumRotationDeskewDegrees must be finite and at least minimumDeskewDegrees"
        }
        require(maximumRotationDeskewDegrees <= PreprocessingParameters.Deskew.MAX_DESKEW_DEGREES) {
            "maximumRotationDeskewDegrees must stay within the engine deskew limit"
        }
        require(contrastStretchBelow.isFinite() && contrastStretchBelow >= 0.0) {
            "contrastStretchBelow must be finite and non-negative"
        }
        require(noiseDenoiseAbove.isFinite() && noiseDenoiseAbove >= 0.0) {
            "noiseDenoiseAbove must be finite and non-negative"
        }
        require(unsharpBelowRelativeSharpness.isFinite() && unsharpBelowRelativeSharpness >= 0.0) {
            "unsharpBelowRelativeSharpness must be finite and non-negative"
        }
        require(illuminationSpread.isFinite() && illuminationSpread >= 0.0) {
            "illuminationSpread must be finite and non-negative"
        }
        require(illuminationUniformityBelow.isFinite() && illuminationUniformityBelow in 0.0..1.0) {
            "illuminationUniformityBelow must be within 0..1"
        }
        require(illuminationBlockSize >= 8) { "illuminationBlockSize must be at least 8" }
        require(illuminationTargetBackground in 1..255) {
            "illuminationTargetBackground must be within 1..255"
        }
        // Validate the remaining parameters through their value types.
        PreprocessingParameters.ContrastStretch(contrastLowPercentile, contrastHighPercentile)
        PreprocessingParameters.UnsharpMask(unsharpAmount)
    }
}

data class PlannedOperation(
    val operation: PreprocessingOperation,
    val reason: String,
    val parameters: PreprocessingParameters,
) {
    init {
        require(reason.isNotBlank()) { "reason must not be blank" }
        require(reason.length <= MAX_REASON_LENGTH) {
            "reason must be at most $MAX_REASON_LENGTH characters"
        }
        val expected = when (operation) {
            PreprocessingOperation.DESKEW -> PreprocessingParameters.Deskew::class
            PreprocessingOperation.ILLUMINATION_NORMALIZATION ->
                PreprocessingParameters.IlluminationNormalization::class
            PreprocessingOperation.MEDIAN_DENOISE -> PreprocessingParameters.MedianDenoise::class
            PreprocessingOperation.CONTRAST_STRETCH ->
                PreprocessingParameters.ContrastStretch::class
            PreprocessingOperation.UNSHARP_MASK -> PreprocessingParameters.UnsharpMask::class
        }
        require(parameters::class == expected) {
            "parameters ${parameters::class.simpleName} do not match operation $operation"
        }
    }
}

data class SkippedOperation(val operation: PreprocessingOperation, val reason: String) {
    init {
        require(reason.isNotBlank()) { "reason must not be blank" }
        require(reason.length <= MAX_REASON_LENGTH) {
            "reason must be at most $MAX_REASON_LENGTH characters"
        }
    }
}

/**
 * Immutable, signal-gated preprocessing plan with provenance and explicit binarization decision.
 *
 * [recognitionBinarization] is non-null only when a black/white variant is offered for recognizer
 * input; the grey variant remains the user-visible image.
 */
data class PreprocessingPlan(
    val operations: List<PlannedOperation>,
    val skipped: List<SkippedOperation>,
    val recognitionBinarization: BinarizationParameters?,
    val notes: List<String>,
    val sourceGrade: QualityGrade,
    val sourceReasons: List<QualityReason>,
    val plannerId: ImageProcessingEngineId,
    val plannerVersion: String,
) {
    init {
        require(plannerVersion.isNotBlank() && plannerVersion.length <= MAX_ENGINE_VERSION_LENGTH) {
            "plannerVersion must be non-blank and at most $MAX_ENGINE_VERSION_LENGTH characters"
        }
        require(operations.map { it.operation }.distinct().size == operations.size) {
            "each operation may be planned at most once"
        }
        require(operations.map { it.operation.ordinal }.zipWithNext().all { (a, b) -> a < b }) {
            "planned operations must follow canonical pipeline order"
        }
        require(skipped.map { it.operation }.distinct().size == skipped.size) {
            "each skipped operation may appear at most once"
        }
        val planned = operations.map { it.operation }.toSet()
        require(skipped.none { it.operation in planned }) {
            "an operation cannot be both planned and skipped"
        }
        require(sourceReasons.distinct().size == sourceReasons.size) {
            "sourceReasons must be unique"
        }
        require(notes.all { it.length <= MAX_REASON_LENGTH }) {
            "notes must be at most $MAX_REASON_LENGTH characters"
        }
    }
}

enum class VariantRole {
    GREY,
    RECOGNITION_BINARY,
}

enum class VariantColorSpace {
    LUMA_8,
    BINARY_8,
}

/** Non-destructive generated image variant with complete provenance metadata. */
data class ProcessedImageVariant(
    val variantId: String,
    val role: VariantRole,
    val colorSpace: VariantColorSpace,
    val image: GrayscaleImage,
    val checksumSha256: String,
    val sourceChecksumSha256: String,
    val operations: List<PlannedOperation>,
    val binarization: BinarizationParameters?,
    val plannerId: ImageProcessingEngineId,
    val plannerVersion: String,
    val processorId: ImageProcessingEngineId,
    val processorVersion: String,
    val createdAtEpochMillis: Long,
) {
    init {
        require(variantId.isNotBlank() && variantId.length <= MAX_VARIANT_ID_LENGTH) {
            "variantId must be non-blank and at most $MAX_VARIANT_ID_LENGTH characters"
        }
        require(checksumSha256.matches(SHA256_PATTERN)) {
            "checksumSha256 must be a lowercase 64-character hex digest"
        }
        require(sourceChecksumSha256.matches(SHA256_PATTERN)) {
            "sourceChecksumSha256 must be a lowercase 64-character hex digest"
        }
        require(operations.map { it.operation }.distinct().size == operations.size) {
            "operations must not repeat"
        }
        require(plannerVersion.isNotBlank() && plannerVersion.length <= MAX_ENGINE_VERSION_LENGTH) {
            "plannerVersion is invalid"
        }
        require(processorVersion.isNotBlank() && processorVersion.length <= MAX_ENGINE_VERSION_LENGTH) {
            "processorVersion is invalid"
        }
        require(createdAtEpochMillis >= 0L) { "createdAtEpochMillis must not be negative" }
        when (role) {
            VariantRole.GREY -> {
                require(colorSpace == VariantColorSpace.LUMA_8) { "grey variants use LUMA_8" }
                require(binarization == null) { "grey variants must not carry binarization" }
            }
            VariantRole.RECOGNITION_BINARY -> {
                require(colorSpace == VariantColorSpace.BINARY_8) {
                    "recognition binary variants use BINARY_8"
                }
                require(binarization != null) {
                    "recognition binary variants require binarization parameters"
                }
            }
        }
    }

    companion object {
        const val MAX_VARIANT_ID_LENGTH: Int = 120
        private val SHA256_PATTERN = Regex("[0-9a-f]{64}")
    }
}

/** Capabilities the P2.9 preprocessing engine explicitly does not provide. */
enum class PreprocessingUnsupportedFeature {
    ORIENTATION_OR_BOUNDARY_DETECTION,
    PERSPECTIVE_OR_DEWARP,
    UPSCALING_OR_SUPER_RESOLUTION,
    REGION_SPECIFIC_VARIANTS,
    CALIBRATED_BENEFIT_PREDICTION,
}

/** Successful non-destructive variant generation for one source image and plan. */
data class PreprocessedVariants(
    val plan: PreprocessingPlan,
    val greyVariant: ProcessedImageVariant,
    val recognitionBinaryVariant: ProcessedImageVariant?,
    val unsupportedFeatures: Set<PreprocessingUnsupportedFeature>,
) {
    init {
        require(greyVariant.role == VariantRole.GREY) { "greyVariant must have role GREY" }
        require(recognitionBinaryVariant == null ||
            recognitionBinaryVariant.role == VariantRole.RECOGNITION_BINARY) {
            "recognitionBinaryVariant must have role RECOGNITION_BINARY"
        }
        require(greyVariant.operations == plan.operations) {
            "grey variant operations must match the plan"
        }
        require(recognitionBinaryVariant == null ||
            recognitionBinaryVariant.operations == plan.operations) {
            "binary variant operations must match the plan"
        }
        require((recognitionBinaryVariant != null) == (plan.recognitionBinarization != null)) {
            "a recognition binary variant is produced exactly when the plan requests one"
        }
        if (recognitionBinaryVariant != null) {
            require(recognitionBinaryVariant.binarization == plan.recognitionBinarization) {
                "binary variant binarization must match the plan"
            }
        }
        val grey = greyVariant.image
        val binary = recognitionBinaryVariant?.image
        if (binary != null) {
            require(grey.width == binary.width && grey.height == binary.height) {
                "variants must share source dimensions"
            }
        }
    }
}

enum class PreprocessingUnsupportedReason {
    /** The preprocessing engine cannot run on this device. */
    ENGINE_UNAVAILABLE,
}

enum class PreprocessingFailureReason {
    IMAGE_MISSING,
    IMAGE_NOT_A_FILE,
    IMAGE_EMPTY,
    IMAGE_TOO_LARGE,
    IMAGE_DECODE_FAILED,
    INVALID_PLAN,
    OUTPUT_TOO_LARGE,
    IO_ERROR,
    UNKNOWN,
}

/** Typed outcome of preprocessing variant generation. */
sealed interface PreprocessingOutcome {
    data class Success(val variants: PreprocessedVariants) : PreprocessingOutcome

    data class Unsupported(
        val reason: PreprocessingUnsupportedReason,
        val detail: String? = null,
    ) : PreprocessingOutcome {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    data class Failure(
        val reason: PreprocessingFailureReason,
        val detail: String? = null,
    ) : PreprocessingOutcome {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    companion object {
        const val MAX_DETAIL_LENGTH: Int = QualityAssessmentOutcome.MAX_DETAIL_LENGTH
    }
}

internal fun formatSignal(value: Double, decimals: Int): String =
    String.format(Locale.ROOT, "%.${decimals}f", value)
