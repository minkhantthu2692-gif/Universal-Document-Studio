package com.universaldocumentstudio.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class StudioContentStateTest {
    @Test
    fun `loading takes precedence over error and empty`() {
        assertEquals(
            StudioContentState.LOADING,
            resolveStudioContentState(
                isLoading = true,
                loadFailed = true,
                isEmpty = true,
            ),
        )
    }

    @Test
    fun `error takes precedence over empty`() {
        assertEquals(
            StudioContentState.ERROR,
            resolveStudioContentState(
                isLoading = false,
                loadFailed = true,
                isEmpty = true,
            ),
        )
    }

    @Test
    fun `empty is reported when content is absent`() {
        assertEquals(
            StudioContentState.EMPTY,
            resolveStudioContentState(
                isLoading = false,
                loadFailed = false,
                isEmpty = true,
            ),
        )
    }

    @Test
    fun `content is reported when data is ready`() {
        assertEquals(
            StudioContentState.CONTENT,
            resolveStudioContentState(
                isLoading = false,
                loadFailed = false,
                isEmpty = false,
            ),
        )
    }
}
