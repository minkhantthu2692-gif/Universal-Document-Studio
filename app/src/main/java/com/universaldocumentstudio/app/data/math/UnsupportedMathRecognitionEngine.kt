package com.universaldocumentstudio.app.data.math

import com.universaldocumentstudio.app.domain.math.MathEngineId
import com.universaldocumentstudio.app.domain.math.MathRecognitionEngine
import com.universaldocumentstudio.app.domain.math.MathRecognitionEngineRequest
import com.universaldocumentstudio.app.domain.math.MathRecognitionOutcome
import com.universaldocumentstudio.app.domain.math.MathUnsupportedFeature
import com.universaldocumentstudio.app.domain.math.MathUnsupportedReason

class UnsupportedMathRecognitionEngine : MathRecognitionEngine {
    override val engineId: MathEngineId = MathEngineId("unsupported-maths")
    override val engineVersion: String = ENGINE_VERSION

    override fun recognize(
        request: MathRecognitionEngineRequest,
        checkCancellation: () -> Unit,
    ): MathRecognitionOutcome {
        checkCancellation()
        return MathRecognitionOutcome.Unsupported(
            MathUnsupportedReason.RECOGNIZER_NOT_IMPLEMENTED,
            "No measured recognizer is available; P0.12 crops are routing fixtures only",
        )
    }

    companion object {
        const val ENGINE_VERSION: String = "1"
        val UNSUPPORTED_FEATURES: Set<MathUnsupportedFeature> =
            MathUnsupportedFeature.entries.toSet()
    }
}
