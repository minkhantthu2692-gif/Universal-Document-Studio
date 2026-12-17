package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.InlineStyle as IrInlineStyle
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRole
import com.universaldocumentstudio.app.domain.ir.TextRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableEditorTest {
    private fun mergedPayload() = TablePayload(
        rows = listOf(
            TableRow(
                cells = listOf(
                    TableCell(
                        id = "h1",
                        columnSpan = 2,
                        text = TextPayload(plainText = "Item", rawText = "Item raw"),
                        confidence = Confidence.Unknown,
                        sourceMapping = SourceMapping(
                            sourceKind = SourceKind.DOCX,
                            packagePart = "word/document.xml",
                            elementRef = "tbl/cell1",
                        ),
                    ),
                    TableCell(id = "h2", text = TextPayload(plainText = "Price")),
                ),
                isHeader = true,
            ),
            TableRow(
                cells = listOf(
                    TableCell(id = "r1c1", text = TextPayload(plainText = "Rice")),
                    TableCell(id = "r1c2", text = TextPayload(plainText = "1,200")),
                    TableCell(
                        id = "r1c3",
                        rowSpan = 2,
                        text = TextPayload(plainText = "In stock"),
                    ),
                ),
            ),
            TableRow(
                cells = listOf(
                    TableCell(id = "r2c1", text = TextPayload(plainText = "Tea")),
                    TableCell(id = "r2c2", text = TextPayload(plainText = "800")),
                ),
            ),
        ),
        columnCount = 3,
        headerRowCount = 1,
    )

    private fun mapped(payload: TablePayload): EditableTable =
        when (val outcome = DocumentIrTableEditor.fromTablePayload(payload)) {
            is TableMappingOutcome.Success -> outcome.table
            is TableMappingOutcome.Failure -> error("Expected success but got ${outcome.reason}")
        }

    private fun success(result: TableEditResult): EditableTable =
        when (result) {
            is TableEditResult.Success -> result.table
            is TableEditResult.Failure -> error("Expected success but got ${result.reason}")
        }

    @Test
    fun `mapping preserves spans headers and covered slots`() {
        val table = mapped(mergedPayload())

        assertEquals(3, table.columnCount)
        assertEquals(3, table.rows.size)
        assertEquals(1, table.headerRowCount)
        assertTrue(table.rows[0].isHeader)
        val h1 = table.anchorAt(0, 0)
        assertNotNull(h1)
        assertEquals(2, h1!!.columnSpan)
        assertEquals(TableGridSlot.Covered(0, 0), table.slotAt(0, 1))
        assertEquals(TableGridSlot.Anchor(h1), table.slotAt(0, 0))
        assertEquals(TableGridSlot.Covered(1, 2), table.slotAt(2, 2))
        assertEquals(TableGridSlot.Missing, table.slotAt(3, 0))
        assertNull(table.slotAt(0, 3))
    }

    @Test
    fun `unedited table round trips exactly and keeps source metadata`() {
        val payload = mergedPayload()
        val roundTripped = DocumentIrTableEditor.toTablePayload(mapped(payload))

        assertEquals(payload, roundTripped)
        val h1 = roundTripped.rows[0].cells[0]
        assertEquals("Item raw", h1.text?.rawText)
        assertEquals("word/document.xml", h1.sourceMapping?.packagePart)
        assertEquals(Confidence.Unknown, h1.confidence)
        assertEquals(2, h1.columnSpan)
    }

    @Test
    fun `ragged rows keep missing slots and are never padded`() {
        val payload = TablePayload(
            rows = listOf(
                TableRow(cells = listOf(TableCell("a", text = TextPayload(plainText = "A")))),
                TableRow(
                    cells = listOf(
                        TableCell("b", text = TextPayload(plainText = "B")),
                        TableCell("c", text = TextPayload(plainText = "C")),
                    ),
                ),
            ),
            columnCount = 3,
        )
        val table = mapped(payload)

        assertEquals(TableGridSlot.Missing, table.slotAt(0, 1))
        assertEquals(TableGridSlot.Missing, table.slotAt(0, 2))
        assertEquals(TableGridSlot.Missing, table.slotAt(1, 2))
        val out = DocumentIrTableEditor.toTablePayload(table)
        assertEquals(payload.rows, out.rows)
    }

    @Test
    fun `null column count resolves to the placed grid width`() {
        val payload = TablePayload(
            rows = listOf(
                TableRow(cells = listOf(TableCell("a", text = TextPayload(plainText = "A")))),
                TableRow(
                    cells = listOf(
                        TableCell("b", text = TextPayload(plainText = "B")),
                        TableCell("c", text = TextPayload(plainText = "C")),
                    ),
                ),
            ),
        )
        val table = mapped(payload)

        assertEquals(2, table.columnCount)
        assertEquals(2, DocumentIrTableEditor.toTablePayload(table).columnCount)
    }

    @Test
    fun `invalid payloads return typed mapping failures`() {
        assertEquals(
            TableMappingFailure.EMPTY_TABLE,
            (DocumentIrTableEditor.fromTablePayload(TablePayload()) as TableMappingOutcome.Failure).reason,
        )
        val duplicate = TablePayload(
            rows = listOf(
                TableRow(cells = listOf(TableCell("same"))),
                TableRow(cells = listOf(TableCell("same"))),
            ),
            columnCount = 1,
        )
        assertEquals(
            TableMappingFailure.DUPLICATE_CELL_ID,
            (DocumentIrTableEditor.fromTablePayload(duplicate) as TableMappingOutcome.Failure).reason,
        )
        val outOfBounds = TablePayload(
            rows = listOf(TableRow(cells = listOf(TableCell("a", columnSpan = 3)))),
            columnCount = 2,
        )
        assertEquals(
            TableMappingFailure.SPAN_OUT_OF_BOUNDS,
            (DocumentIrTableEditor.fromTablePayload(outOfBounds) as TableMappingOutcome.Failure).reason,
        )
        val outOfRows = TablePayload(
            rows = listOf(TableRow(cells = listOf(TableCell("a", rowSpan = 2)))),
            columnCount = 1,
        )
        assertEquals(
            TableMappingFailure.SPAN_OUT_OF_BOUNDS,
            (DocumentIrTableEditor.fromTablePayload(outOfRows) as TableMappingOutcome.Failure).reason,
        )
        val invalidHeader = TablePayload(
            rows = listOf(TableRow(cells = listOf(TableCell("a")))),
            columnCount = 1,
            headerRowCount = 2,
        )
        assertEquals(
            TableMappingFailure.INVALID_HEADER_ROW_COUNT,
            (DocumentIrTableEditor.fromTablePayload(invalidHeader) as TableMappingOutcome.Failure).reason,
        )
        val blankId = TablePayload(
            rows = listOf(TableRow(cells = listOf(TableCell("")))),
            columnCount = 1,
        )
        assertEquals(
            TableMappingFailure.EMPTY_CELL_ID,
            (DocumentIrTableEditor.fromTablePayload(blankId) as TableMappingOutcome.Failure).reason,
        )
    }

    @Test
    fun `overlapping spans are refused during mapping`() {
        val payload = TablePayload(
            rows = listOf(
                TableRow(cells = listOf(TableCell("a", rowSpan = 2))),
                TableRow(cells = listOf(TableCell("b", columnSpan = 2))),
            ),
            columnCount = 2,
        )
        // Row 1 col 0 is covered by "a", so "b" advances to col 1 and spans past column count or overlaps.
        val outcome = DocumentIrTableEditor.fromTablePayload(payload)
        assertTrue(outcome is TableMappingOutcome.Failure)
        assertTrue(
            (outcome as TableMappingOutcome.Failure).reason in setOf(
                TableMappingFailure.OVERLAPPING_SPANS,
                TableMappingFailure.SPAN_OUT_OF_BOUNDS,
            ),
        )
    }

    @Test
    fun `cell text edit preserves metadata and remaps existing style spans`() {
        val payload = TablePayload(
            rows = listOf(
                TableRow(
                    cells = listOf(
                        TableCell(
                            id = "a",
                            text = TextPayload(
                                role = TextRole.HEADING,
                                plainText = "ab",
                                rawText = "raw ab",
                                runs = listOf(
                                    TextRun(
                                        text = "ab",
                                        style = IrInlineStyle(bold = true),
                                    ),
                                ),
                            ),
                            confidence = Confidence.Unknown,
                            sourceMapping = SourceMapping(sourceKind = SourceKind.PDF, pageIndex = 2),
                        ),
                    ),
                ),
            ),
            columnCount = 1,
        )
        val table = mapped(payload)
        val edited = success(table.withCellText(0, 0, "Xab"))
        val cell = DocumentIrTableEditor.toTablePayload(edited).rows[0].cells[0]

        assertEquals("a", cell.id)
        assertEquals("Xab", cell.text?.plainText)
        assertEquals("raw ab", cell.text?.rawText)
        assertEquals(TextRole.HEADING, cell.text?.role)
        assertEquals(true, cell.text?.runs?.single()?.style?.bold)
        assertEquals(Confidence.Unknown, cell.confidence)
        assertEquals(2, cell.sourceMapping?.pageIndex)
    }

    @Test
    fun `typing into a missing slot creates a user cell without invented metadata`() {
        val payload = TablePayload(
            rows = listOf(TableRow(cells = listOf(TableCell("a", text = TextPayload(plainText = "A"))))),
            columnCount = 2,
        )
        val table = mapped(payload)

        assertEquals(
            TableEditResult.Success(table),
            table.withCellText(0, 1, ""),
        )
        val edited = success(table.withCellText(0, 1, "New"))
        val newCell = edited.anchorAt(0, 1)
        assertNotNull(newCell)
        assertEquals("user-table-cell-1", newCell!!.id)
        assertNull(newCell.sourceCell)
        assertEquals("New", newCell.text.text)

        val out = DocumentIrTableEditor.toTablePayload(edited)
        val irCell = out.rows[0].cells.single { it.id == "user-table-cell-1" }
        assertNull(irCell.confidence)
        assertNull(irCell.sourceMapping)
        assertEquals("New", irCell.text?.plainText)
    }

    @Test
    fun `covered slot and out of bounds edits are refused`() {
        val table = mapped(mergedPayload())

        assertEquals(
            TableEditResult.Failure(TableEditFailure.COVERED_CELL),
            table.withCellText(0, 1, "X"),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.COVERED_CELL),
            table.withCellSpan(0, 1, 1, 1),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.ROW_OUT_OF_BOUNDS),
            table.withCellText(5, 0, "X"),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.COLUMN_OUT_OF_BOUNDS),
            table.withCellText(0, 9, "X"),
        )
        val missing = mapped(
            TablePayload(
                rows = listOf(TableRow(cells = listOf(TableCell("a")))),
                columnCount = 2,
            ),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.MISSING_CELL),
            missing.withCellSpan(0, 1, 1, 1),
        )
    }

    @Test
    fun `header toggle recomputes the leading header row count`() {
        val table = mapped(mergedPayload())

        val cleared = success(table.withRowHeader(0, false))
        assertEquals(0, cleared.headerRowCount)
        assertFalse(cleared.rows[0].isHeader)

        val second = success(cleared.withRowHeader(1, true))
        assertEquals(0, second.headerRowCount)
        val both = success(second.withRowHeader(0, true))
        assertEquals(2, both.headerRowCount)
        assertEquals(TableEditResult.Failure(TableEditFailure.ROW_OUT_OF_BOUNDS), both.withRowHeader(9, true))
    }

    @Test
    fun `span edit refuses overlaps bounds and invalid sizes`() {
        val table = mapped(mergedPayload())

        assertEquals(
            TableEditResult.Failure(TableEditFailure.INVALID_SPAN),
            table.withCellSpan(1, 0, 0, 1),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.SPAN_OUT_OF_BOUNDS),
            table.withCellSpan(2, 1, 1, 2),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.SPAN_OVERLAPS_CELL),
            table.withCellSpan(1, 0, 1, 2),
        )
        // Expanding "r2c2" into the slot covered by the "r1c3" row span would overlap that cell.
        assertEquals(
            TableEditResult.Failure(TableEditFailure.SPAN_OVERLAPS_CELL),
            table.withCellSpan(2, 1, 1, 2),
        )
        // Splitting the header span releases the second slot as missing and keeps the text.
        val split = success(table.withCellSpan(0, 0, 1, 1))
        assertEquals(TableGridSlot.Missing, split.slotAt(0, 1))
        assertEquals("Item", split.anchorAt(0, 0)?.text?.text)
        // Re-expanding over a missing slot is allowed.
        val expanded = success(split.withCellSpan(0, 0, 1, 2))
        assertEquals(TableGridSlot.Covered(0, 0), expanded.slotAt(0, 1))
    }

    @Test
    fun `row operations refuse to cut spans or remove the last row`() {
        val table = mapped(mergedPayload())

        // Row 2 is covered by the row span from "r1c3".
        assertEquals(
            TableEditResult.Failure(TableEditFailure.SPAN_WOULD_BE_CUT),
            table.removeRow(2),
        )
        // Row 1 anchors the row span, so removing it would cut the span too.
        assertEquals(
            TableEditResult.Failure(TableEditFailure.SPAN_WOULD_BE_CUT),
            table.removeRow(1),
        )
        // Inserting between row 1 and row 2 would cut the span.
        assertEquals(
            TableEditResult.Failure(TableEditFailure.SPAN_WOULD_BE_CUT),
            table.insertRow(2),
        )
        // Inserting at the bottom or top is safe and creates a cell-less row.
        val inserted = success(table.insertRow(3))
        assertEquals(4, inserted.rows.size)
        assertEquals(TableGridSlot.Missing, inserted.slotAt(3, 0))
        assertEquals(payloadRowCount(inserted), 4)
        val removed = success(inserted.removeRow(0))
        assertEquals(3, removed.rows.size)
        assertEquals(0, removed.headerRowCount)

        val singleRow = mapped(
            TablePayload(
                rows = listOf(TableRow(cells = listOf(TableCell("a", text = TextPayload(plainText = "A"))))),
                columnCount = 1,
            ),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.LAST_ROW),
            singleRow.removeRow(0),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.ROW_OUT_OF_BOUNDS),
            singleRow.insertRow(4),
        )
    }

    private fun payloadRowCount(table: EditableTable): Int =
        DocumentIrTableEditor.toTablePayload(table).rows.size

    @Test
    fun `column operations shift cells and refuse to cut spans`() {
        val table = mapped(mergedPayload())

        // Column 1 lies inside the two-column header span.
        assertEquals(
            TableEditResult.Failure(TableEditFailure.SPAN_WOULD_BE_CUT),
            table.removeColumn(1),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.SPAN_WOULD_BE_CUT),
            table.insertColumn(1),
        )
        val inserted = success(table.insertColumn(3))
        assertEquals(4, inserted.columnCount)
        assertEquals(TableGridSlot.Missing, inserted.slotAt(0, 3))
        assertEquals(4, DocumentIrTableEditor.toTablePayload(inserted).columnCount)

        val removed = success(inserted.removeColumn(3))
        assertEquals(3, removed.columnCount)
        assertEquals(mergedPayload(), DocumentIrTableEditor.toTablePayload(removed))

        val singleColumn = mapped(
            TablePayload(
                rows = listOf(TableRow(cells = listOf(TableCell("a")))),
                columnCount = 1,
            ),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.LAST_COLUMN),
            singleColumn.removeColumn(0),
        )
        assertEquals(
            TableEditResult.Failure(TableEditFailure.COLUMN_OUT_OF_BOUNDS),
            singleColumn.insertColumn(4),
        )
    }

    @Test
    fun `history supports bounded undo and redo`() {
        val table = mapped(mergedPayload())
        val history = TableEditorHistory(table, limit = 2)
        val first = success(table.withRowHeader(0, false))
        val second = success(first.withCellText(1, 0, "Rice edited"))

        assertEquals(table, history.current)
        history.record(first)
        history.record(second)
        assertTrue(history.canUndo)
        assertEquals(first, history.undo())
        assertEquals(table, history.undo())
        assertNull(history.undo())
        assertEquals(first, history.redo())
        assertEquals(second, history.redo())
        assertNull(history.redo())
        history.reset(table)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals(table, history.current)
    }
}
