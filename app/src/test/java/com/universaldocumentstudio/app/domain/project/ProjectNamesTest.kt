package com.universaldocumentstudio.app.domain.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectNamesTest {
    @Test
    fun `trims surrounding whitespace`() {
        assertEquals("Quarterly report", ProjectNames.normalize("  Quarterly report \n"))
    }

    @Test
    fun `preserves internal spacing and Myanmar text`() {
        assertEquals("မြန်မာ  report", ProjectNames.normalize(" မြန်မာ  report "))
    }

    @Test
    fun `rejects blank names`() {
        listOf("", "   ", "\n\t").forEach { raw ->
            val error = runCatching { ProjectNames.normalize(raw) }.exceptionOrNull()
            assertTrue(error is InvalidProjectNameException)
            assertEquals(ProjectNameRejection.BLANK, (error as InvalidProjectNameException).reason)
        }
    }

    @Test
    fun `accepts the maximum length and rejects one more character`() {
        val maximum = "a".repeat(ProjectNames.MAX_LENGTH)
        assertEquals(maximum, ProjectNames.normalize(maximum))

        val error = runCatching { ProjectNames.normalize("a".repeat(ProjectNames.MAX_LENGTH + 1)) }
            .exceptionOrNull()
        assertTrue(error is InvalidProjectNameException)
        assertEquals(ProjectNameRejection.TOO_LONG, (error as InvalidProjectNameException).reason)
    }
}
