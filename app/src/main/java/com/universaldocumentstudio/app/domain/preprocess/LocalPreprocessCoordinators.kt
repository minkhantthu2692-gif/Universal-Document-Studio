package com.universaldocumentstudio.app.domain.preprocess

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private enum class ImageFileProblem {
    MISSING,
    NOT_A_FILE,
    EMPTY,
    TOO_LARGE,
}

private fun validateImageFile(file: File, limits: PreprocessLimits): ImageFileProblem? =
    when {
        !file.exists() -> ImageFileProblem.MISSING
        !file.isFile -> ImageFileProblem.NOT_A_FILE
        file.length() <= 0L -> ImageFileProblem.EMPTY
        file.length() > limits.maxImageBytes -> ImageFileProblem.TOO_LARGE
        else -> null
    }

/**
 * Runs a blocking image engine on [ioDispatcher] with a cooperative cancellation check and
 * rethrows cancellation so callers never receive a partial result as success. The caller's job
 * state is read directly so cancellation is visible even if the dispatcher's threads are busy.
 */
private suspend fun <T> runPreprocessEngineCall(
    ioDispatcher: CoroutineDispatcher,
    block: (checkCancellation: () -> Unit) -> T,
): T {
    val job = currentCoroutineContext()[Job]
    val result = withContext(ioDispatcher) {
        block {
            if (job?.isActive == false) {
                throw CancellationException("Image preprocessing cancelled")
            }
        }
    }
    currentCoroutineContext().ensureActive()
    return result
}

/**
 * Orchestrates quality assessment for one local image.
 *
 * The file is validated before dispatch (missing, directory, empty or oversized), the engine runs
 * off the main thread, and cancellation is propagated. The source image is only read.
 */
class LocalDocumentQualityAssessor(
    private val engine: DocumentQualityEngine,
    private val limits: PreprocessLimits = PreprocessLimits(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : DocumentQualityAssessor {
    override suspend fun assess(request: QualityAssessmentRequest): QualityAssessmentOutcome {
        when (validateImageFile(request.imageFile, limits)) {
            ImageFileProblem.MISSING ->
                return QualityAssessmentOutcome.Failure(QualityFailureReason.IMAGE_MISSING)
            ImageFileProblem.NOT_A_FILE ->
                return QualityAssessmentOutcome.Failure(QualityFailureReason.IMAGE_NOT_A_FILE)
            ImageFileProblem.EMPTY ->
                return QualityAssessmentOutcome.Failure(QualityFailureReason.IMAGE_EMPTY)
            ImageFileProblem.TOO_LARGE ->
                return QualityAssessmentOutcome.Failure(QualityFailureReason.IMAGE_TOO_LARGE)
            null -> Unit
        }
        return runPreprocessEngineCall(ioDispatcher) { checkCancellation ->
            engine.assess(
                QualityEngineRequest(
                    imageFile = request.imageFile,
                    thresholds = request.thresholds,
                    limits = limits,
                ),
                checkCancellation,
            )
        }
    }
}

/**
 * Orchestrates non-destructive preprocessing variant generation for one local image.
 *
 * File validation and cooperative cancellation mirror [LocalDocumentQualityAssessor]. Output
 * variants that exceed the configured dimension/pixel caps are rejected with
 * [PreprocessingFailureReason.OUTPUT_TOO_LARGE] instead of being truncated.
 */
class LocalImagePreprocessor(
    private val engine: ImagePreprocessingEngine,
    private val limits: PreprocessLimits = PreprocessLimits(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ImagePreprocessor {
    override suspend fun preprocess(request: PreprocessingRequest): PreprocessingOutcome {
        when (validateImageFile(request.imageFile, limits)) {
            ImageFileProblem.MISSING ->
                return PreprocessingOutcome.Failure(PreprocessingFailureReason.IMAGE_MISSING)
            ImageFileProblem.NOT_A_FILE ->
                return PreprocessingOutcome.Failure(PreprocessingFailureReason.IMAGE_NOT_A_FILE)
            ImageFileProblem.EMPTY ->
                return PreprocessingOutcome.Failure(PreprocessingFailureReason.IMAGE_EMPTY)
            ImageFileProblem.TOO_LARGE ->
                return PreprocessingOutcome.Failure(PreprocessingFailureReason.IMAGE_TOO_LARGE)
            null -> Unit
        }
        val result = runPreprocessEngineCall(ioDispatcher) { checkCancellation ->
            engine.generate(
                PreprocessingEngineRequest(
                    imageFile = request.imageFile,
                    plan = request.plan,
                    limits = limits,
                ),
                checkCancellation,
            )
        }
        return enforceOutputCaps(result)
    }

    private fun enforceOutputCaps(result: PreprocessingOutcome): PreprocessingOutcome {
        if (result !is PreprocessingOutcome.Success) return result
        val variants = result.variants
        val images = listOfNotNull(variants.greyVariant.image, variants.recognitionBinaryVariant?.image)
        val tooLarge = images.any { image ->
            image.width > limits.maxDimensionPx ||
                image.height > limits.maxDimensionPx ||
                image.width.toLong() * image.height > limits.maxPixelCount
        }
        return if (tooLarge) {
            PreprocessingOutcome.Failure(PreprocessingFailureReason.OUTPUT_TOO_LARGE)
        } else {
            result
        }
    }
}
