package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisLimits
import com.universaldocumentstudio.app.domain.layout.LayoutConfidence
import com.universaldocumentstudio.app.domain.layout.LayoutRect
import com.universaldocumentstudio.app.domain.layout.LocalTableStructureAnalyzer
import com.universaldocumentstudio.app.domain.layout.TableCellPosition
import com.universaldocumentstudio.app.domain.layout.TableCellSpan
import com.universaldocumentstudio.app.domain.layout.TableFailureReason
import com.universaldocumentstudio.app.domain.layout.TableStructureOutcome
import com.universaldocumentstudio.app.domain.layout.TableStructureRequest
import com.universaldocumentstudio.app.domain.layout.TableUnsupportedFeature
import com.universaldocumentstudio.app.domain.layout.TableUnsupportedReason
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.abs

class ProjectionTableStructureEngineTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun metadata(directory: File): JsonObject =
        Json.parseToJsonElement(File(directory, "metadata.json").readText()).jsonObject

    private fun sample(metadata: JsonObject, id: String): JsonObject =
        metadata.getValue("samples").jsonArray
            .map { it.jsonObject }
            .first { it.getValue("id").jsonPrimitive.content == id }

    private fun box(array: JsonArray): LayoutRect {
        val values = array.map { it.jsonPrimitive.int }
        return LayoutRect.of(values[0], values[1], values[2], values[3])
    }

    private fun table(parsed: JsonObject, id: String): Triple<File, JsonObject, LayoutRect> {
        val directory = layoutCorpusDirectory()
        assumeTrue("P0.12 layout corpus not found", directory != null)
        val corpus = directory!!
        val sample = sample(metadata(corpus), id)
        val file = File(corpus, sample.getValue("image").jsonPrimitive.content)
        val table = sample.getValue("tables").jsonArray.first().jsonObject
        return Triple(file, table, box(table.getValue("bbox").jsonArray))
    }

    @Test
    fun detectsBorderlessCorpusTableWithoutClaimingSpans() = runBlocking {
        val directory = layoutCorpusDirectory()
        assumeTrue("P0.12 layout corpus not found", directory != null)
        val (file, groundTruth, region) = table(metadata(directory!!), "table_borderless")
        val before = sha256Hex(file)
        val analyzer = LocalTableStructureAnalyzer(
            ProjectionTableStructureEngine(JvmImageDecoder()),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val outcome = analyzer.detect(TableStructureRequest(file, region))
        assertTrue("expected success: $outcome", outcome is TableStructureOutcome.Success)
        val structure = (outcome as TableStructureOutcome.Success).structure

        assertEquals(groundTruth.getValue("columns").jsonPrimitive.int, structure.columns)
        assertEquals(groundTruth.getValue("rows").jsonPrimitive.int, structure.rows)
        assertEquals(structure.rows * structure.columns, structure.cells.size)
        val expectedColumns = groundTruth.getValue("column_separators").jsonArray.map { it.jsonPrimitive.double }
        val expectedRows = groundTruth.getValue("row_separators").jsonArray.map { it.jsonPrimitive.double }
        expectedColumns.forEach { expected ->
            assertTrue("column separator $expected", structure.columnSeparators.any { abs(it - expected) <= 25.0 })
        }
        expectedRows.forEach { expected ->
            assertTrue("row separator $expected", structure.rowSeparators.any { abs(it - expected) <= 25.0 })
        }
        assertTrue(structure.cells.all { it.hasInk })
        assertTrue(structure.cells.all { it.coveredBy == null })
        assertTrue(structure.cells.all { it.span == TableCellSpan.Inferred(1, 1) })
        assertTrue(!structure.warnings.contains(TableUnsupportedFeature.MERGED_OR_SPLIT_CELL_SPANS))
        assertTrue(structure.warnings.contains(TableUnsupportedFeature.CELL_TEXT_RECOGNITION))
        assertEquals(LayoutConfidence.Unknown, structure.confidence)
        assertEquals(before, sha256Hex(file))
    }

    @Test
    fun mergedCorpusTableKeepsGridButLeavesSpansUnknown() = runBlocking {
        val directory = layoutCorpusDirectory()
        assumeTrue("P0.12 layout corpus not found", directory != null)
        val (file, groundTruth, region) = table(metadata(directory!!), "table_merged")
        val before = sha256Hex(file)
        val analyzer = LocalTableStructureAnalyzer(
            ProjectionTableStructureEngine(JvmImageDecoder()),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val outcome = analyzer.detect(TableStructureRequest(file, region))
        assertTrue("expected success: $outcome", outcome is TableStructureOutcome.Success)
        val structure = (outcome as TableStructureOutcome.Success).structure

        assertEquals(groundTruth.getValue("columns").jsonPrimitive.int, structure.columns)
        assertEquals(groundTruth.getValue("rows").jsonPrimitive.int, structure.rows)
        assertEquals(12, structure.cells.size)
        assertEquals(10, structure.cells.count { it.coveredBy == null })
        assertEquals(2, structure.cells.count { it.coveredBy != null })
        assertEquals(2, structure.cells.count { !it.hasInk })
        assertTrue(structure.cells.filter { it.coveredBy == null }.all { it.span is TableCellSpan.Inferred })
        assertTrue(!structure.warnings.contains(TableUnsupportedFeature.MERGED_OR_SPLIT_CELL_SPANS))

        val header = structure.cells.first { it.row == 0 && it.column == 0 }
        assertEquals(TableCellSpan.Inferred(1, 2), header.span)
        val headerCovered = structure.cells.first { it.row == 0 && it.column == 1 }
        assertEquals(TableCellPosition(0, 0), headerCovered.coveredBy)
        assertEquals(TableCellSpan.Unknown, headerCovered.span)
        assertTrue(!headerCovered.hasInk)

        val north = structure.cells.first { it.row == 1 && it.column == 0 }
        assertEquals(TableCellSpan.Inferred(2, 1), north.span)
        val northCovered = structure.cells.first { it.row == 2 && it.column == 0 }
        assertEquals(TableCellPosition(1, 0), northCovered.coveredBy)
        assertTrue(!northCovered.hasInk)
        assertEquals(before, sha256Hex(file))
    }

    @Test
    fun ambiguousEmptySlotIsNotGuessedAsMerged() = runBlocking {
        val width = 100
        val height = 100
        val luma = ByteArray(width * height) { 255.toByte() }
        fun black(x0: Int, y0: Int, x1: Int, y1: Int) {
            for (y in y0 until y1) {
                for (x in x0 until x1) luma[y * width + x] = 0
            }
        }
        black(10, 10, 30, 20)
        black(60, 10, 80, 20)
        black(10, 60, 30, 70)

        val file = temp.newFile("ambiguous.png").apply { writeBytes(byteArrayOf(1)) }
        val analyzer = LocalTableStructureAnalyzer(
            ProjectionTableStructureEngine(InMemoryLayoutImageDecoder(LayoutRaster(width, height, luma))),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val outcome = analyzer.detect(TableStructureRequest(file, LayoutRect(0, 0, width, height)))
        assertTrue("expected success: $outcome", outcome is TableStructureOutcome.Success)
        val structure = (outcome as TableStructureOutcome.Success).structure

        assertEquals(2, structure.rows)
        assertEquals(2, structure.columns)
        assertEquals(4, structure.cells.size)
        assertTrue(structure.cells.all { it.coveredBy == null })
        assertTrue(structure.cells.filter { it.hasInk }.all { it.span == TableCellSpan.Inferred(1, 1) })
        val unresolved = structure.cells.first { it.row == 1 && it.column == 1 }
        assertTrue(!unresolved.hasInk)
        assertEquals(TableCellSpan.Unknown, unresolved.span)
        assertTrue(structure.warnings.contains(TableUnsupportedFeature.MERGED_OR_SPLIT_CELL_SPANS))
    }

    @Test
    fun ruledTableIsReportedUnsupportedRatherThanGuessed() = runBlocking {
        val width = 200
        val height = 120
        val luma = ByteArray(width * height) { 255.toByte() }
        fun black(x0: Int, y0: Int, x1: Int, y1: Int) {
            for (y in y0 until y1) {
                for (x in x0 until x1) luma[y * width + x] = 0
            }
        }
        black(10, 10, width - 10, 12)
        black(10, height - 12, width - 10, height - 10)
        black(10, 10, 12, height - 10)
        black(width - 12, 10, width - 10, height - 10)
        black(10, height / 2, width - 10, height / 2 + 2)

        val file = temp.newFile("ruled.png").apply { writeBytes(byteArrayOf(1)) }
        val analyzer = LocalTableStructureAnalyzer(
            ProjectionTableStructureEngine(InMemoryLayoutImageDecoder(LayoutRaster(width, height, luma))),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val outcome = analyzer.detect(TableStructureRequest(file, LayoutRect(0, 0, width, height)))
        assertTrue("expected unsupported: $outcome", outcome is TableStructureOutcome.Unsupported)
        assertEquals(
            TableUnsupportedReason.RULED_OR_BORDERED_TABLE_UNSUPPORTED,
            (outcome as TableStructureOutcome.Unsupported).reason,
        )
    }

    @Test
    fun emptyInvalidLimitedAndUndecodableInputsReturnTypedOutcomes() = runBlocking {
        val file = temp.newFile("input.png").apply { writeBytes(byteArrayOf(1)) }

        val blank = LayoutRaster(100, 100, ByteArray(100 * 100) { 255.toByte() })
        val blankAnalyzer = LocalTableStructureAnalyzer(
            ProjectionTableStructureEngine(InMemoryLayoutImageDecoder(blank)),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val emptyRegion = blankAnalyzer.detect(TableStructureRequest(file, LayoutRect(0, 0, 100, 100)))
        assertEquals(TableFailureReason.REGION_EMPTY, (emptyRegion as TableStructureOutcome.Failure).reason)

        val outside = blankAnalyzer.detect(TableStructureRequest(file, LayoutRect(0, 0, 120, 100)))
        assertEquals(TableFailureReason.INVALID_REGION, (outside as TableStructureOutcome.Failure).reason)

        val tooLarge = LocalTableStructureAnalyzer(
            ProjectionTableStructureEngine(InMemoryLayoutImageDecoder(blank)),
            limits = LayoutAnalysisLimits(maxPixelCount = 100),
            ioDispatcher = Dispatchers.Unconfined,
        ).detect(TableStructureRequest(file, LayoutRect(0, 0, 100, 100)))
        assertEquals(TableFailureReason.IMAGE_TOO_LARGE, (tooLarge as TableStructureOutcome.Failure).reason)

        val corrupt = temp.newFile("corrupt.png").apply { writeBytes("not an image".toByteArray()) }
        val corruptOutcome = LocalTableStructureAnalyzer(
            ProjectionTableStructureEngine(JvmImageDecoder()),
            ioDispatcher = Dispatchers.Unconfined,
        ).detect(TableStructureRequest(corrupt, LayoutRect(0, 0, 10, 10)))
        assertEquals(
            TableFailureReason.IMAGE_DECODE_FAILED,
            (corruptOutcome as TableStructureOutcome.Failure).reason,
        )
    }
}
