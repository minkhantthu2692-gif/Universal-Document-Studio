package com.universaldocumentstudio.app.ui.intake

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FileIntakeScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tappingDocumentCardOpensDetailsSheet() {
        setScreen(FileIntakeUiState(registrations = listOf(sampleSource)))

        composeRule.onNodeWithTag(FileIntakeTestTags.source(sampleSource.id)).performClick()

        composeRule.onNodeWithTag(FileIntakeTestTags.DETAILS_SHEET).assertIsDisplayed()
        composeRule.onNodeWithTag(FileIntakeTestTags.DETAILS_NOTE).assertIsDisplayed()
    }

    @Test
    fun detailsSheetClosesWhenSelectedSourceLeavesLibrary() {
        var state by mutableStateOf(FileIntakeUiState(registrations = listOf(sampleSource)))
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                FileIntakeScreen(
                    state = state,
                    onChooseFile = {},
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithTag(FileIntakeTestTags.source(sampleSource.id)).performClick()
        composeRule.onNodeWithTag(FileIntakeTestTags.DETAILS_SHEET).assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(registrations = emptyList())
        }

        composeRule.onAllNodesWithTag(FileIntakeTestTags.DETAILS_SHEET).assertCountEquals(0)
    }

    @Test
    fun refreshAndChooseControlsAreDisabledWhileRefreshing() {
        setScreen(FileIntakeUiState(isRefreshing = true))

        composeRule.onNodeWithTag(FileIntakeTestTags.REFRESH).assertIsNotEnabled()
        composeRule.onNodeWithTag(FileIntakeTestTags.CHOOSE_FILE).assertIsNotEnabled()
        composeRule.onNodeWithTag(FileIntakeTestTags.LIBRARY_PROGRESS).assertIsDisplayed()
    }

    @Test
    fun clearSearchActionClearsTheQuery() {
        var query: String? = null
        setScreen(
            state = FileIntakeUiState(
                registrations = listOf(sampleSource),
                query = "report",
            ),
            onQueryChange = { query = it },
        )

        composeRule.onNodeWithTag(FileIntakeTestTags.SEARCH_CLEAR).performClick()

        assertEquals("", query)
    }

    @Test
    fun filterChipAndSortOptionReportTheirSelections() {
        var formatFilter: DocumentFormatFilter? = null
        var sort: DocumentSort? = null
        setScreen(
            state = FileIntakeUiState(registrations = listOf(sampleSource)),
            onSortChange = { sort = it },
            onFormatFilterChange = { formatFilter = it },
        )

        composeRule.onNodeWithTag(FileIntakeTestTags.filter(DocumentFormatFilter.IMAGE)).performClick()
        composeRule.onNodeWithTag(FileIntakeTestTags.SORT).performClick()
        composeRule.onNodeWithTag(FileIntakeTestTags.sortOption(DocumentSort.NAME)).performClick()

        assertEquals(DocumentFormatFilter.IMAGE, formatFilter)
        assertEquals(DocumentSort.NAME, sort)
    }

    @Test
    fun filteredEmptyStateShowsClearFiltersAction() {
        var cleared = false
        setScreen(
            state = FileIntakeUiState(
                registrations = listOf(sampleSource),
                query = "invoice",
                formatFilter = DocumentFormatFilter.PDF,
            ),
            onClearFilters = { cleared = true },
        )

        composeRule.onNodeWithTag(FileIntakeTestTags.FILTER_EMPTY).assertIsDisplayed()
        composeRule.onNodeWithTag(FileIntakeTestTags.CLEAR_FILTERS).performClick()

        assertTrue(cleared)
    }

    @Test
    fun extractActionOpensExtractionWhenLibraryHasSources() {
        var opened = false
        setScreen(
            state = FileIntakeUiState(registrations = listOf(sampleSource)),
            onOpenExtraction = { opened = true },
        )

        composeRule.onNodeWithTag(FileIntakeTestTags.EXTRACT).assertIsDisplayed().performClick()

        assertTrue(opened)
    }

    @Test
    fun extractActionIsHiddenForEmptyLibrary() {
        setScreen(FileIntakeUiState())

        composeRule.onAllNodesWithTag(FileIntakeTestTags.EXTRACT).assertCountEquals(0)
    }

    private fun setScreen(
        state: FileIntakeUiState,
        onQueryChange: (String) -> Unit = {},
        onSortChange: (DocumentSort) -> Unit = {},
        onFormatFilterChange: (DocumentFormatFilter) -> Unit = {},
        onClearFilters: () -> Unit = {},
        onOpenExtraction: () -> Unit = {},
    ) {
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                FileIntakeScreen(
                    state = state,
                    onChooseFile = {},
                    onRefresh = {},
                    onQueryChange = onQueryChange,
                    onSortChange = onSortChange,
                    onFormatFilterChange = onFormatFilterChange,
                    onClearFilters = onClearFilters,
                    onOpenExtraction = onOpenExtraction,
                )
            }
        }
    }
}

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
