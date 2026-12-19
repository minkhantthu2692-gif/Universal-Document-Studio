package com.universaldocumentstudio.app.ui.workspace

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.universaldocumentstudio.app.domain.editor.EditableImageKind
import com.universaldocumentstudio.app.domain.editor.StyleProperty
import com.universaldocumentstudio.app.domain.editor.TableEditFailure
import com.universaldocumentstudio.app.ui.editor.EquationEditorState
import com.universaldocumentstudio.app.ui.editor.ImageEditorState
import com.universaldocumentstudio.app.ui.editor.MYANMAR_EDITOR_SAMPLE
import com.universaldocumentstudio.app.ui.editor.RichTextEditorState
import com.universaldocumentstudio.app.ui.editor.SAMPLE_IMAGE_ASSETS
import com.universaldocumentstudio.app.ui.editor.TableEditorState
import com.universaldocumentstudio.app.ui.editor.sampleEditableEquation
import com.universaldocumentstudio.app.ui.editor.sampleEditableImage
import com.universaldocumentstudio.app.ui.editor.sampleEditableTable

/**
 * In-memory state for the unified sample workspace.
 *
 * The P3.3-P3.6 editors are hoisted here so edits and the explicit selection survive destination
 * switches while the process is alive. Nothing is persisted; the shell labels the workspace as an
 * unsaved sample. Hosting the P3.9 autosave session and real document loading is still required
 * before any saved state may be shown.
 */
