package com.universaldocumentstudio.app.ui.workspace

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import com.universaldocumentstudio.app.domain.editor.StyleProperty
import com.universaldocumentstudio.app.ui.editor.EquationEditorState
import com.universaldocumentstudio.app.ui.editor.ImageEditorState
import com.universaldocumentstudio.app.ui.editor.MYANMAR_EDITOR_SAMPLE
import com.universaldocumentstudio.app.ui.editor.RichTextEditorState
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

    internal fun editImage(block: ImageEditorState.() -> Unit) {
        imageState.block()
    }

    internal fun editEquation(block: EquationEditorState.() -> Unit) {
        equationState.block()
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
