package com.universaldocumentstudio.app.data.settings

import com.universaldocumentstudio.app.domain.settings.AppIconVariant
import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.domain.settings.MotionPreference
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.domain.settings.ThemePreference
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsCodecTest {
    @Test
    fun `all fields round-trip`() {
        val settings = AppSettings(
            themeMode = ThemePreference.DARK,
            appIconVariant = AppIconVariant.MIDNIGHT,
            dynamicColorEnabled = false,
            shapeProfile = ShapePreference.EXPRESSIVE,
            motionProfile = MotionPreference.REDUCED,
            soundEffectsEnabled = true,
            hapticsEnabled = false,
            notificationsEnabled = true,
        )

        assertEquals(settings, SettingsCodec.decode(SettingsCodec.encode(settings)))
    }

    @Test
    fun `missing and blank values decode to defaults`() {
        assertEquals(AppSettings.Default, SettingsCodec.decode(null))
        assertEquals(AppSettings.Default, SettingsCodec.decode(""))
        assertEquals(AppSettings.Default, SettingsCodec.decode("   "))
    }

    @Test
    fun `malformed json decodes to defaults`() {
        assertEquals(AppSettings.Default, SettingsCodec.decode("{not json"))
        assertEquals(AppSettings.Default, SettingsCodec.decode("[]"))
        assertEquals(AppSettings.Default, SettingsCodec.decode("""{"version":1}"""))
    }

    @Test
    fun `unknown fields are ignored for forward compatibility`() {
        val raw = """{"version":1,"settings":{"themeMode":"dark","futureSetting":true}}"""

        assertEquals(ThemePreference.DARK, SettingsCodec.decode(raw).themeMode)
    }

    @Test
    fun `legacy data without an icon variant keeps other settings`() {
        val raw = """{"version":1,"settings":{"themeMode":"dark","shapeProfile":"rounded"}}"""

        val decoded = SettingsCodec.decode(raw)

        assertEquals(AppIconVariant.STUDIO, decoded.appIconVariant)
        assertEquals(ThemePreference.DARK, decoded.themeMode)
        assertEquals(ShapePreference.ROUNDED, decoded.shapeProfile)
    }

    @Test
    fun `unknown enum values decode to defaults`() {
        val raw = """{"version":1,"settings":{"themeMode":"sepia","shapeProfile":"sharp"}}"""
        val unknownIcon = """{"version":1,"settings":{"appIconVariant":"neon"}}"""

        assertEquals(AppSettings.Default, SettingsCodec.decode(raw))
        assertEquals(AppSettings.Default, SettingsCodec.decode(unknownIcon))
    }

    @Test
    fun `unsupported schema versions decode to defaults`() {
        val future = """{"version":2,"settings":{"themeMode":"dark"}}"""
        val older = """{"version":0,"settings":{"themeMode":"dark"}}"""

        assertEquals(AppSettings.Default, SettingsCodec.decode(future))
        assertEquals(AppSettings.Default, SettingsCodec.decode(older))
    }
}
