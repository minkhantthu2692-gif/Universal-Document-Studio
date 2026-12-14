package com.universaldocumentstudio.app.domain.pdf

/**
 * Extracted text and geometry for one fixed-layout page.
 *
 * [pageIndex] is zero-based and matches every run's [PdfSourceMapping.pageIndex]. [rotationDegrees] is
 * a multiple of 90 in 0..359; the platform reports post-rotation dimensions and no raw angle, so the
 * extractor reports zero and preserves the displayed geometry. [runs] is empty for a page with no
 * text (for example a scanned image), which is distinct from an unsupported tier. [truncated] is
 * true when the request's per-page line cap omitted later non-blank lines.
 */
data class PdfPageText(
    val pageIndex: Int,
    val size: PdfPageSize,
    val rotationDegrees: Int,
    val runs: List<PdfTextRun>,
    val truncated: Boolean = false,
) {
    init {
        require(pageIndex >= 0) { "pageIndex must not be negative" }
        require(rotationDegrees in 0..359 && rotationDegrees % 90 == 0) {
            "rotationDegrees must be a multiple of 90 in 0..359"
        }
        require(runs.all { it.mapping.pageIndex == pageIndex }) {
            "every run must map to this page index"
        }
    }

    /** Reconstructed page text joined with a single newline between runs. */
    val text: String get() = runs.joinToString(separator = "\n") { it.text }

    val hasText: Boolean get() = runs.any { it.text.isNotBlank() }

    val runsWithBounds: Int get() = runs.count { it.bounds != null }
}
