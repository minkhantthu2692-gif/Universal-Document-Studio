package com.universaldocumentstudio.app.domain.preprocess

/** Identifies a replaceable quality/preprocessing engine without leaking implementation types. */
@JvmInline
value class ImageProcessingEngineId(val value: String) {
    init {
        require(value.isNotBlank()) { "engine id must not be blank" }
        require(value.length <= MAX_ENGINE_ID_LENGTH) {
            "engine id must be at most $MAX_ENGINE_ID_LENGTH characters"
        }
    }

    companion object {
        const val MAX_ENGINE_ID_LENGTH: Int = 80
    }
}

/**
 * Resource bounds for quality assessment and preprocessing.
 *
 * Oversized images are rejected rather than silently downscaled, so coordinates stay exact and
 * working buffers stay bounded.
 */
data class PreprocessLimits(
    val maxImageBytes: Long = 64L * 1024 * 1024,
    val maxDimensionPx: Int = 12_000,
    val maxPixelCount: Long = 8_000_000L,
) {
    init {
        require(maxImageBytes > 0) { "maxImageBytes must be positive" }
        require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }
        require(maxPixelCount > 0) { "maxPixelCount must be positive" }
    }
}

internal const val MAX_ENGINE_VERSION_LENGTH: Int = 80
internal const val MAX_REASON_LENGTH: Int = 500

/** Coarse quality grade. Not a percentage; [DocumentQualitySignals.reasons] explains it. */
enum class QualityGrade {
    GOOD,
    USABLE,
    DEGRADED,
    POOR,
    UNREADABLE,
}

/** Named degradation reasons surfaced to callers, never inferred from document text. */
enum class QualityReason {
    LOW_CONTRAST,
    BLUR,
    NOISE,
    UNEVEN_ILLUMINATION,
    SKEW,
    LOW_RESOLUTION,
    POSSIBLE_CLIPPING,
}

/** Capabilities the quality assessor explicitly does not provide. */
enum class QualityUnsupportedSignal {
    GLARE_OR_REFLECTION_DETECTION,
    PERSPECTIVE_OR_CURVATURE_DETECTION,
    DOCUMENT_BOUNDARY_DETECTION,
    EFFECTIVE_TEXT_HEIGHT_MEASUREMENT,
    SCRIPT_OR_HANDWRITING_CLASSIFICATION,
    CONTENT_TYPE_CLASSIFICATION,
    CALIBRATED_CONFIDENCE,
}

/**
 * Configurable provisional thresholds carried from the P0.11 spike. They are calibrated only on
 * the synthetic committed corpus and must be re-calibrated on real captures before shipping.
 */
data class DocumentQualityThresholds(
    val goodContrast: Double = 50.0,
    val usableContrast: Double = 32.0,
    val poorContrast: Double = 16.0,
    val goodRelativeSharpness: Double = 0.30,
    val usableRelativeSharpness: Double = 0.12,
    val blurRelativeSharpness: Double = 0.15,
    val noiseSigma: Double = 5.0,
    val illuminationSpread: Double = 42.0,
    val skewDegrees: Double = 0.5,
    val minimumShortSidePx: Int = 400,
) {
    init {
        require(goodContrast.isFinite() && usableContrast.isFinite() && poorContrast.isFinite()) {
            "contrast thresholds must be finite"
        }
        require(goodContrast > usableContrast) {
            "goodContrast must be greater than usableContrast"
        }
        require(usableContrast > poorContrast && poorContrast > 0.0) {
            "contrast thresholds must be positive and ordered"
        }
        require(
            goodRelativeSharpness.isFinite() && usableRelativeSharpness.isFinite() &&
                blurRelativeSharpness.isFinite(),
        ) { "sharpness thresholds must be finite" }
        require(
            goodRelativeSharpness > 0.0 && usableRelativeSharpness > 0.0 &&
                blurRelativeSharpness > 0.0,
        ) { "sharpness thresholds must be positive" }
        require(noiseSigma.isFinite() && noiseSigma >= 0.0) {
            "noiseSigma must be finite and non-negative"
        }
        require(illuminationSpread.isFinite() && illuminationSpread >= 0.0) {
            "illuminationSpread must be finite and non-negative"
        }
        require(skewDegrees.isFinite() && skewDegrees >= 0.0) {
            "skewDegrees must be finite and non-negative"
        }
        require(minimumShortSidePx >= 0) { "minimumShortSidePx must not be negative" }
    }
}

