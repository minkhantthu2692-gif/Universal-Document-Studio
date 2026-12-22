package com.universaldocumentstudio.app.domain.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {
    @Test
    fun `defaults match the current app behaviour`() {
        val defaults = AppSettings.Default

        assertEquals(ThemePreference.SYSTEM, defaults.themeMode)
        assertEquals(AppIconVariant.STUDIO, defaults.appIconVariant)
        assertTrue(defaults.dynamicColorEnabled)
        assertEquals(ShapePreference.BALANCED, defaults.shapeProfile)
        assertEquals(MotionPreference.SYSTEM, defaults.motionProfile)
        assertEquals(LanguagePreference.SYSTEM, defaults.language)
        assertFalse(defaults.soundEffectsEnabled)
        assertTrue(defaults.hapticsEnabled)
        assertFalse(defaults.notificationsEnabled)
    }

    @Test
    fun `default instance is structurally equal to fresh construction`() {
        assertEquals(AppSettings(), AppSettings.Default)
    }
}
