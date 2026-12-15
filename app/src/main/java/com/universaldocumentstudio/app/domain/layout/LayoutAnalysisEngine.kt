package com.universaldocumentstudio.app.domain.layout

/**
 * Replaceable, Compose-free page layout engine.
 *
 * Implementations must:
 * - run off the main thread (the coordinator switches dispatchers);
 * - call [checkCancellation] between phases and rows, throwing
 *   [kotlinx.coroutines.CancellationException] when cancelled;
 * - only read the local source image and never modify or write it;
 * - return typed [LayoutAnalysisOutcome.Unsupported]/[LayoutAnalysisOutcome.Failure] rather than
 *   inventing regions, reading order or confidence, and never log document content.
 */
interface LayoutAnalysisEngine {
    val engineId: LayoutEngineId

    val engineVersion: String?

    fun analyze(
        request: LayoutAnalysisEngineRequest,
        checkCancellation: () -> Unit,
    ): LayoutAnalysisOutcome
}

/**
 * Replaceable, Compose-free orchestrator for one-image layout analysis.
 *
 * The analyzer validates input bounds, runs the engine off the main thread and enforces output
 * caps. It never downloads anything and never presents a failed analysis as an empty page.
 */
interface LayoutAnalyzer {
    suspend fun analyze(request: LayoutAnalysisRequest): LayoutAnalysisOutcome
}
