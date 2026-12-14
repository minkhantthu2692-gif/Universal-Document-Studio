package com.universaldocumentstudio.app.domain.pptx

/**
 * Replaceable, Compose-free engine for native PPTX slide, text and basic-shape extraction.
 *
 * Implementations must bound archive/XML work, preserve unmodeled package parts, avoid logging
 * document content, and propagate coroutine cancellation.
 */
interface PptxImportEngine {
    suspend fun extract(request: PptxImportRequest): PptxImportOutcome
}
