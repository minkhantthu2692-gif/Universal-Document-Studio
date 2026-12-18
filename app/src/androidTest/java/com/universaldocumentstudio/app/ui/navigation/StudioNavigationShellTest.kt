package com.universaldocumentstudio.app.ui.navigation

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
    }

    private fun setShell() {
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                var state by remember { mutableStateOf(StudioNavigationState()) }
                StudioNavigationShell(
                    state = state,
                    onSelectDestination = { state = state.select(it) },
                ) { destination ->
                    Text(
                        text = destination.name,
                        modifier = Modifier.testTag(contentTag(destination)),
                    )
                }
            }
        }
    }

    private fun contentTag(destination: StudioDestination): String =
        "content-${destination.name.lowercase()}"
}
