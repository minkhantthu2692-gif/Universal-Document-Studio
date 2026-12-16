package com.universaldocumentstudio.app.ui.review

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.review.ReviewField
import com.universaldocumentstudio.app.domain.review.ReviewItem
import com.universaldocumentstudio.app.domain.review.ReviewSession
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "review needs review", showBackground = true, widthDp = 412, heightDp = 1400)
@Composable
fun ReviewNeedsReviewPreview() {
    Frame(ReviewUiState(session = sampleSession(), isLoading = false))
}

@PreviewTest
@Preview(name = "review decisions", showBackground = true, widthDp = 412, heightDp = 1600)
@Composable
fun ReviewDecisionsPreview() {
    val session = sampleSession()
        .confirm("item-heading", timestampEpochMillis = 10L)
        .correctText(
            "item-body",
            "text",
            "Total revenue increased by 12% in Q3 (corrected).",
            timestampEpochMillis = 20L,
        )
        .markIntentionallyMissing("item-equation", timestampEpochMillis = 30L)
    Frame(
        ReviewUiState(
            session = session,
            isLoading = false,
            saveStatus = ReviewSaveStatus.SAVED,
        ),
    )
}

@PreviewTest
@Preview(name = "review load error", showBackground = true, widthDp = 412, heightDp = 600)
@Composable
fun ReviewLoadErrorPreview() {
    Frame(ReviewUiState(isLoading = false, loadFailed = true))
}

@Composable
private fun Frame(state: ReviewUiState) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        ReviewScreen(state = state, actions = ReviewActions())
    }
}

private fun sampleSession(): ReviewSession = ReviewSession(
    sessionId = "review-demo",
    documentId = "doc-quarterly-report",
    documentTitle = "Quarterly report",
    createdAtEpochMillis = 1_000L,
    items = listOf(
        ReviewItem(
            id = "item-heading",
            containerId = "section-1",
            pageIndex = 0,
            elementType = ElementType.HEADING,
            label = "heading: Quarterly results",
            provenance = ProvenanceState.RECOGNIZED,
            elementConfidence = reported(0.92),
            fields = listOf(field("text", "Quarterly results", 0.92)),
            order = 0,
        ),
        ReviewItem(
            id = "item-body",
            containerId = "section-1",
            pageIndex = 0,
            elementType = ElementType.PARAGRAPH,
            label = "paragraph: Total revenue increased by 12% in Q3.",
            provenance = ProvenanceState.RECOGNIZED,
            elementConfidence = reported(0.45),
            fields = listOf(
                field(
                    fieldId = "text",
                    value = "Total revenue increased by 12% in Q3.",
                    confidence = 0.45,
                    critical = true,
                ),
            ),
            isCritical = true,
            order = 1,
        ),
        ReviewItem(
            id = "item-table",
            containerId = "section-1",
            pageIndex = 1,
            elementType = ElementType.TABLE,
            label = "table",
            provenance = ProvenanceState.RECONSTRUCTED,
            elementConfidence = Confidence.Unknown,
            fields = listOf(
                field("cell-0-0", "Region", 0.6, critical = true),
                field("cell-0-1", "Revenue", 0.6, critical = true),
                field("cell-1-0", "North", 0.55),
                field("cell-1-1", "1,240", 0.55),
            ),
            isCritical = true,
            order = 2,
        ),
        ReviewItem(
            id = "item-equation",
            containerId = "section-1",
            pageIndex = 1,
            elementType = ElementType.EQUATION,
            label = "equation",
            provenance = ProvenanceState.UNCERTAIN,
            elementConfidence = Confidence.Unknown,
            fields = listOf(
                field(
                    fieldId = "latex",
                    value = "\\frac{a}{b}",
                    confidence = 0.0,
                    critical = true,
                    provenance = ProvenanceState.UNCERTAIN,
                ),
            ),
            isCritical = true,
            order = 3,
        ),
    ),
)

private fun field(
    fieldId: String,
    value: String,
    confidence: Double,
    critical: Boolean = false,
    provenance: ProvenanceState = ProvenanceState.RECOGNIZED,
): ReviewField = ReviewField(
    fieldId = fieldId,
    originalValue = value,
    provenance = provenance,
    confidence = reported(confidence),
    isCritical = critical,
)

private fun reported(value: Double): Confidence =
    Confidence.Reported(value, ConfidenceScale.PROBABILITY_0_1)
