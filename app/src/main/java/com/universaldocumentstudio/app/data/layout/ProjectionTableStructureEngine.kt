package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisLimits
import com.universaldocumentstudio.app.domain.layout.LayoutConfidence
import com.universaldocumentstudio.app.domain.layout.LayoutEngineId
import com.universaldocumentstudio.app.domain.layout.LayoutRect
import com.universaldocumentstudio.app.domain.layout.TableCellSlot
import com.universaldocumentstudio.app.domain.layout.TableCellSpan
import com.universaldocumentstudio.app.domain.layout.TableFailureReason
import com.universaldocumentstudio.app.domain.layout.TableStructure
import com.universaldocumentstudio.app.domain.layout.TableStructureEngine
import com.universaldocumentstudio.app.domain.layout.TableStructureEngineRequest
import com.universaldocumentstudio.app.domain.layout.TableStructureOutcome
import com.universaldocumentstudio.app.domain.layout.TableUnsupportedFeature
import com.universaldocumentstudio.app.domain.layout.TableUnsupportedReason
import kotlin.math.ceil

/** Provisional thresholds carried over from the P0.12 projection baseline. */
data class ProjectionTableThresholds(
    val minimumColumnGapPx: Int = 12,
    val minimumColumnWidthPx: Int = 16,
    val minimumRowGapPx: Int = 8,
    val minimumRowHeightPx: Int = 6,
    val ruledLineCoverageFraction: Double = 0.9,
) {
    init {
        require(minimumColumnGapPx >= 0) { "minimumColumnGapPx must not be negative" }
        require(minimumColumnWidthPx >= 1) { "minimumColumnWidthPx must be positive" }
        require(minimumRowGapPx >= 0) { "minimumRowGapPx must not be negative" }
        require(minimumRowHeightPx >= 1) { "minimumRowHeightPx must be positive" }
        require(ruledLineCoverageFraction in 0.0..1.0) {
            "ruledLineCoverageFraction must be within 0..1"
        }
    }
}

/**
 * Pure-Kotlin production table-structure engine using whitespace projection inside a
 * caller-supplied region.
 *
 * Rows and columns come from empty projection bands; separators are the gap midpoints. The
 * engine deliberately does not model merged/split cells: every grid slot carries
 * [TableCellSpan.Unknown] and the result lists the unsupported capabilities, so a 1x1 span is
 * never fabricated. Tables with near-full-width/height ruling strokes are reported as
 * [TableUnsupportedReason.RULED_OR_BORDERED_TABLE_UNSUPPORTED] instead of producing a wrong grid.
 * Cell text is not recognized.
 */
