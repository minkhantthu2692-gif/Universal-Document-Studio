package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.settings.AppIconVariant
import com.universaldocumentstudio.app.domain.settings.MotionPreference
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.domain.settings.ThemePreference

/** The appearance fields owned by the Appearance settings screen. */
data class AppearanceSelection(
    val appIconVariant: AppIconVariant = AppIconVariant.STUDIO,
    val shapeProfile: ShapePreference = ShapePreference.BALANCED,
    val motionProfile: MotionPreference = MotionPreference.SYSTEM,
    val themeMode: ThemePreference = ThemePreference.SYSTEM,
    val dynamicColorEnabled: Boolean = true,
) {
    companion object {
        val Default: AppearanceSelection = AppearanceSelection()
    }
}

/**
 * Draft and committed appearance choices.
 *
 * [draft] drives the isolated preview and is never applied until the user presses Apply. [committed]
 * mirrors persisted settings; Apply writes only theme, dynamic color, icon, shape and motion and
 * preserves unrelated settings.
 */
data class AppearancePreferencesUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val committed: AppearanceSelection = AppearanceSelection.Default,
    val draft: AppearanceSelection = AppearanceSelection.Default,
    val isSaving: Boolean = false,
    val saveFailed: Boolean = false,
    val iconSwitchFailed: Boolean = false,
) {
    val hasPendingChanges: Boolean get() = draft != committed
    val canApply: Boolean
        get() = !isLoading && !loadFailed && !isSaving && hasPendingChanges
    val canCancel: Boolean
        get() = !isLoading && !loadFailed && !isSaving && hasPendingChanges
    val canReset: Boolean
        get() = !isLoading && !loadFailed && !isSaving && draft != AppearanceSelection.Default
}
