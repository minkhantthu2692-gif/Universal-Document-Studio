package com.universaldocumentstudio.app.ui

import com.universaldocumentstudio.app.ui.navigation.DocumentsRoute
import com.universaldocumentstudio.app.ui.navigation.StudioDestination
import com.universaldocumentstudio.app.ui.navigation.StudioNavigationState
import com.universaldocumentstudio.app.ui.workspace.DocumentWorkspaceState
import com.universaldocumentstudio.app.ui.workspace.WorkspaceSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class StudioAppBackTest {

    @Test
    fun backClearsWorkspaceSelectionBeforeLeavingWorkspace() {
        val navigation = StudioNavigationState().openWorkspace()
        val workspace = DocumentWorkspaceState(WorkspaceSelection.Equation)

        val next = handleStudioBack(navigation, workspace)

        assertSame(navigation, next)
        assertEquals(WorkspaceSelection.None, workspace.selection)
        assertEquals(DocumentsRoute.Workspace, next.documentsRoute)
    }

    @Test
    fun backLeavesWorkspaceWhenThereIsNoSelection() {
        val navigation = StudioNavigationState().openWorkspace()
        val workspace = DocumentWorkspaceState()

        val next = handleStudioBack(navigation, workspace)

        assertEquals(StudioDestination.DOCUMENTS, next.current)
        assertEquals(DocumentsRoute.Library, next.documentsRoute)
    }

    @Test
    fun backOutsideWorkspaceDoesNotClearAStaleSelection() {
        val navigation = StudioNavigationState().openWorkspace().navigateBack()
        val workspace = DocumentWorkspaceState(WorkspaceSelection.Image)

        val next = handleStudioBack(navigation, workspace)

        assertEquals(StudioDestination.HOME, next.current)
        assertEquals(WorkspaceSelection.Image, workspace.selection)
    }
}
