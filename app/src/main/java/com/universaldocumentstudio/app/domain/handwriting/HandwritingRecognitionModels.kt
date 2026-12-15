package com.universaldocumentstudio.app.domain.handwriting

import java.io.File

/** Source-image crop. [right] and [bottom] are exclusive. */
data class HandwritingRect(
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
        fun of(x: Int, y: Int, width: Int, height: Int): HandwritingRect =
            HandwritingRect(x, y, x + width, y + height)
    }
}

@JvmInline
value class HandwritingEngineId(val value: String) {
    init {
        require(value.isNotBlank()) { "engine id must not be blank" }
        require(value.length <= 80) { "engine id must be at most 80 characters" }
    }
}

enum class HandwritingConfidenceScale { PROBABILITY_0_1, PERCENT_0_100 }

/**
 * Confidence for handwriting output.
 *
 * [Unknown] is required when an engine does not expose a real score. Callers must not invent one.
 */
sealed interface HandwritingConfidence {
    data object Unknown : HandwritingConfidence

    data class Reported(
        val value: Float,
        val scale: HandwritingConfidenceScale,
    ) : HandwritingConfidence {
        init {
            require(value.isFinite()) { "confidence must be finite" }
            val maximum = when (scale) {
                HandwritingConfidenceScale.PROBABILITY_0_1 -> 1f
                HandwritingConfidenceScale.PERCENT_0_100 -> 100f
            }
            require(value in 0f..maximum) { "confidence must be within its scale" }
        }
    }
}

enum class HandwritingScript {
    LATIN,
    MYANMAR,
    MIXED,
    UNSPECIFIED,
}

enum class HandwritingStyle {
    CURSIVE,
    HAND_PRINTED,
    MIXED_PRINT_AND_HAND,
    UNSPECIFIED,
}

data class HandwritingSourceMapping(
    val sourcePageIndex: Int?,
    val sourceRegionId: String?,
    val crop: HandwritingRect,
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
        require(sourceChecksumSha256.matches(SHA256)) {
            "sourceChecksumSha256 must be a lowercase SHA-256"
        }
    }

    companion object {
        val SHA256: Regex = Regex("[0-9a-f]{64}")
    }
}

/**
 * How a handwriting line should be read.
 *
 * [RECOGNIZED] and [LOW_CONFIDENCE] require an engine-reported score.
 * [UNKNOWN_CONFIDENCE] is text with no score. [UNREADABLE] and [UNSUPPORTED] carry no text.
 * None of these statuses is a calibrated accuracy claim.
 */
enum class HandwritingLineStatus {
    RECOGNIZED,
    LOW_CONFIDENCE,
    UNREADABLE,
    UNKNOWN_CONFIDENCE,
    UNSUPPORTED,
}

data class HandwritingAlternative(
    val text: String,
    val confidence: HandwritingConfidence = HandwritingConfidence.Unknown,
) {
    init {
        require(text.isNotBlank()) { "alternative text must not be blank" }
        require(text.length <= HandwritingLineResult.MAX_TEXT_LENGTH) {
            "alternative text must be at most ${HandwritingLineResult.MAX_TEXT_LENGTH} characters"
        }
    }
}

data class HandwritingLineResult(
    val id: Int,
    val source: HandwritingSourceMapping,
    val status: HandwritingLineStatus,
    val text: String? = null,
    val alternatives: List<HandwritingAlternative> = emptyList(),
    val confidence: HandwritingConfidence = HandwritingConfidence.Unknown,
    val script: HandwritingScript = HandwritingScript.UNSPECIFIED,
    val style: HandwritingStyle = HandwritingStyle.UNSPECIFIED,
) {
    init {
        require(id >= 0) { "id must not be negative" }
        require(text == null || text.isNotBlank()) { "text must not be blank" }
        require(text == null || text.length <= MAX_TEXT_LENGTH) {
            "text must be at most $MAX_TEXT_LENGTH characters"
        }
        require(alternatives.size <= MAX_ALTERNATIVES) {
            "alternatives must be at most $MAX_ALTERNATIVES"
        }
        when (status) {
            HandwritingLineStatus.RECOGNIZED,
            HandwritingLineStatus.LOW_CONFIDENCE,
            -> {
                require(text != null) { "recognized handwriting requires text" }
                require(confidence is HandwritingConfidence.Reported) {
                    "recognized handwriting requires an engine-reported confidence"
                }
            }

            HandwritingLineStatus.UNKNOWN_CONFIDENCE -> {
                require(text != null) { "unknown-confidence handwriting requires text" }
                require(confidence is HandwritingConfidence.Unknown) {
                    "unknown-confidence handwriting must not invent a score"
                }
            }

            HandwritingLineStatus.UNREADABLE,
            HandwritingLineStatus.UNSUPPORTED,
            -> {
                require(text == null) { "unreadable or unsupported handwriting must not carry text" }
                require(alternatives.isEmpty()) {
                    "unreadable or unsupported handwriting must not carry alternatives"
                }
            }
        }
    }

    companion object {
        const val MAX_TEXT_LENGTH: Int = 8_000
        const val MAX_ALTERNATIVES: Int = 32
    }
}

