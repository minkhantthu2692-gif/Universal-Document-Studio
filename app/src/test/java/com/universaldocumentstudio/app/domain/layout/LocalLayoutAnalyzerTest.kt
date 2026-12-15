package com.universaldocumentstudio.app.domain.layout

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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalLayoutAnalyzerTest {
    @get:Rule
    val temp = TemporaryFolder()

    private class FakeLayoutEngine(
        private val result: (LayoutAnalysisEngineRequest) -> LayoutAnalysisOutcome,
    ) : LayoutAnalysisEngine {
        override val engineId: LayoutEngineId = LayoutEngineId("fake-layout")
        override val engineVersion: String = "1"
        var calls: Int = 0

        override fun analyze(
            request: LayoutAnalysisEngineRequest,
            checkCancellation: () -> Unit,
        ): LayoutAnalysisOutcome {
            calls++
            checkCancellation()
            return result(request)
        }
    }

    private fun pageWith(regionsCount: Int, linesCount: Int = 0): LayoutPage {
        val regions = (0 until regionsCount).map { index ->
            LayoutRegion(
                id = index,
                kind = LayoutRegionKind.COLUMN,
                bounds = LayoutRect(index * 10, 0, index * 10 + 5, 5),
                readingOrder = index,
                lineCount = if (index == 0) linesCount else 0,
            )
        }
        val lines = if (regionsCount > 0) {
            (0 until linesCount).map { index ->
                LayoutLine(LayoutRect(0, index, 5, index + 1), 0, index)
            }
        } else {
            emptyList()
        }
        return LayoutPage(
            imageWidthPx = 100,
            imageHeightPx = 100,
            regions = regions,
            lines = lines,
            diagnostics = emptyList(),
            engine = LayoutEngineId("fake-layout"),
            engineVersion = "1",
            unsupportedFeatures = emptySet(),
        )
    }

    private fun imageFile(): File = temp.newFile("page.png").apply { writeBytes(byteArrayOf(1)) }

    @Test
    fun successRunsEngineAndReturnsPage() = runBlocking {
        val file = imageFile()
        val engine = FakeLayoutEngine { LayoutAnalysisOutcome.Success(pageWith(1)) }
        val analyzer = LocalLayoutAnalyzer(engine, ioDispatcher = Dispatchers.Unconfined)
        val outcome = analyzer.analyze(LayoutAnalysisRequest(file))
        assertTrue(outcome is LayoutAnalysisOutcome.Success)
        assertEquals(1, engine.calls)
        assertEquals(1, (outcome as LayoutAnalysisOutcome.Success).page.regions.size)
    }

    @Test
    fun invalidInputsReturnTypedFailuresWithoutCallingEngine() = runBlocking {
        val engine = FakeLayoutEngine { LayoutAnalysisOutcome.Success(pageWith(1)) }
        val analyzer = LocalLayoutAnalyzer(engine, ioDispatcher = Dispatchers.Unconfined)

        val missing = analyzer.analyze(LayoutAnalysisRequest(File(temp.root, "missing.png")))
        assertEquals(LayoutFailureReason.IMAGE_MISSING, (missing as LayoutAnalysisOutcome.Failure).reason)

        val directory = temp.newFolder("dir")
        val notFile = analyzer.analyze(LayoutAnalysisRequest(directory))
        assertEquals(LayoutFailureReason.IMAGE_NOT_A_FILE, (notFile as LayoutAnalysisOutcome.Failure).reason)

        val empty = temp.newFile("empty.png")
        val emptyOutcome = analyzer.analyze(LayoutAnalysisRequest(empty))
        assertEquals(LayoutFailureReason.IMAGE_EMPTY, (emptyOutcome as LayoutAnalysisOutcome.Failure).reason)

        val bytes = temp.newFile("large.png").apply { writeBytes(ByteArray(10)) }
        val limited = LocalLayoutAnalyzer(
            engine,
            limits = LayoutAnalysisLimits(maxImageBytes = 5),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val tooLarge = limited.analyze(LayoutAnalysisRequest(bytes))
        assertEquals(LayoutFailureReason.IMAGE_TOO_LARGE, (tooLarge as LayoutAnalysisOutcome.Failure).reason)
        assertEquals(0, engine.calls)
    }

    @Test
    fun engineFailureAndUnsupportedPassThrough() = runBlocking {
        val file = imageFile()
        val failure = FakeLayoutEngine {
            LayoutAnalysisOutcome.Failure(LayoutFailureReason.IO_ERROR, "bounded")
        }
        val failureOutcome = LocalLayoutAnalyzer(failure, ioDispatcher = Dispatchers.Unconfined)
            .analyze(LayoutAnalysisRequest(file))
        assertEquals(LayoutFailureReason.IO_ERROR, (failureOutcome as LayoutAnalysisOutcome.Failure).reason)
        assertEquals("bounded", failureOutcome.detail)

        val unsupported = FakeLayoutEngine {
            LayoutAnalysisOutcome.Unsupported(LayoutUnsupportedReason.ENGINE_UNAVAILABLE)
        }
        val unsupportedOutcome = LocalLayoutAnalyzer(unsupported, ioDispatcher = Dispatchers.Unconfined)
            .analyze(LayoutAnalysisRequest(file))
        assertTrue(unsupportedOutcome is LayoutAnalysisOutcome.Unsupported)
    }

    @Test
    fun outputBeyondCapsIsRejectedRatherThanTruncated() = runBlocking {
        val file = imageFile()
        val manyRegions = FakeLayoutEngine { LayoutAnalysisOutcome.Success(pageWith(2)) }
        val regionOutcome = LocalLayoutAnalyzer(
            manyRegions,
            limits = LayoutAnalysisLimits(maxRegions = 1),
            ioDispatcher = Dispatchers.Unconfined,
        ).analyze(LayoutAnalysisRequest(file))
        assertEquals(LayoutFailureReason.OUTPUT_TOO_LARGE, (regionOutcome as LayoutAnalysisOutcome.Failure).reason)

        val manyLines = FakeLayoutEngine { LayoutAnalysisOutcome.Success(pageWith(1, linesCount = 2)) }
        val lineOutcome = LocalLayoutAnalyzer(
            manyLines,
            limits = LayoutAnalysisLimits(maxLines = 1),
            ioDispatcher = Dispatchers.Unconfined,
        ).analyze(LayoutAnalysisRequest(file))
        assertEquals(LayoutFailureReason.OUTPUT_TOO_LARGE, (lineOutcome as LayoutAnalysisOutcome.Failure).reason)
    }

    @Test
    fun cancellationPropagatesAndStopsBlockingEngine() = runBlocking {
        val file = imageFile()
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val engine = object : LayoutAnalysisEngine {
            override val engineId: LayoutEngineId = LayoutEngineId("blocking-layout")
            override val engineVersion: String = "1"

            override fun analyze(
                request: LayoutAnalysisEngineRequest,
                checkCancellation: () -> Unit,
            ): LayoutAnalysisOutcome {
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
        val analyzer = LocalLayoutAnalyzer(engine, ioDispatcher = Dispatchers.Default)
        val job = launch(Dispatchers.Default) { analyzer.analyze(LayoutAnalysisRequest(file)) }
        started.await()
        job.cancelAndJoin()
        withTimeout(5_000) { stopped.await() }
        assertTrue(job.isCancelled)
    }
}
