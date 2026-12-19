package com.universaldocumentstudio.app.ui.projects

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.project.Project
import com.universaldocumentstudio.app.domain.project.ProjectNames
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun createDialogValidatesBeforeEnablingConfirm() {
        var state by mutableStateOf(
            ProjectsUiState(isLoading = false, dialog = ProjectDialog.Create),
        )
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                ProjectsScreen(
                    state = state,
                    actions = ProjectsActions(
                        onNameChange = { value ->
                            state = state.copy(
                                nameInput = value,
                                nameError = null,
                                nameTouched = true,
                                actionFailed = false,
                            )
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag(ProjectsTestTags.CONFIRM).assertIsNotEnabled()
        composeRule.onAllNodesWithTag(ProjectsTestTags.ERROR).assertCountEquals(0)

        composeRule.onNodeWithTag(ProjectsTestTags.NAME_FIELD).performTextInput("   ")
        composeRule.onNodeWithTag(ProjectsTestTags.CONFIRM).assertIsNotEnabled()
        composeRule.onNodeWithTag(ProjectsTestTags.ERROR).assertIsDisplayed()

        composeRule.onNodeWithTag(ProjectsTestTags.NAME_FIELD)
            .performTextReplacement("a".repeat(ProjectNames.MAX_LENGTH + 1))
        composeRule.onNodeWithTag(ProjectsTestTags.CONFIRM).assertIsNotEnabled()
        composeRule.onNodeWithTag(ProjectsTestTags.ERROR).assertIsDisplayed()

        composeRule.onNodeWithTag(ProjectsTestTags.NAME_FIELD)
            .performTextReplacement("Quarterly report")
        composeRule.onAllNodesWithTag(ProjectsTestTags.ERROR).assertCountEquals(0)
        composeRule.onNodeWithTag(ProjectsTestTags.CONFIRM).assertIsEnabled()
    }

    @Test
    fun savingNameDialogShowsProgressAndBlocksDismissal() {
        setScreen(
            ProjectsUiState(
                isLoading = false,
                dialog = ProjectDialog.Create,
                nameInput = "Report",
                nameTouched = true,
                isSaving = true,
            ),
        )

        composeRule.onNodeWithTag(ProjectsTestTags.DIALOG).assertIsDisplayed()
        composeRule.onNodeWithTag(ProjectsTestTags.PROGRESS).assertIsDisplayed()
        composeRule.onNodeWithTag(ProjectsTestTags.NAME_FIELD).assertIsNotEnabled()
        composeRule.onNodeWithTag(ProjectsTestTags.CONFIRM).assertIsNotEnabled()
        composeRule.onNodeWithTag(ProjectsTestTags.CANCEL).assertIsNotEnabled()
    }

    @Test
    fun savingDeleteDialogShowsProgressAndBlocksDismissal() {
        setScreen(
            ProjectsUiState(
                isLoading = false,
                projects = listOf(sampleProject),
                dialog = ProjectDialog.Delete(sampleProject),
                isSaving = true,
            ),
        )

        composeRule.onNodeWithTag(ProjectsTestTags.DIALOG).assertIsDisplayed()
        composeRule.onNodeWithTag(ProjectsTestTags.PROGRESS).assertIsDisplayed()
        composeRule.onNodeWithTag(ProjectsTestTags.CONFIRM).assertIsNotEnabled()
        composeRule.onNodeWithTag(ProjectsTestTags.CANCEL).assertIsNotEnabled()
    }

    @Test
    fun deleteFailureKeepsDialogOpenForRetryWithError() {
        setScreen(
            ProjectsUiState(
                isLoading = false,
                projects = listOf(sampleProject),
                dialog = ProjectDialog.Delete(sampleProject),
                actionFailed = true,
            ),
        )

        composeRule.onNodeWithTag(ProjectsTestTags.DIALOG).assertIsDisplayed()
        composeRule.onNodeWithTag(ProjectsTestTags.ERROR).assertIsDisplayed()
        composeRule.onNodeWithTag(ProjectsTestTags.CONFIRM).assertIsEnabled()
        composeRule.onNodeWithTag(ProjectsTestTags.CANCEL).assertIsEnabled()
    }

    private fun setScreen(state: ProjectsUiState) {
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                ProjectsScreen(
                    state = state,
                    actions = ProjectsActions(),
                )
            }
        }
    }
}

private val sampleProject = Project(
    id = "sample-1",
    name = "Quarterly report",
    createdAtEpochMillis = 1_700_000_000_000,
    updatedAtEpochMillis = 1_700_100_000_000,
)
