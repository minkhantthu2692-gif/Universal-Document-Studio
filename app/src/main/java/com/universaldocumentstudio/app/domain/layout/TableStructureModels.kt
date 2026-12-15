package com.universaldocumentstudio.app.domain.layout

import java.io.File

/** Zero-based grid position of a table cell anchor. */
data class TableCellPosition(
    val row: Int,
    val column: Int,
) {
    init {
        require(row >= 0) { "row must not be negative" }
        require(column >= 0) { "column must not be negative" }
    }
}

/**
 * Merged/split-cell information for a table grid slot.
 *
 * [Unknown] is explicit: a slot either has no verified span or is covered by another anchor.
 * [Reported] means a structure source supplied the span. [Inferred] means geometry alone
 * suggested the span and must not be presented as a calibrated or verified structure.
 */
sealed interface TableCellSpan {
    data object Unknown : TableCellSpan

    data class Reported(
        val rowSpan: Int,
        val columnSpan: Int,
    ) : TableCellSpan {
        init {
            require(rowSpan >= 1) { "rowSpan must be at least 1" }
            require(columnSpan >= 1) { "columnSpan must be at least 1" }
        }
    }

    data class Inferred(
        val rowSpan: Int,
        val columnSpan: Int,
    ) : TableCellSpan {
        init {
            require(rowSpan >= 1) { "rowSpan must be at least 1" }
            require(columnSpan >= 1) { "columnSpan must be at least 1" }
        }
    }
}

private val TableCellSpan.rowCount: Int
    get() = when (this) {
        TableCellSpan.Unknown -> 1
        is TableCellSpan.Reported -> rowSpan
        is TableCellSpan.Inferred -> rowSpan
    }

private val TableCellSpan.columnCount: Int
    get() = when (this) {
        TableCellSpan.Unknown -> 1
        is TableCellSpan.Reported -> columnSpan
        is TableCellSpan.Inferred -> columnSpan
    }

/**
 * One observed grid slot in a table structure.
 *
 * [hasInk] only records whether source ink falls inside the slot geometry. Cell text is not
 * recognized, and an empty slot may be an empty cell or part of an inferred merged cell.
 * [coveredBy] points at the anchor whose span covers this slot; covered slots keep
 * [TableCellSpan.Unknown] and must not be treated as independent cells. [bounds] is the merged
 * rectangle for an anchor span and the grid-slot rectangle for a covered slot.
 */
data class TableCellSlot(
    val row: Int,
    val column: Int,
    val bounds: LayoutRect,
    val hasInk: Boolean,
    val span: TableCellSpan = TableCellSpan.Unknown,
    val coveredBy: TableCellPosition? = null,
) {
    init {
        require(row >= 0) { "row must not be negative" }
        require(column >= 0) { "column must not be negative" }
        require(coveredBy == null || span == TableCellSpan.Unknown) {
            "a covered slot cannot also report a span"
        }
        require(coveredBy != TableCellPosition(row, column)) { "a slot cannot cover itself" }
    }
}

/** Capabilities the table engine explicitly does not provide for a result. */
enum class TableUnsupportedFeature {
    MERGED_OR_SPLIT_CELL_SPANS,
    CELL_TEXT_RECOGNITION,
    NESTED_TABLES,
    HEADER_DESIGNATION,
    CALIBRATED_STRUCTURE_CONFIDENCE,
}

