package com.universaldocumentstudio.app.domain.preprocess

import java.io.File

/** A request to assess quality on one local image. The source file is read-only. */
data class QualityAssessmentRequest(
    val imageFile: File,
    val thresholds: DocumentQualityThresholds = DocumentQualityThresholds(),
)

/** A request handed from the quality coordinator to a concrete assessor engine. */
data class QualityEngineRequest(
    val imageFile: File,
    val thresholds: DocumentQualityThresholds,
    val limits: PreprocessLimits,
)

/**
 * Replaceable, Compose-free document quality engine.
 *
 * Implementations must run off the main thread (the coordinator switches dispatchers), call
 * [checkCancellation] between phases/rows/angles, only read the local source image, never invent
 * unsupported signals or calibrated confidence, and return typed outcomes without logging document
 * content.
 */
interface DocumentQualityEngine {
    val engineId: ImageProcessingEngineId

    val engineVersion: String

    fun assess(
        request: QualityEngineRequest,
        checkCancellation: () -> Unit,
    ): QualityAssessmentOutcome
}

/**
 * Replaceable, Compose-free orchestrator for one-image quality assessment. It validates file
 * bounds, runs the engine off the main thread and propagates cooperative cancellation.
 */
interface DocumentQualityAssessor {
    suspend fun assess(request: QualityAssessmentRequest): QualityAssessmentOutcome
}

/**
 * Replaceable, Compose-free planner that turns a quality report into a signal-gated plan.
 * It must record why each step is planned or skipped and must not add unsupported operations.
 */
interface PreprocessingPlanner {
    val plannerId: ImageProcessingEngineId

    val plannerVersion: String

    fun plan(report: DocumentQualityReport): PreprocessingPlan
}

/** A request to generate non-destructive variants for one local image using an explicit plan. */
data class PreprocessingRequest(
    val imageFile: File,
    val plan: PreprocessingPlan,
)

/** A request handed from the preprocessing coordinator to a concrete engine. */
data class PreprocessingEngineRequest(
    val imageFile: File,
    val plan: PreprocessingPlan,
    val limits: PreprocessLimits,
)

/**
 * Replaceable, Compose-free preprocessing engine.
 *
 * Implementations must run off the main thread, check cancellation between phases/rows, only read
 * the local source image (never modify or overwrite it), enforce bounded output, record provenance
 * for every variant, and return typed outcomes instead of inventing content or detail.
 */
interface ImagePreprocessingEngine {
    val processorId: ImageProcessingEngineId

    val processorVersion: String

    fun generate(
        request: PreprocessingEngineRequest,
        checkCancellation: () -> Unit,
    ): PreprocessingOutcome
}

/**
 * Replaceable, Compose-free orchestrator for preprocessing variant generation. It validates input
 * bounds and output caps, runs the engine off the main thread and propagates cancellation.
 */
interface ImagePreprocessor {
    suspend fun preprocess(request: PreprocessingRequest): PreprocessingOutcome
}
