package com.universaldocumentstudio.app.domain.handwriting

import java.io.File

data class HandwritingImageDimensions(val width: Int, val height: Int) {
    init {
        require(width > 0) { "width must be positive" }
        require(height > 0) { "height must be positive" }
    }
}

interface HandwritingImageDecoder {
    fun probeDimensions(file: File): HandwritingImageDimensions?
}

/**
 * Replaceable handwriting recognizer.
 *
 * [supportedScripts] and [supportedStyles] are the only capabilities the engine may claim.
 * An empty set means that script or style is not recognized. Treat the request image as immutable
 * input; source bytes and crop coordinates are provenance, not scratch storage.
 */
interface HandwritingRecognitionEngine {
    val engineId: HandwritingEngineId
    val engineVersion: String?
    val supportedScripts: Set<HandwritingScript>
    val supportedStyles: Set<HandwritingStyle>

    fun recognize(
        request: HandwritingRecognitionEngineRequest,
        checkCancellation: () -> Unit,
    ): HandwritingRecognitionOutcome
}

interface HandwritingRecognizer {
    suspend fun recognize(request: HandwritingRecognitionRequest): HandwritingRecognitionOutcome
}
