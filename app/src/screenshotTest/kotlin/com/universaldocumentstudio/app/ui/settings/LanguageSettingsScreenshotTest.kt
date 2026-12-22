package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.settings.LanguagePreference
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "language loaded light", showBackground = true, widthDp = 412, heightDp = 760)
@Composable
fun LanguageLoadedLightPreview() {
    LanguagePreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = LanguageSettingsUiState(
            isLoading = false,
            selectedLanguage = LanguagePreference.ENGLISH,
        ),
    )
}

@PreviewTest
@Preview(name = "language save error dark", showBackground = true, widthDp = 412, heightDp = 760)
@Composable
fun LanguageSaveErrorDarkPreview() {
    LanguagePreviewFrame(
        themeMode = ThemeMode.DARK,
        state = LanguageSettingsUiState(
            isLoading = false,
            selectedLanguage = LanguagePreference.SYSTEM,
            saveFailed = true,
        ),
    )
}

@Composable
private fun LanguagePreviewFrame(
    themeMode: ThemeMode,
    state: LanguageSettingsUiState,
) {
    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            LanguageSettingsScreen(
                state = state,
                actions = LanguageSettingsActions(),
            )
        }
    }
}
