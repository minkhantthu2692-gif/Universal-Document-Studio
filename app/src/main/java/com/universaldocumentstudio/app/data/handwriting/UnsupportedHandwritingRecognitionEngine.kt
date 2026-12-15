package com.universaldocumentstudio.app.data.handwriting

import com.universaldocumentstudio.app.domain.handwriting.HandwritingEngineId
import com.universaldocumentstudio.app.domain.handwriting.HandwritingRecognitionEngine
import com.universaldocumentstudio.app.domain.handwriting.HandwritingRecognitionEngineRequest
import com.universaldocumentstudio.app.domain.handwriting.HandwritingRecognitionOutcome
import com.universaldocumentstudio.app.domain.handwriting.HandwritingScript
import com.universaldocumentstudio.app.domain.handwriting.HandwritingStyle
import com.universaldocumentstudio.app.domain.handwriting.HandwritingUnsupportedFeature
import com.universaldocumentstudio.app.domain.handwriting.HandwritingUnsupportedReason

/**
 * Honest P2.13 boundary. P0.13 did not qualify an Android recognizer, so this engine never
 * returns text, alternatives or a confidence score.
 */
class UnsupportedHandwritingRecognitionEngine : HandwritingRecognitionEngine {
    override val engineId: HandwritingEngineId = HandwritingEngineId("unsupported-handwriting")
    override val engineVersion: String = ENGINE_VERSION
    override val supportedScripts: Set<HandwritingScript> = emptySet()
    override val supportedStyles: Set<HandwritingStyle> = emptySet()

    override fun recognize(
        request: HandwritingRecognitionEngineRequest,
        checkCancellation: () -> Unit,
    ): HandwritingRecognitionOutcome {
        checkCancellation()
        return HandwritingRecognitionOutcome.Unsupported(
            HandwritingUnsupportedReason.RECOGNIZER_NOT_IMPLEMENTED,
            "No measured recognizer is available; P0.13 scores are desktop fixtures only",
        )
    }

    companion object {
        const val ENGINE_VERSION: String = "1"
        val UNSUPPORTED_FEATURES: Set<HandwritingUnsupportedFeature> =
            HandwritingUnsupportedFeature.entries.toSet()
    }
}
