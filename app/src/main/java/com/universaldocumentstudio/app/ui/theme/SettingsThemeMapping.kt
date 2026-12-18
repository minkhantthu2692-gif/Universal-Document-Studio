package com.universaldocumentstudio.app.ui.theme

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
