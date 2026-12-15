package com.universaldocumentstudio.app.domain.ocr

/**
 * Replaceable, Compose-free printed-text recognition engine.
 *
 * Implementations must:
 * - be called off the main thread (the coordinator switches dispatchers);
 * - invoke [checkCancellation] between chunks and phases and throw [kotlinx.coroutines.CancellationException]
 *   when it does, so long work is cooperatively cancellable;
 * - consume only the verified local [PrintedOcrEngineRequest.payloadFile] and
 *   [PrintedOcrEngineRequest.companions] payloads and never download;
 * - return typed [PrintedOcrResult.Unsupported] or [PrintedOcrResult.Failure] instead of inventing
 *   text, and never log document content.
 *
 * The contract deliberately has no Compose or document-view types so a different engine can replace
 * Tesseract later.
 */
interface PrintedOcrEngine {
    val engineId: OcrEngineId

    fun recognize(
        request: PrintedOcrEngineRequest,
        checkCancellation: () -> Unit,
    ): PrintedOcrResult
}
