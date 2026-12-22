package com.universaldocumentstudio.app.ui.localization

import com.universaldocumentstudio.app.domain.settings.LanguagePreference
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLanguageTest {
    @Test
    fun `system preference follows the device locale without overriding resources`() {
        assertNull(resolveLanguageLocale(LanguagePreference.SYSTEM))
    }

    @Test
    fun `english preference resolves the english locale`() {
        assertEquals(
            Locale.forLanguageTag("en"),
            resolveLanguageLocale(LanguagePreference.ENGLISH),
        )
    }

    @Test
    fun `myanmar preference resolves the burmese locale`() {
        assertEquals(
            Locale.forLanguageTag("my"),
            resolveLanguageLocale(LanguagePreference.MYANMAR),
        )
    }

    @Test
    fun `supported app language tags match android resource qualifiers`() {
        assertEquals(listOf("en", "my"), AppLanguage.entries.map { it.languageTag })
    }
}
