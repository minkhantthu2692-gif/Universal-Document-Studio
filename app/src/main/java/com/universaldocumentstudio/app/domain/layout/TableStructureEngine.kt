package com.universaldocumentstudio.app.domain.layout

/**
 * Replaceable, Compose-free table-structure engine.
 *
 * Implementations must:
 * - run off the main thread (the coordinator switches dispatchers);
 * - call [checkCancellation] between phases and rows, throwing
 *   [kotlinx.coroutines.CancellationException] when cancelled;
 * - only read the local source image and never modify or write it;
 * - return typed unsupported/failure outcomes rather than guessing cells, spans, rows or reading
 *   order, and never log document content.
 */
interface TableStructureEngine {
    val engineId: LayoutEngineId

    val engineVersion: String?

    fun detect(
        request: TableStructureEngineRequest,
        checkCancellation: () -> Unit,
    ): TableStructureOutcome
}

/**
 * Replaceable, Compose-free orchestrator for table-structure recovery.
 *
 * It validates the image file, runs the engine off the main thread and enforces output caps; it
 * never invents a region or a table when the engine cannot produce one.
 */
interface TableStructureAnalyzer {
    suspend fun detect(request: TableStructureRequest): TableStructureOutcome
}
