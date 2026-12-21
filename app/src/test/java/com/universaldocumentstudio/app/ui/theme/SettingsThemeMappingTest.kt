package com.universaldocumentstudio.app.ui.theme

import com.universaldocumentstudio.app.domain.settings.MotionPreference
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.domain.settings.ThemePreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsThemeMappingTest {
    @Test
    fun `theme preferences map to theme modes`() {
        assertEquals(ThemeMode.SYSTEM, ThemePreference.SYSTEM.toThemeMode())
        assertEquals(ThemeMode.LIGHT, ThemePreference.LIGHT.toThemeMode())
        assertEquals(ThemeMode.DARK, ThemePreference.DARK.toThemeMode())
    }

    @Test
    fun `shape preferences map to shape profiles`() {
        assertEquals(ShapeProfile.BALANCED, ShapePreference.BALANCED.toShapeProfile())
        assertEquals(ShapeProfile.ROUNDED, ShapePreference.ROUNDED.toShapeProfile())
        assertEquals(ShapeProfile.EXPRESSIVE, ShapePreference.EXPRESSIVE.toShapeProfile())
    }

    @Test
    fun `motion preferences map to motion profiles`() {
        assertEquals(MotionProfile.SYSTEM, MotionPreference.SYSTEM.toMotionProfile())
        assertEquals(MotionProfile.REDUCED, MotionPreference.REDUCED.toMotionProfile())
        assertEquals(MotionProfile.EXPRESSIVE, MotionPreference.EXPRESSIVE.toMotionProfile())
    }

    @Test
    fun `dynamic color is supported from Android 12`() {
        assertFalse(isDynamicColorSupported(26))
        assertFalse(isDynamicColorSupported(30))
        assertTrue(isDynamicColorSupported(31))
        assertTrue(isDynamicColorSupported(37))
    }
}
