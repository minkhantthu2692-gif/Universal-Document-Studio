package com.universaldocumentstudio.app.domain.preprocess

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalPreprocessCoordinatorsTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val plannerId = ImageProcessingEngineId("test-planner")
    private val processorId = ImageProcessingEngineId("test-processor")
    private val checksum = "a".repeat(64)

    private fun imageFile(): File = temp.newFile("page.png").apply { writeBytes(byteArrayOf(1)) }

    private fun report(): DocumentQualityReport = DocumentQualityReport(
        signals = DocumentQualitySignals(
            width = 100,
            height = 100,
            meanLuma = 200.0,
            contrast = 60.0,
            laplacianVariance = 100.0,
            relativeSharpness = 0.5,
            noiseSigma = 0.0,
            illuminationSpread = 0.0,
            illuminationUniformity = 1.0,
            inkCoverage = 0.1,
            skewDegrees = 0.0,
            grade = QualityGrade.GOOD,
            reasons = emptyList(),
        ),
        assessor = ImageProcessingEngineId("fake-quality"),
        assessorVersion = "1",
        assessedAtEpochMillis = 5L,
        unsupportedSignals = emptySet(),
    )

    private fun plan(): PreprocessingPlan = PreprocessingPlan(
        operations = emptyList(),
        skipped = emptyList(),
        recognitionBinarization = null,
        notes = emptyList(),
        sourceGrade = QualityGrade.GOOD,
        sourceReasons = emptyList(),
        plannerId = plannerId,
        plannerVersion = "1",
    )

    private fun variants(image: GrayscaleImage): PreprocessedVariants {
        val plan = plan()
        return PreprocessedVariants(
            plan = plan,
            greyVariant = ProcessedImageVariant(
                variantId = "grey-test",
                role = VariantRole.GREY,
                colorSpace = VariantColorSpace.LUMA_8,
                image = image,
                checksumSha256 = checksum,
                sourceChecksumSha256 = checksum,
                operations = emptyList(),
                binarization = null,
                plannerId = plannerId,
                plannerVersion = "1",
                processorId = processorId,
                processorVersion = "1",
                createdAtEpochMillis = 1L,
            ),
            recognitionBinaryVariant = null,
            unsupportedFeatures = emptySet(),
        )
    }

    private class FakeQualityEngine(
        private val result: (QualityEngineRequest) -> QualityAssessmentOutcome,
    ) : DocumentQualityEngine {
        override val engineId = ImageProcessingEngineId("fake-quality")
        override val engineVersion = "1"
        var calls = 0

        override fun assess(
            request: QualityEngineRequest,
            checkCancellation: () -> Unit,
        ): QualityAssessmentOutcome {
            calls++
            checkCancellation()
            return result(request)
        }
    }

    private class FakePreprocessingEngine(
        private val result: (PreprocessingEngineRequest) -> PreprocessingOutcome,
    ) : ImagePreprocessingEngine {
        override val processorId = ImageProcessingEngineId("fake-processor")
        override val processorVersion = "1"
        var calls = 0
        var lastPlan: PreprocessingPlan? = null

        override fun generate(
            request: PreprocessingEngineRequest,
            checkCancellation: () -> Unit,
        ): PreprocessingOutcome {
            calls++
            lastPlan = request.plan
            checkCancellation()
            return result(request)
        }
    }

    @Test
    fun qualitySuccessRunsEngineAndRejectsInvalidInputsWithoutCallingEngine() = runBlocking {
        val file = imageFile()
        val engine = FakeQualityEngine { QualityAssessmentOutcome.Success(report()) }
        val assessor = LocalDocumentQualityAssessor(engine, ioDispatcher = Dispatchers.Unconfined)
        val outcome = assessor.assess(
            QualityAssessmentRequest(file, DocumentQualityThresholds(minimumShortSidePx = 10)),
        )
        assertTrue(outcome is QualityAssessmentOutcome.Success)
        assertEquals(1, engine.calls)

        val missing = assessor.assess(QualityAssessmentRequest(File(temp.root, "missing.png")))
        assertEquals(QualityFailureReason.IMAGE_MISSING, (missing as QualityAssessmentOutcome.Failure).reason)
        val directory = temp.newFolder("dir")
        val notFile = assessor.assess(QualityAssessmentRequest(directory))
        assertEquals(QualityFailureReason.IMAGE_NOT_A_FILE, (notFile as QualityAssessmentOutcome.Failure).reason)
        val empty = temp.newFile("empty.png")
        val emptyOutcome = assessor.assess(QualityAssessmentRequest(empty))
        assertEquals(QualityFailureReason.IMAGE_EMPTY, (emptyOutcome as QualityAssessmentOutcome.Failure).reason)
        val bytes = temp.newFile("large.png").apply { writeBytes(ByteArray(10)) }
        val limited = LocalDocumentQualityAssessor(
            engine,
            limits = PreprocessLimits(maxImageBytes = 5),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val tooLarge = limited.assess(QualityAssessmentRequest(bytes))
        assertEquals(QualityFailureReason.IMAGE_TOO_LARGE, (tooLarge as QualityAssessmentOutcome.Failure).reason)
        assertEquals(1, engine.calls)
    }

    @Test
    fun qualityFailureAndUnsupportedPassThrough() = runBlocking {
        val file = imageFile()
        val failure = FakeQualityEngine {
            QualityAssessmentOutcome.Failure(QualityFailureReason.IO_ERROR, "bounded")
        }
        val failed = LocalDocumentQualityAssessor(failure, ioDispatcher = Dispatchers.Unconfined)
            .assess(QualityAssessmentRequest(file))
        assertEquals(QualityFailureReason.IO_ERROR, (failed as QualityAssessmentOutcome.Failure).reason)
        assertEquals("bounded", failed.detail)

        val unsupported = FakeQualityEngine {
            QualityAssessmentOutcome.Unsupported(QualityUnsupportedReason.ENGINE_UNAVAILABLE)
        }
        val outcome = LocalDocumentQualityAssessor(unsupported, ioDispatcher = Dispatchers.Unconfined)
            .assess(QualityAssessmentRequest(file))
        assertTrue(outcome is QualityAssessmentOutcome.Unsupported)
    }

    @Test
    fun preprocessingSuccessPassesPlanAndRejectsInvalidInputsAndOutputCaps() = runBlocking {
        val file = imageFile()
        val plan = plan()
        val engine = FakePreprocessingEngine {
            PreprocessingOutcome.Success(variants(GrayscaleImage.ofLuma(10, 10, IntArray(100) { 255 })))
        }
        val preprocessor = LocalImagePreprocessor(engine, ioDispatcher = Dispatchers.Unconfined)
        val outcome = preprocessor.preprocess(PreprocessingRequest(file, plan))
        assertTrue(outcome is PreprocessingOutcome.Success)
        assertEquals(1, engine.calls)
        assertEquals(plan, engine.lastPlan)

        val missing = preprocessor.preprocess(PreprocessingRequest(File(temp.root, "missing.png"), plan))
        assertEquals(PreprocessingFailureReason.IMAGE_MISSING, (missing as PreprocessingOutcome.Failure).reason)
        val directory = temp.newFolder("dir")
        val notFile = preprocessor.preprocess(PreprocessingRequest(directory, plan))
        assertEquals(PreprocessingFailureReason.IMAGE_NOT_A_FILE, (notFile as PreprocessingOutcome.Failure).reason)
        val empty = temp.newFile("empty.png")
        val emptyOutcome = preprocessor.preprocess(PreprocessingRequest(empty, plan))
        assertEquals(PreprocessingFailureReason.IMAGE_EMPTY, (emptyOutcome as PreprocessingOutcome.Failure).reason)
        val bytes = temp.newFile("large.png").apply { writeBytes(ByteArray(10)) }
        val limited = LocalImagePreprocessor(
            engine,
            limits = PreprocessLimits(maxImageBytes = 5),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val tooLarge = limited.preprocess(PreprocessingRequest(bytes, plan))
        assertEquals(PreprocessingFailureReason.IMAGE_TOO_LARGE, (tooLarge as PreprocessingOutcome.Failure).reason)
        assertEquals("invalid inputs must not call the engine", 1, engine.calls)

        val capped = LocalImagePreprocessor(
            engine,
            limits = PreprocessLimits(maxPixelCount = 50),
            ioDispatcher = Dispatchers.Unconfined,
        ).preprocess(PreprocessingRequest(file, plan))
        assertEquals(PreprocessingFailureReason.OUTPUT_TOO_LARGE, (capped as PreprocessingOutcome.Failure).reason)
        assertEquals(2, engine.calls)
    }

    @Test
    fun preprocessingFailureAndUnsupportedPassThrough() = runBlocking {
        val file = imageFile()
        val plan = plan()
        val failure = FakePreprocessingEngine {
            PreprocessingOutcome.Failure(PreprocessingFailureReason.IO_ERROR, "bounded")
        }
        val failed = LocalImagePreprocessor(failure, ioDispatcher = Dispatchers.Unconfined)
            .preprocess(PreprocessingRequest(file, plan))
        assertEquals(PreprocessingFailureReason.IO_ERROR, (failed as PreprocessingOutcome.Failure).reason)
        assertEquals("bounded", failed.detail)

        val unsupported = FakePreprocessingEngine {
            PreprocessingOutcome.Unsupported(PreprocessingUnsupportedReason.ENGINE_UNAVAILABLE)
        }
        val outcome = LocalImagePreprocessor(unsupported, ioDispatcher = Dispatchers.Unconfined)
            .preprocess(PreprocessingRequest(file, plan))
        assertTrue(outcome is PreprocessingOutcome.Unsupported)
    }

    @Test
    fun cancellationPropagatesAndStopsBlockingQualityEngine() = runBlocking {
        val file = imageFile()
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val engine = object : DocumentQualityEngine {
            override val engineId = ImageProcessingEngineId("blocking-quality")
            override val engineVersion = "1"

            override fun assess(
                request: QualityEngineRequest,
                checkCancellation: () -> Unit,
            ): QualityAssessmentOutcome {
                started.complete(Unit)
                try {
                    while (true) {
                        checkCancellation()
                        Thread.sleep(5)
                    }
                } catch (error: CancellationException) {
                    stopped.complete(Unit)
                    throw error
                }
            }
        }
        val assessor = LocalDocumentQualityAssessor(engine, ioDispatcher = Dispatchers.Default)
        val job = launch(Dispatchers.Default) { assessor.assess(QualityAssessmentRequest(file)) }
        started.await()
        job.cancelAndJoin()
        withTimeout(5_000) { stopped.await() }
        assertTrue(job.isCancelled)
    }

    @Test
    fun cancellationPropagatesAndStopsBlockingPreprocessingEngine() = runBlocking {
        val file = imageFile()
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val engine = object : ImagePreprocessingEngine {
            override val processorId = ImageProcessingEngineId("blocking-processor")
            override val processorVersion = "1"

            override fun generate(
                request: PreprocessingEngineRequest,
                checkCancellation: () -> Unit,
            ): PreprocessingOutcome {
                started.complete(Unit)
                try {
                    while (true) {
                        checkCancellation()
                        Thread.sleep(5)
                    }
                } catch (error: CancellationException) {
                    stopped.complete(Unit)
                    throw error
                }
            }
        }
        val preprocessor = LocalImagePreprocessor(engine, ioDispatcher = Dispatchers.Default)
        val job = launch(Dispatchers.Default) {
            preprocessor.preprocess(PreprocessingRequest(file, plan()))
        }
        started.await()
        job.cancelAndJoin()
        withTimeout(5_000) { stopped.await() }
        assertTrue(job.isCancelled)
    }

    @Test
    fun cancellationExceptionFromEnginePropagates() = runBlocking {
        val file = imageFile()
        val plan = plan()
        val engine = object : ImagePreprocessingEngine {
            override val processorId = ImageProcessingEngineId("cancelling")
            override val processorVersion = "1"

            override fun generate(
                request: PreprocessingEngineRequest,
                checkCancellation: () -> Unit,
            ): PreprocessingOutcome {
                checkCancellation()
                throw CancellationException("cancelled")
            }
        }
        val preprocessor = LocalImagePreprocessor(engine, ioDispatcher = Dispatchers.Unconfined)
        try {
            preprocessor.preprocess(PreprocessingRequest(file, plan))
            fail("expected cancellation")
        } catch (_: CancellationException) {
            // expected
        }
    }
}
