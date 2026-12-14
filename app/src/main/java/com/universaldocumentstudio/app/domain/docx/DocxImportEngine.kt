package com.universaldocumentstudio.app.domain.docx

/**
 * Replaceable, Compose-free engine for native DOCX text, style and table extraction.
 *
 * Implementations must bound archive/XML work, preserve unmodeled package parts, avoid logging
 * document content, and propagate coroutine cancellation.
 */
interface DocxImportEngine {
    suspend fun extract(request: DocxImportRequest): DocxImportOutcome
}
