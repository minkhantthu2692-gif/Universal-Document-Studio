package com.universaldocumentstudio.app.domain.handwriting

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal suspend fun <T> runHandwritingEngineCall(
    ioDispatcher: CoroutineDispatcher,
    block: (checkCancellation: () -> Unit) -> T,
): T {
    val cancelled = AtomicBoolean(false)
    return coroutineScope {
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                cancelled.set(true)
            }
        }
        try {
            val result = withContext(ioDispatcher) {
                block {
                    if (cancelled.get()) {
                        throw CancellationException("Handwriting recognition cancelled")
                    }
                }
            }
            result
        } finally {
            watcher.cancel()
        }
    }
}

fun handwritingSha256Hex(file: File): String? =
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

private sealed interface SourceChecksum {
    data class Hashed(val value: String) : SourceChecksum

    data object TooLarge : SourceChecksum

    data object Failed : SourceChecksum
}

private fun sourceChecksum(
    file: File,
    maxBytes: Long,
    checkCancellation: () -> Unit,
): SourceChecksum =
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkCancellation()
                val count = input.read(buffer)
                if (count < 0) break
                totalBytes += count
                if (totalBytes > maxBytes) return SourceChecksum.TooLarge
                digest.update(buffer, 0, count)
            }
        }
        SourceChecksum.Hashed(digest.digest().joinToString("") { "%02x".format(it) })
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        SourceChecksum.Failed
    }

class LocalHandwritingRecognizer(
    private val engine: HandwritingRecognitionEngine,
    private val decoder: HandwritingImageDecoder,
    private val limits: HandwritingRecognitionLimits = HandwritingRecognitionLimits(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : HandwritingRecognizer {
    override suspend fun recognize(
        request: HandwritingRecognitionRequest,
    ): HandwritingRecognitionOutcome =
        runHandwritingEngineCall(ioDispatcher) { checkCancellation ->
            validateAndRecognize(request, checkCancellation)
        }

    private fun validateAndRecognize(
        request: HandwritingRecognitionRequest,
        checkCancellation: () -> Unit,
    ): HandwritingRecognitionOutcome {
        val file = request.imageFile
        when {
            !file.exists() ->
                return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.IMAGE_MISSING)
            !file.isFile ->
                return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.IMAGE_NOT_A_FILE)
            file.length() <= 0L ->
                return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.IMAGE_EMPTY)
            file.length() > limits.maxImageBytes ->
                return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.IMAGE_TOO_LARGE)
        }
        checkCancellation()

        val dimensions = try {
            decoder.probeDimensions(file)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        } ?: return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.IMAGE_DECODE_FAILED)

        if (dimensions.width > limits.maxDimensionPx ||
            dimensions.height > limits.maxDimensionPx ||
            dimensions.width.toLong() * dimensions.height > limits.maxPixelCount
        ) {
            return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.IMAGE_TOO_LARGE)
        }
        val crop = request.crop
        if (crop.right > dimensions.width || crop.bottom > dimensions.height) {
            return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.CROP_OUTSIDE_SOURCE)
        }
        if (crop.width < limits.minCropEdgePx || crop.height < limits.minCropEdgePx) {
            return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.CROP_TOO_SMALL)
        }
        if (crop.width.toLong() * crop.height > limits.maxCropPixelCount) {
            return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.CROP_TOO_LARGE)
        }
        checkCancellation()

        val checksum = when (val result = sourceChecksum(file, limits.maxImageBytes, checkCancellation)) {
            is SourceChecksum.Hashed -> result.value
            SourceChecksum.TooLarge ->
                return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.IMAGE_TOO_LARGE)
            SourceChecksum.Failed ->
                return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.IO_ERROR)
        }
        val mapping = HandwritingSourceMapping(
            sourcePageIndex = request.sourcePageIndex,
            sourceRegionId = request.sourceRegionId,
            crop = crop,
            sourceChecksumSha256 = checksum,
        )
        checkCancellation()

        if (request.script != HandwritingScript.UNSPECIFIED &&
            request.script !in engine.supportedScripts
        ) {
            return HandwritingRecognitionOutcome.Unsupported(
                HandwritingUnsupportedReason.SCRIPT_NOT_SUPPORTED,
                "Script ${request.script.name} is not recognized",
            )
        }
        if (request.style != HandwritingStyle.UNSPECIFIED &&
            request.style !in engine.supportedStyles
        ) {
            return HandwritingRecognitionOutcome.Unsupported(
                HandwritingUnsupportedReason.STYLE_NOT_SUPPORTED,
                "Style ${request.style.name} is not recognized",
            )
        }

        val outcome = try {
            engine.recognize(
                HandwritingRecognitionEngineRequest(
                    file,
                    mapping,
                    request.script,
                    request.style,
                    limits,
                ),
                checkCancellation,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return HandwritingRecognitionOutcome.Failure(
                HandwritingFailureReason.UNKNOWN,
                "Handwriting engine failed",
            )
        }
        return enforceCaps(outcome, mapping)
    }

    private fun enforceCaps(
        outcome: HandwritingRecognitionOutcome,
        mapping: HandwritingSourceMapping,
    ): HandwritingRecognitionOutcome {
        if (outcome !is HandwritingRecognitionOutcome.Success) return outcome
        val lines = outcome.result.lines
        if (lines.size > limits.maxLines) {
            return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.OUTPUT_TOO_LARGE)
        }
        var totalChars = 0L
        for (line in lines) {
            if (line.alternatives.size > limits.maxAlternatives) {
                return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.OUTPUT_TOO_LARGE)
            }
            if ((line.text?.length ?: 0) > limits.maxTextChars) {
                return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.TEXT_TOO_LONG)
            }
            totalChars += (line.text?.length ?: 0).toLong()
            for (alternative in line.alternatives) {
                totalChars += alternative.text.length
                if (totalChars > limits.maxTotalTextChars) {
                    return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.TEXT_TOO_LONG)
                }
            }
            if (totalChars > limits.maxTotalTextChars) {
                return HandwritingRecognitionOutcome.Failure(HandwritingFailureReason.TEXT_TOO_LONG)
            }
        }
        return outcome.copy(
            result = outcome.result.copy(
                lines = lines.map { it.copy(source = mapping) },
                engine = engine.engineId,
                engineVersion = engine.engineVersion,
            ),
        )
    }
}
