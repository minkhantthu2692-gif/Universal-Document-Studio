package com.universaldocumentstudio.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UniversalDocumentStudioTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    shapeProfile: ShapeProfile = ShapeProfile.BALANCED,
    motionProfile: MotionProfile = MotionProfile.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = resolveDarkTheme(themeMode, isSystemInDarkTheme())
    val colorScheme = resolveStudioColorScheme(darkTheme, dynamicColor)
    val systemAnimatorScale = rememberSystemAnimatorScale()
    val effectiveMotion = remember(motionProfile, systemAnimatorScale) {
        resolveEffectiveMotionProfile(motionProfile, systemAnimatorScale)
    }
    val motionScheme = remember(effectiveMotion) { motionSchemeFor(effectiveMotion) }

    CompositionLocalProvider(
        LocalStudioMotion provides StudioMotionState(
            effectiveProfile = effectiveMotion,
            systemAnimatorScale = systemAnimatorScale,
        ),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            shapes = studioShapes(shapeProfile),
            typography = StudioTypography,
            content = content,
        )
    }
}

/**
 * Resolves the color scheme for a resolved dark-theme flag.
 *
 * Dynamic color is only used when supported by the running Android version; any platform failure
 * falls back to the bundled Studio palette so previews and app startup never crash.
 */
@Composable
internal fun resolveStudioColorScheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
): ColorScheme {
    if (!dynamicColor || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return studioColorScheme(darkTheme)
    }
    val context = LocalContext.current
    return runCatching {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }.getOrElse { studioColorScheme(darkTheme) }
}
