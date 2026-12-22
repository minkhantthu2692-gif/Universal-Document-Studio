package com.universaldocumentstudio.app.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.cache.CacheCategory
import com.universaldocumentstudio.app.domain.cache.CacheCategoryUsage
import com.universaldocumentstudio.app.domain.cache.CacheUsage
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CacheManagementScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loadingStateShowsProgress() {
        setScreen(
            state = CacheManagementUiState(isLoading = true),
        )
        composeRule.onNodeWithTag(CacheManagementTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(CacheManagementTestTags.LOADING).assertIsDisplayed()
    }

    @Test
    fun errorStateExposesRetry() {
        var retries = 0
        setScreen(
            state = CacheManagementUiState(usageFailed = true),
            actions = CacheManagementActions(onRefreshUsage = { retries++ }),
        )
        composeRule.onNodeWithTag(CacheManagementTestTags.USAGE_ERROR)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(CacheManagementTestTags.USAGE_RETRY)
            .performScrollTo().performClick()

        assertEquals(1, retries)
    }

    @Test
    fun categoriesShowSizesAndToggleSelection() {
        var toggles = 0
        var state by mutableStateOf(
            CacheManagementUiState(
                usage = sampleUsage(),
                selectedCategories = emptySet(),
            ),
        )
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                CacheManagementScreen(
                    state = state,
                    actions = CacheManagementActions(
                        onToggleCategory = { category, selected ->
                            toggles++
                            state = state.copy(
                                selectedCategories = if (selected) {
                                    state.selectedCategories + category
                                } else {
                                    state.selectedCategories - category
                                },
                            )
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(CacheManagementTestTags.TOTAL).assertIsDisplayed()
        composeRule.onNodeWithTag(CacheManagementTestTags.category(CacheCategory.OCR_WORKING_FILES))
            .performScrollTo().assertIsOff().performClick()
        composeRule.onNodeWithTag(CacheManagementTestTags.CLEAR_SELECTED)
            .performScrollTo().assertIsEnabled()

        assertEquals(1, toggles)
        assertEquals(
            setOf(CacheCategory.OCR_WORKING_FILES),
            state.selectedCategories,
        )
        composeRule.onNodeWithTag(CacheManagementTestTags.category(CacheCategory.OCR_WORKING_FILES))
            .assertIsOn()
    }

    @Test
    fun emptyAndDisabledCategoriesCannotBeSelected() {
        var toggles = 0
        setScreen(
            state = CacheManagementUiState(
                usage = CacheUsage(
                    listOf(
                        CacheCategoryUsage(CacheCategory.OCR_WORKING_FILES, 0L, 0),
                        CacheCategoryUsage(CacheCategory.OTHER_TEMPORARY_FILES, 0L, 0),
                    ),
                ),
            ),
            actions = CacheManagementActions(onToggleCategory = { _, _ -> toggles++ }),
        )

        composeRule.onNodeWithTag(CacheManagementTestTags.EMPTY)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(CacheManagementTestTags.category(CacheCategory.OCR_WORKING_FILES))
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(CacheManagementTestTags.CLEAR_SELECTED)
            .performScrollTo().assertIsNotEnabled()

        assertEquals(0, toggles)
    }

    @Test
    fun selectedCategoriesOpenConfirmationAndClear() {
        var confirms = 0
        var state by mutableStateOf(
            CacheManagementUiState(
                usage = sampleUsage(),
                selectedCategories = setOf(CacheCategory.OCR_WORKING_FILES),
            ),
        )
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                CacheManagementScreen(
                    state = state,
                    actions = CacheManagementActions(
                        onRequestClearSelected = {
                            state = state.copy(showClearConfirmation = true)
                        },
                        onDismissClearConfirmation = {
                            state = state.copy(showClearConfirmation = false)
                        },
                        onConfirmClearSelected = {
                            confirms++
                            state = state.copy(showClearConfirmation = false)
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(CacheManagementTestTags.CLEAR_SELECTED)
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(CacheManagementTestTags.CONFIRM_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithTag(CacheManagementTestTags.CANCEL_CLEAR).performClick()
        composeRule.onAllNodesWithTag(CacheManagementTestTags.CONFIRM_DIALOG).assertCountEquals(0)

        composeRule.onNodeWithTag(CacheManagementTestTags.CLEAR_SELECTED)
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(CacheManagementTestTags.CONFIRM_CLEAR).performClick()

        assertEquals(1, confirms)
        composeRule.onAllNodesWithTag(CacheManagementTestTags.CONFIRM_DIALOG).assertCountEquals(0)
    }

    @Test
    fun clearedNoticeAndPartialErrorAreDismissible() {
        var noticeDismissals = 0
        var errorDismissals = 0
        setScreen(
            state = CacheManagementUiState(
                usage = sampleUsage(),
                clearedNotice = CacheClearedNotice(1024L),
                message = CacheManagementMessage.CLEAR_PARTIAL,
            ),
            actions = CacheManagementActions(
                onDismissClearedNotice = { noticeDismissals++ },
                onDismissMessage = { errorDismissals++ },
            ),
        )

        composeRule.onNodeWithTag(CacheManagementTestTags.CLEARED_NOTICE).assertIsDisplayed()
        composeRule.onNodeWithTag(CacheManagementTestTags.ERROR_MESSAGE).assertIsDisplayed()
        composeRule.onNodeWithTag(CacheManagementTestTags.CLEARED_NOTICE_DISMISS).performClick()
        composeRule.onNodeWithTag(CacheManagementTestTags.ERROR_MESSAGE_DISMISS).performClick()

        assertEquals(1, noticeDismissals)
        assertEquals(1, errorDismissals)
    }

    private fun setScreen(
        state: CacheManagementUiState,
        actions: CacheManagementActions = CacheManagementActions(),
    ) {
        composeRule.setContent {
            UniversalDocumentStudioTheme {
                CacheManagementScreen(state = state, actions = actions)
            }
        }
    }

    private fun sampleUsage(): CacheUsage = CacheUsage(
        listOf(
            CacheCategoryUsage(CacheCategory.OCR_WORKING_FILES, 1024L, 2),
            CacheCategoryUsage(CacheCategory.OTHER_TEMPORARY_FILES, 2048L, 3),
        ),
    )
}
