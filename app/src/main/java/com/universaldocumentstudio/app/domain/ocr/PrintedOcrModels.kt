package com.universaldocumentstudio.app.domain.ocr

import java.io.File

/** A rectangle in source-image pixels. [right] and [bottom] are exclusive. */
data class OcrPixelRect(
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
}

/**
 * Scale of an engine-reported confidence score.
 *
 * The scale is stored next to the value so a probability and a percentage are never compared
 * directly. Tesseract reports `PERCENT_0_100`.
 */
enum class OcrConfidenceScale {
    PROBABILITY_0_1,
    PERCENT_0_100,
}

/**
 * Confidence for a recognized element.
 *
 * [Unknown] is explicit: when an engine does not expose a score, callers must not invent one.
 */
sealed interface OcrConfidence {
    data object Unknown : OcrConfidence

    data class Reported(
        val value: Float,
        val scale: OcrConfidenceScale,
    ) : OcrConfidence {
        init {
            require(value.isFinite()) { "confidence must be finite" }
            val max = when (scale) {
                OcrConfidenceScale.PROBABILITY_0_1 -> 1f
                OcrConfidenceScale.PERCENT_0_100 -> 100f
            }
            require(value in 0f..max) { "confidence must be within its scale" }
        }
    }

    companion object {
        /** Builds a percentage confidence, treating out-of-range or non-finite scores as [Unknown]. */
        fun percentOrUnknown(value: Float): OcrConfidence =
            if (value.isFinite() && value in 0f..100f) {
                Reported(value, OcrConfidenceScale.PERCENT_0_100)
            } else {
                Unknown
            }
    }
}

/**
 * Preprocessing applied to a source image before recognition.
 *
 * P2.6 recognizes the source as-is; adaptive preprocessing is P2.9.
 */
enum class OcrPreprocessingVariant {
    NONE,
}

/** One recognized word with its source-image box and engine confidence, when exposed. */
data class OcrWord(
    val text: String,
    val boundingBox: OcrPixelRect?,
    val confidence: OcrConfidence = OcrConfidence.Unknown,
) {
    init {
        require(text.isNotEmpty()) { "word text must not be empty" }
    }
}

/** One recognized text block (paragraph-level region) with its box and confidence, when exposed. */
data class OcrTextBlock(
    val text: String,
    val boundingBox: OcrPixelRect?,
    val confidence: OcrConfidence = OcrConfidence.Unknown,
) {
    init {
        require(text.isNotEmpty()) { "block text must not be empty" }
    }
}

/**
 * Provenance of one additional language pack used alongside the primary pack, for example English
 * during mixed Burmese/English recognition.
 */
data class OcrPackReference(
    val packId: OcrPackId,
    val versionCode: Long,
    val versionLabel: String,
) {
    init {
        require(versionCode > 0) { "versionCode must be positive" }
        require(versionLabel.isNotBlank()) { "versionLabel must not be blank" }
    }
}

/**
 * Immutable recognition output for one image.
 *
 * [rawText] is the engine text exactly as returned. [normalizedText] only unifies line endings via
 * [normalizeOcrText]; it never trims, transliterates or "corrects" content. Structured [words] and
 * [blocks] are retained only where the engine exposes them. [companionPacks] records any additional
 * language packs used for mixed-script recognition; the primary pack is [packId].
 */
data class PrintedOcrPage(
    val rawText: String,
    val normalizedText: String,
    val words: List<OcrWord>,
    val blocks: List<OcrTextBlock>,
    val meanConfidence: OcrConfidence,
    val engine: OcrEngineId,
    val engineVersion: String?,
    val packId: OcrPackId,
    val packVersionCode: Long,
    val packVersionLabel: String,
    val preprocessing: OcrPreprocessingVariant,
    val imageWidthPx: Int,
    val imageHeightPx: Int,
    val companionPacks: List<OcrPackReference> = emptyList(),
) {
    init {
        require(normalizedText == normalizeOcrText(rawText)) {
            "normalizedText must equal normalizeOcrText(rawText)"
        }
        require(packVersionCode > 0) { "packVersionCode must be positive" }
        require(packVersionLabel.isNotBlank()) { "packVersionLabel must not be blank" }
        require(imageWidthPx > 0) { "imageWidthPx must be positive" }
        require(imageHeightPx > 0) { "imageHeightPx must be positive" }
    }
}

