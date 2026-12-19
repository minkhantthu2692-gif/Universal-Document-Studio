package com.universaldocumentstudio.app.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.editor.DocumentIrTableEditor
import com.universaldocumentstudio.app.domain.editor.EditableTable
import com.universaldocumentstudio.app.domain.editor.TableEditFailure
import com.universaldocumentstudio.app.domain.editor.TableEditResult
import com.universaldocumentstudio.app.domain.editor.TableEditorHistory
import com.universaldocumentstudio.app.domain.editor.TableGridSlot
import com.universaldocumentstudio.app.domain.ir.TableCell
import com.universaldocumentstudio.app.domain.ir.TablePayload
import com.universaldocumentstudio.app.domain.ir.TableRow
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object TableEditorTestTags {
    const val SURFACE = "production-table-editor"
    const val HEADER = "production-table-header"
    const val SPAN = "production-table-span"
    const val SPLIT = "production-table-split"
    const val ROW_ABOVE = "production-table-row-above"
    const val ROW_BELOW = "production-table-row-below"
    const val DELETE_ROW = "production-table-delete-row"
    const val COLUMN_LEFT = "production-table-column-left"
    const val COLUMN_RIGHT = "production-table-column-right"
    const val DELETE_COLUMN = "production-table-delete-column"
    const val UNDO = "production-table-undo"
    const val REDO = "production-table-redo"
    const val LOAD_SAMPLE = "production-table-load-sample"
    const val ERROR = "production-table-error"
    const val SPAN_DIALOG = "production-table-span-dialog"
    const val SPAN_ERROR = "production-table-span-error"
    const val SPAN_ROWS = "production-table-span-rows"
    const val SPAN_COLUMNS = "production-table-span-columns"
    const val SPAN_APPLY = "production-table-span-apply"
    const val SPAN_CANCEL = "production-table-span-cancel"

    fun cell(row: Int, column: Int): String = "production-table-cell-$row-$column"

    fun missing(row: Int, column: Int): String = "production-table-missing-$row-$column"
}

private val TableColumnWidth = 140.dp

/** Synthetic bilingual sample table with a merged header span and a vertical span. */
fun sampleEditableTable(): EditableTable {
    val payload = TablePayload(
        rows = listOf(
            TableRow(
                cells = listOf(
                    TableCell(
                        id = "sample-cell-header-item",
                        columnSpan = 2,
                        text = TextPayload(plainText = "ပစ္စည်း / Item"),
                    ),
                    TableCell(
                        id = "sample-cell-header-price",
                        text = TextPayload(plainText = "Price"),
                    ),
                ),
                isHeader = true,
            ),
            TableRow(
                cells = listOf(
                    TableCell(id = "sample-cell-rice", text = TextPayload(plainText = "Rice")),
                    TableCell(id = "sample-cell-rice-price", text = TextPayload(plainText = "1,200")),
                    TableCell(
                        id = "sample-cell-stock",
                        rowSpan = 2,
                        text = TextPayload(plainText = "In stock"),
                    ),
                ),
            ),
            TableRow(
                cells = listOf(
                    TableCell(id = "sample-cell-tea", text = TextPayload(plainText = "Tea")),
                    TableCell(id = "sample-cell-tea-price", text = TextPayload(plainText = "800")),
                ),
            ),
        ),
        columnCount = 3,
        headerRowCount = 1,
        caption = "Sample table",
    )
    return when (val outcome = DocumentIrTableEditor.fromTablePayload(payload)) {
        is com.universaldocumentstudio.app.domain.editor.TableMappingOutcome.Success -> outcome.table
        is com.universaldocumentstudio.app.domain.editor.TableMappingOutcome.Failure ->
            error("Sample table must map: ${outcome.reason}")
    }
}

internal class TableEditorState(initial: EditableTable) {
    var table by mutableStateOf(initial)
        private set
    var selectedRow by mutableStateOf(0)
        private set
    var selectedColumn by mutableStateOf(0)
        private set
    var error by mutableStateOf<TableEditFailure?>(null)
        private set
    private val history = TableEditorHistory(initial)

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo
    val selectedCell get() = table.anchorAt(selectedRow, selectedColumn)
    val selectedIsHeader: Boolean get() = table.rows.getOrNull(selectedRow)?.isHeader == true

    fun select(row: Int, column: Int) {
        if (table.slotAt(row, column) is TableGridSlot.Anchor) {
            selectedRow = row
            selectedColumn = column
            error = null
        }
    }

    fun edit(block: EditableTable.() -> TableEditResult): TableEditFailure? {
        val result = block(table)
        applyResult(result)
        return (result as? TableEditResult.Failure)?.reason
    }

    fun undo() {
        history.undo()?.let {
            error = null
            applyTable(it)
        }
    }

