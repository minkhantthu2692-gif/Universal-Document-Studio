package com.universaldocumentstudio.app.domain.pdf

import java.io.File

/**
 * One bounded request to extract text from a PDF.
 *
 * [sourceFile] is a local, app-private copy from the intake store; it is never modified. [password]
 * is optional and supplied only by an explicit user action, never persisted here. [maxPages] and
 * [maxLinesPerPage] bound native work and result size so a hostile or enormous document cannot
 * exhaust memory; when the page cap is hit the result reports `truncated`.
 */
data class PdfTextExtractionRequest(
    val sourceFile: File,
    val password: String? = null,
    val maxPages: Int = DEFAULT_MAX_PAGES,
    val maxLinesPerPage: Int = DEFAULT_MAX_LINES_PER_PAGE,
) {
    init {
        require(maxPages in 1..MAX_PAGES) { "maxPages must be between 1 and $MAX_PAGES" }
        require(maxLinesPerPage in 1..MAX_LINES_PER_PAGE) {
            "maxLinesPerPage must be between 1 and $MAX_LINES_PER_PAGE"
        }
        require(password == null || password.isNotEmpty()) { "password must not be empty when supplied" }
    }

    companion object {
        const val DEFAULT_MAX_PAGES: Int = 2_000
        const val MAX_PAGES: Int = 20_000
        const val DEFAULT_MAX_LINES_PER_PAGE: Int = 2_000
        const val MAX_LINES_PER_PAGE: Int = 20_000
    }
}
