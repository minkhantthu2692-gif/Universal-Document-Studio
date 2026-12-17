package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow

/**
 * One anchor cell in an editable table grid.
 *
 * [sourceCell] is the original Document IR cell when this cell came from a document. It is null
 * for a cell the user created in a previously missing grid slot. Editable cells never fabricate a
 * source cell, confidence or source mapping.
 */
data class EditableTableCell(
    val id: String,
    val column: Int,
    val rowSpan: Int = 1,
    val columnSpan: Int = 1,
    val text: RichTextDocument = RichTextDocument.EMPTY,
    val sourceCell: TableCell? = null,
) {
    init {
        require(id.isNotBlank()) { "cell id must not be blank" }
        require(column >= 0) { "column must not be negative" }
        require(rowSpan >= 1) { "rowSpan must be at least 1" }
        require(columnSpan >= 1) { "columnSpan must be at least 1" }
    }
}

/** One row of anchor cells. A row with no cells keeps its grid positions missing. */
data class EditableTableRow(
    val cells: List<EditableTableCell> = emptyList(),
    val isHeader: Boolean = false,
    val sourceRow: TableRow? = null,
)

/** Position state of a single grid slot. Covered slots are not independent cells. */
sealed interface TableGridSlot {
    data class Anchor(val cell: EditableTableCell) : TableGridSlot

    data class Covered(val anchorRow: Int, val anchorColumn: Int) : TableGridSlot

    data object Missing : TableGridSlot
}

enum class TableEditFailure {
    ROW_OUT_OF_BOUNDS,
    COLUMN_OUT_OF_BOUNDS,
    COVERED_CELL,
    MISSING_CELL,
    INVALID_SPAN,
    SPAN_OUT_OF_BOUNDS,
    SPAN_OVERLAPS_CELL,
    SPAN_WOULD_BE_CUT,
    LAST_ROW,
    LAST_COLUMN,
}

sealed interface TableEditResult {
    data class Success(val table: EditableTable) : TableEditResult

    data class Failure(val reason: TableEditFailure) : TableEditResult
}

/**
 * Compose-free editable table model mapped from Document IR.
 *
 * The model is in-memory only. It preserves the original [sourceTable] metadata and every
 * unedited source cell so that mapping back never loses source data. Structural edits are
 * conservative: operations that would cut a merged span, overlap another cell or remove the last
 * row/column return a typed failure instead of guessing a new structure.
 */
