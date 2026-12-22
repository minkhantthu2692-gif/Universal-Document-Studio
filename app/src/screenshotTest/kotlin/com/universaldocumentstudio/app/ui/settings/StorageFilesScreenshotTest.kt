package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import com.universaldocumentstudio.app.domain.storage.StorageCategory
import com.universaldocumentstudio.app.domain.storage.StorageUsageItem
import com.universaldocumentstudio.app.domain.storage.StorageUsageSummary
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "storage files populated", showBackground = true, widthDp = 412, heightDp = 1250)
@Composable
fun StorageFilesPopulatedPreview() {
    StorageFilesPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = StorageFilesUiState(
            usage = sampleUsage(),
            exportDestination = ExportDestinationState.Available("Downloads"),
        ),
    )
}

@PreviewTest
@Preview(name = "storage files revoked dark", showBackground = true, widthDp = 412, heightDp = 1400)
@Composable
fun StorageFilesRevokedDarkPreview() {
    StorageFilesPreviewFrame(
        themeMode = ThemeMode.DARK,
        state = StorageFilesUiState(
            usage = sampleUsage(),
            exportDestination = ExportDestinationState.PermissionRevoked("Backups"),
            message = StorageFilesMessage.EXPORT_FOLDER_STORAGE_ERROR,
        ),
    )
}

@PreviewTest
@Preview(name = "storage files usage error", showBackground = true, widthDp = 412, heightDp = 1100)
@Composable
fun StorageFilesUsageErrorPreview() {
    StorageFilesPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = StorageFilesUiState(
            usageFailed = true,
            exportDestination = ExportDestinationState.NotSet,
        ),
    )
}

@Composable
private fun StorageFilesPreviewFrame(
    themeMode: ThemeMode,
    state: StorageFilesUiState,
) {
    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            StorageFilesScreen(
                state = state,
                actions = StorageFilesActions(),
            )
        }
    }
}

private fun sampleUsage(): StorageUsageSummary = StorageUsageSummary(
    listOf(
        StorageUsageItem(StorageCategory.SOURCES, 1_288_490_188L, 24),
        StorageUsageItem(StorageCategory.EXTRACTED_CONTENT, 210_874_368L, 51),
        StorageUsageItem(StorageCategory.REVIEW_SESSIONS, 18_874_368L, 12),
        StorageUsageItem(StorageCategory.OCR_PACKS, 84_934_656L, 3),
        StorageUsageItem(StorageCategory.AI_DATA, 2_097_152L, 4),
        StorageUsageItem(StorageCategory.PROJECT_DATABASE, 1_572_864L, 2),
        StorageUsageItem(StorageCategory.APP_SETTINGS, 12_288L, 3),
        StorageUsageItem(StorageCategory.OTHER_APP_FILES, 0L, 0),
        StorageUsageItem(StorageCategory.REGENERABLE_CACHE, 62_914_560L, 38),
    ),
)