enum class HandwritingUnsupportedFeature {
    LATIN_HANDWRITING,
    MYANMAR_HANDWRITING,
    MIXED_SCRIPT_HANDWRITING,
    CURSIVE_STYLE,
    HAND_PRINTED_STYLE,
    MIXED_PRINT_AND_HANDWRITING,
    ALTERNATIVES,
    WORD_BOXES,
    CALIBRATED_CONFIDENCE,
}

enum class HandwritingUnsupportedReason {
    RECOGNIZER_NOT_IMPLEMENTED,
    SCRIPT_NOT_SUPPORTED,
    STYLE_NOT_SUPPORTED,
    ENGINE_UNAVAILABLE,
    MODEL_NOT_AVAILABLE,
}

enum class HandwritingFailureReason {
    IMAGE_MISSING,
    IMAGE_NOT_A_FILE,
    IMAGE_EMPTY,
    IMAGE_TOO_LARGE,
    IMAGE_DECODE_FAILED,
    CROP_OUTSIDE_SOURCE,
    CROP_TOO_SMALL,
    CROP_TOO_LARGE,
    OUTPUT_TOO_LARGE,
    TEXT_TOO_LONG,
    IO_ERROR,
    UNKNOWN,
}

data class HandwritingRecognitionLimits(
    val maxImageBytes: Long = 64L * 1024 * 1024,
    val maxDimensionPx: Int = 12_000,
    val maxPixelCount: Long = 8_000_000L,
    val maxCropPixelCount: Long = 8_000_000L,
    val minCropEdgePx: Int = 8,
    val maxLines: Int = 2_000,
    val maxTextChars: Int = HandwritingLineResult.MAX_TEXT_LENGTH,
    val maxTotalTextChars: Int = 200_000,
    val maxAlternatives: Int = 8,
    val maxResultDetailLength: Int = 200,
) {
    init {
        require(maxImageBytes > 0) { "maxImageBytes must be positive" }
        require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }
        require(maxPixelCount > 0) { "maxPixelCount must be positive" }
        require(maxCropPixelCount > 0) { "maxCropPixelCount must be positive" }
        require(minCropEdgePx > 0) { "minCropEdgePx must be positive" }
        require(minCropEdgePx <= maxDimensionPx) { "minCropEdgePx must not exceed maxDimensionPx" }
        require(maxLines > 0) { "maxLines must be positive" }
        require(maxTextChars in 1..HandwritingLineResult.MAX_TEXT_LENGTH) {
            "maxTextChars must be within 1..${HandwritingLineResult.MAX_TEXT_LENGTH}"
        }
        require(maxTotalTextChars >= maxTextChars) {
            "maxTotalTextChars must be at least maxTextChars"
        }
        require(maxAlternatives in 1..HandwritingLineResult.MAX_ALTERNATIVES) {
            "maxAlternatives must be within 1..${HandwritingLineResult.MAX_ALTERNATIVES}"
        }
        require(maxResultDetailLength in 1..1_000) {
            "maxResultDetailLength must be within 1..1000"
        }
    }
}

data class HandwritingRecognitionRequest(
    val imageFile: File,
    val crop: HandwritingRect,
    val sourcePageIndex: Int? = null,
    val sourceRegionId: String? = null,
    val script: HandwritingScript = HandwritingScript.UNSPECIFIED,
    val style: HandwritingStyle = HandwritingStyle.UNSPECIFIED,
)

data class HandwritingRecognitionEngineRequest(
    val imageFile: File,
    val sourceMapping: HandwritingSourceMapping,
    val script: HandwritingScript,
    val style: HandwritingStyle,
    val limits: HandwritingRecognitionLimits,
)

data class HandwritingRecognitionResult(
    val lines: List<HandwritingLineResult>,
    val engine: HandwritingEngineId,
    val engineVersion: String?,
    val unsupportedFeatures: Set<HandwritingUnsupportedFeature>,
    val confidence: HandwritingConfidence = HandwritingConfidence.Unknown,
) {
    init {
        require(engineVersion == null || engineVersion.length <= 80) {
            "engineVersion must be at most 80 characters"
        }
        require(lines.map { it.id }.size == lines.map { it.id }.toSet().size) {
            "line ids must be unique"
        }
    }
}

sealed interface HandwritingRecognitionOutcome {
    data class Success(val result: HandwritingRecognitionResult) : HandwritingRecognitionOutcome

    data class Unsupported(
        val reason: HandwritingUnsupportedReason,
        val detail: String? = null,
    ) : HandwritingRecognitionOutcome {
        init {
            require(detail == null || detail.length <= 200) {
                "detail must be at most 200 characters"
            }
        }
    }

    data class Failure(
        val reason: HandwritingFailureReason,
        val detail: String? = null,
    ) : HandwritingRecognitionOutcome {
        init {
            require(detail == null || detail.length <= 200) {
                "detail must be at most 200 characters"
            }
        }
    }
}
