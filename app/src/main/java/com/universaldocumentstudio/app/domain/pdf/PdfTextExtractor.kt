package com.universaldocumentstudio.app.domain.pdf

/**
 * Replaceable PDF text/geometry extraction engine.
 *
 * Implementations must:
 * - run off the main thread and cooperate with coroutine cancellation;
 * - open at most one page at a time and close pages/renderers defensively;
 * - return [PdfTextExtractionResult.Unsupported] for a render-only API tier instead of empty text;
 * - never invent text or bounds, and never log document content or passwords.
 *
 * The contract has no Android or renderer types so a different engine can be substituted later.
 */
interface PdfTextExtractor {
    suspend fun extract(request: PdfTextExtractionRequest): PdfTextExtractionResult
}
