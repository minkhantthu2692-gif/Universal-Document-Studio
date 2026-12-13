package com.universaldocumentstudio.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class DesignTokensTest {

    @Test
    fun shapeProfilesUseOrderedTokens() {
        ShapeProfile.entries.forEach { profile ->
            val tokens = shapeTokensFor(profile)
            assertTrue("$profile extraSmall < small", tokens.extraSmall < tokens.small)
            assertTrue("$profile small < medium", tokens.small < tokens.medium)
            assertTrue("$profile medium < large", tokens.medium < tokens.large)
            assertTrue("$profile large < extraLarge", tokens.large < tokens.extraLarge)
            assertTrue("$profile extraLarge is bounded", tokens.extraLarge <= 48.dp)
        }
    }

    @Test
    fun shapeProfilesAreDistinct() {
        val tokens = ShapeProfile.entries.map(::shapeTokensFor)
        assertEquals(ShapeProfile.entries.size, tokens.toSet().size)
    }

    @Test
    fun typographyScaleMaintainsReadableLineHeight() {
        val styles = listOf(
            StudioTypography.displayLarge,
            StudioTypography.displayMedium,
            StudioTypography.displaySmall,
            StudioTypography.headlineLarge,
            StudioTypography.headlineMedium,
            StudioTypography.headlineSmall,
            StudioTypography.titleLarge,
            StudioTypography.titleMedium,
            StudioTypography.titleSmall,
            StudioTypography.bodyLarge,
            StudioTypography.bodyMedium,
            StudioTypography.bodySmall,
            StudioTypography.labelLarge,
            StudioTypography.labelMedium,
            StudioTypography.labelSmall,
        )

        styles.forEach { style ->
            assertTrue("Font size must be positive", style.fontSize.value > 0f)
            assertTrue(
                "Line height must not be smaller than font size",
                style.lineHeight.value >= style.fontSize.value,
            )
        }
    }

    @Test
    fun lightColorRolesMeetTextContrast() {
        assertTextContrast(StudioLightColorScheme)
    }

    @Test
    fun darkColorRolesMeetTextContrast() {
        assertTextContrast(StudioDarkColorScheme)
    }

    @Test
    fun outlineMeetsNonTextContrast() {
        assertContrast(
            name = "light outline / surface",
            foreground = StudioLightColorScheme.outline,
            background = StudioLightColorScheme.surface,
            minimum = 3.0f,
        )
        assertContrast(
            name = "dark outline / surface",
            foreground = StudioDarkColorScheme.outline,
            background = StudioDarkColorScheme.surface,
            minimum = 3.0f,
        )
    }

    @Test
    fun colorSchemeSelectionFollowsDarkTheme() {
        assertSame(StudioLightColorScheme, studioColorScheme(darkTheme = false))
        assertSame(StudioDarkColorScheme, studioColorScheme(darkTheme = true))
    }

    private fun assertTextContrast(scheme: ColorScheme) {
        val pairs = listOf(
            "onPrimary / primary" to (scheme.onPrimary to scheme.primary),
            "onPrimaryContainer / primaryContainer" to
                (scheme.onPrimaryContainer to scheme.primaryContainer),
            "onSecondary / secondary" to (scheme.onSecondary to scheme.secondary),
            "onSecondaryContainer / secondaryContainer" to
                (scheme.onSecondaryContainer to scheme.secondaryContainer),
            "onTertiary / tertiary" to (scheme.onTertiary to scheme.tertiary),
            "onTertiaryContainer / tertiaryContainer" to
                (scheme.onTertiaryContainer to scheme.tertiaryContainer),
            "onError / error" to (scheme.onError to scheme.error),
            "onErrorContainer / errorContainer" to
                (scheme.onErrorContainer to scheme.errorContainer),
            "onSurface / surface" to (scheme.onSurface to scheme.surface),
            "onBackground / background" to (scheme.onBackground to scheme.background),
            "onSurfaceVariant / surfaceVariant" to
                (scheme.onSurfaceVariant to scheme.surfaceVariant),
            "onSurface / surfaceContainerHighest" to
                (scheme.onSurface to scheme.surfaceContainerHighest),
            "inverseOnSurface / inverseSurface" to
                (scheme.inverseOnSurface to scheme.inverseSurface),
        )

        pairs.forEach { (name, colors) ->
            assertContrast(
                name = name,
                foreground = colors.first,
                background = colors.second,
                minimum = 4.5f,
            )
        }
    }

    private fun assertContrast(
        name: String,
        foreground: Color,
        background: Color,
        minimum: Float,
    ) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(
            "$name contrast $ratio must be at least $minimum",
            ratio >= minimum,
        )
    }

    private fun contrastRatio(foreground: Color, background: Color): Float {
        val lighter = max(foreground.luminance(), background.luminance())
        val darker = min(foreground.luminance(), background.luminance())
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
