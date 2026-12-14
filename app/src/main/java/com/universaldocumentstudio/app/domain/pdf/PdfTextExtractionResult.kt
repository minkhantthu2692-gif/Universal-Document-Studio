package com.universaldocumentstudio.app.domain.pdf

/**
 * Why text extraction could not run even though the document may be valid.
 *
 * This is deliberately separate from [PdfFailureReason]: an unsupported result means the platform
 * tier cannot expose text (API 26-29 render-only, or a text API disabled by a device feature flag),
 * not that the file is broken. Callers may still offer a render-only preview or route to OCR.
 */
enum class PdfUnsupportedReason {
    /** This device/API tier has no usable text/geometry API. */
    TEXT_API_UNAVAILABLE,
}

/**
 * Why extraction failed. These reasons are stable and never carry document text.
 */
enum class PdfFailureReason {
    /** The document is encrypted and no password was supplied. */
    PASSWORD_REQUIRED,

    /** A password was supplied but the platform rejected it. */
    PASSWORD_INVALID,

    /** The bytes are not a readable PDF, or the document is truncated/malformed. */
    CORRUPT_OR_INVALID,

    /** Reading the local source failed (missing, unreadable or a filesystem error). */
    IO_ERROR,

    /** The input is zero bytes or the renderer reports no pages. */
    EMPTY_DOCUMENT,

    /** An unexpected platform failure; [PdfTextExtractionResult.Failure.detail] is a class name only. */
    UNKNOWN,
}

/**
 * Typed outcome of a [PdfTextExtractor] call.
 *
 * The three cases are intentionally exhaustive so no caller can treat an unsupported tier or a
 * failure as "the document has no text". A page with no text is a [Success] whose page has no runs.
 */
sealed interface PdfTextExtractionResult {
    data class Success(val document: PdfTextDocument) : PdfTextExtractionResult

    data class Unsupported(
        val reason: PdfUnsupportedReason,
        val pageCount: Int? = null,
    ) : PdfTextExtractionResult {
        init {
            require(pageCount == null || pageCount >= 0) { "pageCount must not be negative" }
        }
    }

    data class Failure(
        val reason: PdfFailureReason,
        val detail: String? = null,
    ) : PdfTextExtractionResult {
        init {
            require(detail == null || detail.length <= MAX_DETAIL_LENGTH) {
                "detail must be at most $MAX_DETAIL_LENGTH characters"
            }
        }
    }

    companion object {
        /** Guards against accidentally surfacing a large exception message or document content. */
        const val MAX_DETAIL_LENGTH: Int = 200
    }
}
