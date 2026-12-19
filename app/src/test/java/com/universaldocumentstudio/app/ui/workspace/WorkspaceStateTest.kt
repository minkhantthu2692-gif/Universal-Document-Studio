package com.universaldocumentstudio.app.ui.workspace

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceStateTest {

    @Test
    fun workspaceHasFourContentBlocksAndStartsWithoutSelection() {
        val state = DocumentWorkspaceState()

        assertEquals(
            listOf(
                WorkspaceContentType.TEXT,
                WorkspaceContentType.TABLE,
                WorkspaceContentType.IMAGE,
                WorkspaceContentType.EQUATION,
            ),
            WorkspaceContentType.entries.toList(),
        )
        assertEquals(WorkspaceSelection.None, state.selection)
        assertNull(state.selection.selectedType())
        assertFalse(state.selection.isSelected(WorkspaceContentType.TEXT))
    }

    @Test
    fun selectingEachBlockProducesItsModelSelection() {
        val state = DocumentWorkspaceState()

        state.selectBlock(WorkspaceContentType.TEXT)
        assertEquals(
            WorkspaceSelection.Text(
                start = state.richTextState.value.selection.min,
                end = state.richTextState.value.selection.max,
            ),
            state.selection,
        )
        assertEquals(WorkspaceContentType.TEXT, state.selection.selectedType())

        state.selectBlock(WorkspaceContentType.TABLE)
        assertEquals(
            WorkspaceSelection.TableCell(
                state.tableState.selectedRow,
                state.tableState.selectedColumn,
            ),
            state.selection,
        )
        assertEquals(WorkspaceContentType.TABLE, state.selection.selectedType())

        state.selectBlock(WorkspaceContentType.IMAGE)
        assertEquals(WorkspaceSelection.Image, state.selection)
        assertTrue(state.selection.isSelected(WorkspaceContentType.IMAGE))

        state.selectBlock(WorkspaceContentType.EQUATION)
        assertEquals(WorkspaceSelection.Equation, state.selection)
        assertTrue(state.selection.isSelected(WorkspaceContentType.EQUATION))

        state.clearSelection()
        assertEquals(WorkspaceSelection.None, state.selection)
    }

    @Test
    fun textEditsSynchronizeTheSelectedTextRange() {
        val state = DocumentWorkspaceState()
        state.selectBlock(WorkspaceContentType.TEXT)

        state.onTextValueChange(TextFieldValue("Updated text", TextRange(2, 7)))

        assertEquals(WorkspaceSelection.Text(2, 7), state.selection)
        assertEquals("Updated text", state.richTextState.document.text)
    }

    @Test
    fun editsDoNotStealSelectionFromAnotherBlock() {
        val state = DocumentWorkspaceState(WorkspaceSelection.Image)

        state.onTextValueChange(TextFieldValue("Changed", TextRange(0, 3)))
        state.editTable {
            edit {
                withCellText(0, 0, "Changed")
            }
        }

        assertEquals(WorkspaceSelection.Image, state.selection)
    }

    @Test
    fun clearedSelectionStaysClearAfterEditingExistingModel() {
        val state = DocumentWorkspaceState(WorkspaceSelection.Text(0, 0))

        state.clearSelection()
        state.onTextValueChange(TextFieldValue("New text", TextRange(1, 4)))

        assertEquals(WorkspaceSelection.None, state.selection)

        state.selectBlock(WorkspaceContentType.TEXT)
        assertEquals(WorkspaceSelection.Text(1, 4), state.selection)
    }

    @Test
    fun tableSelectionFollowsTheModelCellCoordinates() {
        val state = DocumentWorkspaceState()
        state.selectBlock(WorkspaceContentType.TABLE)

        state.selectTableCell(1, 1)
        assertEquals(WorkspaceSelection.TableCell(1, 1), state.selection)

        state.editTable {
            edit {
                withCellText(1, 1, "Updated cell")
            }
        }

        assertEquals(
            WorkspaceSelection.TableCell(
                state.tableState.selectedRow,
                state.tableState.selectedColumn,
            ),
            state.selection,
        )
    }

    @Test
    fun clearSelectionIfPresentReportsWhetherAnythingWasCleared() {
        val state = DocumentWorkspaceState()

        assertFalse(state.clearSelectionIfPresent())
        state.selectBlock(WorkspaceContentType.EQUATION)
        assertTrue(state.clearSelectionIfPresent())
        assertEquals(WorkspaceSelection.None, state.selection)
        assertFalse(state.clearSelectionIfPresent())
    }
}
