package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.settings.AppIconVariant
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.ui.theme.ShapeProfile
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(
    name = "appearance light",
    showBackground = true,
    widthDp = 412,
    heightDp = 1200,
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
    heightDp = 1200,
)
@Composable
fun AppearanceDarkPreview() {
    AppearancePreviewFrame(themeMode = ThemeMode.DARK)
}

@Composable
private fun AppearancePreviewFrame(themeMode: ThemeMode) {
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
                    ),
                    draft = AppearanceSelection(
                        appIconVariant = AppIconVariant.PAPER,
                        shapeProfile = ShapePreference.ROUNDED,
                    ),
                    iconSwitchFailed = true,
                ),
                actions = AppearancePreferencesActions(
                    onIconSelect = {},
                    onShapeSelect = {},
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
