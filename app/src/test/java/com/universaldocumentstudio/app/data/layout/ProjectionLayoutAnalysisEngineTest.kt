package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisEngineRequest
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisLimits
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisOutcome
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisRequest
import com.universaldocumentstudio.app.domain.layout.LayoutConfidence
import com.universaldocumentstudio.app.domain.layout.LayoutFailureReason
import com.universaldocumentstudio.app.domain.layout.LayoutRect
import com.universaldocumentstudio.app.domain.layout.LayoutRegionKind
import com.universaldocumentstudio.app.domain.layout.LayoutUnsupportedFeature
import com.universaldocumentstudio.app.domain.layout.LocalLayoutAnalyzer
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectionLayoutAnalysisEngineTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun metadata(directory: File): JsonObject =
        Json.parseToJsonElement(File(directory, "metadata.json").readText()).jsonObject

    private fun sample(metadata: JsonObject, id: String): JsonObject =
        metadata.getValue("samples").jsonArray
            .map { it.jsonObject }
            .first { it.getValue("id").jsonPrimitive.content == id }

    @Test
    fun corpusColumnsMatchGroundTruthAndReadingOrder() = runBlocking {
        val directory = layoutCorpusDirectory()
        assumeTrue("P0.12 layout corpus not found", directory != null)
        val corpus = directory!!
        val parsed = metadata(corpus)
        val analyzer = LocalLayoutAnalyzer(
            ProjectionLayoutAnalysisEngine(JvmImageDecoder()),
            ioDispatcher = Dispatchers.Unconfined,
        )
        for (id in listOf("single_column", "two_column", "three_column")) {
            val sample = sample(parsed, id)
            val file = File(corpus, sample.getValue("image").jsonPrimitive.content)
            val before = sha256Hex(file)
            val outcome = analyzer.analyze(LayoutAnalysisRequest(file))
            assertTrue("expected success for $id: $outcome", outcome is LayoutAnalysisOutcome.Success)
            val page = (outcome as LayoutAnalysisOutcome.Success).page

            assertEquals(sample.getValue("width").jsonPrimitive.int, page.imageWidthPx)
            assertEquals(sample.getValue("height").jsonPrimitive.int, page.imageHeightPx)
            assertEquals(ProjectionLayoutAnalysisEngine.ENGINE_VERSION, page.engineVersion)
            assertEquals(0, page.diagnostics.size)
            assertTrue(page.unsupportedFeatures.contains(LayoutUnsupportedFeature.HEADING_CLASSIFICATION))
            assertTrue(page.unsupportedFeatures.contains(LayoutUnsupportedFeature.CALIBRATED_CONFIDENCE))

            val groundTruth = sample.getValue("regions").jsonArray
                .map { it.jsonObject }
                .filter { it.getValue("kind").jsonPrimitive.content == "COLUMN" }
                .sortedBy { it.getValue("reading_order").jsonPrimitive.int }
            val detected = page.regions.sortedBy { it.readingOrder }
            assertEquals("column count for $id", groundTruth.size, detected.size)
            groundTruth.forEachIndexed { index, gt ->
                val bbox = gt.getValue("bbox").jsonArray.map { it.jsonPrimitive.int }
                val expected = LayoutRect.of(bbox[0], bbox[1], bbox[2], bbox[3])
                val region = detected[index]
                assertEquals(LayoutRegionKind.COLUMN, region.kind)
                assertEquals(index, region.readingOrder)
                assertEquals(LayoutConfidence.Unknown, region.confidence)
                assertTrue(region.lineCount > 0)
                assertTrue(
                    "IoU for $id column $index was ${expected.iou(region.bounds)}",
                    expected.iou(region.bounds) >= 0.9,
                )
            }

            val orderedLines = page.lines.sortedBy { it.readingOrder }
            assertEquals(page.lines.indices.toList(), orderedLines.map { it.readingOrder })
            assertTrue(orderedLines.all { line -> page.regions.any { it.id == line.regionId } })
            assertEquals("source image must stay immutable", before, sha256Hex(file))
        }
    }

    @Test
    fun rejectsImagesBeyondLimitsAndUndecodableFiles() = runBlocking {
        val directory = layoutCorpusDirectory()
        assumeTrue("P0.12 layout corpus not found", directory != null)
        val file = File(directory!!, "single_column.png")

        val limited = LocalLayoutAnalyzer(
            ProjectionLayoutAnalysisEngine(JvmImageDecoder()),
            limits = LayoutAnalysisLimits(maxPixelCount = 100),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val tooLarge = limited.analyze(LayoutAnalysisRequest(file))
        assertEquals(LayoutFailureReason.IMAGE_TOO_LARGE, (tooLarge as LayoutAnalysisOutcome.Failure).reason)

        val corrupt = temp.newFile("corrupt.png").apply { writeBytes("not an image".toByteArray()) }
        val corruptOutcome = LocalLayoutAnalyzer(
            ProjectionLayoutAnalysisEngine(JvmImageDecoder()),
            ioDispatcher = Dispatchers.Unconfined,
        ).analyze(LayoutAnalysisRequest(corrupt))
        assertEquals(
            LayoutFailureReason.IMAGE_DECODE_FAILED,
            (corruptOutcome as LayoutAnalysisOutcome.Failure).reason,
        )
    }

    @Test
    fun rejectsOutputBeyondConfiguredRegionAndLineCaps() = runBlocking {
        val directory = layoutCorpusDirectory()
        assumeTrue("P0.12 layout corpus not found", directory != null)
        val file = File(directory!!, "two_column.png")
        val engine = ProjectionLayoutAnalysisEngine(JvmImageDecoder())

        val regionCap = LocalLayoutAnalyzer(
            engine,
            limits = LayoutAnalysisLimits(maxRegions = 1),
            ioDispatcher = Dispatchers.Unconfined,
        ).analyze(LayoutAnalysisRequest(file))
        assertEquals(LayoutFailureReason.OUTPUT_TOO_LARGE, (regionCap as LayoutAnalysisOutcome.Failure).reason)

        val lineCap = LocalLayoutAnalyzer(
            engine,
            limits = LayoutAnalysisLimits(maxLines = 5),
            ioDispatcher = Dispatchers.Unconfined,
        ).analyze(LayoutAnalysisRequest(file))
        assertEquals(LayoutFailureReason.OUTPUT_TOO_LARGE, (lineCap as LayoutAnalysisOutcome.Failure).reason)
    }

    @Test
    fun engineHonorsCooperativeCancellation() {
        val directory = layoutCorpusDirectory()
        assumeTrue("P0.12 layout corpus not found", directory != null)
        val file = File(directory!!, "single_column.png")
        val engine = ProjectionLayoutAnalysisEngine(JvmImageDecoder())
        assertThrows(CancellationException::class.java) {
            engine.analyze(
                LayoutAnalysisEngineRequest(file, LayoutAnalysisLimits()),
            ) { throw CancellationException("test cancel") }
        }
    }
}