    fun redo() {
        history.redo()?.let {
            error = null
            applyTable(it)
        }
    }

    fun loadSample() {
        error = null
        val sample = sampleEditableTable()
        history.reset(sample)
        applyTable(sample)
    }

    private fun applyResult(result: TableEditResult) {
        when (result) {
            is TableEditResult.Success -> {
                error = null
                val next = history.record(result.table)
                applyTable(next)
            }
            is TableEditResult.Failure -> error = result.reason
        }
    }

    private fun applyTable(next: EditableTable) {
        table = next
        if (next.slotAt(selectedRow, selectedColumn) !is TableGridSlot.Anchor) {
            selectFirstAnchor(next)
        }
    }

    private fun selectFirstAnchor(next: EditableTable) {
        for (row in next.rows.indices) {
            for (column in 0 until next.columnCount) {
                if (next.anchorAt(row, column) != null) {
                    selectedRow = row
                    selectedColumn = column
                    return
                }
            }
        }
    }
}

@Composable
internal fun TableEditorRoute(
    modifier: Modifier = Modifier,
    state: TableEditorState = remember { TableEditorState(sampleEditableTable()) },
) {
    TableEditorScreen(
        table = state.table,
        selectedRow = state.selectedRow,
        selectedColumn = state.selectedColumn,
        canUndo = state.canUndo,
        canRedo = state.canRedo,
        error = state.error,
        onSelect = state::select,
        onCellTextChange = { row, column, text ->
            state.edit { withCellText(row, column, text) }
        },
        onToggleHeader = { enabled ->
            state.edit { withRowHeader(state.selectedRow, enabled) }
        },
        onSetSpan = { rowSpan, columnSpan ->
            state.edit {
                withCellSpan(state.selectedRow, state.selectedColumn, rowSpan, columnSpan)
            }
        },
        onSplit = {
            state.edit { withCellSpan(state.selectedRow, state.selectedColumn, 1, 1) }
        },
        onInsertRowAbove = { state.edit { insertRow(state.selectedRow) } },
        onInsertRowBelow = { state.edit { insertRow(state.selectedRow + 1) } },
        onDeleteRow = { state.edit { removeRow(state.selectedRow) } },
        onInsertColumnLeft = { state.edit { insertColumn(state.selectedColumn) } },
        onInsertColumnRight = { state.edit { insertColumn(state.selectedColumn + 1) } },
        onDeleteColumn = { state.edit { removeColumn(state.selectedColumn) } },
        onUndo = state::undo,
        onRedo = state::redo,
        onLoadSample = state::loadSample,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TableEditorScreen(
    table: EditableTable,
    selectedRow: Int,
    selectedColumn: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    error: TableEditFailure?,
    onSelect: (Int, Int) -> Unit,
    onCellTextChange: (Int, Int, String) -> Unit,
    onToggleHeader: (Boolean) -> Unit,
    onSetSpan: (Int, Int) -> TableEditFailure?,
    onSplit: () -> Unit,
    onInsertRowAbove: () -> Unit,
    onInsertRowBelow: () -> Unit,
    onDeleteRow: () -> Unit,
    onInsertColumnLeft: () -> Unit,
    onInsertColumnRight: () -> Unit,
    onDeleteColumn: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLoadSample: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large),
    ) {
        TableEditorContent(
            table = table,
            selectedRow = selectedRow,
            selectedColumn = selectedColumn,
            canUndo = canUndo,
            canRedo = canRedo,
            error = error,
            onSelect = onSelect,
            onCellTextChange = onCellTextChange,
            onToggleHeader = onToggleHeader,
            onSetSpan = onSetSpan,
            onSplit = onSplit,
            onInsertRowAbove = onInsertRowAbove,
            onInsertRowBelow = onInsertRowBelow,
            onDeleteRow = onDeleteRow,
            onInsertColumnLeft = onInsertColumnLeft,
            onInsertColumnRight = onInsertColumnRight,
            onDeleteColumn = onDeleteColumn,
            onUndo = onUndo,
            onRedo = onRedo,
            onLoadSample = onLoadSample,
        )
    }
}

