package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.cache.CacheCategory
import com.universaldocumentstudio.app.domain.cache.CacheCategoryUsage
import com.universaldocumentstudio.app.domain.cache.CacheUsage
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "cache management populated", showBackground = true, widthDp = 412, heightDp = 1250)
@Composable
fun CacheManagementPopulatedPreview() {
    CacheManagementPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = CacheManagementUiState(
            usage = sampleCacheUsage(),
            selectedCategories = setOf(CacheCategory.OCR_WORKING_FILES),
        ),
    )
}

@PreviewTest
@Preview(name = "cache management partial dark", showBackground = true, widthDp = 412, heightDp = 1350)
@Composable
fun CacheManagementPartialDarkPreview() {
    CacheManagementPreviewFrame(
        themeMode = ThemeMode.DARK,
        state = CacheManagementUiState(
            usage = sampleCacheUsage(),
            selectedCategories = setOf(CacheCategory.OTHER_TEMPORARY_FILES),
            message = CacheManagementMessage.CLEAR_PARTIAL,
        ),
    )
}

@PreviewTest
@Preview(name = "cache management empty", showBackground = true, widthDp = 412, heightDp = 1200)
@Composable
fun CacheManagementEmptyPreview() {
    CacheManagementPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = CacheManagementUiState(
            usage = CacheUsage(
                listOf(
                    CacheCategoryUsage(CacheCategory.OCR_WORKING_FILES, 0L, 0),
                    CacheCategoryUsage(CacheCategory.OTHER_TEMPORARY_FILES, 0L, 0),
                ),
            ),
        ),
    )
}

@Composable
private fun CacheManagementPreviewFrame(
    themeMode: ThemeMode,
    state: CacheManagementUiState,
) {
    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            CacheManagementScreen(
                state = state,
                actions = CacheManagementActions(),
            )
        }
    }
}

private fun sampleCacheUsage(): CacheUsage = CacheUsage(
    listOf(
        CacheCategoryUsage(CacheCategory.OCR_WORKING_FILES, 42_991_616L, 18),
        CacheCategoryUsage(CacheCategory.OTHER_TEMPORARY_FILES, 8_388_608L, 42),
    ),
)