data class EditableTable(
    val sourceTable: TablePayload,
    val rows: List<EditableTableRow>,
    val columnCount: Int,
    val headerRowCount: Int,
    val nextCellSequence: Int = 1,
) {
    init {
        require(rows.isNotEmpty()) { "an editable table needs at least one row" }
        require(columnCount >= 1) { "columnCount must be at least 1" }
        require(headerRowCount in 0..rows.size) { "headerRowCount must be within the rows" }
        require(nextCellSequence >= 1) { "nextCellSequence must be at least 1" }
    }

    val isEmpty: Boolean get() = rows.all { it.cells.isEmpty() }

    fun slotAt(row: Int, column: Int): TableGridSlot? {
        if (row !in rows.indices || column !in 0 until columnCount) return null
        anchorCovering(row, column)?.let { (anchorRow, cell) ->
            return if (anchorRow == row && cell.column == column) {
                TableGridSlot.Anchor(cell)
            } else {
                TableGridSlot.Covered(anchorRow, cell.column)
            }
        }
        return TableGridSlot.Missing
    }

    fun anchorAt(row: Int, column: Int): EditableTableCell? =
        rows.getOrNull(row)?.cells?.firstOrNull { it.column == column }

    /** Replaces a cell's text. Typing into a missing slot creates a user cell only for non-empty text. */
    fun withCellText(row: Int, column: Int, text: String): TableEditResult {
        if (row !in rows.indices) return TableEditResult.Failure(TableEditFailure.ROW_OUT_OF_BOUNDS)
        if (column !in 0 until columnCount) {
            return TableEditResult.Failure(TableEditFailure.COLUMN_OUT_OF_BOUNDS)
        }
        val rowModel = rows[row]
        val existing = anchorAt(row, column)
        if (existing == null) {
            if (slotAt(row, column) is TableGridSlot.Covered) {
                return TableEditResult.Failure(TableEditFailure.COVERED_CELL)
            }
            if (text.isEmpty()) return TableEditResult.Success(this)
            val (id, nextSequence) = generateCellId()
            val cell = EditableTableCell(
                id = id,
                column = column,
                text = RichTextDocument.of(text),
                sourceCell = null,
            )
            val updatedCells = (rowModel.cells + cell).sortedBy { it.column }
            val updatedRows = rows.toMutableList().also {
                it[row] = rowModel.copy(cells = updatedCells)
            }
            return TableEditResult.Success(copy(rows = updatedRows, nextCellSequence = nextSequence))
        }
        val nextDocument = existing.text.replaceText(text)
        if (nextDocument == existing.text) return TableEditResult.Success(this)
        val updatedRows = replaceCell(row) { cells ->
            cells.map { if (it.id == existing.id) it.copy(text = nextDocument) else it }
        }
        return TableEditResult.Success(copy(rows = updatedRows))
    }

    /**
     * Sets the header designation for one row. [headerRowCount] becomes the leading run of header
     * rows because Document IR stores both a per-row flag and a leading header count.
     */
    fun withRowHeader(row: Int, isHeader: Boolean): TableEditResult {
        if (row !in rows.indices) return TableEditResult.Failure(TableEditFailure.ROW_OUT_OF_BOUNDS)
        if (rows[row].isHeader == isHeader) return TableEditResult.Success(this)
        val updatedRows = rows.toMutableList().also {
            it[row] = it[row].copy(isHeader = isHeader)
        }
        return TableEditResult.Success(
            copy(rows = updatedRows, headerRowCount = leadingHeaderCount(updatedRows)),
        )
    }

    /**
     * Sets an explicit user-chosen span for an existing anchor cell. Every other grid slot in the
     * rectangle must be free or already covered by this cell; other cells are never dropped.
     * Shrinking a span leaves the released slots missing until the user adds content there.
     */
    fun withCellSpan(row: Int, column: Int, rowSpan: Int, columnSpan: Int): TableEditResult {
        if (rowSpan < 1 || columnSpan < 1) {
            return TableEditResult.Failure(TableEditFailure.INVALID_SPAN)
        }
        val existing = anchorAt(row, column)
            ?: return TableEditResult.Failure(
                if (slotAt(row, column) is TableGridSlot.Covered) {
                    TableEditFailure.COVERED_CELL
                } else {
                    TableEditFailure.MISSING_CELL
                },
            )
        if (row + rowSpan > rows.size || column + columnSpan > columnCount) {
            return TableEditResult.Failure(TableEditFailure.SPAN_OUT_OF_BOUNDS)
        }
        for (r in row until row + rowSpan) {
            for (c in column until column + columnSpan) {
                val occupant = anchorCovering(r, c) ?: continue
                val (anchorRow, cell) = occupant
                if (anchorRow != row || cell.id != existing.id) {
                    return TableEditResult.Failure(TableEditFailure.SPAN_OVERLAPS_CELL)
                }
            }
        }
        if (existing.rowSpan == rowSpan && existing.columnSpan == columnSpan) {
            return TableEditResult.Success(this)
        }
        val updatedRows = replaceCell(row) { cells ->
            cells.map {
                if (it.id == existing.id) it.copy(rowSpan = rowSpan, columnSpan = columnSpan) else it
            }
        }
        return TableEditResult.Success(copy(rows = updatedRows))
    }

    /** Inserts an empty (cell-less) row at [atIndex]. Refuses to cut a vertical span. */
    fun insertRow(atIndex: Int): TableEditResult {
        if (atIndex !in 0..rows.size) {
            return TableEditResult.Failure(TableEditFailure.ROW_OUT_OF_BOUNDS)
        }
        val cut = rows.withIndex().any { (rowIndex, rowModel) ->
            rowModel.cells.any { cell ->
                rowIndex < atIndex && atIndex < rowIndex + cell.rowSpan
            }
        }
        if (cut) return TableEditResult.Failure(TableEditFailure.SPAN_WOULD_BE_CUT)
        val updatedRows = rows.toMutableList().also { it.add(atIndex, EditableTableRow()) }
        return TableEditResult.Success(
            copy(rows = updatedRows, headerRowCount = leadingHeaderCount(updatedRows)),
        )
    }

    /** Removes a row. Refuses to remove the last row or to cut/delete a vertical span. */
    fun removeRow(row: Int): TableEditResult {
        if (row !in rows.indices) return TableEditResult.Failure(TableEditFailure.ROW_OUT_OF_BOUNDS)
        if (rows.size <= 1) return TableEditResult.Failure(TableEditFailure.LAST_ROW)
        val cut = rows.withIndex().any { (rowIndex, rowModel) ->
            rowModel.cells.any { cell ->
                (rowIndex == row && cell.rowSpan > 1) || row in (rowIndex + 1) until (rowIndex + cell.rowSpan)
            }
        }
        if (cut) return TableEditResult.Failure(TableEditFailure.SPAN_WOULD_BE_CUT)
        val updatedRows = rows.toMutableList().also { it.removeAt(row) }
        return TableEditResult.Success(
            copy(rows = updatedRows, headerRowCount = leadingHeaderCount(updatedRows)),
        )
    }

    /** Inserts an empty column at [atIndex]. Refuses to cut a horizontal span. */
    fun insertColumn(atIndex: Int): TableEditResult {
        if (atIndex !in 0..columnCount) {
            return TableEditResult.Failure(TableEditFailure.COLUMN_OUT_OF_BOUNDS)
        }
        val cut = rows.any { rowModel ->
            rowModel.cells.any { cell ->
                cell.columnSpan > 1 &&
                    cell.column < atIndex &&
                    atIndex < cell.column + cell.columnSpan
            }
        }
        if (cut) return TableEditResult.Failure(TableEditFailure.SPAN_WOULD_BE_CUT)
        val updatedRows = rows.map { rowModel ->
            rowModel.copy(
                cells = rowModel.cells.map { cell ->
                    if (cell.column >= atIndex) cell.copy(column = cell.column + 1) else cell
                },
            )
        }
        return TableEditResult.Success(copy(rows = updatedRows, columnCount = columnCount + 1))
    }

    /** Removes a column. Refuses to remove the last column or to cut/delete a horizontal span. */
    fun removeColumn(column: Int): TableEditResult {
        if (column !in 0 until columnCount) {
            return TableEditResult.Failure(TableEditFailure.COLUMN_OUT_OF_BOUNDS)
        }
        if (columnCount <= 1) return TableEditResult.Failure(TableEditFailure.LAST_COLUMN)
        val cut = rows.any { rowModel ->
            rowModel.cells.any { cell ->
                cell.columnSpan > 1 && column in cell.column until (cell.column + cell.columnSpan)
            }
        }
        if (cut) return TableEditResult.Failure(TableEditFailure.SPAN_WOULD_BE_CUT)
        val updatedRows = rows.map { rowModel ->
            rowModel.copy(
                cells = rowModel.cells.mapNotNull { cell ->
                    when {
                        cell.column == column -> null
                        cell.column > column -> cell.copy(column = cell.column - 1)
                        else -> cell
                    }
                },
            )
        }
        return TableEditResult.Success(copy(rows = updatedRows, columnCount = columnCount - 1))
    }

    private fun anchorCovering(row: Int, column: Int): Pair<Int, EditableTableCell>? {
        if (row !in rows.indices || column !in 0 until columnCount) return null
        for (r in 0..minOf(row, rows.lastIndex)) {
            rows[r].cells.forEach { cell ->
                if (row < r + cell.rowSpan && column in cell.column until (cell.column + cell.columnSpan)) {
                    return r to cell
                }
            }
        }
        return null
    }

    private fun replaceCell(
        row: Int,
        transform: (List<EditableTableCell>) -> List<EditableTableCell>,
    ): List<EditableTableRow> {
        val rowModel = rows[row]
        val updated = transform(rowModel.cells)
        return rows.toMutableList().also { it[row] = rowModel.copy(cells = updated) }
    }

    private fun generateCellId(): Pair<String, Int> {
        val used = buildSet {
            rows.forEach { rowModel ->
                rowModel.cells.forEach { cell ->
                    add(cell.id)
                    cell.sourceCell?.let { add(it.id) }
                }
            }
            sourceTable.rows.forEach { row -> row.cells.forEach { add(it.id) } }
        }
        var sequence = nextCellSequence.coerceAtLeast(1)
        while (true) {
            val candidate = "user-table-cell-$sequence"
            if (candidate !in used) return candidate to (sequence + 1)
            sequence++
        }
    }

    private fun leadingHeaderCount(rows: List<EditableTableRow>): Int =
        rows.takeWhile { it.isHeader }.size
}

/** Bounded in-memory snapshot history for table edits. P3.9 replaces this with command transactions. */
class TableEditorHistory(initial: EditableTable, limit: Int = 100) {
    init { require(limit > 0) { "history limit must be positive" } }
    private val limit = limit
    private val undoStack = ArrayDeque<EditableTable>()
    private val redoStack = ArrayDeque<EditableTable>()

    var current: EditableTable = initial
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(next: EditableTable): EditableTable {
        if (next == current) return current
        undoStack.addLast(current)
        while (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
        current = next
        return current
    }

    fun undo(): EditableTable? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        current = previous
        return current
    }

    fun redo(): EditableTable? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        current = next
        return current
    }

    fun reset(table: EditableTable): EditableTable {
        undoStack.clear()
        redoStack.clear()
        current = table
        return current
    }
}
