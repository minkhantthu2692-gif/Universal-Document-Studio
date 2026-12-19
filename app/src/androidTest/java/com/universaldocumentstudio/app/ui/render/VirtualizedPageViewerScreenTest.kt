package com.universaldocumentstudio.app.ui.render

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VirtualizedPageViewerScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun missingSourceShowsHonestStateWithoutInventedPages() {
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                VirtualizedPageViewer(
                    sourceFile = null,
                    sourceType = SourceType.PDF,
                    pageSizes = listOf(PageSize(width = 612.0, height = 792.0)),
                )
            }
        }

        composeRule.onNodeWithTag(PageViewerTestTags.NO_SOURCE).assertIsDisplayed()
    }

    @Test
    fun emptyPageListShowsHonestEmptyState() {
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                VirtualizedPageViewer(
                    sourceFile = null,
                    sourceType = SourceType.PDF,
                    pageSizes = emptyList(),
                )
            }
        }

        composeRule.onNodeWithTag(PageViewerTestTags.EMPTY).assertIsDisplayed()
    }
}
