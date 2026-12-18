package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.flow.Flow

/**
 * Replaceable, Compose-free adapter for one AI provider.
 *
 * Implementations must:
 * - honor the exact provider id, model id and credential in the request and never silently
 *   switch providers, models or API keys;
 * - treat request content and keys as sensitive and never log them;
 * - propagate `CancellationException` and return [AiGenerationResult.Failure] with `TIMEOUT` when
 *   [AiGenerationRequest.timeoutMillis] elapses;
 * - not silently retry requests; bounded retry policy and usage approval belong to P5.7;
 * - report only real provider data for usage and finish reasons, using explicit `Unknown` or
 *   `OTHER` where the provider exposes nothing;
 * - return typed [AiGenerationResult.Unsupported] instead of guessing when required capabilities
 *   are missing.
 *
 * Model discovery, health checks and concrete network clients are later Phase 5 tasks. No
 * provider or model catalog is hard-coded in this contract.
 */
interface AiProviderAdapter {
    val descriptor: AiProviderDescriptor

    /** Non-streaming generation. */
    suspend fun generate(request: AiGenerationRequest): AiGenerationResult

    /**
     * Streaming generation.
     *
     * Requires `STREAMING` in addition to [AiGenerationRequest.requiredCapabilities]; an adapter
     * that lacks it emits [AiStreamEvent.Unsupported]. Emits zero or more
     * [AiStreamEvent.TextDelta] events followed by exactly one terminal event.
     */
    fun stream(request: AiGenerationRequest): Flow<AiStreamEvent>
}

/** Capabilities [request] needs that this adapter does not advertise. Empty when supported. */
fun AiProviderAdapter.missingCapabilities(request: AiGenerationRequest): Set<AiCapability> =
    request.requiredCapabilities() - descriptor.capabilities

/** Capabilities a streaming [request] needs that this adapter does not advertise. */
fun AiProviderAdapter.missingStreamingCapabilities(request: AiGenerationRequest): Set<AiCapability> {
    val required = request.requiredCapabilities() + AiCapability.STREAMING
    return required - descriptor.capabilities
}
