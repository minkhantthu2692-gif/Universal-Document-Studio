package com.universaldocumentstudio.app.ui.spike.review

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.spike.review.ReviewFilter
import com.universaldocumentstudio.app.spike.review.ReviewSampleData
import com.universaldocumentstudio.app.spike.review.ReviewSession
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "initial", showBackground = true, widthDp = 412, heightDp = 1200)
@Composable
fun InitialPreview() {
    Frame(ReviewSampleData.session())
}

@PreviewTest
@Preview(name = "needs review", showBackground = true, widthDp = 412, heightDp = 1200)
@Composable
fun NeedsReviewPreview() {
    Frame(ReviewSampleData.session(), ReviewFilter.NEEDS_REVIEW)
}

@PreviewTest
@Preview(name = "after decisions", showBackground = true, widthDp = 412, heightDp = 1200)
@Composable
fun AfterDecisionsPreview() {
    Frame(partiallyReviewed(), ReviewFilter.ALL)
}

@PreviewTest
@Preview(name = "large text", showBackground = true, widthDp = 412, heightDp = 1400)
@Composable
fun LargeTextPreview() {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density = density.density, fontScale = 1.5f),
    ) {
        Frame(ReviewSampleData.session())
    }
}

@PreviewTest
@Preview(name = "history", showBackground = true, widthDp = 412, heightDp = 1400)
@Composable
fun HistoryPreview() {
    Frame(fullyReviewed(), ReviewFilter.NEEDS_REVIEW)
}

@Composable
private fun Frame(session: ReviewSession, filter: ReviewFilter = ReviewFilter.ALL) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        ConfidenceReviewSpikeScreen(
            session = session,
            onConfirm = {},
            onCorrect = { _, _, _ -> },
            onMarkMissing = {},
            initialFilter = filter,
        )
    }
}

private fun partiallyReviewed(): ReviewSession = ReviewSampleData.session()
    .confirm("item-title")
    .correctText("item-body", "text", "Total revenue increased by 12% in Q3 (reviewed).")
    .markIntentionallyMissing("item-equation")

private fun fullyReviewed(): ReviewSession = partiallyReviewed()
    .confirm("item-table-cell")
    .correctText("item-handwriting", "text", "Approved by A. Tan.")
    .confirm("item-footer")
