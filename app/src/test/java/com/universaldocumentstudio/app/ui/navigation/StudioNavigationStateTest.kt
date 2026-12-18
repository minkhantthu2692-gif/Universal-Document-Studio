package com.universaldocumentstudio.app.ui.navigation

import com.universaldocumentstudio.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioNavigationStateTest {

    @Test
    fun startsOnDashboard() {
        val state = StudioNavigationState()

        assertEquals(StudioDestination.HOME, state.current)
        assertEquals(DocumentsRoute.Library, state.documentsRoute)
        assertFalse(state.canNavigateBack)
    }

    @Test
    fun primaryDestinationsAreHomeDocumentsProjectsSettings() {
        assertEquals(
            listOf(
                StudioDestination.HOME,
                StudioDestination.DOCUMENTS,
                StudioDestination.PROJECTS,
                StudioDestination.SETTINGS,
            ),
            StudioDestination.entries.toList(),
        )
    }

    @Test
    fun selectingDocumentsReplacesDestination() {
        val state = StudioNavigationState().select(StudioDestination.DOCUMENTS)

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun selectingProjectsAndSettingsIsAllowed() {
        val projects = StudioNavigationState().select(StudioDestination.PROJECTS)
        val settings = projects.select(StudioDestination.SETTINGS)

        assertEquals(StudioDestination.PROJECTS, projects.current)
        assertEquals(StudioDestination.SETTINGS, settings.current)
    }

    @Test
    fun selectingCurrentDestinationKeepsSameInstance() {
        val state = StudioNavigationState()

        assertSame(state, state.select(StudioDestination.HOME))
    }

    @Test
    fun backFromDocumentsReturnsToDashboard() {
        val state = StudioNavigationState(
            current = StudioDestination.DOCUMENTS,
        ).navigateBack()

        assertEquals(StudioDestination.HOME, state.current)
        assertFalse(state.canNavigateBack)
    }

    @Test
    fun backFromProjectsAndSettingsReturnsToHome() {
        assertEquals(
            StudioDestination.HOME,
            StudioNavigationState(current = StudioDestination.PROJECTS).navigateBack().current,
        )
        assertEquals(
            StudioDestination.HOME,
            StudioNavigationState(current = StudioDestination.SETTINGS).navigateBack().current,
        )
    }

    @Test
    fun backOnDashboardIsNoOp() {
        val state = StudioNavigationState()

        assertSame(state, state.navigateBack())
    }

    @Test
    fun openingSampleEditorSelectsDocumentsAndNestedRoute() {
        val state = StudioNavigationState().openSampleEditor(SampleEditorKind.TABLE)

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.SampleEditor(SampleEditorKind.TABLE), state.documentsRoute)
        assertTrue(state.canNavigateBack)
        assertEquals(R.string.table_editor_title, state.titleRes())
    }

    @Test
    fun backFromSampleEditorReturnsToDocumentsLibrary() {
        val state = StudioNavigationState()
            .openSampleEditor(SampleEditorKind.TEXT)
            .navigateBack()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Library, state.documentsRoute)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun selectingAnotherDestinationResetsDocumentsRoute() {
        val nested = StudioNavigationState().openSampleEditor(SampleEditorKind.IMAGE)
        val home = nested.select(StudioDestination.HOME)

        assertEquals(DocumentsRoute.Library, home.documentsRoute)
        assertEquals(StudioDestination.HOME, home.current)

        val documents = nested.select(StudioDestination.DOCUMENTS)
        assertEquals(DocumentsRoute.Library, documents.documentsRoute)
    }

    @Test
    fun saverRoundTripsPrimaryAndNestedRoutes() {
        val nested = StudioNavigationState().openSampleEditor(SampleEditorKind.IMAGE)

        val restored = decodeStudioNavigationState(nested.encode())

        assertEquals(nested, restored)
        assertEquals(StudioDestination.PROJECTS, decodeStudioNavigationState("PROJECTS|LIBRARY")?.current)
    }

    @Test
    fun saverRejectsUnknownOrInconsistentValues() {
        assertNull(decodeStudioNavigationState("UNKNOWN|LIBRARY"))
        assertNull(decodeStudioNavigationState("HOME|SAMPLE_TEXT"))
        assertNull(decodeStudioNavigationState("DOCUMENTS|SAMPLE_UNKNOWN"))
        assertNull(decodeStudioNavigationState("DOCUMENTS"))
        assertNull(decodeStudioNavigationState(""))
        assertNotNull(decodeStudioNavigationState("DOCUMENTS|SAMPLE_TEXT"))
    }
}
