package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisLimits
import com.universaldocumentstudio.app.domain.layout.LayoutConfidence
import com.universaldocumentstudio.app.domain.layout.LayoutEngineId
import com.universaldocumentstudio.app.domain.layout.LayoutRect
import com.universaldocumentstudio.app.domain.layout.TableCellPosition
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
 * Rows and columns come from empty projection bands; separators are the gap midpoints. Empty
 * grid slots are conservatively associated with a single adjacent inked anchor when geometry
 * makes that anchor the only candidate, producing [TableCellSpan.Inferred] spans and explicit
 * [TableCellSlot.coveredBy] links. An empty slot with competing candidates is left unresolved and
 * reported through [TableUnsupportedFeature.MERGED_OR_SPLIT_CELL_SPANS] rather than guessed.
 * Tables with near-full-width/height ruling strokes are reported as
 * [TableUnsupportedReason.RULED_OR_BORDERED_TABLE_UNSUPPORTED] instead of producing a wrong grid.
 * Cell text is not recognized and confidence remains [LayoutConfidence.Unknown].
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

        val slotBounds = Array(rows) { rowIndex ->
            Array(columns) { columnIndex ->
                LayoutRect(
                    region.left + columnBands[columnIndex].first,
                    region.top + rowBands[rowIndex].first,
                    region.left + columnBands[columnIndex].last + 1,
                    region.top + rowBands[rowIndex].last + 1,
                )
            }
        }
        val hasInk = Array(rows) { rowIndex ->
            BooleanArray(columns) { columnIndex ->
                binary.inkCount(slotBounds[rowIndex][columnIndex]) > 0
            }
        }
        val rowSpans = Array(rows) { IntArray(columns) { 1 } }
        val columnSpans = Array(rows) { IntArray(columns) { 1 } }
        val coveredBy = Array(rows) { arrayOfNulls<TableCellPosition>(columns) }
        var ambiguousSpan = false

        fun anchorAt(row: Int, column: Int): TableCellPosition? {
            val anchor = coveredBy[row][column] ?: TableCellPosition(row, column)
            return if (hasInk[anchor.row][anchor.column]) anchor else null
        }

        fun expandedSpan(anchor: TableCellPosition, row: Int, column: Int): Pair<Int, Int> {
            val rowSpan = maxOf(anchor.row + rowSpans[anchor.row][anchor.column] - 1, row) - anchor.row + 1
            val columnSpan =
                maxOf(anchor.column + columnSpans[anchor.row][anchor.column] - 1, column) - anchor.column + 1
            return rowSpan to columnSpan
        }

        fun canExpand(anchor: TableCellPosition, rowSpan: Int, columnSpan: Int): Boolean {
            if (anchor.row + rowSpan > rows || anchor.column + columnSpan > columns) return false
            for (row in anchor.row until anchor.row + rowSpan) {
                for (column in anchor.column until anchor.column + columnSpan) {
                    if (row == anchor.row && column == anchor.column) continue
                    if (coveredBy[row][column] == anchor) continue
                    if (coveredBy[row][column] != null) return false
                    if (hasInk[row][column]) return false
                    if (rowSpans[row][column] != 1 || columnSpans[row][column] != 1) return false
                }
            }
            return true
        }

        fun expand(anchor: TableCellPosition, rowSpan: Int, columnSpan: Int) {
            rowSpans[anchor.row][anchor.column] = rowSpan
            columnSpans[anchor.row][anchor.column] = columnSpan
            for (row in anchor.row until anchor.row + rowSpan) {
                for (column in anchor.column until anchor.column + columnSpan) {
                    if (row == anchor.row && column == anchor.column) continue
                    coveredBy[row][column] = anchor
                }
            }
        }

        for (row in 0 until rows) {
            checkCancellation()
            for (column in 0 until columns) {
                if (hasInk[row][column] || coveredBy[row][column] != null) continue
                val left = if (column > 0) anchorAt(row, column - 1) else null
                val above = if (row > 0) anchorAt(row - 1, column) else null
                val candidates = listOfNotNull(left, above).distinct()
                if (candidates.size != 1) {
                    if (candidates.size > 1) ambiguousSpan = true
                    continue
                }
                val anchor = candidates.single()
                val (rowSpan, columnSpan) = expandedSpan(anchor, row, column)
                if (!canExpand(anchor, rowSpan, columnSpan)) {
                    ambiguousSpan = true
                    continue
                }
                expand(anchor, rowSpan, columnSpan)
            }
        }

        val cells = ArrayList<TableCellSlot>(rows * columns)
        for (row in 0 until rows) {
            checkCancellation()
            for (column in 0 until columns) {
                val anchor = coveredBy[row][column]
                if (anchor != null) {
                    cells += TableCellSlot(
                        row = row,
                        column = column,
                        bounds = slotBounds[row][column],
                        hasInk = hasInk[row][column],
                        span = TableCellSpan.Unknown,
                        coveredBy = anchor,
                    )
                    continue
                }
                val rowSpan = rowSpans[row][column]
                val columnSpan = columnSpans[row][column]
                var bounds = slotBounds[row][column]
                for (coveredRow in row until row + rowSpan) {
                    for (coveredColumn in column until column + columnSpan) {
                        bounds = bounds.union(slotBounds[coveredRow][coveredColumn])
                    }
                }
                cells += TableCellSlot(
                    row = row,
                    column = column,
                    bounds = bounds,
                    hasInk = binary.inkCount(bounds) > 0,
                    span = if (!hasInk[row][column] && rowSpan == 1 && columnSpan == 1) {
                        TableCellSpan.Unknown
                    } else {
                        TableCellSpan.Inferred(rowSpan, columnSpan)
                    },
                    coveredBy = null,
                )
            }
        }

        val warnings = if (ambiguousSpan) {
            UNSUPPORTED_FEATURES + TableUnsupportedFeature.MERGED_OR_SPLIT_CELL_SPANS
        } else {
            UNSUPPORTED_FEATURES
        }

        return TableStructureOutcome.Success(
            TableStructure(
                bounds = region,
                rows = rows,
                columns = columns,
                columnSeparators = columnSeparators,
                rowSeparators = rowSeparators,
                cells = cells,
                warnings = warnings,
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
        const val ENGINE_VERSION: String = "2"

        val UNSUPPORTED_FEATURES: Set<TableUnsupportedFeature> = setOf(
            TableUnsupportedFeature.CELL_TEXT_RECOGNITION,
            TableUnsupportedFeature.NESTED_TABLES,
            TableUnsupportedFeature.HEADER_DESIGNATION,
            TableUnsupportedFeature.CALIBRATED_STRUCTURE_CONFIDENCE,
        )
    }
}
