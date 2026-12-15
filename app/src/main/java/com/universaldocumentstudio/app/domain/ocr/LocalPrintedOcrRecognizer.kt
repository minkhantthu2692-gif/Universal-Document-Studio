package com.universaldocumentstudio.app.domain.ocr

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Recognizes one local image with an installed OCR language pack.
 *
 * The pack is re-verified before use, so a corrupted payload is reported as
 * [PrintedOcrResult.PackCorrupted] rather than fed to the engine. Input file size is checked here;
 * image dimensions and pixel count are re-checked by the engine once it can read the header. The
 * engine runs on [ioDispatcher] and is cooperatively cancellable.
 */
class LocalPrintedOcrRecognizer(
    private val engine: PrintedOcrEngine,
    private val packs: OcrLanguagePackRepository,
    private val limits: OcrRecognitionLimits = OcrRecognitionLimits(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PrintedOcrRecognizer {

    override suspend fun recognize(request: PrintedOcrRequest): PrintedOcrResult {
        val image = request.imageFile
        when {
            !image.exists() -> return failure(PrintedOcrFailureReason.IMAGE_MISSING)
            !image.isFile -> return failure(PrintedOcrFailureReason.IMAGE_NOT_A_FILE)
            image.length() <= 0L -> return failure(PrintedOcrFailureReason.IMAGE_EMPTY)
            image.length() > limits.maxImageBytes -> return failure(PrintedOcrFailureReason.IMAGE_TOO_LARGE)
        }
        return when (val verification = packs.verify(request.packId)) {
            is OcrPackVerification.NotInstalled ->
                PrintedOcrResult.PackNotInstalled(request.packId)

            is OcrPackVerification.Corrupted ->
                PrintedOcrResult.PackCorrupted(request.packId, verification.reason)

            is OcrPackVerification.Verified -> {
                val payload = packs.payloadFile(request.packId)
                    ?: return PrintedOcrResult.PackCorrupted(request.packId, "Payload file is missing")
                runEngine(
                    PrintedOcrEngineRequest(
                        imageFile = image,
                        payloadFile = payload,
                        pack = verification.pack,
                        region = request.region,
                        limits = limits,
                    ),
                )
            }
        }
    }

    private suspend fun runEngine(engineRequest: PrintedOcrEngineRequest): PrintedOcrResult {
        val cancelled = AtomicBoolean(false)
        return coroutineScope {
            // A sibling watcher flips the cooperative-cancel flag as soon as this call is cancelled,
            // so a blocking engine call can stop at its next checkpoint.
            val watcher = launch {
                try {
                    awaitCancellation()
                } finally {
                    cancelled.set(true)
                }
            }
            try {
                val result = withContext(ioDispatcher) {
                    engine.recognize(engineRequest) {
                        if (cancelled.get()) throw CancellationException("OCR cancelled")
                    }
                }
                currentCoroutineContext().ensureActive()
                enforceOutputCap(result)
            } finally {
                watcher.cancel()
            }
        }
    }

    private fun enforceOutputCap(result: PrintedOcrResult): PrintedOcrResult =
        if (result is PrintedOcrResult.Success && result.page.rawText.length > limits.maxOutputChars) {
            failure(PrintedOcrFailureReason.OUTPUT_TOO_LARGE)
        } else {
            result
        }

    private fun failure(reason: PrintedOcrFailureReason): PrintedOcrResult =
        PrintedOcrResult.Failure(reason)
}