class ProjectionTableStructureEngine(
    private val decoder: LayoutImageDecoder,
    private val thresholds: ProjectionTableThresholds = ProjectionTableThresholds(),
) : TableStructureEngine {
    override val engineId: LayoutEngineId = LayoutEngineId("projection-whitespace-table")

    override val engineVersion: String = ENGINE_VERSION

    override fun detect(
        request: TableStructureEngineRequest,
        checkCancellation: () -> Unit,
    ): TableStructureOutcome {
        checkCancellation()
        val dimensions = decoder.probeDimensions(request.imageFile)
            ?: return TableStructureOutcome.Failure(TableFailureReason.IMAGE_DECODE_FAILED)
        val limits = request.limits
        if (dimensions.width > limits.maxDimensionPx ||
            dimensions.height > limits.maxDimensionPx ||
            dimensions.width.toLong() * dimensions.height > limits.maxPixelCount
        ) {
            return TableStructureOutcome.Failure(TableFailureReason.IMAGE_TOO_LARGE)
        }
        val region = request.region
        if (region.right > dimensions.width || region.bottom > dimensions.height) {
            return TableStructureOutcome.Failure(TableFailureReason.INVALID_REGION)
        }
        checkCancellation()
        val raster = decoder.decodeLuma(request.imageFile, checkCancellation)
            ?: return TableStructureOutcome.Failure(TableFailureReason.IMAGE_DECODE_FAILED)
        if (raster.width != dimensions.width || raster.height != dimensions.height) {
            return TableStructureOutcome.Failure(TableFailureReason.IMAGE_DECODE_FAILED)
        }
        checkCancellation()
        val binary = LayoutBinarizer.binarize(raster, checkCancellation)
        checkCancellation()

        return detectOnBinary(binary, region, limits, checkCancellation)
    }

    private fun detectOnBinary(
        binary: BinaryPage,
        region: LayoutRect,
        limits: LayoutAnalysisLimits,
        checkCancellation: () -> Unit,
    ): TableStructureOutcome {
        val vertical = binary.verticalProjection(region)
        val horizontal = binary.horizontalProjection(region)
        if (vertical.isEmpty() || horizontal.isEmpty()) {
            return TableStructureOutcome.Failure(TableFailureReason.INVALID_REGION)
        }
        if (hasRulingStroke(vertical, horizontal, region)) {
            return TableStructureOutcome.Unsupported(
                TableUnsupportedReason.RULED_OR_BORDERED_TABLE_UNSUPPORTED,
                "Bordered/ruled table structure is not supported",
            )
        }

        val columnBands = ProjectionRuns.inkBands(
            counts = vertical,
            inkThreshold = 0,
            minimumGap = thresholds.minimumColumnGapPx,
            minimumSize = thresholds.minimumColumnWidthPx,
        )
        val rowBands = ProjectionRuns.inkBands(
            counts = horizontal,
            inkThreshold = 0,
            minimumGap = thresholds.minimumRowGapPx,
            minimumSize = thresholds.minimumRowHeightPx,
        )
        if (columnBands.isEmpty() || rowBands.isEmpty()) {
            return TableStructureOutcome.Failure(TableFailureReason.REGION_EMPTY)
        }
        val rows = rowBands.size
        val columns = columnBands.size
        if (rows.toLong() * columns > limits.maxTableCells) {
            return TableStructureOutcome.Failure(TableFailureReason.OUTPUT_TOO_LARGE)
        }

        val columnSeparators = columnBands.zipWithNext { left, right ->
            region.left + ProjectionRuns.gapMidpoint(left, right)
        }
        val rowSeparators = rowBands.zipWithNext { top, bottom ->
            region.top + ProjectionRuns.gapMidpoint(top, bottom)
        }

        val cells = ArrayList<TableCellSlot>(rows * columns)
        rowBands.forEachIndexed { rowIndex, rowBand ->
            checkCancellation()
            columnBands.forEachIndexed { columnIndex, columnBand ->
                val bounds = LayoutRect(
                    region.left + columnBand.first,
                    region.top + rowBand.first,
                    region.left + columnBand.last + 1,
                    region.top + rowBand.last + 1,
                )
                cells += TableCellSlot(
                    row = rowIndex,
                    column = columnIndex,
                    bounds = bounds,
                    hasInk = binary.inkCount(bounds) > 0,
                    span = TableCellSpan.Unknown,
                )
            }
        }

        return TableStructureOutcome.Success(
            TableStructure(
                bounds = region,
                rows = rows,
                columns = columns,
                columnSeparators = columnSeparators,
                rowSeparators = rowSeparators,
                cells = cells,
                warnings = UNSUPPORTED_FEATURES,
                confidence = LayoutConfidence.Unknown,
                engine = engineId,
                engineVersion = engineVersion,
            ),
        )
    }

    /** A near-full-width ink row or near-full-height ink column indicates ruling strokes. */
    private fun hasRulingStroke(
        vertical: IntArray,
        horizontal: IntArray,
        region: LayoutRect,
    ): Boolean {
        val minimumRowCount = ceil(thresholds.ruledLineCoverageFraction * region.width).toInt()
        if (horizontal.any { it >= minimumRowCount && it > 0 }) return true
        val minimumColumnCount = ceil(thresholds.ruledLineCoverageFraction * region.height).toInt()
        return vertical.any { it >= minimumColumnCount && it > 0 }
    }

    companion object {
        const val ENGINE_VERSION: String = "1"

        val UNSUPPORTED_FEATURES: Set<TableUnsupportedFeature> = setOf(
            TableUnsupportedFeature.MERGED_OR_SPLIT_CELL_SPANS,
            TableUnsupportedFeature.CELL_TEXT_RECOGNITION,
            TableUnsupportedFeature.NESTED_TABLES,
            TableUnsupportedFeature.HEADER_DESIGNATION,
            TableUnsupportedFeature.CALIBRATED_STRUCTURE_CONFIDENCE,
        )
    }
}
