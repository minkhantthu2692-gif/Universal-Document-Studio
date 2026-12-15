package com.universaldocumentstudio.app.domain.math

import java.io.File

data class MathRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    init {
        require(left >= 0) { "left must not be negative" }
        require(top >= 0) { "top must not be negative" }
        require(right > left) { "right must be greater than left" }
        require(bottom > top) { "bottom must be greater than top" }
    }

    val width: Int get() = right - left
    val height: Int get() = bottom - top

    companion object {
        fun of(x: Int, y: Int, width: Int, height: Int): MathRect =
            MathRect(x, y, x + width, y + height)
    }
}

@JvmInline
value class MathEngineId(val value: String) {
    init {
        require(value.isNotBlank()) { "engine id must not be blank" }
        require(value.length <= 80) { "engine id must be at most 80 characters" }
    }
}

enum class MathConfidenceScale { PROBABILITY_0_1, PERCENT_0_100 }

sealed interface MathConfidence {
    data object Unknown : MathConfidence

    data class Reported(val value: Float, val scale: MathConfidenceScale) : MathConfidence {
        init {
            require(value.isFinite()) { "confidence must be finite" }
            val maximum = when (scale) {
                MathConfidenceScale.PROBABILITY_0_1 -> 1f
                MathConfidenceScale.PERCENT_0_100 -> 100f
            }
            require(value in 0f..maximum) { "confidence must be within its scale" }
        }
    }
}

data class MathSourceMapping(
    val sourcePageIndex: Int?,
    val sourceRegionId: String?,
    val crop: MathRect,
    val sourceChecksumSha256: String,
) {
    init {
        require(sourcePageIndex == null || sourcePageIndex >= 0) {
            "sourcePageIndex must not be negative"
        }
        require(sourceRegionId == null || sourceRegionId.isNotBlank()) {
            "sourceRegionId must not be blank"
        }
        require(sourceRegionId == null || sourceRegionId.length <= 128) {
            "sourceRegionId must be at most 128 characters"
        }
        require(sourceChecksumSha256.matches(Regex("[0-9a-f]{64}"))) {
            "sourceChecksumSha256 must be a lowercase SHA-256"
        }
    }
}

enum class MathExpressionStatus {
    DETECTED,
    RECOGNIZED,
    INFERRED,
    UNCERTAIN,
    UNREADABLE,
    UNSUPPORTED,
}

data class MathExpressionResult(
    val id: Int,
    val source: MathSourceMapping,
    val status: MathExpressionStatus,
    val latex: String? = null,
    val confidence: MathConfidence = MathConfidence.Unknown,
) {
    init {
        require(id >= 0) { "id must not be negative" }
        require(latex == null || latex.isNotBlank()) { "latex must not be blank" }
        require(latex == null || latex.length <= MAX_LATEX_LENGTH) {
            "latex must be at most $MAX_LATEX_LENGTH characters"
        }
        require(status == MathExpressionStatus.RECOGNIZED || latex == null) {
            "only recognized expressions may carry LaTeX"
        }
    }

    companion object {
        const val MAX_LATEX_LENGTH: Int = 8_000
    }
}

enum class MathUnsupportedFeature {
    SYMBOL_RECOGNITION,
    LATEX_GENERATION,
    INLINE_MATH,
    MATRIX_RECOGNITION,
    MULTILINE_DERIVATION,
    HANDWRITTEN_MATH,
    WIDE_OPERATOR_LAYOUT,
    CALIBRATED_CONFIDENCE,
}

enum class MathUnsupportedReason {
    RECOGNIZER_NOT_IMPLEMENTED,
    ENGINE_UNAVAILABLE,
    MODEL_NOT_AVAILABLE,
}

enum class MathFailureReason {
    IMAGE_MISSING,
    IMAGE_NOT_A_FILE,
    IMAGE_EMPTY,
    IMAGE_TOO_LARGE,
    IMAGE_DECODE_FAILED,
    CROP_OUTSIDE_SOURCE,
    CROP_TOO_SMALL,
    CROP_TOO_LARGE,
    OUTPUT_TOO_LARGE,
    IO_ERROR,
    UNKNOWN,
}

data class MathRecognitionLimits(
    val maxImageBytes: Long = 64L * 1024 * 1024,
    val maxDimensionPx: Int = 12_000,
    val maxPixelCount: Long = 8_000_000L,
    val maxExpressions: Int = 2_000,
    val maxResultDetailLength: Int = 200,
) {
    init {
        require(maxImageBytes > 0) { "maxImageBytes must be positive" }
        require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }
        require(maxPixelCount > 0) { "maxPixelCount must be positive" }
        require(maxExpressions > 0) { "maxExpressions must be positive" }
        require(maxResultDetailLength in 1..1_000) {
            "maxResultDetailLength must be within 1..1000"
        }
    }
}

data class MathRecognitionRequest(
    val imageFile: File,
    val crop: MathRect,
    val sourcePageIndex: Int? = null,
    val sourceRegionId: String? = null,
)

data class MathRecognitionEngineRequest(
    val imageFile: File,
    val sourceMapping: MathSourceMapping,
    val limits: MathRecognitionLimits,
)

data class MathRecognitionResult(
    val expressions: List<MathExpressionResult>,
    val engine: MathEngineId,
    val engineVersion: String?,
    val unsupportedFeatures: Set<MathUnsupportedFeature>,
    val confidence: MathConfidence = MathConfidence.Unknown,
) {
    init {
        require(engineVersion == null || engineVersion.length <= 80) {
            "engineVersion must be at most 80 characters"
        }
        require(expressions.map { it.id }.size == expressions.map { it.id }.toSet().size) {
            "expression ids must be unique"
        }
    }
}

sealed interface MathRecognitionOutcome {
    data class Success(val result: MathRecognitionResult) : MathRecognitionOutcome

    data class Unsupported(
        val reason: MathUnsupportedReason,
        val detail: String? = null,
    ) : MathRecognitionOutcome {
        init {
            require(detail == null || detail.length <= 200) {
                "detail must be at most 200 characters"
            }
        }
    }

    data class Failure(
        val reason: MathFailureReason,
        val detail: String? = null,
    ) : MathRecognitionOutcome {
        init {
            require(detail == null || detail.length <= 200) {
                "detail must be at most 200 characters"
            }
        }
    }
}
