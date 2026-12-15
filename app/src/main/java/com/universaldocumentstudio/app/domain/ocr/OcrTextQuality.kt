package com.universaldocumentstudio.app.domain.ocr

/**
 * Review disposition of recognized text.
 *
 * This is a review hint derived only from whether any text was produced and from an engine-reported
 * confidence compared against a caller-chosen threshold. It is not a calibrated correctness or
 * accuracy claim: Tesseract confidence is known to be uncalibrated, so a caller must still review
 * [RECOGNIZED] content and never treat a score as proof.
 */
enum class OcrTextDisposition {
    /** Non-blank text whose reported confidence meets the threshold. */
    RECOGNIZED,

    /** Non-blank text whose reported confidence is below the threshold and needs review. */
    LOW_CONFIDENCE,

    /** No usable text was produced (blank after trim); this is not the same as a failure. */
    UNREADABLE,

    /** Non-blank text but the engine exposed no confidence, so certainty cannot be inferred. */
    UNKNOWN_CONFIDENCE,
}

/**
 * Classifies recognized text so low-confidence or unreadable output is distinguishable from confident
 * text without inventing a score.
 *
 * The default threshold is a product review policy, not a measured accuracy boundary; callers may
 * override it. A probability-scale confidence is converted to a percentage before comparison so the
 * two scales are never mixed.
 */
object OcrTextQuality {
    const val DEFAULT_LOW_CONFIDENCE_PERCENT: Float = 60f

    fun classify(
        text: String,
        confidence: OcrConfidence,
        lowConfidencePercent: Float = DEFAULT_LOW_CONFIDENCE_PERCENT,
    ): OcrTextDisposition {
        require(lowConfidencePercent.isFinite() && lowConfidencePercent in 0f..100f) {
            "lowConfidencePercent must be within 0..100"
        }
        if (text.isBlank()) return OcrTextDisposition.UNREADABLE
        return when (confidence) {
            OcrConfidence.Unknown -> OcrTextDisposition.UNKNOWN_CONFIDENCE

            is OcrConfidence.Reported -> {
                val percent = when (confidence.scale) {
                    OcrConfidenceScale.PERCENT_0_100 -> confidence.value
                    OcrConfidenceScale.PROBABILITY_0_1 -> confidence.value * 100f
                }
                if (percent < lowConfidencePercent) {
                    OcrTextDisposition.LOW_CONFIDENCE
                } else {
                    OcrTextDisposition.RECOGNIZED
                }
            }
        }
    }

    fun classify(
        word: OcrWord,
        lowConfidencePercent: Float = DEFAULT_LOW_CONFIDENCE_PERCENT,
    ): OcrTextDisposition = classify(word.text, word.confidence, lowConfidencePercent)

    fun classify(
        block: OcrTextBlock,
        lowConfidencePercent: Float = DEFAULT_LOW_CONFIDENCE_PERCENT,
    ): OcrTextDisposition = classify(block.text, block.confidence, lowConfidencePercent)

    /** Words that need review because their reported confidence is below the threshold. */
    fun lowConfidenceWords(
        page: PrintedOcrPage,
        lowConfidencePercent: Float = DEFAULT_LOW_CONFIDENCE_PERCENT,
    ): List<OcrWord> = page.words.filter {
        classify(it, lowConfidencePercent) == OcrTextDisposition.LOW_CONFIDENCE
    }

    /** True when the page produced no usable text; the engine outcome may still be a success. */
    fun isUnreadable(page: PrintedOcrPage): Boolean = page.normalizedText.isBlank()
}
