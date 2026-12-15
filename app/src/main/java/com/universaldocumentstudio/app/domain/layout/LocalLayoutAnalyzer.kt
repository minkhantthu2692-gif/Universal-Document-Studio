package com.universaldocumentstudio.app.domain.layout

import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs the blocking layout engine on [ioDispatcher] with a cooperative cancellation flag and
 * rethrows cancellation so callers never receive a partial page as success.
 */
internal suspend fun <T> runLayoutEngineCall(
    ioDispatcher: CoroutineDispatcher,
    block: (checkCancellation: () -> Unit) -> T,
): T {
    val cancelled = AtomicBoolean(false)
    return coroutineScope {
        // A sibling watcher flips the cooperative-cancel flag as soon as this call is cancelled,
        // so a blocking engine call can stop at its next checkpoint.
        val watcher = launch {
            try {
                awaitCancellation()
            } finally {
                cancelled.set(true)
            }
        }
        try {
            val result = withContext(ioDispatcher) {
                block { if (cancelled.get()) throw CancellationException("Layout analysis cancelled") }
            }
            currentCoroutineContext().ensureActive()
            result
        } finally {
            watcher.cancel()
        }
    }
}

internal fun validateLayoutImage(file: File, limits: LayoutAnalysisLimits): LayoutFailureReason? =
    when {
        !file.exists() -> LayoutFailureReason.IMAGE_MISSING
        !file.isFile -> LayoutFailureReason.IMAGE_NOT_A_FILE
        file.length() <= 0L -> LayoutFailureReason.IMAGE_EMPTY
        file.length() > limits.maxImageBytes -> LayoutFailureReason.IMAGE_TOO_LARGE
        else -> null
    }

/**
 * Orchestrates one local page layout analysis.
 *
 * The file is validated before dispatch (missing/directory/empty/oversized), the source image is
 * only read, the engine runs off the main thread, and results exceeding the configured region or
 * line caps are rejected with [LayoutAnalysisOutcome.Failure] instead of being truncated.
 */
class LocalLayoutAnalyzer(
    private val engine: LayoutAnalysisEngine,
    private val limits: LayoutAnalysisLimits = LayoutAnalysisLimits(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : LayoutAnalyzer {

    override suspend fun analyze(request: LayoutAnalysisRequest): LayoutAnalysisOutcome {
        val validation = validateLayoutImage(request.imageFile, limits)
        if (validation != null) return LayoutAnalysisOutcome.Failure(validation)

        val result = runLayoutEngineCall(ioDispatcher) { checkCancellation ->
            engine.analyze(
                LayoutAnalysisEngineRequest(
                    imageFile = request.imageFile,
                    limits = limits,
                ),
                checkCancellation,
            )
        }
        return enforceOutputCap(result)
    }

    private fun enforceOutputCap(result: LayoutAnalysisOutcome): LayoutAnalysisOutcome {
        if (result !is LayoutAnalysisOutcome.Success) return result
        val page = result.page
        return if (page.regions.size > limits.maxRegions || page.lines.size > limits.maxLines) {
            LayoutAnalysisOutcome.Failure(LayoutFailureReason.OUTPUT_TOO_LARGE)
        } else {
            result
        }
    }
}

/**
 * Orchestrates table-structure detection inside a caller-supplied image region.
 *
 * File validation and output caps mirror [LocalLayoutAnalyzer]; the engine decides whether the
 * selected region is a supported table and returns a typed outcome otherwise.
 */
class LocalTableStructureAnalyzer(
    private val engine: TableStructureEngine,
    private val limits: LayoutAnalysisLimits = LayoutAnalysisLimits(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TableStructureAnalyzer {

    override suspend fun detect(request: TableStructureRequest): TableStructureOutcome {
        val validation = validateLayoutImage(request.imageFile, limits)
        if (validation != null) {
            return TableStructureOutcome.Failure(
                when (validation) {
                    LayoutFailureReason.IMAGE_MISSING -> TableFailureReason.IMAGE_MISSING
                    LayoutFailureReason.IMAGE_NOT_A_FILE -> TableFailureReason.IMAGE_NOT_A_FILE
                    LayoutFailureReason.IMAGE_EMPTY -> TableFailureReason.IMAGE_EMPTY
                    LayoutFailureReason.IMAGE_TOO_LARGE -> TableFailureReason.IMAGE_TOO_LARGE
                    else -> TableFailureReason.UNKNOWN
                },
            )
        }

        val result = runLayoutEngineCall(ioDispatcher) { checkCancellation ->
            engine.detect(
                TableStructureEngineRequest(
                    imageFile = request.imageFile,
                    region = request.region,
                    limits = limits,
                ),
                checkCancellation,
            )
        }
        return enforceOutputCap(result)
    }

    private fun enforceOutputCap(result: TableStructureOutcome): TableStructureOutcome {
        if (result !is TableStructureOutcome.Success) return result
        return if (result.structure.cells.size > limits.maxTableCells) {
            TableStructureOutcome.Failure(TableFailureReason.OUTPUT_TOO_LARGE)
        } else {
            result
        }
    }
}
