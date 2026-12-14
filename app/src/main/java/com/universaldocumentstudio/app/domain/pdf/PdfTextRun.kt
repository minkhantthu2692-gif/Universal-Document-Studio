package com.universaldocumentstudio.app.domain.pdf

/**
 * How a text run's content and geometry were obtained.
 *
 * `PLATFORM_SELECTION` means both text and bounds are backed by a platform text selection over the
 * page text stream. `PLATFORM_TEXT_CONTENTS` means only the text stream was available and the run
 * has no reliable geometry (bounds are null); this is the honest fallback when a per-line selection
 * fails and must never be treated as a detected position.
 */
enum class PdfExtractionMethod {
    PLATFORM_TEXT_CONTENTS,
    PLATFORM_SELECTION,
}

/**
 * Traceability for one extracted run back to the source PDF.
 *
 * [pageIndex] is zero-based. [pagePart] names the source part in a stable, path-safe form so a future
 * IR mapping can preserve provenance. [method] records how the text/geometry were derived.
 */
data class PdfSourceMapping(
    val pageIndex: Int,
    val pagePart: String,
    val method: PdfExtractionMethod,
) {
    init {
        require(pageIndex >= 0) { "pageIndex must not be negative" }
        require(pagePart.isNotBlank()) { "pagePart must not be blank" }
    }
}

/**
 * One extracted line of text.
 *
 * [text] is the raw text from the page text stream, including internal spacing but excluding the
 * line-break characters. [bounds] is the union of the platform selection rectangles in points, or
 * null when geometry could not be obtained. Bounds are never invented.
 */
data class PdfTextRun(
    val text: String,
    val bounds: PdfRect?,
    val mapping: PdfSourceMapping,
) {
    init {
        require(text.isNotEmpty()) { "text must not be empty" }
    }
}