/**
 * Measured quality signals for one image. Values are unit-bearing where possible.
 *
 * Glare, perspective/curvature, boundaries, text height, script/handwriting and content type are
 * deliberately absent and listed in [DocumentQualityReport.unsupportedSignals].
 */
data class DocumentQualitySignals(
    val width: Int,
    val height: Int,
    val meanLuma: Double,
    /** Standard deviation of luma in `0..255`; low values mean flat, faded input. */
    val contrast: Double,
    /** Variance of the 4-neighbour Laplacian; scale-dependent focus measure. */
    val laplacianVariance: Double,
    /** Variance-of-Laplacian divided by luma variance; comparable across exposures. */
    val relativeSharpness: Double,
    /**
     * Background-region noise estimate in luma units: the RMS standard deviation of mostly
     * background blocks. Median over blocks so glyph edges do not imply page-wide noise.
     */
    val noiseSigma: Double,
    /** p90 - p10 of block background luma; large values mean shadows or uneven light. */
    val illuminationSpread: Double,
    /** Background luma p10 / p90; 0.75 or lower indicates a strong shadow gradient. */
    val illuminationUniformity: Double,
    /** Fraction of pixels below their local block threshold. */
    val inkCoverage: Double,
    /** Estimated baseline angle in degrees; positive means text slopes down to the right. */
    val skewDegrees: Double,
    val grade: QualityGrade,
    val reasons: List<QualityReason>,
) {
    init {
        require(width > 0) { "width must be positive" }
        require(height > 0) { "height must be positive" }
        val values = listOf(
            meanLuma,
            contrast,
            laplacianVariance,
            relativeSharpness,
            noiseSigma,
            illuminationSpread,
            illuminationUniformity,
            inkCoverage,
            skewDegrees,
        )
        require(values.all { it.isFinite() }) { "quality signals must be finite" }
        require(meanLuma in 0.0..255.0) { "meanLuma must be within 0..255" }
        require(contrast >= 0.0) { "contrast must not be negative" }
        require(laplacianVariance >= 0.0) { "laplacianVariance must not be negative" }
        require(relativeSharpness >= 0.0) { "relativeSharpness must not be negative" }
        require(noiseSigma >= 0.0) { "noiseSigma must not be negative" }
        require(illuminationSpread >= 0.0) { "illuminationSpread must not be negative" }
        require(illuminationUniformity in 0.0..1.0) {
            "illuminationUniformity must be within 0..1"
        }
        require(inkCoverage in 0.0..1.0) { "inkCoverage must be within 0..1" }
        require(reasons.distinct().size == reasons.size) { "reasons must be unique" }
    }
}

/** Immutable quality result with engine provenance and explicit unsupported capabilities. */
data class DocumentQualityReport(
    val signals: DocumentQualitySignals,
    val assessor: ImageProcessingEngineId,
    val assessorVersion: String,
    val assessedAtEpochMillis: Long,
    val unsupportedSignals: Set<QualityUnsupportedSignal>,
) {
    init {
        require(isValidVersion(assessorVersion)) {
            "assessorVersion must be non-blank and at most $MAX_ENGINE_VERSION_LENGTH characters"
        }
        require(assessedAtEpochMillis >= 0L) { "assessedAtEpochMillis must not be negative" }
    }

    private companion object {
        fun isValidVersion(value: String): Boolean =
            value.isNotBlank() && value.length <= MAX_ENGINE_VERSION_LENGTH
    }
}

enum class QualityUnsupportedReason {
    /** The assessor engine cannot run on this device. */
    ENGINE_UNAVAILABLE,
}

enum class QualityFailureReason {
    IMAGE_MISSING,
    IMAGE_NOT_A_FILE,
    IMAGE_EMPTY,
    IMAGE_TOO_LARGE,
    IMAGE_DECODE_FAILED,
    IO_ERROR,
    UNKNOWN,
}

/** Typed outcome of quality assessment. A failure is never a quality grade. */
sealed interface QualityAssessmentOutcome {
    data class Success(val report: DocumentQualityReport) : QualityAssessmentOutcome

    data class Unsupported(
        val reason: QualityUnsupportedReason,
        val detail: String? = null,
    ) : QualityAssessmentOutcome {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    data class Failure(
        val reason: QualityFailureReason,
        val detail: String? = null,
    ) : QualityAssessmentOutcome {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    companion object {
        const val MAX_DETAIL_LENGTH: Int = 200
    }
}
