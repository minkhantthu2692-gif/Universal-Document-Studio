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
    fun openingWorkspaceSelectsDocumentsAndNestedRoute() {
        val state = StudioNavigationState().openWorkspace()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Workspace, state.documentsRoute)
        assertTrue(state.isDocumentWorkspace)
        assertTrue(state.canNavigateBack)
        assertEquals("DOCUMENTS:WORKSPACE", state.contentKey())
        assertEquals(R.string.workspace_title, state.titleRes())
    }

    @Test
    fun backFromWorkspaceReturnsToDocumentsLibrary() {
        val state = StudioNavigationState()
            .openWorkspace()
            .navigateBack()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Library, state.documentsRoute)
        assertFalse(state.isDocumentWorkspace)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun selectingAnotherDestinationResetsDocumentsRoute() {
        val nested = StudioNavigationState().openWorkspace()
        val home = nested.select(StudioDestination.HOME)

        assertEquals(DocumentsRoute.Library, home.documentsRoute)
        assertEquals(StudioDestination.HOME, home.current)

        val documents = nested.select(StudioDestination.DOCUMENTS)
        assertEquals(DocumentsRoute.Library, documents.documentsRoute)
    }

    @Test
    fun openingExtractionSelectsDocumentsAndDistinctNestedRoute() {
        val state = StudioNavigationState().openExtraction()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Extraction, state.documentsRoute)
        assertFalse(state.isDocumentWorkspace)
        assertTrue(state.isNestedDocumentsRoute)
        assertTrue(state.canNavigateBack)
        assertEquals("DOCUMENTS:EXTRACTION", state.contentKey())
        assertEquals(R.string.extraction_title, state.titleRes())
    }

    @Test
    fun backFromExtractionReturnsToDocumentsLibrary() {
        val state = StudioNavigationState().openExtraction().navigateBack()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Library, state.documentsRoute)
        assertFalse(state.isNestedDocumentsRoute)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun selectingAnotherDestinationResetsExtractionRoute() {
        val nested = StudioNavigationState().openExtraction()

        val home = nested.select(StudioDestination.HOME)
        assertEquals(StudioDestination.HOME, home.current)
        assertEquals(DocumentsRoute.Library, home.documentsRoute)

        val documents = nested.select(StudioDestination.DOCUMENTS)
        assertEquals(StudioDestination.DOCUMENTS, documents.current)
        assertEquals(DocumentsRoute.Library, documents.documentsRoute)
    }

    @Test
    fun openingReviewSelectsDocumentsAndDistinctNestedRoute() {
        val state = StudioNavigationState().openReview("doc-1")

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Review("doc-1"), state.documentsRoute)
        assertFalse(state.isDocumentWorkspace)
        assertTrue(state.isNestedDocumentsRoute)
        assertTrue(state.canNavigateBack)
        assertEquals("DOCUMENTS:REVIEW:doc-1", state.contentKey())
        assertEquals(R.string.review_title, state.titleRes())
    }

    @Test
    fun backFromReviewReturnsToDocumentsLibrary() {
        val state = StudioNavigationState().openReview("doc-1").navigateBack()

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertEquals(DocumentsRoute.Library, state.documentsRoute)
        assertFalse(state.isNestedDocumentsRoute)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun saverRoundTripsPrimaryWorkspaceExtractionAndReviewRoutes() {
        val nested = StudioNavigationState().openWorkspace()
        val extraction = StudioNavigationState().openExtraction()
        val review = StudioNavigationState().openReview("doc-1")

        assertEquals(nested, decodeStudioNavigationState(nested.encode()))
        assertEquals(extraction, decodeStudioNavigationState(extraction.encode()))
        assertEquals(review, decodeStudioNavigationState(review.encode()))
        assertEquals(StudioDestination.PROJECTS, decodeStudioNavigationState("PROJECTS|LIBRARY")?.current)
        assertEquals(DocumentsRoute.Extraction, decodeStudioNavigationState("DOCUMENTS|EXTRACTION")?.documentsRoute)
        assertEquals(
            DocumentsRoute.Review("doc-1"),
            decodeStudioNavigationState("DOCUMENTS|REVIEW:doc-1")?.documentsRoute,
        )
    }

    @Test
    fun saverRejectsUnknownOrInconsistentValues() {
        assertNull(decodeStudioNavigationState("UNKNOWN|LIBRARY"))
        assertNull(decodeStudioNavigationState("HOME|WORKSPACE"))
        assertNull(decodeStudioNavigationState("HOME|EXTRACTION"))
        assertNull(decodeStudioNavigationState("PROJECTS|EXTRACTION"))
        assertNull(decodeStudioNavigationState("DOCUMENTS|SAMPLE_UNKNOWN"))
        assertNull(decodeStudioNavigationState("HOME|REVIEW:doc-1"))
        assertNull(decodeStudioNavigationState("DOCUMENTS|REVIEW:"))
        assertNull(decodeStudioNavigationState("DOCUMENTS|REVIEW:../bad"))
        assertNull(decodeStudioNavigationState("DOCUMENTS|REVIEW:bad/id"))
        assertNull(decodeStudioNavigationState("DOCUMENTS"))
        assertNull(decodeStudioNavigationState(""))
        assertNotNull(decodeStudioNavigationState("DOCUMENTS|WORKSPACE"))
        assertNotNull(decodeStudioNavigationState("DOCUMENTS|EXTRACTION"))
    }
}