/**
 * Unifies line endings (`\r\n` and lone `\r` become `\n`).
 *
 * This is the only normalization applied automatically. It preserves every other character,
 * including Myanmar combining marks, zero-width spaces and surrounding whitespace.
 */
fun normalizeOcrText(raw: String): String =
    raw.replace("\r\n", "\n").replace('\r', '\n')

/**
 * Resource bounds enforced before and during recognition.
 *
 * Images are rejected (not silently downscaled) when they exceed the byte, dimension or pixel caps,
 * so recognition never runs on an unbounded raster. Output is capped and an engine result that
 * exceeds [maxOutputChars] is rejected rather than truncated, so no content is silently dropped.
 */
data class OcrRecognitionLimits(
    val maxImageBytes: Long = 64L * 1024 * 1024,
    val maxDimensionPx: Int = 12_000,
    val maxPixelCount: Long = 16_000_000L,
    val maxOutputChars: Int = 200_000,
) {
    init {
        require(maxImageBytes > 0) { "maxImageBytes must be positive" }
        require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }
        require(maxPixelCount > 0) { "maxPixelCount must be positive" }
        require(maxOutputChars > 0) { "maxOutputChars must be positive" }
    }
}

/** A request to recognize one local image with an installed language pack. */
data class PrintedOcrRequest(
    val imageFile: File,
    val packId: OcrPackId,
    /**
     * Additional language packs recognized alongside [packId], for example an English pack for a
     * mixed Burmese/English page. They are verified and must be installed; a missing companion is
     * reported rather than silently dropped, so output behaviour never changes unnoticed.
     */
    val companionPackIds: List<OcrPackId> = emptyList(),
    /** Optional source-pixel region to restrict recognition to, for example one page cell. */
    val region: OcrPixelRect? = null,
)

/** One verified language input handed to an engine: its pack metadata and local payload file. */
data class OcrEngineLanguageInput(
    val pack: InstalledOcrLanguagePack,
    val payloadFile: File,
)

/** A request from the coordinator to a concrete engine; carries the verified pack payloads. */
data class PrintedOcrEngineRequest(
    val imageFile: File,
    val payloadFile: File,
    val pack: InstalledOcrLanguagePack,
    /** Additional verified language inputs for mixed-script recognition, primary first after [pack]. */
    val companions: List<OcrEngineLanguageInput> = emptyList(),
    val region: OcrPixelRect?,
    val limits: OcrRecognitionLimits,
)

/** Stable reasons an engine cannot run even though the input and pack may be valid. */
enum class PrintedOcrUnsupportedReason {
    /** The engine/native library cannot run on this device (for example an unsupported ABI). */
    ENGINE_UNAVAILABLE,

    /** The installed pack's language is not supported by this engine build. */
    LANGUAGE_NOT_SUPPORTED,
}

/** Stable failure reasons; they never carry document text. */
enum class PrintedOcrFailureReason {
    IMAGE_MISSING,
    IMAGE_NOT_A_FILE,
    IMAGE_EMPTY,
    IMAGE_TOO_LARGE,
    IMAGE_DECODE_FAILED,
    INVALID_REGION,
    PACK_PAYLOAD_MISSING,
    PACK_PAYLOAD_INVALID,
    ENGINE_INIT_FAILED,
    OUTPUT_TOO_LARGE,
    IO_ERROR,
    UNKNOWN,
}

/** Typed outcome of a recognition call. Callers must not treat a failure as "no text present". */
sealed interface PrintedOcrResult {
    data class Success(val page: PrintedOcrPage) : PrintedOcrResult

    data class Unsupported(
        val reason: PrintedOcrUnsupportedReason,
        val detail: String? = null,
    ) : PrintedOcrResult {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    data class PackNotInstalled(val packId: OcrPackId) : PrintedOcrResult

    data class PackCorrupted(
        val packId: OcrPackId,
        val reason: String,
    ) : PrintedOcrResult

    data class Failure(
        val reason: PrintedOcrFailureReason,
        val detail: String? = null,
    ) : PrintedOcrResult {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    companion object {
        /** Guards against surfacing a large exception message or document content. */
        const val MAX_DETAIL_LENGTH: Int = 200
    }
}