@Composable
internal fun TableEditorContent(
    table: EditableTable,
    selectedRow: Int,
    selectedColumn: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    error: TableEditFailure?,
    onSelect: (Int, Int) -> Unit,
    onCellTextChange: (Int, Int, String) -> Unit,
    onToggleHeader: (Boolean) -> Unit,
    onSetSpan: (Int, Int) -> TableEditFailure?,
    onSplit: () -> Unit,
    onInsertRowAbove: () -> Unit,
    onInsertRowBelow: () -> Unit,
    onDeleteRow: () -> Unit,
    onInsertColumnLeft: () -> Unit,
    onInsertColumnRight: () -> Unit,
    onDeleteColumn: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLoadSample: () -> Unit,
    modifier: Modifier = Modifier,
    showInlineActions: Boolean = true,
) {
    val selectedCell = table.anchorAt(selectedRow, selectedColumn)
    val hasSelection = selectedCell != null
    val selectedIsHeader = table.rows.getOrNull(selectedRow)?.isHeader == true
    var showSpanDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(TableEditorTestTags.SURFACE),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Text(
            text = stringResource(R.string.table_editor_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TableGrid(
            table = table,
            selectedRow = selectedRow,
            selectedColumn = selectedColumn,
            onSelect = onSelect,
            onCellTextChange = onCellTextChange,
        )
        error?.let { failure ->
            Text(
                text = stringResource(failure.messageRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(TableEditorTestTags.ERROR),
            )
        }
        if (showInlineActions) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                FilterChip(
                    selected = selectedIsHeader,
                    onClick = { onToggleHeader(!selectedIsHeader) },
                    enabled = hasSelection,
                    label = { Text(stringResource(R.string.table_editor_header_row)) },
                    modifier = Modifier.testTag(TableEditorTestTags.HEADER),
                )
                TextButton(
                    onClick = { showSpanDialog = true },
                    enabled = hasSelection,
                    modifier = Modifier.testTag(TableEditorTestTags.SPAN),
                ) {
                    Text(stringResource(R.string.table_editor_span))
                }
                TextButton(
                    onClick = onSplit,
                    enabled = hasSelection,
                    modifier = Modifier.testTag(TableEditorTestTags.SPLIT),
                ) {
                    Text(stringResource(R.string.table_editor_split))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                TextButton(
                    onClick = onInsertRowAbove,
                    enabled = hasSelection,
                    modifier = Modifier.testTag(TableEditorTestTags.ROW_ABOVE),
                ) {
                    Text(stringResource(R.string.table_editor_row_above))
                }
                TextButton(
                    onClick = onInsertRowBelow,
                    enabled = hasSelection,
                    modifier = Modifier.testTag(TableEditorTestTags.ROW_BELOW),
                ) {
                    Text(stringResource(R.string.table_editor_row_below))
                }
                TextButton(
                    onClick = onDeleteRow,
                    enabled = hasSelection,
                    modifier = Modifier.testTag(TableEditorTestTags.DELETE_ROW),
                ) {
                    Text(stringResource(R.string.table_editor_delete_row))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                TextButton(
                    onClick = onInsertColumnLeft,
                    enabled = hasSelection,
                    modifier = Modifier.testTag(TableEditorTestTags.COLUMN_LEFT),
                ) {
                    Text(stringResource(R.string.table_editor_column_left))
                }
                TextButton(
                    onClick = onInsertColumnRight,
                    enabled = hasSelection,
                    modifier = Modifier.testTag(TableEditorTestTags.COLUMN_RIGHT),
                ) {
                    Text(stringResource(R.string.table_editor_column_right))
                }
                TextButton(
                    onClick = onDeleteColumn,
                    enabled = hasSelection,
                    modifier = Modifier.testTag(TableEditorTestTags.DELETE_COLUMN),
                ) {
                    Text(stringResource(R.string.table_editor_delete_column))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                TextButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.testTag(TableEditorTestTags.UNDO),
                ) {
                    Text(stringResource(R.string.editor_undo))
                }
                TextButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier.testTag(TableEditorTestTags.REDO),
                ) {
                    Text(stringResource(R.string.editor_redo))
                }
                TextButton(
                    onClick = onLoadSample,
                    modifier = Modifier.testTag(TableEditorTestTags.LOAD_SAMPLE),
                ) {
                    Text(stringResource(R.string.editor_load_sample))
                }
            }
        }
    }

    if (showSpanDialog && selectedCell != null) {
        TableSpanDialog(
            initialRowSpan = selectedCell.rowSpan,
            initialColumnSpan = selectedCell.columnSpan,
            onDismiss = { showSpanDialog = false },
            onApply = onSetSpan,
        )
    }
}

@Composable
private fun TableGrid(
    table: EditableTable,
    selectedRow: Int,
    selectedColumn: Int,
    onSelect: (Int, Int) -> Unit,
    onCellTextChange: (Int, Int, String) -> Unit,
) {
    Column(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        table.rows.forEachIndexed { rowIndex, row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                verticalAlignment = Alignment.Top,
            ) {
                var column = 0
                while (column < table.columnCount) {
                    val slot = table.slotAt(rowIndex, column)
                    when (slot) {
                        is TableGridSlot.Covered -> {
                            column++
                        }
                        is TableGridSlot.Anchor -> {
                            val cell = slot.cell
                            val cellWidth = TableColumnWidth * cell.columnSpan.toFloat()
                            val isSelected = rowIndex == selectedRow && column == selectedColumn
                            OutlinedTextField(
                                value = cell.text.text,
                                onValueChange = { text -> onCellTextChange(rowIndex, column, text) },
                                label = {
                                    Text(stringResource(R.string.table_editor_cell_label, rowIndex + 1, column + 1))
                                },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (row.isHeader) FontWeight.Bold else FontWeight.Normal,
                                ),
                                modifier = Modifier
                                    .width(cellWidth)
                                    .testTag(TableEditorTestTags.cell(rowIndex, column))
                                    .onFocusChanged { state ->
                                        if (state.isFocused) onSelect(rowIndex, column)
                                    },
                                colors = OutlinedTextFieldDefaults.colors(
                                    unfocusedBorderColor = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                            )
                            column += cell.columnSpan
                        }
                        TableGridSlot.Missing -> {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .width(TableColumnWidth)
                                    .heightIn(min = 56.dp)
                                    .testTag(TableEditorTestTags.missing(rowIndex, column)),
                            ) {
                                Box(
                                    modifier = Modifier.padding(StudioSpacing.small),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        text = stringResource(R.string.table_editor_missing_cell),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            column++
                        }
                        null -> column++
                    }
                }
            }
        }
    }
}

@Composable
internal fun TableSpanDialog(
    initialRowSpan: Int,
    initialColumnSpan: Int,
    onDismiss: () -> Unit,
    onApply: (Int, Int) -> TableEditFailure?,
) {
    var rowSpanText by remember(initialRowSpan) { mutableStateOf(initialRowSpan.toString()) }
    var columnSpanText by remember(initialColumnSpan) { mutableStateOf(initialColumnSpan.toString()) }
    var failure by remember { mutableStateOf<TableEditFailure?>(null) }
    val parsedRowSpan = rowSpanText.toIntOrNull()
    val parsedColumnSpan = columnSpanText.toIntOrNull()
    val valid = parsedRowSpan != null && parsedColumnSpan != null && parsedRowSpan >= 1 && parsedColumnSpan >= 1
    val errorMessage = failure?.let { stringResource(it.messageRes()) }
        ?: if (!valid) stringResource(R.string.table_error_invalid_span) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(TableEditorTestTags.SPAN_DIALOG),
        title = { Text(stringResource(R.string.table_editor_span_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                OutlinedTextField(
                    value = rowSpanText,
                    onValueChange = {
                        rowSpanText = it.filter(Char::isDigit)
                        failure = null
                    },
                    label = { Text(stringResource(R.string.table_editor_span_rows)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = errorMessage != null,
                    modifier = Modifier.testTag(TableEditorTestTags.SPAN_ROWS),
                )
                OutlinedTextField(
                    value = columnSpanText,
                    onValueChange = {
                        columnSpanText = it.filter(Char::isDigit)
                        failure = null
                    },
                    label = { Text(stringResource(R.string.table_editor_span_columns)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = errorMessage != null,
                    modifier = Modifier.testTag(TableEditorTestTags.SPAN_COLUMNS),
                )
                errorMessage?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag(TableEditorTestTags.SPAN_ERROR),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (parsedRowSpan != null && parsedColumnSpan != null) {
                        val result = onApply(parsedRowSpan, parsedColumnSpan)
                        if (result == null) {
                            onDismiss()
                        } else {
                            failure = result
                        }
                    }
                },
                enabled = valid,
                modifier = Modifier.testTag(TableEditorTestTags.SPAN_APPLY),
            ) {
                Text(stringResource(R.string.table_editor_apply))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(TableEditorTestTags.SPAN_CANCEL),
            ) {
                Text(stringResource(R.string.table_editor_cancel))
            }
        },
    )
}

@StringRes
private fun TableEditFailure.messageRes(): Int = when (this) {
    TableEditFailure.ROW_OUT_OF_BOUNDS -> R.string.table_error_row_out_of_bounds
    TableEditFailure.COLUMN_OUT_OF_BOUNDS -> R.string.table_error_column_out_of_bounds
    TableEditFailure.COVERED_CELL -> R.string.table_error_covered_cell
    TableEditFailure.MISSING_CELL -> R.string.table_error_missing_cell
    TableEditFailure.INVALID_SPAN -> R.string.table_error_invalid_span
    TableEditFailure.SPAN_OUT_OF_BOUNDS -> R.string.table_error_span_out_of_bounds
    TableEditFailure.SPAN_OVERLAPS_CELL -> R.string.table_error_span_overlaps_cell
    TableEditFailure.SPAN_WOULD_BE_CUT -> R.string.table_error_span_would_be_cut
    TableEditFailure.LAST_ROW -> R.string.table_error_last_row
    TableEditFailure.LAST_COLUMN -> R.string.table_error_last_column
}
