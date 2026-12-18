package com.universaldocumentstudio.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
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
    val context = LocalContext.current
    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        studioColorScheme(darkTheme)
    }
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
