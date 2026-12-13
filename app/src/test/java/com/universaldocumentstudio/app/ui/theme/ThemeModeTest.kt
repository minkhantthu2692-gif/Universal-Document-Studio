package com.universaldocumentstudio.app.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {

    @Test
    fun systemModeFollowsSystemSetting() {
        assertFalse(resolveDarkTheme(ThemeMode.SYSTEM, systemInDarkTheme = false))
        assertTrue(resolveDarkTheme(ThemeMode.SYSTEM, systemInDarkTheme = true))
    }

    @Test
    fun lightModeIgnoresSystemSetting() {
        assertFalse(resolveDarkTheme(ThemeMode.LIGHT, systemInDarkTheme = true))
    }

    @Test
    fun darkModeIgnoresSystemSetting() {
        assertTrue(resolveDarkTheme(ThemeMode.DARK, systemInDarkTheme = false))
    }
}
