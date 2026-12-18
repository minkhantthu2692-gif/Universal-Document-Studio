package com.universaldocumentstudio.app.ui.dashboard

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.project.Project
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DashboardScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun quickImportAndRecentDocumentRowsInvokeCallbacks() {
        var importClicked = false
        var documentsOpened = false
        setScreen(
            state = loadedState().copy(recentDocuments = listOf(sampleSource)),
            actions = DashboardActions(
                onImportDocument = { importClicked = true },
                onOpenDocuments = { documentsOpened = true },
            ),
        )

        composeRule.onNodeWithTag(DashboardTestTags.IMPORT).performClick()
        assertTrue(importClicked)

        composeRule.onNodeWithTag(DashboardTestTags.document(sampleSource.id)).performClick()
        assertTrue(documentsOpened)
    }

    @Test
    fun projectsActionOpensProjectsAndRowsAreDisplayed() {
        var projectsOpened = false
        setScreen(
            state = loadedState().copy(recentProjects = listOf(sampleProject)),
            actions = DashboardActions(onOpenProjects = { projectsOpened = true }),
        )

        composeRule.onNodeWithTag(DashboardTestTags.project(sampleProject.id)).assertIsDisplayed()
        composeRule.onNodeWithTag(DashboardTestTags.PROJECTS_VIEW_ALL).performClick()
        assertTrue(projectsOpened)
    }

    @Test
    fun errorStatesExposeRetryWithoutShowingFakeContent() {
        var documentsRetried = false
        var projectsRetried = false
        setScreen(
            state = DashboardUiState(
                isLoadingDocuments = false,
                documentsLoadFailed = true,
                isLoadingProjects = false,
                projectsLoadFailed = true,
            ),
            actions = DashboardActions(
                onRetryDocuments = { documentsRetried = true },
                onRetryProjects = { projectsRetried = true },
            ),
        )

        composeRule.onNodeWithTag(DashboardTestTags.DOCUMENTS_RETRY).assertIsDisplayed()
        composeRule.onNodeWithTag(DashboardTestTags.PROJECTS_RETRY).assertIsDisplayed()
        composeRule.onNodeWithTag(DashboardTestTags.DOCUMENTS_RETRY).performClick()
        composeRule.onNodeWithTag(DashboardTestTags.PROJECTS_RETRY).performClick()
        assertTrue(documentsRetried)
        assertTrue(projectsRetried)
    }

    @Test
    fun loadingStateIsHonest() {
        setScreen(
            state = DashboardUiState(),
            actions = DashboardActions(),
        )
        composeRule.onNodeWithTag(DashboardTestTags.DOCUMENTS_LOADING).assertIsDisplayed()
        composeRule.onNodeWithTag(DashboardTestTags.PROJECTS_LOADING).assertIsDisplayed()
    }

    @Test
    fun emptyStatesAreHonest() {
        setScreen(
            state = loadedState(),
            actions = DashboardActions(),
        )
        composeRule.onNodeWithTag(DashboardTestTags.DOCUMENTS_EMPTY).assertIsDisplayed()
        composeRule.onNodeWithTag(DashboardTestTags.PROJECTS_EMPTY).assertIsDisplayed()
    }

    private fun setScreen(
        state: DashboardUiState,
        actions: DashboardActions,
    ) {
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                DashboardScreen(state = state, actions = actions)
            }
        }
    }

    private fun loadedState(): DashboardUiState = DashboardUiState(
        isLoadingDocuments = false,
        isLoadingProjects = false,
    )

    private val sampleSource = SourceRegistration(
        id = "sample",
        displayName = "Quarterly report.pdf",
        mimeType = "application/pdf",
        declaredMimeType = "application/pdf",
        declaredMimeMatched = true,
        format = SourceFormat.PDF,
        sizeBytes = 1_234_567,
        sha256 = "6b86b273ff34fce19d6b804eff5a3f5747ada4eaa22f1d49c01e52ddb7875b4b",
        importedAtEpochMillis = 1_700_000_000_000,
        storageRelativePath = "sample/original.pdf",
    )

    private val sampleProject = Project(
        id = "sample-project",
        name = "Quarterly report",
        createdAtEpochMillis = 1_700_000_000_000,
        updatedAtEpochMillis = 1_700_100_000_000,
    )
}
