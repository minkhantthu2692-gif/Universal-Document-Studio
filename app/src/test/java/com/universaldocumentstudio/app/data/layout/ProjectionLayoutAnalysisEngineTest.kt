package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisEngineRequest
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisLimits
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisOutcome
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisRequest
import com.universaldocumentstudio.app.domain.layout.LayoutConfidence
import com.universaldocumentstudio.app.domain.layout.LayoutEngineId
import com.universaldocumentstudio.app.domain.layout.LayoutFailureReason
import com.universaldocumentstudio.app.domain.layout.LayoutRect
import com.universaldocumentstudio.app.domain.layout.LayoutRegionCandidate
import com.universaldocumentstudio.app.domain.layout.LayoutRegionClassification
import com.universaldocumentstudio.app.domain.layout.LayoutRegionClassifier
import com.universaldocumentstudio.app.domain.layout.LayoutRegionKind
import com.universaldocumentstudio.app.domain.layout.LayoutRegionZone
import com.universaldocumentstudio.app.domain.layout.LayoutReadingOrderResolver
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
    fun corpusClassifiesRegionsAndReadingOrderWithSourceImmutability() = runBlocking {
        val directory = layoutCorpusDirectory()
        assumeTrue("P0.12 layout corpus not found", directory != null)
        val corpus = directory!!
        val parsed = metadata(corpus)
        val analyzer = LocalLayoutAnalyzer(
            ProjectionLayoutAnalysisEngine(JvmImageDecoder()),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val expectedKinds = linkedMapOf(
            "single_column" to listOf(
                LayoutRegionKind.HEADING,
                LayoutRegionKind.COLUMN,
                LayoutRegionKind.FOOTER,
            ),
            "two_column" to listOf(
                LayoutRegionKind.HEADING,
                LayoutRegionKind.COLUMN,
                LayoutRegionKind.COLUMN,
                LayoutRegionKind.FOOTER,
            ),
            "three_column" to listOf(
                LayoutRegionKind.HEADING,
                LayoutRegionKind.COLUMN,
                LayoutRegionKind.COLUMN,
                LayoutRegionKind.COLUMN,
                LayoutRegionKind.FOOTER,
            ),
            "table_borderless" to listOf(
                LayoutRegionKind.HEADING,
                LayoutRegionKind.TABLE,
                LayoutRegionKind.FOOTER,
            ),
            "table_merged" to listOf(
                LayoutRegionKind.HEADING,
                LayoutRegionKind.TABLE,
                LayoutRegionKind.FOOTER,
            ),
            "equation_block" to listOf(
                LayoutRegionKind.HEADING,
                LayoutRegionKind.EQUATION,
                LayoutRegionKind.FOOTER,
            ),
            "equation_mixed" to listOf(
                LayoutRegionKind.HEADING,
                LayoutRegionKind.COLUMN,
                LayoutRegionKind.EQUATION,
                LayoutRegionKind.COLUMN,
                LayoutRegionKind.FOOTER,
            ),
        )
        for ((id, kinds) in expectedKinds) {
            val sample = sample(parsed, id)
            val file = File(corpus, sample.getValue("image").jsonPrimitive.content)
            val before = sha256Hex(file)
            val outcome = analyzer.analyze(LayoutAnalysisRequest(file))
            assertTrue("expected success for $id: $outcome", outcome is LayoutAnalysisOutcome.Success)
            val page = (outcome as LayoutAnalysisOutcome.Success).page

            assertEquals(sample.getValue("width").jsonPrimitive.int, page.imageWidthPx)
            assertEquals(sample.getValue("height").jsonPrimitive.int, page.imageHeightPx)
            assertEquals(LayoutEngineId("projection-layout-analysis"), page.engine)
            assertEquals(ProjectionLayoutAnalysisEngine.ENGINE_VERSION, page.engineVersion)
            assertEquals(ProjectionLayoutAnalysisEngine.UNSUPPORTED_FEATURES, page.unsupportedFeatures)
            assertFalse(page.unsupportedFeatures.contains(LayoutUnsupportedFeature.HEADING_CLASSIFICATION))
            assertFalse(page.unsupportedFeatures.contains(LayoutUnsupportedFeature.TABLE_REGION_DETECTION))
            assertFalse(page.unsupportedFeatures.contains(LayoutUnsupportedFeature.EQUATION_REGION_DETECTION))
            assertTrue(page.unsupportedFeatures.contains(LayoutUnsupportedFeature.CALIBRATED_CONFIDENCE))
            assertEquals("unexpected diagnostics for $id", 0, page.diagnostics.size)

            val detected = page.regions.sortedBy { it.readingOrder }
            assertEquals("kinds for $id", kinds, detected.map { it.kind })
            assertEquals(detected.indices.toList(), detected.map { it.readingOrder })
            assertEquals(detected.indices.toList(), detected.map { it.id })
            detected.forEach { region ->
                assertEquals(LayoutConfidence.Unknown, region.confidence)
                assertTrue(region.lineCount > 0)
                assertEquals(region.lineCount, page.lines.count { it.regionId == region.id })
            }

            val orderedLines = page.lines.sortedBy { it.readingOrder }
            assertEquals(page.lines.indices.toList(), orderedLines.map { it.readingOrder })
            var previousRegionOrder = -1
            for (line in orderedLines) {
                val region = detected.first { it.id == line.regionId }
                assertTrue(
                    "line for $id lies outside its region bounds",
                    region.bounds.left <= line.bounds.left &&
                        region.bounds.top <= line.bounds.top &&
                        region.bounds.right >= line.bounds.right &&
                        region.bounds.bottom >= line.bounds.bottom,
                )
                assertTrue("line order must follow region order for $id", region.readingOrder >= previousRegionOrder)
                previousRegionOrder = region.readingOrder
            }

            val groundTruth = sample.getValue("regions").jsonArray
                .map { it.jsonObject }
                .sortedBy { it.getValue("reading_order").jsonPrimitive.int }
            var previousDetectedOrder = -1
            val matchedIds = mutableSetOf<Int>()
            for (gt in groundTruth) {
                val kind = LayoutRegionKind.valueOf(gt.getValue("kind").jsonPrimitive.content)
                val bbox = gt.getValue("bbox").jsonArray.map { it.jsonPrimitive.int }
                val expected = LayoutRect.of(bbox[0], bbox[1], bbox[2], bbox[3])
                val best = detected
                    .filter { it.kind == kind && it.id !in matchedIds }
                    .maxByOrNull { expected.iou(it.bounds) }
                assertNotNull("no detected $kind region for $id", best)
                val region = best!!
                assertTrue(
                    "IoU for $id $kind was ${expected.iou(region.bounds)}",
                    expected.iou(region.bounds) >= 0.9,
                )
                assertTrue(
                    "reading order for $id $kind was not increasing",
                    region.readingOrder > previousDetectedOrder,
                )
                previousDetectedOrder = region.readingOrder
                matchedIds += region.id
            }
            assertEquals("source image must stay immutable", before, sha256Hex(file))
        }
    }

    @Test
    fun engineUsesInjectedClassifierAndReadingOrderResolver() = runBlocking {
        val directory = layoutCorpusDirectory()
        assumeTrue("P0.12 layout corpus not found", directory != null)
        val file = File(directory!!, "single_column.png")
        val classifier = object : LayoutRegionClassifier {
            override val classifierId: LayoutEngineId = LayoutEngineId("test-classifier")
            override val classifierVersion: String = "1"

            override fun classify(
                candidate: LayoutRegionCandidate,
                pageWidthPx: Int,
                pageHeightPx: Int,
            ): LayoutRegionKind = when (candidate.zone) {
                LayoutRegionZone.TOP_MARGIN -> LayoutRegionKind.HEADING
                LayoutRegionZone.BODY -> LayoutRegionKind.FIGURE
                LayoutRegionZone.BOTTOM_MARGIN -> LayoutRegionKind.FOOTER
            }
        }
        val resolver = object : LayoutReadingOrderResolver {
            override val resolverId: LayoutEngineId = LayoutEngineId("test-resolver")
            override val resolverVersion: String = "1"

            override fun resolve(classifications: List<LayoutRegionClassification>): List<Int> =
                classifications.indices.reversed().toList()
        }
        val engine = ProjectionLayoutAnalysisEngine(
            decoder = JvmImageDecoder(),
            classifier = classifier,
            readingOrderResolver = resolver,
        )
        val outcome = LocalLayoutAnalyzer(engine, ioDispatcher = Dispatchers.Unconfined)
            .analyze(LayoutAnalysisRequest(file))
        assertTrue("expected success: $outcome", outcome is LayoutAnalysisOutcome.Success)
        val page = (outcome as LayoutAnalysisOutcome.Success).page
        assertEquals(
            listOf(LayoutRegionKind.FIGURE, LayoutRegionKind.FOOTER, LayoutRegionKind.HEADING),
            page.regions.sortedBy { it.readingOrder }.map { it.kind },
        )
    }

    @Test
    fun invalidReadingOrderPermutationReturnsTypedFailure() = runBlocking {
        val directory = layoutCorpusDirectory()
        assumeTrue("P0.12 layout corpus not found", directory != null)
        val file = File(directory!!, "single_column.png")
        val resolver = object : LayoutReadingOrderResolver {
            override val resolverId: LayoutEngineId = LayoutEngineId("broken-resolver")
            override val resolverVersion: String = "1"

            override fun resolve(classifications: List<LayoutRegionClassification>): List<Int> =
                listOf(0)
        }
        val engine = ProjectionLayoutAnalysisEngine(
            decoder = JvmImageDecoder(),
            readingOrderResolver = resolver,
        )
        val outcome = LocalLayoutAnalyzer(engine, ioDispatcher = Dispatchers.Unconfined)
            .analyze(LayoutAnalysisRequest(file))
        assertTrue("expected failure: $outcome", outcome is LayoutAnalysisOutcome.Failure)
        val failure = outcome as LayoutAnalysisOutcome.Failure
        assertEquals(LayoutFailureReason.UNKNOWN, failure.reason)
        assertNotNull(failure.detail)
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
