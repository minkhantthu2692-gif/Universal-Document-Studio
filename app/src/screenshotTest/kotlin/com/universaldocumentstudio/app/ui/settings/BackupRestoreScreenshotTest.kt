package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.backup.BACKUP_FORMAT_VERSION
import com.universaldocumentstudio.app.domain.backup.BackupEntryKind
import com.universaldocumentstudio.app.domain.backup.BackupManifest
import com.universaldocumentstudio.app.domain.backup.BackupManifestEntry
import com.universaldocumentstudio.app.domain.backup.BackupPreview
import com.universaldocumentstudio.app.domain.backup.BackupScope
import com.universaldocumentstudio.app.domain.backup.RestoreApplySummary
import com.universaldocumentstudio.app.domain.backup.RestoreConflict
import com.universaldocumentstudio.app.domain.backup.RestoreConflictKind
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "backup default", showBackground = true, widthDp = 412, heightDp = 1250)
@Composable
fun BackupRestoreDefaultPreview() {
    BackupPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = BackupRestoreUiState(),
    )
}

@PreviewTest
@Preview(name = "backup destination", showBackground = true, widthDp = 412, heightDp = 1250)
@Composable
fun BackupRestoreDestinationPreview() {
    BackupPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = BackupRestoreUiState(exportFolderName = "Downloads"),
    )
}

@PreviewTest
@Preview(name = "backup encrypted dark", showBackground = true, widthDp = 412, heightDp = 1400)
@Composable
fun BackupRestoreEncryptedDarkPreview() {
    BackupPreviewFrame(
        themeMode = ThemeMode.DARK,
        state = BackupRestoreUiState(
            scope = BackupScope.SETTINGS,
            encryptBackup = true,
            passphrase = "short",
            passphraseError = BackupPassphraseError.TOO_SHORT,
        ),
    )
}

@PreviewTest
@Preview(name = "backup preview conflicts", showBackground = true, widthDp = 412, heightDp = 1900)
@Composable
fun BackupRestoreConflictsPreview() {
    BackupPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = BackupRestoreUiState(
            preview = preview(
                restoreScope = BackupScope.FULL,
                conflicts = listOf(
                    RestoreConflict(RestoreConflictKind.SETTINGS_EXISTING),
                    RestoreConflict(
                        kind = RestoreConflictKind.PROJECT_ID_EXISTS,
                        projectId = "p1",
                        displayName = "Quarterly report",
                    ),
                ),
            ),
            restoreScope = BackupScope.FULL,
            hasPendingArchive = true,
            selectedPolicy = null,
        ),
    )
}

@PreviewTest
@Preview(name = "backup restore summary", showBackground = true, widthDp = 412, heightDp = 1250)
@Composable
fun BackupRestoreSummaryPreview() {
    BackupPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        state = BackupRestoreUiState(
            restoreSummary = RestoreApplySummary(
                projectsIncluded = true,
                appliedProjects = 2,
                skippedProjects = 1,
                settingsApplied = false,
                settingsSkipped = true,
            ),
        ),
    )
}

@Composable
private fun BackupPreviewFrame(
    themeMode: ThemeMode,
    state: BackupRestoreUiState,
) {
    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            BackupRestoreScreen(
                state = state,
                actions = BackupRestoreActions(),
            )
        }
    }
}

private fun preview(
    restoreScope: BackupScope,
    conflicts: List<RestoreConflict>,
): BackupPreview = BackupPreview(
    manifest = BackupManifest(
        formatVersion = BACKUP_FORMAT_VERSION,
        scope = BackupScope.FULL,
        createdAtEpochMillis = 1_700_000_000_000L,
        appVersionName = "0.1.0",
        entries = BackupEntryKind.fromScope(BackupScope.FULL).map {
            BackupManifestEntry(
                path = it.expectedPath,
                kind = it,
                sizeBytes = 1024,
                sha256 = "0".repeat(64),
            )
        },
    ),
    restoreScope = restoreScope,
    settingsIncluded = true,
    projectCount = 2,
    conflicts = conflicts,
)
