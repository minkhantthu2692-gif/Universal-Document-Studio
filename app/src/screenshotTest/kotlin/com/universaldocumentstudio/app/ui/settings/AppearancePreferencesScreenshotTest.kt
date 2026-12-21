package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.settings.AppIconVariant
import com.universaldocumentstudio.app.domain.settings.MotionPreference
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.domain.settings.ThemePreference
import com.universaldocumentstudio.app.ui.theme.ShapeProfile
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(
    name = "appearance light",
    showBackground = true,
    widthDp = 412,
    heightDp = 1900,
)
@Composable
fun AppearanceLightPreview() {
    AppearancePreviewFrame(themeMode = ThemeMode.LIGHT)
}

@PreviewTest
@Preview(
    name = "appearance dark",
    showBackground = true,
    widthDp = 412,
    heightDp = 1900,
)
@Composable
fun AppearanceDarkPreview() {
    AppearancePreviewFrame(themeMode = ThemeMode.DARK)
}

@Composable
private fun AppearancePreviewFrame(themeMode: ThemeMode) {
    val draftTheme = if (themeMode == ThemeMode.LIGHT) {
        ThemePreference.DARK
    } else {
        ThemePreference.LIGHT
    }
    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
        shapeProfile = ShapeProfile.ROUNDED,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            AppearancePreferencesScreen(
                state = AppearancePreferencesUiState(
                    isLoading = false,
                    committed = AppearanceSelection(
                        appIconVariant = AppIconVariant.STUDIO,
                        shapeProfile = ShapePreference.ROUNDED,
                        motionProfile = MotionPreference.SYSTEM,
                        themeMode = ThemePreference.SYSTEM,
                        dynamicColorEnabled = true,
                    ),
                    draft = AppearanceSelection(
                        appIconVariant = AppIconVariant.PAPER,
                        shapeProfile = ShapePreference.ROUNDED,
                        motionProfile = MotionPreference.EXPRESSIVE,
                        themeMode = draftTheme,
                        dynamicColorEnabled = false,
                    ),
                    iconSwitchFailed = true,
                ),
                actions = AppearancePreferencesActions(
                    onIconSelect = {},
                    onShapeSelect = {},
                    onMotionSelect = {},
                    onThemeSelect = {},
                    onDynamicColorChange = {},
                    onReset = {},
                    onCancel = {},
                    onApply = {},
                    onRetryIconSwitch = {},
                    onRetryLoad = {},
                ),
            )
        }
    }
}
