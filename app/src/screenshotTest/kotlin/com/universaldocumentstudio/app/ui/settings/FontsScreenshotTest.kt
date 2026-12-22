package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.fonts.BuiltInPlatformFonts
import com.universaldocumentstudio.app.domain.fonts.FontCoverage
import com.universaldocumentstudio.app.domain.fonts.FontDescriptor
import com.universaldocumentstudio.app.domain.fonts.FontEmbeddingPermission
import com.universaldocumentstudio.app.domain.fonts.FontFormat
import com.universaldocumentstudio.app.domain.fonts.FontLicense
import com.universaldocumentstudio.app.domain.fonts.FontSource
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "fonts populated", showBackground = true, widthDp = 412, heightDp = 1900)
@Composable
fun FontsPopulatedPreview() {
    FontsPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = FontsUiState(
            isLoading = false,
            fonts = BuiltInPlatformFonts.all + listOf(IMPORTED_FONT, SYSTEM_FONT),
            selectedFontId = BuiltInPlatformFonts.SANS_SERIF_ID,
        ),
    )
}

@PreviewTest
@Preview(name = "fonts system unavailable dark", showBackground = true, widthDp = 412, heightDp = 1450)
@Composable
fun FontsSystemUnavailableDarkPreview() {
    FontsPreviewFrame(
        themeMode = ThemeMode.DARK,
        state = FontsUiState(
            isLoading = false,
            fonts = BuiltInPlatformFonts.all,
            systemFontsAvailable = false,
            skippedImportedFiles = 2,
            notice = FontsNotice.Imported("Myanmar UI"),
        ),
    )
}

@PreviewTest
@Preview(name = "fonts remove dialog", showBackground = true, widthDp = 412, heightDp = 1500)
@Composable
fun FontsRemoveDialogPreview() {
    FontsPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = FontsUiState(
            isLoading = false,
            fonts = BuiltInPlatformFonts.all + IMPORTED_FONT,
            selectedFontId = IMPORTED_FONT.id,
            pendingRemoval = IMPORTED_FONT,
        ),
    )
}

@Composable
private fun FontsPreviewFrame(
    themeMode: ThemeMode,
    state: FontsUiState,
) {
    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            FontsScreen(
                state = state,
                actions = FontsActions(),
            )
        }
    }
}

private val IMPORTED_FONT = FontDescriptor(
    id = "imported:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.ttf",
    displayName = "Myanmar UI",
    familyName = "Myanmar UI",
    styleName = "Regular",
    version = "Version 1.0",
    manufacturer = "Sample Foundry",
    designer = "Sample Designer",
    source = FontSource.IMPORTED,
    format = FontFormat.TTF,
    weight = 400,
    italic = false,
    latinCoverage = FontCoverage.SUPPORTED,
    myanmarCoverage = FontCoverage.SUPPORTED,
    license = FontLicense(
        name = "SIL Open Font License 1.1",
        url = "https://openfontlicense.org",
    ),
    embeddingPermission = FontEmbeddingPermission.PERMITTED,
    canRemove = true,
)

private val SYSTEM_FONT = FontDescriptor(
    id = "system:NotoSansMyanmar-Regular.ttf|0|400|false",
    displayName = "NotoSansMyanmar Regular",
    familyName = "NotoSansMyanmar",
    styleName = "Regular",
    source = FontSource.SYSTEM,
    format = FontFormat.TTF,
    weight = 400,
    italic = false,
)