class DocumentWorkspaceState internal constructor(
    internal val richTextState: RichTextEditorState,
    internal val tableState: TableEditorState,
    internal val imageState: ImageEditorState,
    internal val equationState: EquationEditorState,
    initialSelection: WorkspaceSelection,
) {
    constructor(initialSelection: WorkspaceSelection = WorkspaceSelection.None) : this(
        richTextState = RichTextEditorState(MYANMAR_EDITOR_SAMPLE),
        tableState = TableEditorState(sampleEditableTable()),
        imageState = ImageEditorState(sampleEditableImage()),
        equationState = EquationEditorState(sampleEditableEquation()),
        initialSelection = initialSelection,
    )

    var selection by mutableStateOf(initialSelection)
        private set

    init {
        when (val initial = initialSelection) {
            is WorkspaceSelection.Text -> {
                val text = richTextState.value.text
                val start = initial.start.coerceIn(0, text.length)
                val end = initial.end.coerceIn(start, text.length)
                richTextState.onValueChange(
                    richTextState.value.copy(selection = TextRange(start, end)),
                )
            }

            is WorkspaceSelection.TableCell -> tableState.select(initial.row, initial.column)
            else -> Unit
        }
    }

    fun selectBlock(type: WorkspaceContentType) {
        selection = when (type) {
            WorkspaceContentType.TEXT -> currentTextSelection()
            WorkspaceContentType.TABLE -> currentTableSelection()
            WorkspaceContentType.IMAGE -> WorkspaceSelection.Image
            WorkspaceContentType.EQUATION -> WorkspaceSelection.Equation
        }
    }

    fun clearSelection() {
        selection = WorkspaceSelection.None
    }

    internal fun clearSelectionIfPresent(): Boolean {
        if (selection == WorkspaceSelection.None) return false
        clearSelection()
        return true
    }

    internal fun onTextValueChange(next: TextFieldValue) {
        richTextState.onValueChange(next)
        syncSelection(WorkspaceContentType.TEXT)
    }

    internal fun toggleText(property: StyleProperty) {
        richTextState.toggle(property)
        syncSelection(WorkspaceContentType.TEXT)
    }

    internal fun undoText() {
        richTextState.undo()
        syncSelection(WorkspaceContentType.TEXT)
    }

    internal fun redoText() {
        richTextState.redo()
        syncSelection(WorkspaceContentType.TEXT)
    }

    internal fun loadTextSample() {
        richTextState.loadSample()
        syncSelection(WorkspaceContentType.TEXT)
    }

    internal fun clearText() {
        richTextState.clear()
        syncSelection(WorkspaceContentType.TEXT)
    }

    internal fun selectTableCell(row: Int, column: Int) {
        tableState.select(row, column)
        selection = currentTableSelection()
    }

    internal fun editTable(block: TableEditorState.() -> Unit) {
        tableState.block()
        syncSelection(WorkspaceContentType.TABLE)
    }

    internal fun applyTableSpan(rowSpan: Int, columnSpan: Int): TableEditFailure? {
        val failure = tableState.edit {
            withCellSpan(tableState.selectedRow, tableState.selectedColumn, rowSpan, columnSpan)
        }
        syncSelection(WorkspaceContentType.TABLE)
        return failure
    }

    internal fun editImage(block: ImageEditorState.() -> Unit) {
        imageState.block()
    }

    internal fun editEquation(block: EquationEditorState.() -> Unit) {
        equationState.block()
    }

    internal fun toolbarModel(): WorkspaceToolbarModel? =
        deriveWorkspaceToolbar(selection, toolbarCapabilities())

    internal fun performToolbarAction(action: WorkspaceToolbarAction) {
        when (selection.selectedType()) {
            WorkspaceContentType.TEXT -> performTextToolbarAction(action)
            WorkspaceContentType.TABLE -> performTableToolbarAction(action)
            WorkspaceContentType.IMAGE -> performImageToolbarAction(action)
            WorkspaceContentType.EQUATION -> performEquationToolbarAction(action)
            null -> Unit
        }
    }

    private fun performTextToolbarAction(action: WorkspaceToolbarAction) {
        when (action) {
            WorkspaceToolbarAction.TEXT_BOLD -> toggleText(StyleProperty.BOLD)
            WorkspaceToolbarAction.TEXT_ITALIC -> toggleText(StyleProperty.ITALIC)
            WorkspaceToolbarAction.UNDO -> undoText()
            WorkspaceToolbarAction.REDO -> redoText()
            WorkspaceToolbarAction.LOAD_SAMPLE -> loadTextSample()
            WorkspaceToolbarAction.CLEAR -> clearText()
            else -> Unit
        }
    }

    private fun performTableToolbarAction(action: WorkspaceToolbarAction) {
        when (action) {
            WorkspaceToolbarAction.TABLE_HEADER -> editTable {
                val row = selectedRow
                val enabled = selectedIsHeader
                edit { withRowHeader(row, !enabled) }
            }

            WorkspaceToolbarAction.TABLE_SPLIT -> editTable {
                val row = selectedRow
                val column = selectedColumn
                edit { withCellSpan(row, column, 1, 1) }
            }

            WorkspaceToolbarAction.TABLE_ROW_ABOVE -> editTable {
                val row = selectedRow
                edit { insertRow(row) }
            }

            WorkspaceToolbarAction.TABLE_ROW_BELOW -> editTable {
                val row = selectedRow
                edit { insertRow(row + 1) }
            }

            WorkspaceToolbarAction.TABLE_DELETE_ROW -> editTable {
                val row = selectedRow
                edit { removeRow(row) }
            }

            WorkspaceToolbarAction.TABLE_COLUMN_LEFT -> editTable {
                val column = selectedColumn
                edit { insertColumn(column) }
            }

            WorkspaceToolbarAction.TABLE_COLUMN_RIGHT -> editTable {
                val column = selectedColumn
                edit { insertColumn(column + 1) }
            }

            WorkspaceToolbarAction.TABLE_DELETE_COLUMN -> editTable {
                val column = selectedColumn
                edit { removeColumn(column) }
            }

            WorkspaceToolbarAction.UNDO -> editTable { undo() }
            WorkspaceToolbarAction.REDO -> editTable { redo() }
            WorkspaceToolbarAction.LOAD_SAMPLE -> editTable { loadSample() }
            else -> Unit
        }
    }

    private fun performImageToolbarAction(action: WorkspaceToolbarAction) {
        action.toImageFitOrNull()?.let { fit ->
            editImage { edit { withFit(fit) } }
            return
        }
        when (action) {
            WorkspaceToolbarAction.UNDO -> editImage { undo() }
            WorkspaceToolbarAction.REDO -> editImage { redo() }
            WorkspaceToolbarAction.IMAGE_ROTATE_LEFT -> editImage {
                edit { withRotation(rotationDegrees - 90.0) }
            }

            WorkspaceToolbarAction.IMAGE_ROTATE_RIGHT -> editImage {
                edit { withRotation(rotationDegrees + 90.0) }
            }

            WorkspaceToolbarAction.IMAGE_RESET_ROTATION -> editImage {
                edit { withRotation(sourceRotationDegrees) }
            }

            WorkspaceToolbarAction.IMAGE_LOAD_IMAGE_SAMPLE -> editImage { loadImageSample() }
            WorkspaceToolbarAction.IMAGE_LOAD_FIGURE_SAMPLE -> editImage { loadFigureSample() }
            else -> Unit
        }
    }

    private fun performEquationToolbarAction(action: WorkspaceToolbarAction) {
        when (action) {
            WorkspaceToolbarAction.UNDO -> editEquation { undo() }
            WorkspaceToolbarAction.REDO -> editEquation { redo() }
            WorkspaceToolbarAction.EQUATION_LOAD_SAMPLE -> editEquation { loadSample() }
            WorkspaceToolbarAction.CLEAR -> editEquation { clear() }
            else -> Unit
        }
    }

    private fun toolbarCapabilities(): WorkspaceToolbarCapabilities {
        val type = selection.selectedType()
        val textStyle = richTextState.document.styleAt(richTextState.value.selection.start)
        return WorkspaceToolbarCapabilities(
            textCanFormat = richTextState.snappedSelection != null,
            textBold = textStyle.bold,
            textItalic = textStyle.italic,
            canUndo = when (type) {
                WorkspaceContentType.TEXT -> richTextState.canUndo
                WorkspaceContentType.TABLE -> tableState.canUndo
                WorkspaceContentType.IMAGE -> imageState.canUndo
                WorkspaceContentType.EQUATION -> equationState.canUndo
                null -> false
            },
            canRedo = when (type) {
                WorkspaceContentType.TEXT -> richTextState.canRedo
                WorkspaceContentType.TABLE -> tableState.canRedo
                WorkspaceContentType.IMAGE -> imageState.canRedo
                WorkspaceContentType.EQUATION -> equationState.canRedo
                null -> false
            },
            tableHasSelection = tableState.selectedCell != null,
            tableHeaderSelected = tableState.selectedIsHeader,
            imageIsImage = imageState.image.kind == EditableImageKind.IMAGE,
            imageFit = imageState.image.fit,
            imageAssetsAvailable = SAMPLE_IMAGE_ASSETS.isNotEmpty(),
            equationEmpty = equationState.equation.isEmpty,
        )
    }

    private fun syncSelection(type: WorkspaceContentType) {
        if (!selection.isSelected(type)) return
        selection = when (type) {
            WorkspaceContentType.TEXT -> currentTextSelection()
            WorkspaceContentType.TABLE -> currentTableSelection()
            WorkspaceContentType.IMAGE -> WorkspaceSelection.Image
            WorkspaceContentType.EQUATION -> WorkspaceSelection.Equation
        }
    }

    private fun currentTextSelection(): WorkspaceSelection.Text {
        val range = richTextState.value.selection
        return WorkspaceSelection.Text(
            start = minOf(range.start, range.end),
            end = maxOf(range.start, range.end),
        )
    }

    private fun currentTableSelection(): WorkspaceSelection.TableCell =
        WorkspaceSelection.TableCell(
            row = tableState.selectedRow,
            column = tableState.selectedColumn,
        )
}
