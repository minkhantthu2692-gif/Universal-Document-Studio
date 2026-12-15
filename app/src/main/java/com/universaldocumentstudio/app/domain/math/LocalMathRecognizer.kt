package com.universaldocumentstudio.app.domain.math

import java.io.File
import java.security.MessageDigest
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

internal suspend fun <T> runMathEngineCall(
    ioDispatcher: CoroutineDispatcher,
    block: (checkCancellation: () -> Unit) -> T,
): T {
    val cancelled = AtomicBoolean(false)
    return coroutineScope {
        val watcher = launch {
            try {
                awaitCancellation()
            } finally {
                cancelled.set(true)
            }
        }
        try {
            val result = withContext(ioDispatcher) {
                block {
                    if (cancelled.get()) throw CancellationException("Math recognition cancelled")
                }
            }
            currentCoroutineContext().ensureActive()
            result
        } finally {
            watcher.cancel()
        }
    }
}

fun sha256Hex(file: File): String? =
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    } catch (_: Exception) {
        null
    }

class LocalMathRecognizer(
    private val engine: MathRecognitionEngine,
    private val decoder: MathImageDecoder,
    private val limits: MathRecognitionLimits = MathRecognitionLimits(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : MathRecognizer {
    override suspend fun recognize(request: MathRecognitionRequest): MathRecognitionOutcome =
        runMathEngineCall(ioDispatcher) { checkCancellation ->
            validateAndRecognize(request, checkCancellation)
        }

    private fun validateAndRecognize(
        request: MathRecognitionRequest,
        checkCancellation: () -> Unit,
    ): MathRecognitionOutcome {
        val file = request.imageFile
        when {
            !file.exists() -> return MathRecognitionOutcome.Failure(MathFailureReason.IMAGE_MISSING)
            !file.isFile -> return MathRecognitionOutcome.Failure(MathFailureReason.IMAGE_NOT_A_FILE)
            file.length() <= 0L -> return MathRecognitionOutcome.Failure(MathFailureReason.IMAGE_EMPTY)
            file.length() > limits.maxImageBytes ->
                return MathRecognitionOutcome.Failure(MathFailureReason.IMAGE_TOO_LARGE)
        }
        checkCancellation()

        val dimensions = try {
            decoder.probeDimensions(file)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        } ?: return MathRecognitionOutcome.Failure(MathFailureReason.IMAGE_DECODE_FAILED)

        if (dimensions.width > limits.maxDimensionPx ||
            dimensions.height > limits.maxDimensionPx ||
            dimensions.width.toLong() * dimensions.height > limits.maxPixelCount
        ) {
            return MathRecognitionOutcome.Failure(MathFailureReason.IMAGE_TOO_LARGE)
        }
        val crop = request.crop
        if (crop.right > dimensions.width || crop.bottom > dimensions.height) {
            return MathRecognitionOutcome.Failure(MathFailureReason.CROP_OUTSIDE_SOURCE)
        }
        if (crop.width < 1 || crop.height < 1) {
            return MathRecognitionOutcome.Failure(MathFailureReason.CROP_TOO_SMALL)
        }
        if (crop.width.toLong() * crop.height > limits.maxPixelCount) {
            return MathRecognitionOutcome.Failure(MathFailureReason.CROP_TOO_LARGE)
        }
        checkCancellation()

        val checksum = sha256Hex(file)
            ?: return MathRecognitionOutcome.Failure(MathFailureReason.IO_ERROR)
        val mapping = MathSourceMapping(
            sourcePageIndex = request.sourcePageIndex,
            sourceRegionId = request.sourceRegionId,
            crop = crop,
            sourceChecksumSha256 = checksum,
        )
        checkCancellation()
        val outcome = engine.recognize(
            MathRecognitionEngineRequest(file, mapping, limits),
            checkCancellation,
        )
        if (outcome is MathRecognitionOutcome.Success &&
            outcome.result.expressions.size > limits.maxExpressions
        ) {
            return MathRecognitionOutcome.Failure(MathFailureReason.OUTPUT_TOO_LARGE)
        }
        if (outcome is MathRecognitionOutcome.Success &&
            outcome.result.confidence is MathConfidence.Reported &&
            outcome.result.confidence.value.isFinite().not()
        ) {
            return MathRecognitionOutcome.Failure(MathFailureReason.UNKNOWN)
        }
        return outcome
    }
}