/** Immutable projection-derived table structure for a caller-supplied region. */
data class TableStructure(
    val bounds: LayoutRect,
    val rows: Int,
    val columns: Int,
    /** Absolute x positions of interior column separators, left to right. */
    val columnSeparators: List<Double>,
    /** Absolute y positions of interior row separators, top to bottom. */
    val rowSeparators: List<Double>,
    val cells: List<TableCellSlot>,
    val warnings: Set<TableUnsupportedFeature>,
    val confidence: LayoutConfidence,
    val engine: LayoutEngineId,
    val engineVersion: String?,
) {
    init {
        require(rows >= 1) { "rows must be at least 1" }
        require(columns >= 1) { "columns must be at least 1" }
        require(columnSeparators.size == columns - 1) {
            "there must be one fewer interior column separator than columns"
        }
        require(rowSeparators.size == rows - 1) {
            "there must be one fewer interior row separator than rows"
        }
        require(columnSeparators.all { it.isFinite() && it > bounds.left && it < bounds.right }) {
            "column separators must lie strictly inside the table bounds"
        }
        require(columnSeparators.sorted() == columnSeparators) {
            "column separators must be ordered left to right"
        }
        require(rowSeparators.all { it.isFinite() && it > bounds.top && it < bounds.bottom }) {
            "row separators must lie strictly inside the table bounds"
        }
        require(rowSeparators.sorted() == rowSeparators) {
            "row separators must be ordered top to bottom"
        }
        require(engineVersion == null || engineVersion.length <= LayoutPage.MAX_ENGINE_VERSION_LENGTH) {
            "engineVersion must be at most ${LayoutPage.MAX_ENGINE_VERSION_LENGTH} characters"
        }
        require(cells.size == rows * columns) { "cells must cover every grid slot" }
        require(cells.map { it.row to it.column }.toSet().size == cells.size) {
            "cell grid positions must be unique"
        }
        require(cells.all { it.row in 0 until rows && it.column in 0 until columns }) {
            "cell grid positions must be inside the table"
        }
        require(cells.all {
            it.bounds.left >= bounds.left && it.bounds.top >= bounds.top &&
                it.bounds.right <= bounds.right && it.bounds.bottom <= bounds.bottom
        }) {
            "cell bounds must lie inside the table bounds"
        }

        val byPosition = cells.associateBy { TableCellPosition(it.row, it.column) }
        val coverage = HashMap<TableCellPosition, TableCellPosition>(cells.size)
        for (cell in cells) {
            if (cell.coveredBy != null) {
                val anchor = byPosition[cell.coveredBy]
                require(anchor != null && anchor.coveredBy == null) {
                    "covered slots must point at an anchor cell"
                }
                require(anchor.span != TableCellSpan.Unknown) {
                    "a covered slot must point at an explicit span"
                }
                continue
            }
            val anchorPosition = TableCellPosition(cell.row, cell.column)
            val rowSpan = cell.span.rowCount
            val columnSpan = cell.span.columnCount
            require(cell.row + rowSpan <= rows && cell.column + columnSpan <= columns) {
                "cell spans must stay inside the table"
            }
            for (row in cell.row until cell.row + rowSpan) {
                for (column in cell.column until cell.column + columnSpan) {
                    val covered = TableCellPosition(row, column)
                    val slot = byPosition[covered]
                    require(slot != null) { "cell spans must cover every grid slot" }
                    if (covered == anchorPosition) {
                        require(slot.coveredBy == null) { "an anchor slot cannot be covered" }
                    } else {
                        require(slot.coveredBy == anchorPosition) {
                            "every slot inside a span must point at its anchor"
                        }
                    }
                    require(coverage.put(covered, anchorPosition) == null) {
                        "cell spans must not overlap"
                    }
                }
            }
        }
        require(coverage.size == cells.size) { "cell spans must cover every grid slot exactly once" }
    }
}

/** A request to detect table structure inside a caller-supplied source region. */
data class TableStructureRequest(
    val imageFile: File,
    val region: LayoutRect,
)

/** A request handed from the coordinator to a concrete table-structure engine. */
data class TableStructureEngineRequest(
    val imageFile: File,
    val region: LayoutRect,
    val limits: LayoutAnalysisLimits,
)

enum class TableUnsupportedReason {
    /** Bordered/ruled tables are not supported by the whitespace-projection engine. */
    RULED_OR_BORDERED_TABLE_UNSUPPORTED,

    /** The engine cannot run on this device. */
    ENGINE_UNAVAILABLE,
}

enum class TableFailureReason {
    IMAGE_MISSING,
    IMAGE_NOT_A_FILE,
    IMAGE_EMPTY,
    IMAGE_TOO_LARGE,
    IMAGE_DECODE_FAILED,
    INVALID_REGION,
    REGION_EMPTY,
    OUTPUT_TOO_LARGE,
    IO_ERROR,
    UNKNOWN,
}

/** Typed outcome of table-structure detection. */
sealed interface TableStructureOutcome {
    data class Success(val structure: TableStructure) : TableStructureOutcome

    data class Unsupported(
        val reason: TableUnsupportedReason,
        val detail: String? = null,
    ) : TableStructureOutcome {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    data class Failure(
        val reason: TableFailureReason,
        val detail: String? = null,
    ) : TableStructureOutcome {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    companion object {
        const val MAX_DETAIL_LENGTH: Int = LayoutAnalysisOutcome.MAX_DETAIL_LENGTH
    }
}
