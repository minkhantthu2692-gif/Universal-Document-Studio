package com.universaldocumentstudio.app.ui.navigation

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudioNavigationShellTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectingDocumentsDestinationShowsDocumentsContent() {
        setShell()

        composeRule.onNodeWithTag(contentTag(StudioDestination.HOME)).assertIsDisplayed()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.DOCUMENTS))
            .performClick()

        composeRule.onNodeWithTag(contentTag(StudioDestination.DOCUMENTS)).assertIsDisplayed()
    }

    @Test
    fun selectingProjectsAndSettingsDestinationsShowsTheirContent() {
        setShell()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.PROJECTS))
            .performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.PROJECTS)).assertIsDisplayed()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.SETTINGS))
            .performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.SETTINGS)).assertIsDisplayed()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.HOME))
            .performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.HOME)).assertIsDisplayed()
    }

    @Test
    fun nestedDocumentsRouteKeepsDestinationContentKeyDistinct() {
        setShell()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.DOCUMENTS))
            .performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.DOCUMENTS)).assertIsDisplayed()

        composeRule.runOnUiThread {
            state = state.openWorkspace()
        }
        composeRule
            .onNodeWithTag(contentTag(StudioDestination.DOCUMENTS, WORKSPACE_SUFFIX))
            .assertIsDisplayed()

        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.DOCUMENTS)).assertIsDisplayed()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.PROJECTS))
            .performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.PROJECTS)).assertIsDisplayed()
    }

    @Test
    fun workspaceHidesPrimaryNavigationAndTopBarBackReturnsToLibrary() {
        setShell()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.DOCUMENTS))
            .performClick()
        composeRule.onNodeWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertIsDisplayed()

        composeRule.runOnUiThread {
            state = state.openWorkspace()
        }
        composeRule.onAllNodesWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertCountEquals(0)
        composeRule.onAllNodesWithTag(StudioNavigationTestTags.RAIL).assertCountEquals(0)
        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_STATUS).assertIsDisplayed()

        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).performClick()

        composeRule.onNodeWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(contentTag(StudioDestination.DOCUMENTS)).assertIsDisplayed()
    }

    @Test
    fun extractionRouteHidesPrimaryNavigationAndTopBarBackReturnsToLibrary() {
        setShell()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.DOCUMENTS))
            .performClick()
        composeRule.onNodeWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertIsDisplayed()

        composeRule.runOnUiThread {
            state = state.openExtraction()
        }
        composeRule
            .onNodeWithTag(contentTag(StudioDestination.DOCUMENTS, EXTRACTION_SUFFIX))
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertCountEquals(0)
        composeRule.onAllNodesWithTag(StudioNavigationTestTags.RAIL).assertCountEquals(0)
        composeRule.onAllNodesWithTag(StudioNavigationTestTags.WORKSPACE_STATUS).assertCountEquals(0)
        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).assertIsDisplayed()

        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).performClick()

        composeRule.onNodeWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(contentTag(StudioDestination.DOCUMENTS)).assertIsDisplayed()
        composeRule
            .onAllNodesWithTag(contentTag(StudioDestination.DOCUMENTS, EXTRACTION_SUFFIX))
            .assertCountEquals(0)
    }

    @Test
    fun reviewRouteHidesPrimaryNavigationAndTopBarBackReturnsToLibrary() {
        setShell()

        composeRule.runOnUiThread {
            state = state.openReview("doc-review-1")
        }
        composeRule
            .onNodeWithTag(contentTag(StudioDestination.DOCUMENTS, REVIEW_SUFFIX))
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertCountEquals(0)
        composeRule.onAllNodesWithTag(StudioNavigationTestTags.RAIL).assertCountEquals(0)
        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).assertIsDisplayed()

        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).performClick()

        composeRule.onNodeWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(contentTag(StudioDestination.DOCUMENTS)).assertIsDisplayed()
        composeRule
            .onAllNodesWithTag(contentTag(StudioDestination.DOCUMENTS, REVIEW_SUFFIX))
            .assertCountEquals(0)
    }

    @Test
    fun settingsSectionShowsBackArrowAndReturnsToOverview() {
        setShell()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.SETTINGS))
            .performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.SETTINGS)).assertIsDisplayed()

        composeRule.runOnUiThread {
            state = state.openAiProviderSettings()
        }
        composeRule
            .onNodeWithTag(contentTag(StudioDestination.SETTINGS, AI_SUFFIX))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).assertIsDisplayed()

        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.SETTINGS)).assertIsDisplayed()
        composeRule
            .onAllNodesWithTag(contentTag(StudioDestination.SETTINGS, AI_SUFFIX))
            .assertCountEquals(0)
    }

    @Test
    fun storageFilesSectionShowsBackArrowAndReturnsToOverview() {
        setShell()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.SETTINGS))
            .performClick()
        composeRule.runOnUiThread {
            state = state.openStorageFilesSettings()
        }
        composeRule
            .onNodeWithTag(contentTag(StudioDestination.SETTINGS, STORAGE_FILES_SUFFIX))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.SETTINGS)).assertIsDisplayed()
    }

    @Test
    fun cacheManagementSectionShowsBackArrowAndReturnsToOverview() {
        setShell()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.SETTINGS))
            .performClick()
        composeRule.runOnUiThread {
            state = state.openCacheManagementSettings()
        }
        composeRule
            .onNodeWithTag(contentTag(StudioDestination.SETTINGS, CACHE_MANAGEMENT_SUFFIX))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.SETTINGS)).assertIsDisplayed()
    }

    @Test
    fun backupRestoreSectionShowsBackArrowAndReturnsToOverview() {
        setShell()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.SETTINGS))
            .performClick()
        composeRule.runOnUiThread {
            state = state.openBackupRestoreSettings()
        }
        composeRule
            .onNodeWithTag(contentTag(StudioDestination.SETTINGS, BACKUP_RESTORE_SUFFIX))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.SETTINGS)).assertIsDisplayed()
    }

    @Test
    fun languageSectionShowsBackArrowAndReturnsToOverview() {
        setShell()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.SETTINGS))
            .performClick()
        composeRule.runOnUiThread {
            state = state.openLanguageSettings()
        }
        composeRule
            .onNodeWithTag(contentTag(StudioDestination.SETTINGS, LANGUAGE_SUFFIX))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.SETTINGS)).assertIsDisplayed()
    }

    @Test
    fun fontsSectionShowsBackArrowAndReturnsToOverview() {
        setShell()

        composeRule
            .onNodeWithTag(StudioNavigationTestTags.item(StudioDestination.SETTINGS))
            .performClick()
        composeRule.runOnUiThread {
            state = state.openFontsSettings()
        }
        composeRule
            .onNodeWithTag(contentTag(StudioDestination.SETTINGS, FONTS_SUFFIX))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.BOTTOM_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(StudioNavigationTestTags.WORKSPACE_BACK).performClick()
        composeRule.onNodeWithTag(contentTag(StudioDestination.SETTINGS)).assertIsDisplayed()
    }

    private var state by mutableStateOf(StudioNavigationState())

    private fun setShell() {
        state = StudioNavigationState()
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                StudioNavigationShell(
                    state = state,
                    onSelectDestination = { state = state.select(it) },
                    onNavigateBack = { state = state.navigateBack() },
                ) { destinationState ->
                    val destination = destinationState.current
                    val tag = when {
                        destinationState.current == StudioDestination.SETTINGS &&
                            destinationState.settingsRoute != SettingsRoute.Overview ->
                            when (destinationState.settingsRoute) {
                                SettingsRoute.Appearance ->
                                    contentTag(destination, APPEARANCE_SUFFIX)

                                SettingsRoute.Language ->
                                    contentTag(destination, LANGUAGE_SUFFIX)

                                SettingsRoute.AiProviders -> contentTag(destination, AI_SUFFIX)

                                SettingsRoute.StorageFiles ->
                                    contentTag(destination, STORAGE_FILES_SUFFIX)

                                SettingsRoute.CacheManagement ->
                                    contentTag(destination, CACHE_MANAGEMENT_SUFFIX)

                                SettingsRoute.BackupRestore ->
                                    contentTag(destination, BACKUP_RESTORE_SUFFIX)

                                SettingsRoute.Fonts -> contentTag(destination, FONTS_SUFFIX)

                                SettingsRoute.Overview -> contentTag(destination)
                            }

                        else -> when (destinationState.documentsRoute) {
                            DocumentsRoute.Library -> contentTag(destination)
                            DocumentsRoute.Workspace ->
                                contentTag(destination, WORKSPACE_SUFFIX)

                            DocumentsRoute.Extraction ->
                                contentTag(destination, EXTRACTION_SUFFIX)

                            is DocumentsRoute.Review -> contentTag(destination, REVIEW_SUFFIX)
                        }
                    }
                    Text(
                        text = destinationState.contentKey(),
                        modifier = Modifier.testTag(tag),
                    )
                }
            }
        }
    }

    private fun contentTag(destination: StudioDestination, suffix: String? = null): String =
        if (suffix == null) {
            "content-${destination.name.lowercase()}"
        } else {
            "content-${destination.name.lowercase()}-$suffix"
        }

    private companion object {
        const val WORKSPACE_SUFFIX = "workspace"
        const val EXTRACTION_SUFFIX = "extraction"
        const val REVIEW_SUFFIX = "review"
        const val APPEARANCE_SUFFIX = "appearance"
        const val LANGUAGE_SUFFIX = "language"
        const val AI_SUFFIX = "ai-providers"
        const val STORAGE_FILES_SUFFIX = "storage-files"
        const val CACHE_MANAGEMENT_SUFFIX = "cache-management"
        const val BACKUP_RESTORE_SUFFIX = "backup-restore"
        const val FONTS_SUFFIX = "fonts"
    }
}
