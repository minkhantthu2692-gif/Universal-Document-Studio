package com.universaldocumentstudio.app.domain.ai

/**
 * Compose-free coordinator for writing and translation tools.
 *
 * It uses the exact task route resolved by [AiRoutingService], evaluates the P5.7 request preview
 * and usage guardrails before any credential reveal or provider call, reveals the stored secret
 * only for an approved request, and makes one [AiProviderAdapter.generate] call without retry,
 * fallback or silent provider/model substitution. The returned suggestion is never applied to a
 * document automatically.
 */
class AiWritingToolService(
    private val routing: AiRoutingService,
    private val vault: ApiKeyVault,
    private val registry: AiProviderRegistry,
    private val guardrails: AiUsageGuardrailService,
) {
    /**
     * Builds the privacy-safe provider/model/credential/scope preview for [request] without
     * revealing a credential, consuming counters or calling a provider. Callers should display
     * this before paid/network work.
     */
    suspend fun preview(request: AiWritingToolRequest): AiWritingToolPreviewResult =
        when (val prepared = prepare(request)) {
            is Preparation.Ready -> AiWritingToolPreviewResult.Ready(prepared.preview)

            is Preparation.NotConfigured -> AiWritingToolPreviewResult.NotConfigured(request.tool)

            is Preparation.Failed -> AiWritingToolPreviewResult.Failed(
                reason = prepared.reason,
                message = prepared.message,
            )
        }

    /**
     * Runs one [request] using the configured route for its tool's [AiTaskKind].
     *
     * [counters] and [currentEpochDay] are the caller's usage state. Only an approved attempt
     * consumes one request, and the updated counters are returned with [AiWritingToolResult.Completed],
     * [AiWritingToolResult.ProviderFailed] and [AiWritingToolResult.Unsupported]. Rejected,
     * confirmation-pending, unconfigured and pre-call failed outcomes leave counters unchanged and
     * perform no credential reveal or provider call. Cancellation propagates to the caller.
     */
    suspend fun execute(
        request: AiWritingToolRequest,
        counters: AiRequestUsageCounters,
        currentEpochDay: Long,
        confirmedReasons: Set<AiConfirmationReason> = emptySet(),
    ): AiWritingToolResult {
        val prepared = when (val preparation = prepare(request)) {
            is Preparation.NotConfigured ->
                return AiWritingToolResult.NotConfigured(request.tool)

            is Preparation.Failed -> return AiWritingToolResult.Failed(
                reason = preparation.reason,
                message = preparation.message,
            )

            is Preparation.Ready -> preparation
        }
        val settings = prepared.settings
        val selection = prepared.selection
        val preview = prepared.preview
        val decision = guardrails.evaluate(
            preview = preview,
            settings = settings,
            counters = counters,
            currentEpochDay = currentEpochDay,
            confirmedReasons = confirmedReasons,
        )
        when (decision) {
            is AiGuardrailDecision.ConfirmationRequired ->
                return AiWritingToolResult.ConfirmationRequired(preview)

            is AiGuardrailDecision.Rejected -> return AiWritingToolResult.Rejected(
                preview = preview,
                reason = decision.reason,
                message = decision.message,
            )

            is AiGuardrailDecision.Approved -> Unit
        }
        val adapter = registry.adapterFor(selection.providerId)
            ?: return AiWritingToolResult.Failed(
                reason = AiWritingToolFailureReason.ROUTING_FAILURE,
                message = PROVIDER_NOT_REGISTERED_MESSAGE,
                preview = preview,
            )
        val revealed = when (val reveal = vault.reveal(selection.credentialId)) {
            is ApiKeyRevealResult.Revealed -> reveal

            is ApiKeyRevealResult.NotFound -> return AiWritingToolResult.Failed(
                reason = AiWritingToolFailureReason.CREDENTIAL_REVEAL_FAILURE,
                message = CREDENTIAL_NOT_FOUND_MESSAGE,
                preview = preview,
            )

            is ApiKeyRevealResult.Failed -> return AiWritingToolResult.Failed(
                reason = AiWritingToolFailureReason.CREDENTIAL_REVEAL_FAILURE,
                message = CREDENTIAL_UNREADABLE_MESSAGE,
                preview = preview,
            )
        }
        if (revealed.credential.providerId != selection.providerId) {
            return AiWritingToolResult.Failed(
                reason = AiWritingToolFailureReason.CREDENTIAL_REVEAL_FAILURE,
                message = CREDENTIAL_PROVIDER_MISMATCH_MESSAGE,
                preview = preview,
            )
        }
        val consumed = guardrails.consumeApproved(decision, counters, currentEpochDay)
        val generation = AiGenerationRequest(
            auth = AiProviderAuth(
                credentialId = selection.credentialId,
                providerId = selection.providerId,
                secret = revealed.secret,
            ),
            modelId = selection.modelId,
            messages = messagesFor(prepared.instruction, request.sourceText),
            parameters = AiGenerationParameters(maxOutputTokens = preview.maxOutputTokens),
        )
        return when (val result = adapter.generate(generation)) {
            is AiGenerationResult.Success -> {
                val response = result.response
                AiWritingToolResult.Completed(
                    tool = request.tool,
                    preview = preview,
                    suggestedText = response.text,
                    respondedProviderId = response.providerId,
                    respondedModelId = response.modelId,
                    finishReason = response.finishReason,
                    usage = response.usage,
                    updatedCounters = consumed,
                )
            }

            is AiGenerationResult.Unsupported -> AiWritingToolResult.Unsupported(
                preview = preview,
                missingCapabilities = result.missingCapabilities,
                updatedCounters = consumed,
            )

            is AiGenerationResult.Failure -> AiWritingToolResult.ProviderFailed(
                preview = preview,
                error = result.error,
                updatedCounters = consumed,
            )
        }
    }

    private suspend fun prepare(request: AiWritingToolRequest): Preparation {
        val taskKind = request.tool.taskKind
        val resolved = when (val resolution = routing.resolve(taskKind)) {
            is AiRoutingResolution.NotConfigured -> return Preparation.NotConfigured(request.tool)

            is AiRoutingResolution.Failed -> return Preparation.Failed(
                reason = AiWritingToolFailureReason.ROUTING_FAILURE,
                message = resolution.message,
            )

            is AiRoutingResolution.Resolved -> resolution
        }
        val settings = when (val state = guardrails.settings()) {
            is AiUsageGuardrailStateResult.Loaded -> state.settings

            is AiUsageGuardrailStateResult.Failed -> return Preparation.Failed(
                reason = AiWritingToolFailureReason.GUARDRAIL_STORAGE_FAILURE,
                message = state.message,
            )
        }
        val selection = resolved.selection
        val instruction = instructionFor(request)
        val preview = when (
            val built = guardrails.buildPreview(
                request = AiRequestPreviewRequest(
                    taskKind = taskKind,
                    providerId = selection.providerId,
                    modelId = selection.modelId,
                    credentialId = selection.credentialId,
                    credentialLabel = resolved.credentialLabel,
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.SELECTED_TEXT,
                            itemCount = 1,
                            textCharacters = request.sourceText.length,
                        ),
                    ),
                    promptCharacters = instruction.length,
                ),
                settings = settings,
            )
        ) {
            is AiRequestPreviewResult.Failed -> return Preparation.Failed(
                reason = AiWritingToolFailureReason.PREVIEW_FAILURE,
                message = built.message,
            )

            is AiRequestPreviewResult.Built -> built.preview
        }
        return Preparation.Ready(
            selection = selection,
            instruction = instruction,
            settings = settings,
            preview = preview,
        )
    }

    private sealed interface Preparation {
        data class Ready(
            val selection: AiModelSelection,
            val instruction: String,
            val settings: AiUsageGuardrailSettings,
            val preview: AiRequestPreview,
        ) : Preparation

        data class NotConfigured(val tool: AiWritingTool) : Preparation

        data class Failed(
            val reason: AiWritingToolFailureReason,
            val message: String,
        ) : Preparation
    }

    private fun instructionFor(request: AiWritingToolRequest): String = when (request) {
        is AiWritingToolRequest.Rewrite -> buildString {
            append(
                "Rewrite the provided text. Preserve its meaning, facts, names, numbers, and " +
                    "formatting as much as possible. Return only the rewritten text with no " +
                    "explanation or quotation marks.\nTone: ",
            )
            append(
                when (request.tone) {
                    AiRewriteTone.PRESERVE -> "Keep the original tone."
                    AiRewriteTone.FORMAL -> "Use a formal tone."
                    AiRewriteTone.CASUAL -> "Use a casual tone."
                    AiRewriteTone.CONCISE -> "Make the text more concise."
                    AiRewriteTone.CLEARER -> "Make the text clearer."
                },
            )
        }

        is AiWritingToolRequest.Grammar ->
            "Correct the grammar, spelling, punctuation, and clarity of the provided text. " +
                "Preserve its meaning, facts, names, numbers, and formatting as much as possible. " +
                "Return only the corrected text with no explanation or quotation marks."

        is AiWritingToolRequest.Translation -> buildString {
            append("Translate the provided text into ")
            append(request.targetLanguage.value)
            append(
                ". Preserve its meaning, formatting, names, and numbers as much as possible. " +
                    "Return only the translated text with no explanation or quotation marks.",
            )
            request.sourceLanguage?.let { sourceLanguage ->
                append("\nSource language: ")
                append(sourceLanguage.value)
            }
        }
    }

    private fun messagesFor(instruction: String, sourceText: String): List<AiMessage> = listOf(
        AiMessage(
            role = AiMessageRole.SYSTEM,
            parts = listOf(AiInputPart.Text(instruction)),
        ),
        AiMessage(
            role = AiMessageRole.USER,
            parts = listOf(AiInputPart.Text(sourceText)),
        ),
    )

    private companion object {
        const val PROVIDER_NOT_REGISTERED_MESSAGE: String = "Provider is not registered"
        const val CREDENTIAL_NOT_FOUND_MESSAGE: String = "Selected credential does not exist"
        const val CREDENTIAL_UNREADABLE_MESSAGE: String =
            "Could not decrypt the selected credential"
        const val CREDENTIAL_PROVIDER_MISMATCH_MESSAGE: String =
            "Selected credential does not match the provider"
    }
}
