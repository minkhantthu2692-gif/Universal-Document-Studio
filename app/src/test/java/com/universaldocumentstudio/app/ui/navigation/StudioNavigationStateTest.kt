package com.universaldocumentstudio.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioNavigationStateTest {

    @Test
    fun startsOnDashboard() {
        val state = StudioNavigationState()

        assertEquals(StudioDestination.HOME, state.current)
        assertFalse(state.canNavigateBack)
    }

    @Test
    fun selectingDocumentsReplacesDestination() {
        val state = StudioNavigationState().select(StudioDestination.DOCUMENTS)

        assertEquals(StudioDestination.DOCUMENTS, state.current)
        assertTrue(state.canNavigateBack)
    }

    @Test
    fun selectingCurrentDestinationKeepsSameInstance() {
        val state = StudioNavigationState()

        assertSame(state, state.select(StudioDestination.HOME))
    }

    @Test
    fun backFromDocumentsReturnsToDashboard() {
        val state = StudioNavigationState(StudioDestination.DOCUMENTS).navigateBack()

        assertEquals(StudioDestination.HOME, state.current)
        assertFalse(state.canNavigateBack)
    }

    @Test
    fun backOnDashboardIsNoOp() {
        val state = StudioNavigationState()

        assertSame(state, state.navigateBack())
    }
}
