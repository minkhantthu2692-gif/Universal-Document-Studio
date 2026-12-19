package com.universaldocumentstudio.app.ui.review

import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.review.ReviewFilter
import com.universaldocumentstudio.app.domain.review.ReviewSession
import com.universaldocumentstudio.app.domain.review.ReviewSourcePreview

enum class ReviewSaveStatus {
    IDLE,
    SAVING,
    SAVED,
    FAILED,
}

/**
 * Immutable state of the review surface.
 *
 * A loaded session is the only source of content; [loadFailed] reports a persistence/decoding error,
 * while a null session with no failure is the empty state. Save status is separate so a transient
 * autosave failure never hides the corrections already applied in memory.
 */
data class ReviewUiState(
    val session: ReviewSession? = null,
    val filter: ReviewFilter = ReviewFilter.ALL,
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val saveStatus: ReviewSaveStatus = ReviewSaveStatus.IDLE,
    val sourcePreview: ReviewSourcePreview? = null,
)

/** Grouped callbacks for the review surface. */
data class ReviewActions(
    val onConfirm: (String) -> Unit = {},
    val onCorrect: (String, String, String) -> Unit = { _, _, _ -> },
    val onMarkMissing: (String) -> Unit = {},
    val onReclassify: (String, ElementType) -> Unit = { _, _ -> },
    val onMoveUp: (String) -> Unit = {},
    val onMoveDown: (String) -> Unit = {},
    val onToggleExcluded: (String, Boolean) -> Unit = { _, _ -> },
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    val onFilter: (ReviewFilter) -> Unit = {},
    val onRetryLoad: () -> Unit = {},
    val onRetrySave: () -> Unit = {},
)
