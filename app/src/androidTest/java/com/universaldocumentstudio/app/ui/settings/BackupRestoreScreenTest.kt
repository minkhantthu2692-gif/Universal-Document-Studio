package com.universaldocumentstudio.app.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.backup.BACKUP_FORMAT_VERSION
import com.universaldocumentstudio.app.domain.backup.BackupEntryKind
import com.universaldocumentstudio.app.domain.backup.BackupFailureReason
import com.universaldocumentstudio.app.domain.backup.BackupManifest
import com.universaldocumentstudio.app.domain.backup.BackupManifestEntry
import com.universaldocumentstudio.app.domain.backup.BackupPreview
import com.universaldocumentstudio.app.domain.backup.BackupScope
import com.universaldocumentstudio.app.domain.backup.RestoreApplySummary
import com.universaldocumentstudio.app.domain.backup.RestoreConflict
import com.universaldocumentstudio.app.domain.backup.RestoreConflictKind
import com.universaldocumentstudio.app.domain.backup.RestoreConflictPolicy
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupRestoreScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun scopeEncryptionAndCreateActionsAreWired() {
        var scopeClicks = 0
        var encryptClicks = 0
        var createClicks = 0
        setScreen(
            state = BackupRestoreUiState(scope = BackupScope.FULL),
            actions = BackupRestoreActions(
                onScopeSelect = { scopeClicks++ },
                onEncryptChange = { encryptClicks++ },
                onCreateBackup = { createClicks++ },
            ),
        )

        composeRule.onNodeWithTag(BackupRestoreTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(BackupRestoreTestTags.scopeOption(BackupScope.PROJECTS))
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(BackupRestoreTestTags.ENCRYPT_SWITCH)
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(BackupRestoreTestTags.CREATE)
            .performScrollTo().assertIsEnabled().performClick()

        assertEquals(1, scopeClicks)
        assertEquals(1, encryptClicks)
        assertEquals(1, createClicks)
    }

    @Test
    fun passphraseErrorAndVisibilityActionAreShown() {
        var toggles = 0
        setScreen(
            state = BackupRestoreUiState(
                encryptBackup = true,
                passphrase = "short",
                passphraseError = BackupPassphraseError.TOO_SHORT,
            ),
            actions = BackupRestoreActions(onTogglePassphraseVisibility = { toggles++ }),
        )

        composeRule.onNodeWithTag(BackupRestoreTestTags.PASSPHRASE).performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(BackupRestoreTestTags.PASSPHRASE_ERROR).assertIsDisplayed()
        composeRule.onNodeWithTag(BackupRestoreTestTags.PASSPHRASE_VISIBILITY)
            .performScrollTo().performClick()

        assertEquals(1, toggles)
    }

    @Test
    fun conflictsRequirePolicyBeforeRestoreIsEnabled() {
        var restoreClicks = 0
        var policySelections = 0
        val preview = previewWithConflict()
        var state by mutableStateOf(
            BackupRestoreUiState(
                preview = preview,
                restoreScope = BackupScope.FULL,
                hasPendingArchive = true,
            ),
        )
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                BackupRestoreScreen(
                    state = state,
                    actions = BackupRestoreActions(
                        onConflictPolicySelect = { policy ->
                            policySelections++
                            state = state.copy(selectedPolicy = policy)
                        },
                        onRestore = { restoreClicks++ },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(BackupRestoreTestTags.RESTORE)
            .performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag(BackupRestoreTestTags.conflictOption(RestoreConflictPolicy.SKIP_EXISTING))
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(BackupRestoreTestTags.RESTORE)
            .performScrollTo().assertIsEnabled().performClick()

        assertEquals(1, policySelections)
        assertEquals(1, restoreClicks)
    }

    @Test
    fun previewFailureShowsErrorAndRetryAction() {
        var retries = 0
        setScreen(
            state = BackupRestoreUiState(
                error = BackupFailureReason.ENCRYPTION_REQUIRED,
                hasPendingArchive = true,
            ),
            actions = BackupRestoreActions(onRetryPreview = { retries++ }),
        )

        composeRule.onNodeWithTag(BackupRestoreTestTags.ERROR)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(BackupRestoreTestTags.RETRY_PREVIEW)
            .performScrollTo().performClick()

        assertEquals(1, retries)
    }

    @Test
    fun restoreScopeOptionsAndSummaryAreShown() {
        var selectedScope: BackupScope? = null
        setScreen(
            state = BackupRestoreUiState(
                preview = BackupPreview(
                    manifest = manifest(),
                    restoreScope = BackupScope.FULL,
                    settingsIncluded = true,
                    projectCount = 2,
                    conflicts = emptyList(),
                ),
                restoreScope = BackupScope.FULL,
                hasPendingArchive = true,
                restoreSummary = RestoreApplySummary(
                    projectsIncluded = true,
                    appliedProjects = 2,
                    skippedProjects = 1,
                    settingsApplied = true,
                    settingsSkipped = false,
                ),
            ),
            actions = BackupRestoreActions(
                onRestoreScopeSelect = { selectedScope = it },
            ),
        )

        composeRule.onNodeWithTag(BackupRestoreTestTags.restoreScopeOption(BackupScope.PROJECTS))
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(BackupRestoreTestTags.RESTORE_SUCCESS)
            .performScrollTo().assertIsDisplayed()

        assertEquals(BackupScope.PROJECTS, selectedScope)
    }

    @Test
    fun createSuccessNoticeCanBeDismissed() {
        var dismissed = 0
        setScreen(
            state = BackupRestoreUiState(createSucceeded = true),
            actions = BackupRestoreActions(onDismissNotice = { dismissed++ }),
        )

        composeRule.onNodeWithTag(BackupRestoreTestTags.CREATE_SUCCESS)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(BackupRestoreTestTags.NOTICE_DISMISS)
            .performScrollTo().performClick()

        assertEquals(1, dismissed)
    }

    private fun setScreen(
        state: BackupRestoreUiState,
        actions: BackupRestoreActions,
    ) {
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                BackupRestoreScreen(
                    state = state,
                    actions = actions,
                )
            }
        }
    }

    private fun manifest(): BackupManifest = BackupManifest(
        formatVersion = BACKUP_FORMAT_VERSION,
        scope = BackupScope.FULL,
        createdAtEpochMillis = 1_700_000_000_000L,
        appVersionName = "test",
        entries = BackupEntryKind.fromScope(BackupScope.FULL).map {
            BackupManifestEntry(
                path = it.expectedPath,
                kind = it,
                sizeBytes = 1,
                sha256 = "0".repeat(64),
            )
        },
    )

    private fun previewWithConflict(): BackupPreview = BackupPreview(
        manifest = manifest(),
        restoreScope = BackupScope.FULL,
        settingsIncluded = true,
        projectCount = 1,
        conflicts = listOf(
            RestoreConflict(
                kind = RestoreConflictKind.PROJECT_ID_EXISTS,
                projectId = "p1",
                displayName = "Project 1",
            ),
        ),
    )
}
