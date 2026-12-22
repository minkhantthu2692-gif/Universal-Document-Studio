package com.universaldocumentstudio.app.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.settings.LanguagePreference
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LanguageSettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loadedStateShowsAllOptionsAndDispatchesSelection() {
        var selected: LanguagePreference? = null
        setLanguage(
            state = LanguageSettingsUiState(
                isLoading = false,
                selectedLanguage = LanguagePreference.ENGLISH,
            ),
            actions = LanguageSettingsActions(onSelectLanguage = { selected = it }),
        )

        composeRule.onNodeWithTag(LanguageSettingsTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(option(LanguagePreference.SYSTEM)).assertIsDisplayed()
        composeRule.onNodeWithTag(option(LanguagePreference.ENGLISH)).assertIsDisplayed()
        composeRule.onNodeWithTag(option(LanguagePreference.MYANMAR))
            .performScrollTo()
            .performClick()

        assertEquals(LanguagePreference.MYANMAR, selected)
    }

    @Test
    fun loadingStateShowsLoadingLabel() {
        setLanguage(
            state = LanguageSettingsUiState(isLoading = true),
            actions = LanguageSettingsActions(),
        )

        composeRule.onNodeWithTag(LanguageSettingsTestTags.LOADING).assertIsDisplayed()
    }

    @Test
    fun loadErrorOffersRetry() {
        var retries = 0
        setLanguage(
            state = LanguageSettingsUiState(isLoading = false, loadFailed = true),
            actions = LanguageSettingsActions(onRetryLoad = { retries++ }),
        )

        composeRule.onNodeWithTag(LanguageSettingsTestTags.LOAD_ERROR).assertExists()
        composeRule.onNodeWithTag(LanguageSettingsTestTags.RETRY).performClick()

        assertEquals(1, retries)
    }

    @Test
    fun savingStateShowsProgressAndDisablesOptions() {
        var selected: LanguagePreference? = null
        setLanguage(
            state = LanguageSettingsUiState(
                isLoading = false,
                selectedLanguage = LanguagePreference.SYSTEM,
                isSaving = true,
            ),
            actions = LanguageSettingsActions(onSelectLanguage = { selected = it }),
        )

        composeRule.onNodeWithTag(LanguageSettingsTestTags.SAVING).assertExists()
        composeRule.onNodeWithTag(option(LanguagePreference.MYANMAR))
            .assertIsNotEnabled()
            .performClick()

        assertNull(selected)
    }

    @Test
    fun saveFailureShowsErrorMessage() {
        setLanguage(
            state = LanguageSettingsUiState(
                isLoading = false,
                selectedLanguage = LanguagePreference.SYSTEM,
                saveFailed = true,
            ),
            actions = LanguageSettingsActions(),
        )

        composeRule.onNodeWithTag(LanguageSettingsTestTags.SAVE_ERROR).assertExists()
    }

    private fun option(language: LanguagePreference): String =
        LanguageSettingsTestTags.option(language)

    private fun setLanguage(
        state: LanguageSettingsUiState,
        actions: LanguageSettingsActions,
    ) {
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    LanguageSettingsScreen(
                        state = state,
                        actions = actions,
                    )
                }
            }
        }
    }
}
