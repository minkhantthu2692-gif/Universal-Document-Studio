package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextPayload

/** Typed outcomes of mapping a Document IR table payload into the editable model. */
enum class TableMappingFailure {
    EMPTY_TABLE,
    INVALID_COLUMN_COUNT,
    INVALID_HEADER_ROW_COUNT,
    EMPTY_CELL_ID,
    DUPLICATE_CELL_ID,
    SPAN_OUT_OF_BOUNDS,
    OVERLAPPING_SPANS,
}

sealed interface TableMappingOutcome {
    data class Success(val table: EditableTable) : TableMappingOutcome

    data class Failure(val reason: TableMappingFailure) : TableMappingOutcome
}

/**
 * Maps Document IR table payloads to the editable table model and back without mutating the source.
 *
 * Mapping never pads ragged rows, invents spans, changes header flags or fabricates cell text.
 * Unedited cells keep their original ids, confidence, source mappings and extensions. A null
 * [TablePayload.columnCount] becomes the resolved grid width on the way out.
 */
object DocumentIrTableEditor {
    fun fromTablePayload(payload: TablePayload): TableMappingOutcome {
        if (payload.rows.isEmpty()) return TableMappingOutcome.Failure(TableMappingFailure.EMPTY_TABLE)
        payload.columnCount?.let { if (it < 1) return TableMappingOutcome.Failure(TableMappingFailure.INVALID_COLUMN_COUNT) }
        if (payload.headerRowCount < 0 || payload.headerRowCount > payload.rows.size) {
            return TableMappingOutcome.Failure(TableMappingFailure.INVALID_HEADER_ROW_COUNT)
        }

        val rowCount = payload.rows.size
        /** grid position to cell id of the anchor occupying it */
        val occupied = HashMap<Long, String>()
        val placedRows = ArrayList<EditableTableRow>(rowCount)
        var maxColumn = 0

        payload.rows.forEachIndexed { rowIndex, row ->
            val placed = ArrayList<EditableTableCell>(row.cells.size)
            var cursor = 0
            row.cells.forEach { cell ->
                if (cell.id.isBlank()) {
                    return TableMappingOutcome.Failure(TableMappingFailure.EMPTY_CELL_ID)
                }
                if (cell.rowSpan < 1 || cell.columnSpan < 1) {
                    return TableMappingOutcome.Failure(TableMappingFailure.SPAN_OUT_OF_BOUNDS)
                }
                if (placed.any { it.id == cell.id }) {
                    return TableMappingOutcome.Failure(TableMappingFailure.DUPLICATE_CELL_ID)
                }
                while (occupied.containsKey(gridKey(rowIndex, cursor))) cursor++
                if (payload.columnCount != null && cursor + cell.columnSpan > payload.columnCount) {
                    return TableMappingOutcome.Failure(TableMappingFailure.SPAN_OUT_OF_BOUNDS)
                }
                if (rowIndex + cell.rowSpan > rowCount) {
                    return TableMappingOutcome.Failure(TableMappingFailure.SPAN_OUT_OF_BOUNDS)
                }
                for (r in rowIndex until rowIndex + cell.rowSpan) {
                    for (c in cursor until cursor + cell.columnSpan) {
                        val key = gridKey(r, c)
                        if (occupied.containsKey(key)) {
                            return TableMappingOutcome.Failure(TableMappingFailure.OVERLAPPING_SPANS)
                        }
                        occupied[key] = cell.id
                    }
                }
                placed += EditableTableCell(
                    id = cell.id,
                    column = cursor,
                    rowSpan = cell.rowSpan,
                    columnSpan = cell.columnSpan,
                    text = DocumentIrTextEditor.fromTextPayload(cell.text ?: TextPayload()),
                    sourceCell = cell,
                )
                cursor += cell.columnSpan
                if (cursor > maxColumn) maxColumn = cursor
            }
            placedRows += EditableTableRow(
                cells = placed,
                isHeader = row.isHeader,
                sourceRow = row,
            )
        }

        val columns = payload.columnCount ?: maxColumn
        if (columns < 1) return TableMappingOutcome.Failure(TableMappingFailure.INVALID_COLUMN_COUNT)
        // Duplicate ids across different rows were checked through the occupancy table only when they
        // collide; check the full set explicitly here.
        val allIds = placedRows.flatMap { row -> row.cells.map { it.id } }
        if (allIds.size != allIds.toSet().size) {
            return TableMappingOutcome.Failure(TableMappingFailure.DUPLICATE_CELL_ID)
        }
        val table = EditableTable(
            sourceTable = payload,
            rows = placedRows,
            columnCount = columns,
            headerRowCount = payload.headerRowCount,
        )
        return TableMappingOutcome.Success(table)
    }

    fun toTablePayload(table: EditableTable): TablePayload {
        val rows = table.rows.map { rowModel ->
            val cells = rowModel.cells.sortedBy { it.column }.map { cell ->
                val source = cell.sourceCell
                if (source == null) {
                    TableCell(
                        id = cell.id,
                        rowSpan = cell.rowSpan,
                        columnSpan = cell.columnSpan,
                        text = DocumentIrTextEditor.toTextPayload(cell.text, TextPayload()),
                    )
                } else {
                    val sourceText = source.text
                    val unchanged = sourceText != null &&
                        DocumentIrTextEditor.fromTextPayload(sourceText) == cell.text
                    val textPayload = when {
                        unchanged -> sourceText
                        sourceText == null && cell.text.isEmpty -> null
                        else -> DocumentIrTextEditor.toTextPayload(
                            cell.text,
                            sourceText ?: TextPayload(),
                        )
                    }
                    source.copy(
                        rowSpan = cell.rowSpan,
                        columnSpan = cell.columnSpan,
                        text = textPayload,
                    )
                }
            }
            val base = rowModel.sourceRow
            val updated = if (base == null) {
                TableRow(cells = cells, isHeader = rowModel.isHeader)
            } else {
                base.copy(cells = cells, isHeader = rowModel.isHeader)
            }
            updated
        }
        return table.sourceTable.copy(
            rows = rows,
            columnCount = table.columnCount,
            headerRowCount = table.headerRowCount,
        )
    }

    private fun gridKey(row: Int, column: Int): Long =
        (row.toLong() shl 32) or (column.toLong() and 0xFFFFFFFFL)
}
