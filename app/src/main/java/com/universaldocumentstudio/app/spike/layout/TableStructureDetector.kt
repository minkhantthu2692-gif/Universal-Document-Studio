package com.universaldocumentstudio.app.spike.layout

/**
 * Borderless table structure detector. Given a table region, it measures the vertical and
 * horizontal ink projections and treats empty whitespace bands as column and row separators. This
 * is the classic whitespace-projection baseline: good for aligned borderless tables, weak for
 * merged cells and ruled tables (the thin border strokes dominate the projections).
 *
 * The caller must supply the table region. Region detection is a separate problem, so this isolates
 * table-structure accuracy from layout accuracy on purpose.
 */
data class TableThresholds(
    val minimumColumnGapPx: Int = 12,
    val minimumColumnWidthPx: Int = 16,
    val minimumRowGapPx: Int = 8,
    val minimumRowHeightPx: Int = 6,
)

data class TableCellBox(
    val row: Int,
    val column: Int,
    val rowSpan: Int,
    val columnSpan: Int,
    val bounds: PixelBox,
)

data class DetectedTable(
    val bounds: PixelBox,
    val rows: Int,
    val columns: Int,
    /** Absolute x positions of interior column separators, left to right. */
    val columnSeparators: List<Double>,
    /** Absolute y positions of interior row separators, top to bottom. */
    val rowSeparators: List<Double>,
    val cells: List<TableCellBox>,
    /** Whether any merged (span > 1) cell was recovered. The baseline never does. */
    val mergedCellsDetected: Boolean,
)

object TableStructureDetector {
    fun detect(
        binary: BinaryPage,
        region: PixelBox,
        thresholds: TableThresholds = TableThresholds(),
    ): DetectedTable {
        val vertical = binary.verticalProjection(region)
        val horizontal = binary.horizontalProjection(region)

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

        val columnSeparators = columnBands.zipWithNext { left, right ->
            region.left + ProjectionRuns.gapMidpoint(left, right)
        }
        val rowSeparators = rowBands.zipWithNext { top, bottom ->
            region.top + ProjectionRuns.gapMidpoint(top, bottom)
        }

        val cells = ArrayList<TableCellBox>()
        rowBands.forEachIndexed { rowIndex, rowBand ->
            columnBands.forEachIndexed { columnIndex, columnBand ->
                cells += TableCellBox(
                    row = rowIndex,
                    column = columnIndex,
                    rowSpan = 1,
                    columnSpan = 1,
                    bounds = PixelBox(
                        region.left + columnBand.first,
                        region.top + rowBand.first,
                        region.left + columnBand.last + 1,
                        region.top + rowBand.last + 1,
                    ),
                )
            }
        }

        return DetectedTable(
            bounds = region,
            rows = rowBands.size,
            columns = columnBands.size,
            columnSeparators = columnSeparators,
            rowSeparators = rowSeparators,
            cells = cells,
            mergedCellsDetected = false,
        )
    }
}
