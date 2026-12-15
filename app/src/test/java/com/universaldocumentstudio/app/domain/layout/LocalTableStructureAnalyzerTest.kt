package com.universaldocumentstudio.app.domain.layout

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalTableStructureAnalyzerTest {
    @get:Rule
    val temp = TemporaryFolder()

    private class FakeTableEngine(
        private val result: (TableStructureEngineRequest) -> TableStructureOutcome,
    ) : TableStructureEngine {
        override val engineId: LayoutEngineId = LayoutEngineId("fake-table")
        override val engineVersion: String = "1"
        var calls: Int = 0

        override fun detect(
            request: TableStructureEngineRequest,
            checkCancellation: () -> Unit,
        ): TableStructureOutcome {
            calls++
            checkCancellation()
            return result(request)
        }
    }

    private fun structure(rows: Int, columns: Int): TableStructure {
        val bounds = LayoutRect(0, 0, 100, 100)
        val columnSeparators = (1 until columns).map { it * (100.0 / columns) }
        val rowSeparators = (1 until rows).map { it * (100.0 / rows) }
        val cells = ArrayList<TableCellSlot>()
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                cells += TableCellSlot(
                    row = row,
                    column = column,
                    bounds = LayoutRect(column * 10, row * 10, column * 10 + 5, row * 10 + 5),
                    hasInk = true,
                )
            }
        }
        return TableStructure(
            bounds = bounds,
            rows = rows,
            columns = columns,
            columnSeparators = columnSeparators,
            rowSeparators = rowSeparators,
            cells = cells,
            warnings = emptySet(),
            confidence = LayoutConfidence.Unknown,
            engine = LayoutEngineId("fake-table"),
            engineVersion = "1",
        )
    }

    private fun imageFile(): File = temp.newFile("table.png").apply { writeBytes(byteArrayOf(1)) }

    @Test
    fun successRunsEngineAndReturnsStructure() = runBlocking {
        val file = imageFile()
        val engine = FakeTableEngine { TableStructureOutcome.Success(structure(2, 2)) }
        val analyzer = LocalTableStructureAnalyzer(engine, ioDispatcher = Dispatchers.Unconfined)
        val outcome = analyzer.detect(TableStructureRequest(file, LayoutRect(0, 0, 50, 50)))
        assertTrue(outcome is TableStructureOutcome.Success)
        assertEquals(4, (outcome as TableStructureOutcome.Success).structure.cells.size)
        assertEquals(1, engine.calls)
    }

    @Test
    fun invalidInputsReturnTypedFailuresWithoutCallingEngine() = runBlocking {
        val engine = FakeTableEngine { TableStructureOutcome.Success(structure(1, 1)) }
        val analyzer = LocalTableStructureAnalyzer(engine, ioDispatcher = Dispatchers.Unconfined)
        val region = LayoutRect(0, 0, 50, 50)

        val missing = analyzer.detect(TableStructureRequest(File(temp.root, "missing.png"), region))
        assertEquals(TableFailureReason.IMAGE_MISSING, (missing as TableStructureOutcome.Failure).reason)

        val directory = temp.newFolder("dir")
        val notFile = analyzer.detect(TableStructureRequest(directory, region))
        assertEquals(TableFailureReason.IMAGE_NOT_A_FILE, (notFile as TableStructureOutcome.Failure).reason)

        val empty = temp.newFile("empty.png")
        val emptyOutcome = analyzer.detect(TableStructureRequest(empty, region))
        assertEquals(TableFailureReason.IMAGE_EMPTY, (emptyOutcome as TableStructureOutcome.Failure).reason)

        val bytes = temp.newFile("large.png").apply { writeBytes(ByteArray(10)) }
        val limited = LocalTableStructureAnalyzer(
            engine,
            limits = LayoutAnalysisLimits(maxImageBytes = 5),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val tooLarge = limited.detect(TableStructureRequest(bytes, region))
        assertEquals(TableFailureReason.IMAGE_TOO_LARGE, (tooLarge as TableStructureOutcome.Failure).reason)
        assertEquals(0, engine.calls)
    }

    @Test
    fun engineFailureUnsupportedAndOutputCapPassThrough() = runBlocking {
        val file = imageFile()
        val region = LayoutRect(0, 0, 50, 50)

        val failure = FakeTableEngine {
            TableStructureOutcome.Failure(TableFailureReason.REGION_EMPTY, "empty")
        }
        val failureOutcome = LocalTableStructureAnalyzer(failure, ioDispatcher = Dispatchers.Unconfined)
            .detect(TableStructureRequest(file, region))
        assertEquals(TableFailureReason.REGION_EMPTY, (failureOutcome as TableStructureOutcome.Failure).reason)

        val unsupported = FakeTableEngine {
            TableStructureOutcome.Unsupported(TableUnsupportedReason.RULED_OR_BORDERED_TABLE_UNSUPPORTED)
        }
        val unsupportedOutcome = LocalTableStructureAnalyzer(unsupported, ioDispatcher = Dispatchers.Unconfined)
            .detect(TableStructureRequest(file, region))
        assertTrue(unsupportedOutcome is TableStructureOutcome.Unsupported)

        val tooManyCells = FakeTableEngine { TableStructureOutcome.Success(structure(2, 2)) }
        val capped = LocalTableStructureAnalyzer(
            tooManyCells,
            limits = LayoutAnalysisLimits(maxTableCells = 3),
            ioDispatcher = Dispatchers.Unconfined,
        ).detect(TableStructureRequest(file, region))
        assertEquals(TableFailureReason.OUTPUT_TOO_LARGE, (capped as TableStructureOutcome.Failure).reason)
    }

    @Test
    fun cancellationFromEnginePropagates() = runBlocking {
        val file = imageFile()
        val engine = object : TableStructureEngine {
            override val engineId: LayoutEngineId = LayoutEngineId("cancelling-table")
            override val engineVersion: String = "1"

            override fun detect(
                request: TableStructureEngineRequest,
                checkCancellation: () -> Unit,
            ): TableStructureOutcome {
                checkCancellation()
                throw CancellationException("cancelled")
            }
        }
        val analyzer = LocalTableStructureAnalyzer(engine, ioDispatcher = Dispatchers.Unconfined)
        try {
            analyzer.detect(TableStructureRequest(file, LayoutRect(0, 0, 50, 50)))
            fail("expected cancellation")
        } catch (_: CancellationException) {
            // expected
        }
    }
}
