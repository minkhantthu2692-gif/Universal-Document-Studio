package com.universaldocumentstudio.app.domain.math

import com.universaldocumentstudio.app.data.math.UnsupportedMathRecognitionEngine
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalMathRecognizerTest {
    @get:Rule
    val temp = TemporaryFolder()

    private class FakeDecoder(private val dimensions: MathImageDimensions?) : MathImageDecoder {
        override fun probeDimensions(file: File): MathImageDimensions? = dimensions
    }

    private class FakeEngine(
        private val outcome: MathRecognitionOutcome,
    ) : MathRecognitionEngine {
        override val engineId: MathEngineId = MathEngineId("fake-math")
        override val engineVersion: String = "1"
        var calls: Int = 0

        override fun recognize(
            request: MathRecognitionEngineRequest,
            checkCancellation: () -> Unit,
        ): MathRecognitionOutcome {
            calls++
            checkCancellation()
            assertTrue(request.sourceMapping.sourceChecksumSha256.matches(Regex("[0-9a-f]{64}")))
            assertFalse(request.sourceMapping.crop.width == 0)
            return outcome
        }
    }

    private fun imageFile(name: String = "source.png"): File =
        temp.newFile(name).apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

    @Test
    fun unsupportedEnginePassesThroughWithPreservedSourceMapping() = runBlocking {
        val file = imageFile()
        val engine = UnsupportedMathRecognitionEngine()
        val outcome = LocalMathRecognizer(
            engine,
            FakeDecoder(MathImageDimensions(100, 100)),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(
            MathRecognitionRequest(file, MathRect.of(10, 20, 30, 40), 3, "equation"),
        )
        assertTrue(outcome is MathRecognitionOutcome.Unsupported)
        assertEquals(
            MathUnsupportedReason.RECOGNIZER_NOT_IMPLEMENTED,
            (outcome as MathRecognitionOutcome.Unsupported).reason,
        )
    }

    @Test
    fun invalidInputsReturnTypedFailuresWithoutCallingEngine() = runBlocking {
        val engine = FakeEngine(
            MathRecognitionOutcome.Unsupported(MathUnsupportedReason.ENGINE_UNAVAILABLE),
        )
        val recognizer = LocalMathRecognizer(
            engine,
            FakeDecoder(MathImageDimensions(100, 100)),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val missing = recognizer.recognize(
            MathRecognitionRequest(File(temp.root, "missing.png"), MathRect(0, 0, 10, 10)),
        )
        assertEquals(MathFailureReason.IMAGE_MISSING, (missing as MathRecognitionOutcome.Failure).reason)

        val directory = temp.newFolder("directory")
        val notFile = recognizer.recognize(
            MathRecognitionRequest(directory, MathRect(0, 0, 10, 10)),
        )
        assertEquals(MathFailureReason.IMAGE_NOT_A_FILE, (notFile as MathRecognitionOutcome.Failure).reason)

        val empty = temp.newFile("empty.png")
        val emptyOutcome = recognizer.recognize(
            MathRecognitionRequest(empty, MathRect(0, 0, 10, 10)),
        )
        assertEquals(MathFailureReason.IMAGE_EMPTY, (emptyOutcome as MathRecognitionOutcome.Failure).reason)

        assertEquals(0, engine.calls)
    }

    @Test
    fun oversizedUndecodableAndOutsideCropsAreRejected() = runBlocking {
        val file = imageFile()
        val engine = FakeEngine(
            MathRecognitionOutcome.Success(
                MathRecognitionResult(
                    emptyList(),
                    MathEngineId("fake-math"),
                    "1",
                    emptySet(),
                ),
            ),
        )
        val recognizer = LocalMathRecognizer(
            engine,
            FakeDecoder(null),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val undecodable = recognizer.recognize(
            MathRecognitionRequest(file, MathRect(0, 0, 10, 10)),
        )
        assertEquals(
            MathFailureReason.IMAGE_DECODE_FAILED,
            (undecodable as MathRecognitionOutcome.Failure).reason,
        )

        val outside = LocalMathRecognizer(
            engine,
            FakeDecoder(MathImageDimensions(20, 20)),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(MathRecognitionRequest(file, MathRect(10, 10, 21, 20)))
        assertEquals(
            MathFailureReason.CROP_OUTSIDE_SOURCE,
            (outside as MathRecognitionOutcome.Failure).reason,
        )

        val tooLarge = LocalMathRecognizer(
            engine,
            FakeDecoder(MathImageDimensions(20, 20)),
            limits = MathRecognitionLimits(maxImageBytes = 3),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(MathRecognitionRequest(file, MathRect(0, 0, 10, 10)))
        assertEquals(
            MathFailureReason.IMAGE_TOO_LARGE,
            (tooLarge as MathRecognitionOutcome.Failure).reason,
        )
    }

    @Test
    fun outputCapAndCancellationAreEnforced() = runBlocking {
        val file = imageFile()
        val source = MathSourceMapping(
            null,
            null,
            MathRect(0, 0, 10, 10),
            "a".repeat(64),
        )
        val expressions = (0 until 2).map {
            MathExpressionResult(it, source, MathExpressionStatus.UNREADABLE)
        }
        val many = FakeEngine(
            MathRecognitionOutcome.Success(
                MathRecognitionResult(
                    expressions,
                    MathEngineId("fake-math"),
                    "1",
                    emptySet(),
                ),
            ),
        )
        val outcome = LocalMathRecognizer(
            many,
            FakeDecoder(MathImageDimensions(100, 100)),
            limits = MathRecognitionLimits(maxExpressions = 1),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(MathRecognitionRequest(file, MathRect(0, 0, 10, 10)))
        assertEquals(MathFailureReason.OUTPUT_TOO_LARGE, (outcome as MathRecognitionOutcome.Failure).reason)

        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val blocking = object : MathRecognitionEngine {
            override val engineId: MathEngineId = MathEngineId("blocking-math")
            override val engineVersion: String = "1"
            override fun recognize(
                request: MathRecognitionEngineRequest,
                checkCancellation: () -> Unit,
            ): MathRecognitionOutcome {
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
        val recognizer = LocalMathRecognizer(
            blocking,
            FakeDecoder(MathImageDimensions(100, 100)),
            ioDispatcher = Dispatchers.Default,
        )
        val job = launch(Dispatchers.Default) {
            recognizer.recognize(MathRecognitionRequest(file, MathRect(0, 0, 10, 10)))
        }
        started.await()
        job.cancelAndJoin()
        withTimeout(5_000) { stopped.await() }
        assertTrue(job.isCancelled)
    }
}
