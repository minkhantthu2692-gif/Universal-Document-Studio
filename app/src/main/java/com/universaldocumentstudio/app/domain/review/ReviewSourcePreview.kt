package com.universaldocumentstudio.app.domain.review

import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.SourceType
import java.io.File

/**
 * Read-only rendering inputs for the original source behind a review session.
 *
 * [sourceFile] is the immutable app-private intake copy; [pageSizes] come from the stored Document
 * IR. No processed image variant is stored by the extraction pipeline yet, so
 * [processedVariantAvailable] is false unless a future pipeline records one.
 */
data class ReviewSourcePreview(
    val sourceFile: File?,
    val sourceType: SourceType,
    val pageSizes: List<PageSize>,
    val processedVariantAvailable: Boolean = false,
)

/** Review session plus the read-only preview inputs loaded from the same stored document. */
data class ReviewSessionSeed(
    val session: ReviewSession,
    val sourcePreview: ReviewSourcePreview,
)

/**
 * Loads a review seed from the stored extraction result when no saved review session exists yet.
 *
 * Returning null means no stored result exists for the id. A corrupt or unreadable stored result
 * must throw so the UI can show an honest load failure instead of an empty review.
 */
interface ReviewSessionSource {
    suspend fun loadSeed(sessionId: String): ReviewSessionSeed?
}
