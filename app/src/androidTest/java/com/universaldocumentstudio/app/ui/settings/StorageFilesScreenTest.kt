package com.universaldocumentstudio.app.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import com.universaldocumentstudio.app.domain.storage.StorageCategory
import com.universaldocumentstudio.app.domain.storage.StorageUsageItem
import com.universaldocumentstudio.app.domain.storage.StorageUsageSummary
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StorageFilesScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun usageSummaryShowsOnlyNonEmptyCategories() {
        setScreen(
            state = StorageFilesUiState(
                usage = StorageUsageSummary(
                    listOf(
                        StorageUsageItem(StorageCategory.SOURCES, 2048L, 2),
                        StorageUsageItem(StorageCategory.OCR_PACKS, 4096L, 1),
                        StorageUsageItem(StorageCategory.AI_DATA, 0L, 0),
                    ),
                ),
            ),
        )

        composeRule.onNodeWithTag(StorageFilesTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(StorageFilesTestTags.USAGE_TOTAL).assertIsDisplayed()
        composeRule.onNodeWithTag(StorageFilesTestTags.usageCategory(StorageCategory.SOURCES))
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(StorageFilesTestTags.usageCategory(StorageCategory.OCR_PACKS))
            .performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag(StorageFilesTestTags.usageCategory(StorageCategory.AI_DATA))
            .assertCountEquals(0)
    }

    @Test
    fun usageFailureRetryIsWired() {
        var retries = 0
        setScreen(
            state = StorageFilesUiState(usageFailed = true),
            actions = StorageFilesActions(onRefreshUsage = { retries++ }),
        )

        composeRule.onNodeWithTag(StorageFilesTestTags.USAGE_ERROR)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(StorageFilesTestTags.USAGE_RETRY)
            .performScrollTo().performClick()

        assertEquals(1, retries)
    }

    @Test
    fun loadingStatesAreShownWhileUsageAndDestinationLoad() {
        setScreen(
            state = StorageFilesUiState(
                isLoadingUsage = true,
                isLoadingDestination = true,
            ),
        )

        composeRule.onNodeWithTag(StorageFilesTestTags.USAGE_LOADING).assertIsDisplayed()
        composeRule.onNodeWithTag(StorageFilesTestTags.DESTINATION_LOADING)
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun availableDestinationSupportsChangeAndRemove() {
        var chooseClicks = 0
        var removeClicks = 0
        setScreen(
            state = StorageFilesUiState(
                exportDestination = ExportDestinationState.Available("Downloads"),
            ),
            actions = StorageFilesActions(
                onChooseExportFolder = { chooseClicks++ },
                onRemoveExportFolder = { removeClicks++ },
            ),
        )

        composeRule.onNodeWithTag(StorageFilesTestTags.EXPORT_FOLDER)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(StorageFilesTestTags.CHOOSE_EXPORT_FOLDER)
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(StorageFilesTestTags.REMOVE_EXPORT_FOLDER)
            .performScrollTo().performClick()

        assertEquals(1, chooseClicks)
        assertEquals(1, removeClicks)
    }

    @Test
    fun notSetDestinationOnlyOffersChoose() {
        var chooseClicks = 0
        setScreen(
            state = StorageFilesUiState(exportDestination = ExportDestinationState.NotSet),
            actions = StorageFilesActions(onChooseExportFolder = { chooseClicks++ }),
        )

        composeRule.onNodeWithTag(StorageFilesTestTags.CHOOSE_EXPORT_FOLDER)
            .performScrollTo().performClick()
        composeRule.onAllNodesWithTag(StorageFilesTestTags.REMOVE_EXPORT_FOLDER)
            .assertCountEquals(0)
        composeRule.onAllNodesWithTag(StorageFilesTestTags.EXPORT_FOLDER).assertCountEquals(0)

        assertEquals(1, chooseClicks)
    }

    @Test
    fun revokedDestinationAndErrorCardOfferRecoveryAndDismiss() {
        var chooseClicks = 0
        var dismissClicks = 0
        var state by mutableStateOf(
            StorageFilesUiState(
                exportDestination = ExportDestinationState.PermissionRevoked("Backups"),
                message = StorageFilesMessage.EXPORT_FOLDER_PERMISSION_DENIED,
            ),
        )
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                StorageFilesScreen(
                    state = state,
                    actions = StorageFilesActions(
                        onChooseExportFolder = { chooseClicks++ },
                        onDismissMessage = {
                            dismissClicks++
                            state = state.copy(message = null)
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(StorageFilesTestTags.EXPORT_FOLDER)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(StorageFilesTestTags.EXPORT_ERROR)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(StorageFilesTestTags.CHOOSE_EXPORT_FOLDER)
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(StorageFilesTestTags.EXPORT_ERROR_DISMISS)
            .performScrollTo().performClick()

        assertEquals(1, chooseClicks)
        assertEquals(1, dismissClicks)
        composeRule.onAllNodesWithTag(StorageFilesTestTags.EXPORT_ERROR).assertCountEquals(0)
    }

    private fun setScreen(
        state: StorageFilesUiState,
        actions: StorageFilesActions = StorageFilesActions(),
    ) {
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                StorageFilesScreen(state = state, actions = actions)
            }
        }
    }
}
