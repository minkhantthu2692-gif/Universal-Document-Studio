package com.universaldocumentstudio.app.domain.pdf

/**
 * Immutable result of a successful text extraction.
 *
 * [pageCount] is the document's real page count from the renderer. [pages] may be shorter than
 * [pageCount] only when [truncated] is true because the request's page cap was reached. [truncated]
 * is also true if any page reached its line cap; that page records this in
 * [PdfPageText.truncated]. Pages with no text are retained with empty [PdfPageText.runs] so the
 * caller can tell "no text on this page" apart from "text unsupported".
 */
data class PdfTextDocument(
    val pageCount: Int,
    val pages: List<PdfPageText>,
    val truncated: Boolean = false,
) {
    init {
        require(pageCount >= 1) { "pageCount must be at least 1 for a successful extraction" }
        require(pages.size <= pageCount) { "pages must not exceed pageCount" }
        require(pages.map { it.pageIndex }.distinct().size == pages.size) {
            "pages must not contain duplicate page indices"
        }
        require(pages.all { it.pageIndex in 0 until pageCount }) {
            "every page index must be within the document"
        }
        if (!truncated) {
            require(pages.size == pageCount) {
                "an untruncated document must contain every page"
            }
            require(pages.none { it.truncated }) {
                "an untruncated document must not contain a truncated page"
            }
        }
    }

    val pagesWithText: Int get() = pages.count { it.hasText }

    val pagesWithoutText: Int get() = pages.count { !it.hasText }

    val totalRuns: Int get() = pages.sumOf { it.runs.size }

    val runsWithBounds: Int get() = pages.sumOf { it.runsWithBounds }
}
