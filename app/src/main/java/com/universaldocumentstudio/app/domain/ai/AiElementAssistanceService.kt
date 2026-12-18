package com.universaldocumentstudio.app.domain.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
private data class ElementAssistanceDto(
    val summary: String,
    val suggestions: List<String>,
)

/**
 * Compose-free coordinator for figure, table and chart AI assistance.
 *
 * It resolves the exact task route, requires the selected adapter to support the capabilities
 * derived from the request (`TEXT`, `STRUCTURED_OUTPUT`, plus `VISION` for an image), evaluates
 * the P5.7 preview and usage guardrails, reveals the stored secret only for an approved request,
 * and makes one [AiProviderAdapter.generate] call with a strict JSON-schema response format and
 * no retry, fallback or silent provider/model substitution. Summaries and suggestions are
 * returned for human review only and are never applied to the document.
 */
class AiElementAssistanceService(
    private val routing: AiRoutingService,
    private val vault: ApiKeyVault,
    private val registry: AiProviderRegistry,
    private val guardrails: AiUsageGuardrailService,
) {
    /**
     * Builds the privacy-safe provider/model/credential/scope preview for [request] without
     * revealing a credential, consuming counters or calling a provider. Adapters that lack a
     * required capability fail with [AiElementAssistanceFailureReason.PROVIDER_UNSUPPORTED].
     */
    suspend fun preview(request: AiElementAssistanceRequest): AiElementAssistancePreviewResult =
        when (val prepared = prepare(request)) {
            is Preparation.Ready -> AiElementAssistancePreviewResult.Ready(prepared.preview)

            is Preparation.NotConfigured -> AiElementAssistancePreviewResult.NotConfigured

            is Preparation.Failed -> AiElementAssistancePreviewResult.Failed(
                reason = prepared.reason,
                message = prepared.message,
            )
        }

    /**
     * Runs one [request] using the configured route for its tool's [AiTaskKind].
     *
     * Only an approved attempt consumes one request, and updated counters are returned with
     * [AiElementAssistanceResult.Completed], [AiElementAssistanceResult.ProviderFailed],
     * [AiElementAssistanceResult.Unsupported] and [AiElementAssistanceResult.InvalidResponse].
     * Rejected, confirmation-pending, unconfigured and pre-call failed outcomes leave counters
     * unchanged and perform no credential reveal or provider call. Cancellation propagates.
     */
    suspend fun execute(
        request: AiElementAssistanceRequest,
        counters: AiRequestUsageCounters,
        currentEpochDay: Long,
        confirmedReasons: Set<AiConfirmationReason> = emptySet(),
    ): AiElementAssistanceResult {
        val prepared = when (val preparation = prepare(request)) {
            is Preparation.NotConfigured -> return AiElementAssistanceResult.NotConfigured

            is Preparation.Failed -> return AiElementAssistanceResult.Failed(
                reason = preparation.reason,
                message = preparation.message,
            )

            is Preparation.Ready -> preparation
        }
        val preview = prepared.preview
        val selection = prepared.selection
        val decision = guardrails.evaluate(
            preview = preview,
            settings = prepared.settings,
            counters = counters,
            currentEpochDay = currentEpochDay,
            confirmedReasons = confirmedReasons,
        )
        when (decision) {
            is AiGuardrailDecision.ConfirmationRequired ->
                return AiElementAssistanceResult.ConfirmationRequired(preview)

            is AiGuardrailDecision.Rejected -> return AiElementAssistanceResult.Rejected(
                preview = preview,
                reason = decision.reason,
                message = decision.message,
            )

            is AiGuardrailDecision.Approved -> Unit
        }
        val revealed = when (val reveal = vault.reveal(selection.credentialId)) {
            is ApiKeyRevealResult.Revealed -> reveal

            is ApiKeyRevealResult.NotFound -> return AiElementAssistanceResult.Failed(
                reason = AiElementAssistanceFailureReason.CREDENTIAL_REVEAL_FAILURE,
                message = CREDENTIAL_NOT_FOUND_MESSAGE,
                preview = preview,
            )

            is ApiKeyRevealResult.Failed -> return AiElementAssistanceResult.Failed(
                reason = AiElementAssistanceFailureReason.CREDENTIAL_REVEAL_FAILURE,
                message = CREDENTIAL_UNREADABLE_MESSAGE,
                preview = preview,
            )
        }
        if (revealed.credential.providerId != selection.providerId) {
            return AiElementAssistanceResult.Failed(
                reason = AiElementAssistanceFailureReason.CREDENTIAL_REVEAL_FAILURE,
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
            messages = messagesFor(
                instruction = prepared.instruction,
                userMessage = prepared.userMessage,
                image = request.image,
            ),
            parameters = AiGenerationParameters(maxOutputTokens = preview.maxOutputTokens),
            responseFormat = ASSISTANCE_RESPONSE_FORMAT,
        )
        return when (val result = prepared.adapter.generate(generation)) {
            is AiGenerationResult.Success -> {
                val response = result.response
                when (val parsed = parseResponse(response.text)) {
                    is ParsedResponse.Valid -> AiElementAssistanceResult.Completed(
                        preview = preview,
                        summary = parsed.summary,
                        suggestions = parsed.suggestions,
                        respondedProviderId = response.providerId,
                        respondedModelId = response.modelId,
                        finishReason = response.finishReason,
                        usage = response.usage,
                        updatedCounters = consumed,
                    )

                    is ParsedResponse.Invalid -> AiElementAssistanceResult.InvalidResponse(
                        preview = preview,
                        reason = parsed.reason,
                        message = parsed.message,
                        updatedCounters = consumed,
                    )
                }
            }

            is AiGenerationResult.Unsupported -> AiElementAssistanceResult.Unsupported(
                preview = preview,
                missingCapabilities = result.missingCapabilities,
                updatedCounters = consumed,
            )

            is AiGenerationResult.Failure -> AiElementAssistanceResult.ProviderFailed(
                preview = preview,
                error = result.error,
                updatedCounters = consumed,
            )
        }
    }

    private suspend fun prepare(request: AiElementAssistanceRequest): Preparation {
        val taskKind = request.tool.taskKind
        val resolved = when (val resolution = routing.resolve(taskKind)) {
            is AiRoutingResolution.NotConfigured -> return Preparation.NotConfigured

            is AiRoutingResolution.Failed -> return Preparation.Failed(
                reason = AiElementAssistanceFailureReason.ROUTING_FAILURE,
                message = resolution.message,
            )

            is AiRoutingResolution.Resolved -> resolution
        }
        val settings = when (val state = guardrails.settings()) {
            is AiUsageGuardrailStateResult.Loaded -> state.settings

            is AiUsageGuardrailStateResult.Failed -> return Preparation.Failed(
                reason = AiElementAssistanceFailureReason.GUARDRAIL_STORAGE_FAILURE,
                message = state.message,
            )
        }
        val selection = resolved.selection
        val adapter = registry.adapterFor(selection.providerId)
            ?: return Preparation.Failed(
                reason = AiElementAssistanceFailureReason.ROUTING_FAILURE,
                message = PROVIDER_NOT_REGISTERED_MESSAGE,
            )
        val missingCapabilities = request.requiredCapabilities() - adapter.descriptor.capabilities
        if (missingCapabilities.isNotEmpty()) {
            return Preparation.Failed(
                reason = AiElementAssistanceFailureReason.PROVIDER_UNSUPPORTED,
                message = unsupportedMessage(missingCapabilities),
            )
        }
        val instruction = instructionFor(request.tool)
        val userMessage = buildUserMessage(request)
        val formattingOverhead = userMessage.length - (request.contextText?.length ?: 0)
        check(formattingOverhead >= 0) { "formatted assistance message lost context text" }
        val promptCharacters = instruction.length + formattingOverhead
        val scopes = buildList {
            request.contextText?.let { context ->
                add(
                    AiContentScope(
                        kind = AiContentScopeKind.SELECTED_ELEMENT,
                        itemCount = 1,
                        textCharacters = context.length,
                    ),
                )
            }
            request.image?.let { image ->
                add(
                    AiContentScope(
                        kind = AiContentScopeKind.IMAGE,
                        itemCount = 1,
                        imageCount = 1,
                        imageBytes = image.sizeBytes.toLong(),
                    ),
                )
            }
        }
        val preview = when (
            val built = guardrails.buildPreview(
                request = AiRequestPreviewRequest(
                    taskKind = taskKind,
                    providerId = selection.providerId,
                    modelId = selection.modelId,
                    credentialId = selection.credentialId,
                    credentialLabel = resolved.credentialLabel,
                    scopes = scopes,
                    promptCharacters = promptCharacters,
                ),
                settings = settings,
            )
        ) {
            is AiRequestPreviewResult.Failed -> return Preparation.Failed(
                reason = AiElementAssistanceFailureReason.PREVIEW_FAILURE,
                message = built.message,
            )

            is AiRequestPreviewResult.Built -> built.preview
        }
        return Preparation.Ready(
            selection = selection,
            adapter = adapter,
            instruction = instruction,
            userMessage = userMessage,
            settings = settings,
            preview = preview,
        )
    }

    private sealed interface Preparation {
        data class Ready(
            val selection: AiModelSelection,
            val adapter: AiProviderAdapter,
            val instruction: String,
            val userMessage: String,
            val settings: AiUsageGuardrailSettings,
            val preview: AiRequestPreview,
        ) : Preparation

        data object NotConfigured : Preparation

        data class Failed(
            val reason: AiElementAssistanceFailureReason,
            val message: String,
        ) : Preparation
    }

    private sealed interface ParsedResponse {
        data class Valid(
            val summary: String,
            val suggestions: List<AiElementAssistanceSuggestion>,
        ) : ParsedResponse

        data class Invalid(
            val reason: AiElementAssistanceResponseFailureReason,
            val message: String,
        ) : ParsedResponse
    }

    private fun parseResponse(text: String): ParsedResponse {
        val dto = try {
            ASSISTANCE_JSON.decodeFromString(ElementAssistanceDto.serializer(), text)
        } catch (error: SerializationException) {
            return ParsedResponse.Invalid(
                AiElementAssistanceResponseFailureReason.MALFORMED_JSON,
                MALFORMED_JSON_MESSAGE,
            )
        } catch (error: IllegalArgumentException) {
            return ParsedResponse.Invalid(
                AiElementAssistanceResponseFailureReason.MALFORMED_JSON,
                MALFORMED_JSON_MESSAGE,
            )
        }
        if (dto.summary.isBlank()) {
            return ParsedResponse.Invalid(
                AiElementAssistanceResponseFailureReason.EMPTY_SUMMARY,
                EMPTY_SUMMARY_MESSAGE,
            )
        }
        if (dto.summary.length > AiElementAssistanceResult.MAX_SUMMARY_CHARS) {
            return ParsedResponse.Invalid(
                AiElementAssistanceResponseFailureReason.SUMMARY_TOO_LONG,
                SUMMARY_TOO_LONG_MESSAGE,
            )
        }
        if (dto.suggestions.size > AiElementAssistanceResult.MAX_SUGGESTIONS) {
            return ParsedResponse.Invalid(
                AiElementAssistanceResponseFailureReason.TOO_MANY_SUGGESTIONS,
                TOO_MANY_SUGGESTIONS_MESSAGE,
            )
        }
        for (suggestion in dto.suggestions) {
            if (suggestion.isBlank()) {
                return ParsedResponse.Invalid(
                    AiElementAssistanceResponseFailureReason.EMPTY_SUGGESTION,
                    EMPTY_SUGGESTION_MESSAGE,
                )
            }
            if (suggestion.length > AiElementAssistanceSuggestion.MAX_TEXT_CHARS) {
                return ParsedResponse.Invalid(
                    AiElementAssistanceResponseFailureReason.SUGGESTION_TOO_LONG,
                    SUGGESTION_TOO_LONG_MESSAGE,
                )
            }
        }
        if (dto.suggestions.distinct().size != dto.suggestions.size) {
            return ParsedResponse.Invalid(
                AiElementAssistanceResponseFailureReason.DUPLICATE_SUGGESTION,
                DUPLICATE_SUGGESTION_MESSAGE,
            )
        }
        return ParsedResponse.Valid(
            summary = dto.summary,
            suggestions = dto.suggestions.map { AiElementAssistanceSuggestion(it) },
        )
    }

    private fun instructionFor(tool: AiElementAssistanceTool): String {
        val taskInstruction = when (tool) {
            AiElementAssistanceTool.FIGURE ->
                "Analyze the selected figure image and optional context. Produce a concise " +
                    "summary and up to 5 reviewable suggestions, such as a description, alt " +
                    "text, caption, or accessibility improvement. Use only visible or provided " +
                    "information; state what is unclear and never invent details."

            AiElementAssistanceTool.TABLE ->
                "Analyze the selected table from its image and/or provided table text. Produce " +
                    "a concise summary of its contents and structure plus up to 5 reviewable " +
                    "suggestions, such as header clarification, data-quality checks, or caption " +
                    "wording. Use only provided content; never invent missing cells or values " +
                    "and state uncertainty."

            AiElementAssistanceTool.CHART ->
                "Analyze the selected chart from its image and/or provided chart data or " +
                    "labels. Produce a concise summary of its main message or trend plus up to " +
                    "5 reviewable suggestions, such as an accessible description, clarity " +
                    "improvements, or data-quality checks. Use only provided content; never " +
                    "invent values and state uncertainty."
        }
        return "$taskInstruction Suggestions are proposals for human review only; do not claim " +
            "changes were made. Return only the structured JSON object with the summary and " +
            "suggestions."
    }

    private fun buildUserMessage(request: AiElementAssistanceRequest): String = buildString {
        append(
            when (request.tool) {
                AiElementAssistanceTool.FIGURE -> "Selected figure element."
                AiElementAssistanceTool.TABLE -> "Selected table element."
                AiElementAssistanceTool.CHART -> "Selected chart element."
            },
        )
        request.contextText?.let { context ->
            append("\n\nSelected element text/data:\n")
            append(context)
        }
        if (request.image != null) {
            append("\n\nA selected element image is attached.")
        }
    }

    private fun messagesFor(
        instruction: String,
        userMessage: String,
        image: AiInputPart.Image?,
    ): List<AiMessage> {
        val userParts = buildList {
            add(AiInputPart.Text(userMessage))
            image?.let { add(it) }
        }
        return listOf(
            AiMessage(
                role = AiMessageRole.SYSTEM,
                parts = listOf(AiInputPart.Text(instruction)),
            ),
            AiMessage(
                role = AiMessageRole.USER,
                parts = userParts,
            ),
        )
    }

    private fun unsupportedMessage(missing: Set<AiCapability>): String =
        "Selected provider lacks required capabilities: " +
            missing.sortedBy { it.ordinal }.joinToString(", ") { it.name }

    private companion object {
        val ASSISTANCE_RESPONSE_FORMAT: AiResponseFormat.JsonSchema = AiResponseFormat.JsonSchema(
            name = "element_assistance",
            schemaJson = """{"type":"object","additionalProperties":false,""" +
                """"required":["summary","suggestions"],"properties":{""" +
                """"summary":{"type":"string"},"suggestions":{"type":"array",""" +
                """"items":{"type":"string"}}}}""",
            strict = true,
        )
        val ASSISTANCE_JSON: Json = Json {
            ignoreUnknownKeys = false
            isLenient = false
        }
        const val PROVIDER_NOT_REGISTERED_MESSAGE: String = "Provider is not registered"
        const val CREDENTIAL_NOT_FOUND_MESSAGE: String = "Selected credential does not exist"
        const val CREDENTIAL_UNREADABLE_MESSAGE: String =
            "Could not decrypt the selected credential"
        const val CREDENTIAL_PROVIDER_MISMATCH_MESSAGE: String =
            "Selected credential does not match the provider"
        const val MALFORMED_JSON_MESSAGE: String =
            "Provider response was not valid element assistance JSON"
        const val EMPTY_SUMMARY_MESSAGE: String = "Provider returned an empty summary"
        const val SUMMARY_TOO_LONG_MESSAGE: String =
            "Provider summary exceeds the maximum length"
        const val TOO_MANY_SUGGESTIONS_MESSAGE: String =
            "Provider returned too many suggestions"
        const val EMPTY_SUGGESTION_MESSAGE: String = "Provider returned an empty suggestion"
        const val SUGGESTION_TOO_LONG_MESSAGE: String =
            "Provider suggestion exceeds the maximum length"
        const val DUPLICATE_SUGGESTION_MESSAGE: String =
            "Provider returned duplicate suggestions"
    }
}
