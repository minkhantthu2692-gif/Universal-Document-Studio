package com.universaldocumentstudio.app.domain.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutModelsTest {
    @Test
    fun rectGeometryComputesIntersectionUnionAndIou() {
        val a = LayoutRect.of(0, 0, 10, 10)
        val b = LayoutRect.of(5, 5, 10, 10)
        assertEquals(10, a.width)
        assertEquals(10, a.height)
        assertTrue(a.intersects(b))
        assertEquals(25L, a.intersectionArea(b))
        assertEquals(25.0 / 175.0, a.iou(b), 1e-9)
        assertEquals(0.0, a.iou(LayoutRect.of(20, 20, 5, 5)), 0.0)
        assertEquals(LayoutRect(0, 0, 15, 15), a.union(b))
        assertEquals(1.0, a.iou(LayoutRect.of(0, 0, 10, 10)), 0.0)
    }

    @Test
    fun rectRejectsInvalidCoordinates() {
        assertThrows(IllegalArgumentException::class.java) { LayoutRect(-1, 0, 5, 5) }
        assertThrows(IllegalArgumentException::class.java) { LayoutRect(0, 0, 0, 5) }
        assertThrows(IllegalArgumentException::class.java) { LayoutRect(0, 0, 5, 0) }
        assertThrows(IllegalArgumentException::class.java) { LayoutRect(0, 5, 5, 3) }
    }

    @Test
    fun confidenceIsExplicitAndScaleValidated() {
        assertEquals(LayoutConfidence.Unknown, LayoutConfidence.Unknown)
        val reported = LayoutConfidence.Reported(0.5f, LayoutConfidenceScale.PROBABILITY_0_1)
        assertEquals(0.5f, (reported as LayoutConfidence.Reported).value)
        assertThrows(IllegalArgumentException::class.java) {
            LayoutConfidence.Reported(1.5f, LayoutConfidenceScale.PROBABILITY_0_1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            LayoutConfidence.Reported(101f, LayoutConfidenceScale.PERCENT_0_100)
        }
        assertThrows(IllegalArgumentException::class.java) {
            LayoutConfidence.Reported(Float.NaN, LayoutConfidenceScale.PERCENT_0_100)
        }
        assertEquals(LayoutConfidence.Unknown, LayoutConfidence.percentOrUnknown(Float.NaN))
        assertEquals(LayoutConfidence.Unknown, LayoutConfidence.percentOrUnknown(-1f))
        assertEquals(LayoutConfidence.Unknown, LayoutConfidence.percentOrUnknown(100.1f))
        assertTrue(LayoutConfidence.percentOrUnknown(100f) is LayoutConfidence.Reported)
    }

    @Test
    fun pageValidatesReadingOrderReferencesAndBounds() {
        val region = LayoutRegion(0, LayoutRegionKind.COLUMN, LayoutRect(0, 0, 10, 10), 0, 1)
        val line = LayoutLine(LayoutRect(0, 0, 10, 5), 0, 0)
        val valid = LayoutPage(
            imageWidthPx = 100,
            imageHeightPx = 100,
            regions = listOf(region),
            lines = listOf(line),
            diagnostics = emptyList(),
            engine = LayoutEngineId("test"),
            engineVersion = "1",
            unsupportedFeatures = setOf(LayoutUnsupportedFeature.CALIBRATED_CONFIDENCE),
        )
        assertEquals(1, valid.regions.size)

        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(regions = listOf(region, region.copy(readingOrder = 1)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(regions = listOf(region.copy(readingOrder = 1)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(regions = listOf(region.copy(parentId = 9)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(lines = listOf(line.copy(regionId = 5)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(lines = listOf(line.copy(bounds = LayoutRect(95, 0, 105, 5))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            valid.copy(diagnostics = listOf(LayoutDiagnostic(LayoutDiagnosticCode.OVERLAPPING_REGIONS, listOf(3))))
        }
    }

    @Test
    fun outcomeDetailIsBounded() {
        val fail = LayoutAnalysisOutcome.Failure(LayoutFailureReason.UNKNOWN, "x".repeat(LayoutAnalysisOutcome.MAX_DETAIL_LENGTH))
        assertEquals(LayoutFailureReason.UNKNOWN, fail.reason)
        assertThrows(IllegalArgumentException::class.java) {
            LayoutAnalysisOutcome.Failure(LayoutFailureReason.UNKNOWN, "x".repeat(LayoutAnalysisOutcome.MAX_DETAIL_LENGTH + 1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            LayoutAnalysisOutcome.Unsupported(LayoutUnsupportedReason.ENGINE_UNAVAILABLE, "x".repeat(201))
        }
    }

    @Test
    fun limitsMustBePositive() {
        assertThrows(IllegalArgumentException::class.java) { LayoutAnalysisLimits(maxImageBytes = 0) }
        assertThrows(IllegalArgumentException::class.java) { LayoutAnalysisLimits(maxDimensionPx = 0) }
        assertThrows(IllegalArgumentException::class.java) { LayoutAnalysisLimits(maxPixelCount = 0) }
        assertThrows(IllegalArgumentException::class.java) { LayoutAnalysisLimits(maxRegions = 0) }
        assertThrows(IllegalArgumentException::class.java) { LayoutAnalysisLimits(maxLines = 0) }
        assertThrows(IllegalArgumentException::class.java) { LayoutAnalysisLimits(maxTableCells = 0) }
    }

    @Test
    fun tableCellSpanRequiresExplicitUnknownOrValidSpans() {
        assertEquals(TableCellSpan.Unknown, TableCellSpan.Unknown)
        val reported = TableCellSpan.Reported(2, 1)
        assertEquals(2, (reported as TableCellSpan.Reported).rowSpan)
        val inferred = TableCellSpan.Inferred(1, 2)
        assertEquals(2, (inferred as TableCellSpan.Inferred).columnSpan)
        assertThrows(IllegalArgumentException::class.java) { TableCellSpan.Reported(0, 1) }
        assertThrows(IllegalArgumentException::class.java) { TableCellSpan.Reported(1, 0) }
        assertThrows(IllegalArgumentException::class.java) { TableCellSpan.Inferred(0, 1) }
        assertThrows(IllegalArgumentException::class.java) { TableCellSpan.Inferred(1, 0) }
    }

    @Test
    fun tableStructureValidatesGridSeparatorsAndCells() {
        val bounds = LayoutRect(0, 0, 100, 100)
        val cells = listOf(
            TableCellSlot(0, 0, LayoutRect(0, 0, 40, 40), true),
            TableCellSlot(0, 1, LayoutRect(60, 0, 100, 40), true),
            TableCellSlot(1, 0, LayoutRect(0, 60, 40, 100), false),
            TableCellSlot(1, 1, LayoutRect(60, 60, 100, 100), true),
        )
        val structure = TableStructure(
            bounds = bounds,
            rows = 2,
            columns = 2,
            columnSeparators = listOf(50.0),
            rowSeparators = listOf(50.0),
            cells = cells,
            warnings = setOf(TableUnsupportedFeature.MERGED_OR_SPLIT_CELL_SPANS),
            confidence = LayoutConfidence.Unknown,
            engine = LayoutEngineId("fake-table"),
            engineVersion = "1",
        )
        assertEquals(4, structure.cells.size)
        assertTrue(structure.cells.all { it.span == TableCellSpan.Unknown })

        assertThrows(IllegalArgumentException::class.java) {
            structure.copy(columnSeparators = listOf(50.0, 70.0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            structure.copy(columnSeparators = listOf(120.0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            structure.copy(rowSeparators = listOf(70.0, 50.0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            structure.copy(cells = cells.dropLast(1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            structure.copy(cells = listOf(cells[0], cells[0], cells[2], cells[3]))
        }
        assertThrows(IllegalArgumentException::class.java) {
            structure.copy(
                cells = listOf(
                    cells[0].copy(bounds = LayoutRect(0, 0, 150, 40)),
                    cells[1],
                    cells[2],
                    cells[3],
                ),
            )
        }
    }

    @Test
    fun tableStructureValidatesInferredSpanCoverage() {
        val bounds = LayoutRect(0, 0, 100, 100)
        val anchor = TableCellSlot(
            row = 0,
            column = 0,
            bounds = LayoutRect(0, 0, 100, 40),
            hasInk = true,
            span = TableCellSpan.Inferred(1, 2),
        )
        val covered = TableCellSlot(
            row = 0,
            column = 1,
            bounds = LayoutRect(60, 0, 100, 40),
            hasInk = false,
            coveredBy = TableCellPosition(0, 0),
        )
        val cells = listOf(
            anchor,
            covered,
            TableCellSlot(1, 0, LayoutRect(0, 60, 40, 100), true, TableCellSpan.Inferred(1, 1)),
            TableCellSlot(1, 1, LayoutRect(60, 60, 100, 100), true, TableCellSpan.Inferred(1, 1)),
        )
        val structure = TableStructure(
            bounds = bounds,
            rows = 2,
            columns = 2,
            columnSeparators = listOf(50.0),
            rowSeparators = listOf(50.0),
            cells = cells,
            warnings = emptySet(),
            confidence = LayoutConfidence.Unknown,
            engine = LayoutEngineId("fake-table"),
            engineVersion = "2",
        )
        assertEquals(2, (structure.cells[0].span as TableCellSpan.Inferred).columnSpan)

        assertThrows(IllegalArgumentException::class.java) {
            structure.copy(cells = listOf(anchor, covered.copy(coveredBy = null), cells[2], cells[3]))
        }
        assertThrows(IllegalArgumentException::class.java) {
            structure.copy(cells = listOf(anchor, covered.copy(coveredBy = TableCellPosition(1, 1)), cells[2], cells[3]))
        }
        assertThrows(IllegalArgumentException::class.java) {
            structure.copy(cells = listOf(anchor.copy(span = TableCellSpan.Inferred(3, 2)), covered, cells[2], cells[3]))
        }
        assertThrows(IllegalArgumentException::class.java) {
            covered.copy(span = TableCellSpan.Inferred(1, 1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            covered.copy(coveredBy = TableCellPosition(0, 1))
        }
    }

    @Test
    fun tableOutcomeDetailIsBounded() {
        assertEquals(
            LayoutAnalysisOutcome.MAX_DETAIL_LENGTH,
            TableStructureOutcome.MAX_DETAIL_LENGTH,
        )
        assertThrows(IllegalArgumentException::class.java) {
            TableStructureOutcome.Failure(TableFailureReason.UNKNOWN, "x".repeat(201))
        }
        assertThrows(IllegalArgumentException::class.java) {
            TableStructureOutcome.Unsupported(TableUnsupportedReason.ENGINE_UNAVAILABLE, "x".repeat(201))
        }
        assertEquals(3, LayoutEngineId("bad").value.length)
        assertThrows(IllegalArgumentException::class.java) { LayoutEngineId(" ") }
    }
}
