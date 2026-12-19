package com.universaldocumentstudio.app.ui.review

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.review.DocumentIrReviewer
import com.universaldocumentstudio.app.domain.review.ReviewField
import com.universaldocumentstudio.app.domain.review.ReviewItem
import com.universaldocumentstudio.app.domain.review.ReviewSession
import com.universaldocumentstudio.app.domain.review.ReviewSourcePreview
import com.universaldocumentstudio.app.domain.review.ReviewStatus
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun reviewShowsSummaryOrderingNoteAndFieldCorrections() {
        var corrected: Triple<String, String, String>? = null
        setScreen(
            ReviewUiState(session = session(), isLoading = false),
            ReviewActions(onCorrect = { item, field, value -> corrected = Triple(item, field, value) }),
        )

        composeRule.onNodeWithTag(ReviewTestTags.SUMMARY).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.review_uncalibrated_note))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(ReviewTestTags.ORDER_NOTE).assertIsDisplayed()
        composeRule.onNodeWithTag(ReviewTestTags.item("e1")).assertIsDisplayed()

        composeRule.onNodeWithTag(ReviewTestTags.field("e1", "text"))
            .performTextReplacement("corrected")
        composeRule.onNodeWithTag(ReviewTestTags.save("e1")).performClick()

        assertEquals(Triple("e1", "text", "corrected"), corrected)
    }

    @Test
    fun previewSectionShowsHonestUnavailableAndProcessedStates() {
        val base = session()
        var state by mutableStateOf(
            ReviewUiState(session = base, isLoading = false, sourcePreview = null),
        )
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                ReviewScreen(state = state, actions = ReviewActions())
            }
        }

        composeRule.onNodeWithTag(ReviewTestTags.PREVIEW_SECTION).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.review_preview_unavailable))
            .assertIsDisplayed()

        state = state.copy(
            sourcePreview = ReviewSourcePreview(
                sourceFile = null,
                sourceType = SourceType.PDF,
                pageSizes = listOf(PageSize(612.0, 792.0)),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.review_preview_source_missing))
            .assertIsDisplayed()

        composeRule.onNodeWithTag(ReviewTestTags.PREVIEW_PROCESSED).performClick()
        composeRule.onNodeWithText(context.getString(R.string.review_preview_processed_note))
            .assertIsDisplayed()
    }

    private fun setScreen(state: ReviewUiState, actions: ReviewActions) {
        composeRule.setContent {
            UniversalDocumentStudioTheme(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
            ) {
                ReviewScreen(state = state, actions = actions)
            }
        }
    }

    private fun session(): ReviewSession = ReviewSession(
        sessionId = "doc-1",
        documentId = "doc-1",
        documentTitle = "Report",
        createdAtEpochMillis = 1L,
        items = listOf(
            ReviewItem(
                id = "e1",
                containerId = "section-1",
                pageIndex = 0,
                elementType = ElementType.PARAGRAPH,
                label = "paragraph: hello",
                provenance = ProvenanceState.RECOGNIZED,
                elementConfidence = Confidence.Reported(0.3, ConfidenceScale.PROBABILITY_0_1),
                fields = listOf(
                    ReviewField(
                        fieldId = DocumentIrReviewer.FIELD_TEXT,
                        originalValue = "hello",
                        provenance = ProvenanceState.RECOGNIZED,
                        confidence = Confidence.Reported(0.3, ConfidenceScale.PROBABILITY_0_1),
                        isCritical = true,
                    ),
                ),
                status = ReviewStatus.UNREVIEWED,
            ),
        ),
    )
}
