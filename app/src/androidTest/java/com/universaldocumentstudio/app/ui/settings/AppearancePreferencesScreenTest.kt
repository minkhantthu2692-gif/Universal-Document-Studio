package com.universaldocumentstudio.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.settings.AppIconVariant
import com.universaldocumentstudio.app.domain.settings.MotionPreference
import com.universaldocumentstudio.app.domain.settings.ShapePreference
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearancePreferencesScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun iconShapeAndMotionSelectionsUpdateDraftAndEnableApply() {
        setScreen()

        composeRule.onNodeWithTag(
            AppearancePreferencesTestTags.iconOption(AppIconVariant.PAPER),
        ).performClick().assertIsSelected()
        composeRule.onNodeWithTag(
            AppearancePreferencesTestTags.shapeOption(ShapePreference.EXPRESSIVE),
        ).performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithTag(
            AppearancePreferencesTestTags.motionOption(MotionPreference.EXPRESSIVE),
        ).performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithTag(AppearancePreferencesTestTags.APPLY)
            .performScrollTo().assertIsEnabled()
    }

    @Test
    fun motionPreviewTogglesBetweenSampleStates() {
        setScreen()

        composeRule.onNodeWithTag(AppearancePreferencesTestTags.MOTION_PREVIEW_START)
            .performScrollTo().assertExists()
        composeRule.onNodeWithTag(AppearancePreferencesTestTags.MOTION_PREVIEW_ACTION)
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(AppearancePreferencesTestTags.MOTION_PREVIEW_MOVED)
            .assertExists()
        composeRule.onNodeWithTag(AppearancePreferencesTestTags.MOTION_PREVIEW_ACTION)
            .performScrollTo().performClick()
        composeRule.onNodeWithTag(AppearancePreferencesTestTags.MOTION_PREVIEW_START)
            .assertExists()
    }

    @Test
    fun cancelRestoresCommittedChoices() {
        setScreen(
            committed = AppearanceSelection(
                AppIconVariant.STUDIO,
                ShapePreference.BALANCED,
                MotionPreference.SYSTEM,
            ),
            draft = AppearanceSelection(
                AppIconVariant.MIDNIGHT,
                ShapePreference.ROUNDED,
                MotionPreference.EXPRESSIVE,
            ),
        )

        composeRule.onNodeWithTag(AppearancePreferencesTestTags.CANCEL)
            .performScrollTo().performClick()

        composeRule.onNodeWithTag(
            AppearancePreferencesTestTags.iconOption(AppIconVariant.STUDIO),
        ).performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag(
            AppearancePreferencesTestTags.shapeOption(ShapePreference.BALANCED),
        ).performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag(
            AppearancePreferencesTestTags.motionOption(MotionPreference.SYSTEM),
        ).performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag(AppearancePreferencesTestTags.APPLY)
            .performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun resetUsesDefaultsAsPendingDraft() {
        val selection = AppearanceSelection(
            AppIconVariant.MIDNIGHT,
            ShapePreference.ROUNDED,
            MotionPreference.EXPRESSIVE,
        )
        setScreen(committed = selection, draft = selection)

        composeRule.onNodeWithTag(AppearancePreferencesTestTags.RESET)
            .performScrollTo().performClick()

        composeRule.onNodeWithTag(
            AppearancePreferencesTestTags.iconOption(AppIconVariant.STUDIO),
        ).performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag(
            AppearancePreferencesTestTags.shapeOption(ShapePreference.BALANCED),
        ).performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag(
            AppearancePreferencesTestTags.motionOption(MotionPreference.SYSTEM),
        ).performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag(AppearancePreferencesTestTags.APPLY)
            .performScrollTo().assertIsEnabled()
    }

    @Test
    fun applyInvokesCallback() {
        var applied = 0
        setScreen(
            committed = AppearanceSelection.Default,
            draft = AppearanceSelection(AppIconVariant.PAPER, ShapePreference.EXPRESSIVE),
            onApply = { applied += 1 },
        )

        composeRule.onNodeWithTag(AppearancePreferencesTestTags.APPLY)
            .performScrollTo().performClick()

        assertEquals(1, applied)
    }

    @Test
    fun iconSwitchFailureOffersRetry() {
        var retries = 0
        setScreen(
            committed = AppearanceSelection(AppIconVariant.MIDNIGHT, ShapePreference.BALANCED),
            draft = AppearanceSelection(AppIconVariant.MIDNIGHT, ShapePreference.BALANCED),
            iconSwitchFailed = true,
            onRetryIconSwitch = { retries += 1 },
        )

        composeRule.onNodeWithTag(AppearancePreferencesTestTags.ICON_SWITCH_ERROR)
            .performScrollTo()
        composeRule.onNodeWithTag(AppearancePreferencesTestTags.ICON_SWITCH_RETRY)
            .performScrollTo().performClick()

        assertEquals(1, retries)
    }

    @Test
    fun loadFailureShowsRetry() {
        var retries = 0
        setScreen(
            loadFailed = true,
            onRetryLoad = { retries += 1 },
        )

        composeRule.onNodeWithTag(AppearancePreferencesTestTags.LOAD_ERROR).assertExists()
        composeRule.onNodeWithTag(AppearancePreferencesTestTags.RETRY).performClick()

        assertEquals(1, retries)
    }

    private fun setScreen(
        committed: AppearanceSelection = AppearanceSelection.Default,
        draft: AppearanceSelection = AppearanceSelection.Default,
        loadFailed: Boolean = false,
        iconSwitchFailed: Boolean = false,
        onApply: () -> Unit = {},
        onRetryIconSwitch: () -> Unit = {},
        onRetryLoad: () -> Unit = {},
    ) {
        composeRule.setContent {
            UniversalDocumentStudioTheme(dynamicColor = false) {
                ScreenHost(
                    initialCommitted = committed,
                    initialDraft = draft,
                    initialLoadFailed = loadFailed,
                    initialIconSwitchFailed = iconSwitchFailed,
                    onApply = onApply,
                    onRetryIconSwitch = onRetryIconSwitch,
                    onRetryLoad = onRetryLoad,
                )
            }
        }
    }
}

@Composable
private fun ScreenHost(
    initialCommitted: AppearanceSelection,
    initialDraft: AppearanceSelection,
    initialLoadFailed: Boolean,
    initialIconSwitchFailed: Boolean,
    onApply: () -> Unit,
    onRetryIconSwitch: () -> Unit,
    onRetryLoad: () -> Unit,
) {
    var state by remember {
        mutableStateOf(
            AppearancePreferencesUiState(
                isLoading = false,
                loadFailed = initialLoadFailed,
                committed = initialCommitted,
                draft = initialDraft,
                iconSwitchFailed = initialIconSwitchFailed,
            ),
        )
    }
    AppearancePreferencesScreen(
        state = state,
        actions = AppearancePreferencesActions(
            onIconSelect = { variant ->
                state = state.copy(draft = state.draft.copy(appIconVariant = variant))
            },
            onShapeSelect = { profile ->
                state = state.copy(draft = state.draft.copy(shapeProfile = profile))
            },
            onMotionSelect = { profile ->
                state = state.copy(draft = state.draft.copy(motionProfile = profile))
            },
            onReset = { state = state.copy(draft = AppearanceSelection.Default) },
            onCancel = { state = state.copy(draft = state.committed) },
            onApply = onApply,
            onRetryIconSwitch = onRetryIconSwitch,
            onRetryLoad = onRetryLoad,
        ),
    )
}
