package com.universaldocumentstudio.app.domain.normalize

import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.Editability
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.layout.LayoutConfidence
import com.universaldocumentstudio.app.domain.layout.LayoutConfidenceScale
import com.universaldocumentstudio.app.domain.layout.LayoutDiagnostic
import com.universaldocumentstudio.app.domain.layout.LayoutDiagnosticCode
import com.universaldocumentstudio.app.domain.layout.LayoutEngineId
import com.universaldocumentstudio.app.domain.layout.LayoutLine
import com.universaldocumentstudio.app.domain.layout.LayoutPage
import com.universaldocumentstudio.app.domain.layout.LayoutRect
import com.universaldocumentstudio.app.domain.layout.LayoutRegion
import com.universaldocumentstudio.app.domain.layout.LayoutRegionKind
import com.universaldocumentstudio.app.domain.layout.LayoutUnsupportedFeature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutNormalizerTest {

    private val identity = NormalizationTestSupport.identity(SourceType.IMAGE)

    @Test
    fun `maps layout regions to source-mapped placeholders without inventing text`() {
        val layoutPage = LayoutPage(
            imageWidthPx = 800,
            imageHeightPx = 1000,
            regions = listOf(
                LayoutRegion(
                    id = 1,
                    kind = LayoutRegionKind.TEXT_BLOCK,
                    bounds = LayoutRect(20, 100, 400, 300),
                    readingOrder = 1,
                    lineCount = 1,
                    confidence = LayoutConfidence.Reported(0.6f, LayoutConfidenceScale.PROBABILITY_0_1),
                    parentId = 0,
                ),
                LayoutRegion(
                    id = 0,
                    kind = LayoutRegionKind.COLUMN,
                    bounds = LayoutRect(10, 10, 500, 500),
                    readingOrder = 0,
                    lineCount = 1,
                    confidence = LayoutConfidence.Unknown,
                ),
            ),
            lines = listOf(
                LayoutLine(LayoutRect(10, 10, 500, 30), regionId = 0, readingOrder = 0),
                LayoutLine(LayoutRect(20, 100, 400, 140), regionId = 1, readingOrder = 1),
            ),
            diagnostics = listOf(LayoutDiagnostic(LayoutDiagnosticCode.OVERLAPPING_REGIONS, listOf(0, 1))),
            engine = LayoutEngineId("projection-layout"),
            engineVersion = "2.0",
            unsupportedFeatures = setOf(
                LayoutUnsupportedFeature.CALIBRATED_CONFIDENCE,
                LayoutUnsupportedFeature.SKEW_AND_ROTATION,
            ),
        )

        val result = NormalizationTestSupport.success(LayoutNormalizer.normalize(layoutPage, identity))

        val irPage = result.document.pages.single()
        assertEquals(1, result.document.sourceInfo.pageCount)
        assertEquals(LengthUnit.PIXEL, irPage.size.unit)
        assertEquals(0, irPage.sourceMapping?.pageIndex)
        assertEquals("projection-layout", irPage.extensions.getValue("layoutEngine").toString().trim('"'))
        assertEquals("2.0", irPage.extensions.getValue("layoutEngineVersion").toString().trim('"'))

        val column = irPage.elements.single { it.id == "layout-region-0" }
        val block = irPage.elements.single { it.id == "layout-region-1" }
        assertEquals(column, irPage.elements[0])
        assertEquals(block, irPage.elements[1])
        assertNull(column.parentId)
        assertEquals("layout-region-0", block.parentId)
        assertEquals(ElementType.UNKNOWN, column.type)
        assertNull(column.text)
        assertNull(column.table)
        assertEquals(10.0, column.bounds?.x)
        assertEquals(10.0, column.bounds?.y)
        assertEquals(490.0, column.bounds?.width)
        assertEquals(490.0, column.bounds?.height)
        assertEquals(LengthUnit.PIXEL, column.bounds?.unit)
        assertEquals(ProvenanceState.RECONSTRUCTED, column.provenance)
        assertEquals(Editability.RASTER_FALLBACK, column.editability)
        assertEquals(Confidence.Unknown, column.confidence)
        assertEquals(
            Confidence.Reported(0.6f.toDouble(), ConfidenceScale.PROBABILITY_0_1, ConfidenceSource.LAYOUT),
            block.confidence,
        )
        assertEquals(SourceKind.IMAGE, column.sourceMapping?.sourceKind)
        assertEquals(ExtractionMethod.LAYOUT_ANALYSIS, column.sourceMapping?.extractionMethod)
        assertEquals(0, column.sourceMapping?.pageIndex)
        assertNull(column.sourceMapping?.rawText)
        assertEquals("COLUMN", column.extensions.getValue("regionKind").toString().trim('"'))
        assertEquals("TEXT_BLOCK", block.extensions.getValue("regionKind").toString().trim('"'))
        assertEquals("region-1", block.sourceMapping?.elementRef)
        assertEquals("projection-layout", block.engine?.engineId)
        assertEquals("2.0", block.engine?.engineVersion)

        val blockLines = block.extensions.getValue("lines").toString()
        assertTrue(blockLines.contains("bounds"))
        assertTrue(blockLines.contains("140"))
        val unsupported = irPage.extensions.getValue("unsupportedFeatures").toString()
        assertTrue(unsupported.contains("CALIBRATED_CONFIDENCE"))
        assertTrue(unsupported.contains("SKEW_AND_ROTATION"))
        assertTrue(irPage.extensions.getValue("diagnostics").toString().contains("OVERLAPPING_REGIONS"))

        assertEquals(2, result.report.elementCount)
        assertEquals(2, result.report.mappedElementCount)
        assertEquals(0, result.report.unmappedElementIds.size)
        assertEquals(0, result.report.elementsWithoutBounds)
        assertEquals(1, result.report.elementsWithoutKnownConfidence)
        assertEquals(2, result.report.sourceMappingIndex.byMethod(ExtractionMethod.LAYOUT_ANALYSIS).count { it.ownerKind == MappingOwnerKind.ELEMENT })
        assertEquals(
            result.document,
            DocumentIrCodec.decode(DocumentIrCodec.encode(result.document)),
        )
    }
}
