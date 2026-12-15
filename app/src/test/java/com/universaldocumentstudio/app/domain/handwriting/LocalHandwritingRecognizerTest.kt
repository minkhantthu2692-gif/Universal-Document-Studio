package com.universaldocumentstudio.app.domain.handwriting

import com.universaldocumentstudio.app.data.handwriting.UnsupportedHandwritingRecognitionEngine
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalHandwritingRecognizerTest {
    @get:Rule
    val temp = TemporaryFolder()

    private class FakeDecoder(
        private val dimensions: HandwritingImageDimensions?,
    ) : HandwritingImageDecoder {
        override fun probeDimensions(file: File): HandwritingImageDimensions? = dimensions
    }

    private class FakeEngine(
        private val outcome: HandwritingRecognitionOutcome,
        override val supportedScripts: Set<HandwritingScript> = setOf(HandwritingScript.LATIN),
        override val supportedStyles: Set<HandwritingStyle> = setOf(HandwritingStyle.CURSIVE),
    ) : HandwritingRecognitionEngine {
        override val engineId: HandwritingEngineId = HandwritingEngineId("fake-handwriting")
        override val engineVersion: String = "1"
        var calls: Int = 0
        var lastThread: Thread? = null
        var lastChecksum: String? = null

        override fun recognize(
            request: HandwritingRecognitionEngineRequest,
            checkCancellation: () -> Unit,
        ): HandwritingRecognitionOutcome {
            calls++
            lastThread = Thread.currentThread()
            lastChecksum = request.sourceMapping.sourceChecksumSha256
            checkCancellation()
            assertTrue(request.sourceMapping.sourceChecksumSha256.matches(HandwritingSourceMapping.SHA256))
            return outcome
        }
    }

    private fun imageFile(name: String = "source.png"): File =
        temp.newFile(name).apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

    private fun line(
        text: String,
        alternatives: List<HandwritingAlternative> = emptyList(),
    ): HandwritingLineResult {
        val source = HandwritingSourceMapping(
            null,
            null,
            HandwritingRect(0, 0, 32, 16),
            "b".repeat(64),
        )
        return HandwritingLineResult(
            0,
            source,
            HandwritingLineStatus.RECOGNIZED,
            text,
            alternatives,
            HandwritingConfidence.Reported(0.5f, HandwritingConfidenceScale.PROBABILITY_0_1),
            HandwritingScript.LATIN,
            HandwritingStyle.CURSIVE,
        )
    }

    @Test
    fun unsupportedEnginePreservesNoTextForUnspecifiedScript() = runBlocking {
        val file = imageFile()
        val before = handwritingSha256Hex(file)
        val outcome = LocalHandwritingRecognizer(
            UnsupportedHandwritingRecognitionEngine(),
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(
            HandwritingRecognitionRequest(file, HandwritingRect.of(8, 8, 40, 16), 2, "hw-1"),
        )
        assertTrue(outcome is HandwritingRecognitionOutcome.Unsupported)
        assertEquals(
            HandwritingUnsupportedReason.RECOGNIZER_NOT_IMPLEMENTED,
            (outcome as HandwritingRecognitionOutcome.Unsupported).reason,
        )
        assertEquals(emptySet<HandwritingScript>(), UnsupportedHandwritingRecognitionEngine().supportedScripts)
        assertEquals(emptySet<HandwritingStyle>(), UnsupportedHandwritingRecognitionEngine().supportedStyles)
        assertEquals(
            UnsupportedHandwritingRecognitionEngine.UNSUPPORTED_FEATURES,
            HandwritingUnsupportedFeature.entries.toSet(),
        )
        assertEquals(before, handwritingSha256Hex(file))
    }

    @Test
    fun specifiedScriptsAndStylesAreUnsupportedWithoutCallingEngine() = runBlocking {
        val file = imageFile()
        val engine = FakeEngine(
            HandwritingRecognitionOutcome.Success(
                HandwritingRecognitionResult(
                    listOf(line("invented")),
                    HandwritingEngineId("fake-handwriting"),
                    "1",
                    emptySet(),
                ),
            ),
            supportedScripts = setOf(HandwritingScript.LATIN),
            supportedStyles = setOf(HandwritingStyle.CURSIVE),
        )
        val recognizer = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val myanmar = recognizer.recognize(
            HandwritingRecognitionRequest(
                file,
                HandwritingRect.of(0, 0, 32, 16),
                script = HandwritingScript.MYANMAR,
            ),
        )
        val mixed = recognizer.recognize(
            HandwritingRecognitionRequest(
                file,
                HandwritingRect.of(0, 0, 32, 16),
                script = HandwritingScript.MIXED,
            ),
        )
        val printed = recognizer.recognize(
            HandwritingRecognitionRequest(
                file,
                HandwritingRect.of(0, 0, 32, 16),
                script = HandwritingScript.LATIN,
                style = HandwritingStyle.MIXED_PRINT_AND_HAND,
            ),
        )
        assertEquals(
            HandwritingUnsupportedReason.SCRIPT_NOT_SUPPORTED,
            (myanmar as HandwritingRecognitionOutcome.Unsupported).reason,
        )
        assertEquals(
            HandwritingUnsupportedReason.SCRIPT_NOT_SUPPORTED,
            (mixed as HandwritingRecognitionOutcome.Unsupported).reason,
        )
        assertEquals(
            HandwritingUnsupportedReason.STYLE_NOT_SUPPORTED,
            (printed as HandwritingRecognitionOutcome.Unsupported).reason,
        )
        assertEquals(0, engine.calls)
    }

    @Test
    fun invalidInputsReturnTypedFailuresWithoutCallingEngine() = runBlocking {
        val engine = FakeEngine(
            HandwritingRecognitionOutcome.Unsupported(HandwritingUnsupportedReason.ENGINE_UNAVAILABLE),
        )
        val recognizer = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val missing = recognizer.recognize(
            HandwritingRecognitionRequest(File(temp.root, "missing.png"), HandwritingRect(0, 0, 32, 16)),
        )
        assertEquals(
            HandwritingFailureReason.IMAGE_MISSING,
            (missing as HandwritingRecognitionOutcome.Failure).reason,
        )

        val directory = temp.newFolder("directory")
        val notFile = recognizer.recognize(
            HandwritingRecognitionRequest(directory, HandwritingRect(0, 0, 32, 16)),
        )
        assertEquals(
            HandwritingFailureReason.IMAGE_NOT_A_FILE,
            (notFile as HandwritingRecognitionOutcome.Failure).reason,
        )

        val empty = temp.newFile("empty.png")
        val emptyOutcome = recognizer.recognize(
            HandwritingRecognitionRequest(empty, HandwritingRect(0, 0, 32, 16)),
        )
        assertEquals(
            HandwritingFailureReason.IMAGE_EMPTY,
            (emptyOutcome as HandwritingRecognitionOutcome.Failure).reason,
        )
        assertEquals(0, engine.calls)
    }

    @Test
    fun oversizedUndecodableAndBadCropsAreRejected() = runBlocking {
        val file = imageFile()
        val engine = FakeEngine(
            HandwritingRecognitionOutcome.Success(
                HandwritingRecognitionResult(
                    emptyList(),
                    HandwritingEngineId("fake-handwriting"),
                    "1",
                    emptySet(),
                ),
            ),
        )
        val undecodable = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(null),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(HandwritingRecognitionRequest(file, HandwritingRect(0, 0, 32, 16)))
        assertEquals(
            HandwritingFailureReason.IMAGE_DECODE_FAILED,
            (undecodable as HandwritingRecognitionOutcome.Failure).reason,
        )

        val outside = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(HandwritingImageDimensions(20, 20)),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(HandwritingRecognitionRequest(file, HandwritingRect(0, 0, 21, 16)))
        assertEquals(
            HandwritingFailureReason.CROP_OUTSIDE_SOURCE,
            (outside as HandwritingRecognitionOutcome.Failure).reason,
        )

        val tooSmall = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(HandwritingImageDimensions(40, 40)),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(HandwritingRecognitionRequest(file, HandwritingRect.of(0, 0, 4, 4)))
        assertEquals(
            HandwritingFailureReason.CROP_TOO_SMALL,
            (tooSmall as HandwritingRecognitionOutcome.Failure).reason,
        )

        val tooLarge = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(HandwritingImageDimensions(40, 40)),
            limits = HandwritingRecognitionLimits(maxImageBytes = 3),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(HandwritingRecognitionRequest(file, HandwritingRect(0, 0, 16, 16)))
        assertEquals(
            HandwritingFailureReason.IMAGE_TOO_LARGE,
            (tooLarge as HandwritingRecognitionOutcome.Failure).reason,
        )

        val hugeCrop = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(HandwritingImageDimensions(40, 40)),
            limits = HandwritingRecognitionLimits(maxCropPixelCount = 20),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(HandwritingRecognitionRequest(file, HandwritingRect(0, 0, 16, 16)))
        assertEquals(
            HandwritingFailureReason.CROP_TOO_LARGE,
            (hugeCrop as HandwritingRecognitionOutcome.Failure).reason,
        )
        assertEquals(0, engine.calls)
    }

    @Test
    fun dimensionsAndPixelCountAreBoundedAndTypedEngineFailuresPassThrough() = runBlocking {
        val file = imageFile()
        val engineFailure = HandwritingRecognitionOutcome.Failure(
            HandwritingFailureReason.IO_ERROR,
            "fixture engine failure",
        )
        val engine = FakeEngine(engineFailure)
        val image = HandwritingRecognitionRequest(file, HandwritingRect(0, 0, 32, 16))

        val oversizedDimension = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(HandwritingImageDimensions(101, 40)),
            limits = HandwritingRecognitionLimits(maxDimensionPx = 100),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(image)
        assertEquals(
            HandwritingFailureReason.IMAGE_TOO_LARGE,
            (oversizedDimension as HandwritingRecognitionOutcome.Failure).reason,
        )

        val oversizedPixels = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            limits = HandwritingRecognitionLimits(maxPixelCount = 3_999),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(image)
        assertEquals(
            HandwritingFailureReason.IMAGE_TOO_LARGE,
            (oversizedPixels as HandwritingRecognitionOutcome.Failure).reason,
        )

        val failed = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(image)
        assertEquals(engineFailure, failed)
    }

    @Test
    fun engineResultPassesThroughWithTrustedChecksumAndCaps() = runBlocking {
        val file = imageFile()
        val before = handwritingSha256Hex(file)
        val alternative = HandwritingAlternative(
            "helo",
            HandwritingConfidence.Reported(30f, HandwritingConfidenceScale.PERCENT_0_100),
        )
        val engine = FakeEngine(
            HandwritingRecognitionOutcome.Success(
                HandwritingRecognitionResult(
                    listOf(line("hello", listOf(alternative))),
                    HandwritingEngineId("untrusted-engine-id"),
                    "untrusted-version",
                    setOf(HandwritingUnsupportedFeature.MYANMAR_HANDWRITING),
                    HandwritingConfidence.Reported(0.5f, HandwritingConfidenceScale.PROBABILITY_0_1),
                ),
            ),
        )
        val outcome = LocalHandwritingRecognizer(
            engine,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(
            HandwritingRecognitionRequest(
                file,
                HandwritingRect.of(0, 0, 32, 16),
                script = HandwritingScript.LATIN,
                style = HandwritingStyle.CURSIVE,
            ),
        )
        val success = outcome as HandwritingRecognitionOutcome.Success
        val recognized = success.result.lines.single()
        assertEquals("hello", recognized.text)
        assertEquals(HandwritingLineStatus.RECOGNIZED, recognized.status)
        assertEquals(alternative, recognized.alternatives.single())
        assertEquals(engine.engineId, success.result.engine)
        assertEquals(engine.engineVersion, success.result.engineVersion)
        assertEquals(handwritingSha256Hex(file), recognized.source.sourceChecksumSha256)
        assertEquals(engine.lastChecksum, recognized.source.sourceChecksumSha256)
        assertTrue(success.result.confidence is HandwritingConfidence.Reported)
        assertEquals(before, handwritingSha256Hex(file))

        val longText = FakeEngine(
            HandwritingRecognitionOutcome.Success(
                HandwritingRecognitionResult(
                    listOf(line("hello world")),
                    HandwritingEngineId("fake-handwriting"),
                    "1",
                    emptySet(),
                ),
            ),
        )
        val tooLong = LocalHandwritingRecognizer(
            longText,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            limits = HandwritingRecognitionLimits(maxTextChars = 5),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(
            HandwritingRecognitionRequest(
                file,
                HandwritingRect.of(0, 0, 32, 16),
                script = HandwritingScript.LATIN,
                style = HandwritingStyle.CURSIVE,
            ),
        )
        assertEquals(
            HandwritingFailureReason.TEXT_TOO_LONG,
            (tooLong as HandwritingRecognitionOutcome.Failure).reason,
        )

        val manyAlternatives = FakeEngine(
            HandwritingRecognitionOutcome.Success(
                HandwritingRecognitionResult(
                    listOf(
                        line(
                            "hello",
                            listOf(HandwritingAlternative("a"), HandwritingAlternative("b")),
                        ),
                    ),
                    HandwritingEngineId("fake-handwriting"),
                    "1",
                    emptySet(),
                ),
            ),
        )
        val tooMany = LocalHandwritingRecognizer(
            manyAlternatives,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            limits = HandwritingRecognitionLimits(maxAlternatives = 1),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(
            HandwritingRecognitionRequest(
                file,
                HandwritingRect.of(0, 0, 32, 16),
                script = HandwritingScript.LATIN,
                style = HandwritingStyle.CURSIVE,
            ),
        )
        assertEquals(
            HandwritingFailureReason.OUTPUT_TOO_LARGE,
            (tooMany as HandwritingRecognitionOutcome.Failure).reason,
        )

        val overTotalChars = FakeEngine(
            HandwritingRecognitionOutcome.Success(
                HandwritingRecognitionResult(
                    listOf(line("hello"), line("world").copy(id = 1)),
                    HandwritingEngineId("fake-handwriting"),
                    "1",
                    emptySet(),
                ),
            ),
        )
        val totalTooLong = LocalHandwritingRecognizer(
            overTotalChars,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            limits = HandwritingRecognitionLimits(maxTextChars = 5, maxTotalTextChars = 5),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(
            HandwritingRecognitionRequest(
                file,
                HandwritingRect.of(0, 0, 32, 16),
                script = HandwritingScript.LATIN,
                style = HandwritingStyle.CURSIVE,
            ),
        )
        assertEquals(
            HandwritingFailureReason.TEXT_TOO_LONG,
            (totalTooLong as HandwritingRecognitionOutcome.Failure).reason,
        )
    }

    @Test
    fun outputCountCancellationAndOffMainThreadAreEnforced() = runBlocking {
        val file = imageFile()
        val source = HandwritingSourceMapping(null, null, HandwritingRect(0, 0, 32, 16), "a".repeat(64))
        val lines = (0 until 2).map {
            HandwritingLineResult(it, source, HandwritingLineStatus.UNREADABLE)
        }
        val many = FakeEngine(
            HandwritingRecognitionOutcome.Success(
                HandwritingRecognitionResult(
                    lines,
                    HandwritingEngineId("fake-handwriting"),
                    "1",
                    emptySet(),
                ),
            ),
        )
        val capped = LocalHandwritingRecognizer(
            many,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            limits = HandwritingRecognitionLimits(maxLines = 1),
            ioDispatcher = Dispatchers.Unconfined,
        ).recognize(HandwritingRecognitionRequest(file, HandwritingRect(0, 0, 32, 16)))
        assertEquals(
            HandwritingFailureReason.OUTPUT_TOO_LARGE,
            (capped as HandwritingRecognitionOutcome.Failure).reason,
        )

        val caller = Thread.currentThread()
        val worker = FakeEngine(
            HandwritingRecognitionOutcome.Unsupported(HandwritingUnsupportedReason.ENGINE_UNAVAILABLE),
        )
        LocalHandwritingRecognizer(
            worker,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            ioDispatcher = Dispatchers.IO,
        ).recognize(HandwritingRecognitionRequest(file, HandwritingRect(0, 0, 32, 16)))
        assertNotEquals(caller, worker.lastThread)
        assertTrue(worker.lastThread!!.name.contains("DefaultDispatcher"))

        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val blocking = object : HandwritingRecognitionEngine {
            override val engineId: HandwritingEngineId = HandwritingEngineId("blocking-handwriting")
            override val engineVersion: String = "1"
            override val supportedScripts: Set<HandwritingScript> = emptySet()
            override val supportedStyles: Set<HandwritingStyle> = emptySet()
            override fun recognize(
                request: HandwritingRecognitionEngineRequest,
                checkCancellation: () -> Unit,
            ): HandwritingRecognitionOutcome {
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
        val recognizer = LocalHandwritingRecognizer(
            blocking,
            FakeDecoder(HandwritingImageDimensions(100, 40)),
            ioDispatcher = Dispatchers.Default,
        )
        val job = launch(Dispatchers.Default) {
            recognizer.recognize(HandwritingRecognitionRequest(file, HandwritingRect(0, 0, 32, 16)))
        }
        started.await()
        job.cancelAndJoin()
        withTimeout(5_000) { stopped.await() }
        assertTrue(job.isCancelled)
    }
}
