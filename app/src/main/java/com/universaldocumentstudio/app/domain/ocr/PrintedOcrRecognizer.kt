package com.universaldocumentstudio.app.domain.ocr

/**
 * Replaceable, Compose-free orchestrator for one-image printed OCR.
 *
 * The recognizer validates input bounds, confirms the language pack is installed and intact, and
 * runs the engine off the main thread. It never downloads packs or images and never presents a
 * failed or unsupported recognition as empty text.
 */
interface PrintedOcrRecognizer {
    suspend fun recognize(request: PrintedOcrRequest): PrintedOcrResult
}
