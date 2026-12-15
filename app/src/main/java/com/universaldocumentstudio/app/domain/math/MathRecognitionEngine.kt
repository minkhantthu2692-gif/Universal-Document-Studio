package com.universaldocumentstudio.app.domain.math

import java.io.File

data class MathImageDimensions(val width: Int, val height: Int) {
    init {
        require(width > 0) { "width must be positive" }
        require(height > 0) { "height must be positive" }
    }
}

interface MathImageDecoder {
    fun probeDimensions(file: File): MathImageDimensions?
}

interface MathRecognitionEngine {
    val engineId: MathEngineId
    val engineVersion: String?

    fun recognize(
        request: MathRecognitionEngineRequest,
        checkCancellation: () -> Unit,
    ): MathRecognitionOutcome
}

interface MathRecognizer {
    suspend fun recognize(request: MathRecognitionRequest): MathRecognitionOutcome
}
