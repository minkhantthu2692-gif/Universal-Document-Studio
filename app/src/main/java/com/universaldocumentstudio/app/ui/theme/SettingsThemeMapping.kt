package com.universaldocumentstudio.app.ui.theme

import com.universaldocumentstudio.app.domain.settings.MotionPreference
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.domain.settings.ThemePreference

internal fun ThemePreference.toThemeMode(): ThemeMode = when (this) {
    ThemePreference.SYSTEM -> ThemeMode.SYSTEM
    ThemePreference.LIGHT -> ThemeMode.LIGHT
    ThemePreference.DARK -> ThemeMode.DARK
}

internal fun ShapePreference.toShapeProfile(): ShapeProfile = when (this) {
    ShapePreference.BALANCED -> ShapeProfile.BALANCED
    ShapePreference.ROUNDED -> ShapeProfile.ROUNDED
    ShapePreference.EXPRESSIVE -> ShapeProfile.EXPRESSIVE
}

internal fun MotionPreference.toMotionProfile(): MotionProfile = when (this) {
    MotionPreference.SYSTEM -> MotionProfile.SYSTEM
    MotionPreference.REDUCED -> MotionProfile.REDUCED
    MotionPreference.EXPRESSIVE -> MotionProfile.EXPRESSIVE
}

private const val DYNAMIC_COLOR_MIN_SDK = 31

internal fun isDynamicColorSupported(sdkInt: Int): Boolean = sdkInt >= DYNAMIC_COLOR_MIN_SDK
