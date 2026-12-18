package com.universaldocumentstudio.app.domain.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
private data class DocumentQaAnswerDto(
    val answer: String,
    val citations: List<String>,
)

/**
 * Compose-free coordinator for document Q&A over explicit excerpts.
 *
 * It resolves the exact `DOCUMENT_QA` route, requires structured-output support before
 * confirmation or reveal, evaluates the P5.7 preview and usage guardrails, reveals the stored
 * secret only for an approved request, and makes one [AiProviderAdapter.generate] call with a
 * JSON-schema response format and no retry, fallback or silent provider/model substitution.
 * Answers are returned for user review; citations are validated against the supplied excerpt IDs
 * and the document is never modified.
 */
class AiDocumentQaService(
    private val routing: AiRoutingService,
    private val vault: ApiKeyVault,
    private val registry: AiProviderRegistry,
    private val guardrails: AiUsageGuardrailService,
) {
    /**
     * Builds the privacy-safe provider/model/credential/scope preview for [request] without
     * revealing a credential, consuming counters or calling a provider. Providers that do not
     * advertise structured output fail with [AiDocumentQaFailureReason.PROVIDER_UNSUPPORTED].
     */
    suspend fun preview(request: AiDocumentQaRequest): AiDocumentQaPreviewResult =
        when (val prepared = prepare(request)) {
            is Preparation.Ready -> AiDocumentQaPreviewResult.Ready(prepared.preview)

            is Preparation.NotConfigured -> AiDocumentQaPreviewResult.NotConfigured

            is Preparation.Failed -> AiDocumentQaPreviewResult.Failed(
                reason = prepared.reason,
                message = prepared.message,
            )
        }

    /**
     * Runs one [request] using the configured `DOCUMENT_QA` route.
     *
     * Only an approved attempt consumes one request, and updated counters are returned with
     * [AiDocumentQaResult.Completed], [AiDocumentQaResult.ProviderFailed],
     * [AiDocumentQaResult.Unsupported] and [AiDocumentQaResult.InvalidResponse]. Rejected,
     * confirmation-pending, unconfigured and pre-call failed outcomes leave counters unchanged
     * and perform no credential reveal or provider call. Cancellation propagates to the caller.
     */
    suspend fun execute(
        request: AiDocumentQaRequest,
        counters: AiRequestUsageCounters,
        currentEpochDay: Long,
        confirmedReasons: Set<AiConfirmationReason> = emptySet(),
    ): AiDocumentQaResult {
        val prepared = when (val preparation = prepare(request)) {
            is Preparation.NotConfigured -> return AiDocumentQaResult.NotConfigured

            is Preparation.Failed -> return AiDocumentQaResult.Failed(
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
                return AiDocumentQaResult.ConfirmationRequired(preview)

            is AiGuardrailDecision.Rejected -> return AiDocumentQaResult.Rejected(
                preview = preview,
                reason = decision.reason,
                message = decision.message,
            )

            is AiGuardrailDecision.Approved -> Unit
        }
        val revealed = when (val reveal = vault.reveal(selection.credentialId)) {
            is ApiKeyRevealResult.Revealed -> reveal

            is ApiKeyRevealResult.NotFound -> return AiDocumentQaResult.Failed(
                reason = AiDocumentQaFailureReason.CREDENTIAL_REVEAL_FAILURE,
                message = CREDENTIAL_NOT_FOUND_MESSAGE,
                preview = preview,
            )

            is ApiKeyRevealResult.Failed -> return AiDocumentQaResult.Failed(
                reason = AiDocumentQaFailureReason.CREDENTIAL_REVEAL_FAILURE,
                message = CREDENTIAL_UNREADABLE_MESSAGE,
                preview = preview,
            )
        }
        if (revealed.credential.providerId != selection.providerId) {
            return AiDocumentQaResult.Failed(
                reason = AiDocumentQaFailureReason.CREDENTIAL_REVEAL_FAILURE,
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
            messages = messagesFor(prepared.instruction, prepared.userMessage),
            parameters = AiGenerationParameters(maxOutputTokens = preview.maxOutputTokens),
            responseFormat = QA_RESPONSE_FORMAT,
        )
        return when (val result = prepared.adapter.generate(generation)) {
            is AiGenerationResult.Success -> {
                val response = result.response
                when (val parsed = parseResponse(response.text, request.excerpts)) {
                    is ParsedResponse.Valid -> AiDocumentQaResult.Completed(
                        preview = preview,
                        answer = parsed.answer,
                        citations = parsed.citations,
                        respondedProviderId = response.providerId,
                        respondedModelId = response.modelId,
                        finishReason = response.finishReason,
                        usage = response.usage,
                        updatedCounters = consumed,
                    )

                    is ParsedResponse.Invalid -> AiDocumentQaResult.InvalidResponse(
                        preview = preview,
                        reason = parsed.reason,
                        message = parsed.message,
                        updatedCounters = consumed,
                    )
                }
            }

            is AiGenerationResult.Unsupported -> AiDocumentQaResult.Unsupported(
                preview = preview,
                missingCapabilities = result.missingCapabilities,
                updatedCounters = consumed,
            )

            is AiGenerationResult.Failure -> AiDocumentQaResult.ProviderFailed(
                preview = preview,
                error = result.error,
                updatedCounters = consumed,
            )
        }
    }

    private suspend fun prepare(request: AiDocumentQaRequest): Preparation {
        val resolved = when (val resolution = routing.resolve(AiTaskKind.DOCUMENT_QA)) {
            is AiRoutingResolution.NotConfigured -> return Preparation.NotConfigured

            is AiRoutingResolution.Failed -> return Preparation.Failed(
                reason = AiDocumentQaFailureReason.ROUTING_FAILURE,
                message = resolution.message,
            )

            is AiRoutingResolution.Resolved -> resolution
        }
        val settings = when (val state = guardrails.settings()) {
            is AiUsageGuardrailStateResult.Loaded -> state.settings

            is AiUsageGuardrailStateResult.Failed -> return Preparation.Failed(
                reason = AiDocumentQaFailureReason.GUARDRAIL_STORAGE_FAILURE,
                message = state.message,
            )
        }
        val selection = resolved.selection
        val adapter = registry.adapterFor(selection.providerId)
            ?: return Preparation.Failed(
                reason = AiDocumentQaFailureReason.ROUTING_FAILURE,
                message = PROVIDER_NOT_REGISTERED_MESSAGE,
            )
        if (!adapter.descriptor.capabilities.containsAll(REQUIRED_CAPABILITIES)) {
            return Preparation.Failed(
                reason = AiDocumentQaFailureReason.PROVIDER_UNSUPPORTED,
                message = PROVIDER_STRUCTURED_OUTPUT_MESSAGE,
            )
        }
        val instruction = QA_INSTRUCTION
        val userMessage = buildUserMessage(request)
        val formattingOverhead = userMessage.length - request.totalExcerptCharacters
        check(formattingOverhead >= 0) { "formatted Q&A message lost excerpt text" }
        val promptCharacters = instruction.length + formattingOverhead
        val preview = when (
            val built = guardrails.buildPreview(
                request = AiRequestPreviewRequest(
                    taskKind = AiTaskKind.DOCUMENT_QA,
                    providerId = selection.providerId,
                    modelId = selection.modelId,
                    credentialId = selection.credentialId,
                    credentialLabel = resolved.credentialLabel,
                    scopes = listOf(
                        AiContentScope(
                            kind = AiContentScopeKind.EXCERPTS,
                            itemCount = request.excerpts.size,
                            textCharacters = request.totalExcerptCharacters,
                            pageNumbers = request.pageNumbers,
                        ),
                    ),
                    promptCharacters = promptCharacters,
                ),
                settings = settings,
            )
        ) {
            is AiRequestPreviewResult.Failed -> return Preparation.Failed(
                reason = AiDocumentQaFailureReason.PREVIEW_FAILURE,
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
            val reason: AiDocumentQaFailureReason,
            val message: String,
        ) : Preparation
    }

    private sealed interface ParsedResponse {
        data class Valid(
            val answer: String,
            val citations: List<AiDocumentQaCitation>,
        ) : ParsedResponse

        data class Invalid(
            val reason: AiDocumentQaResponseFailureReason,
            val message: String,
        ) : ParsedResponse
    }

    private fun parseResponse(text: String, excerpts: List<AiDocumentExcerpt>): ParsedResponse {
        val dto = try {
            QA_JSON.decodeFromString(DocumentQaAnswerDto.serializer(), text)
        } catch (error: SerializationException) {
            return ParsedResponse.Invalid(
                AiDocumentQaResponseFailureReason.MALFORMED_JSON,
                MALFORMED_JSON_MESSAGE,
            )
        } catch (error: IllegalArgumentException) {
            return ParsedResponse.Invalid(
                AiDocumentQaResponseFailureReason.MALFORMED_JSON,
                MALFORMED_JSON_MESSAGE,
            )
        }
        if (dto.answer.isBlank()) {
            return ParsedResponse.Invalid(
                AiDocumentQaResponseFailureReason.EMPTY_ANSWER,
                EMPTY_ANSWER_MESSAGE,
            )
        }
        if (dto.answer.length > AiDocumentQaResult.MAX_ANSWER_CHARS) {
            return ParsedResponse.Invalid(
                AiDocumentQaResponseFailureReason.ANSWER_TOO_LONG,
                ANSWER_TOO_LONG_MESSAGE,
            )
        }
        if (dto.citations.size > excerpts.size) {
            return ParsedResponse.Invalid(
                AiDocumentQaResponseFailureReason.TOO_MANY_CITATIONS,
                TOO_MANY_CITATIONS_MESSAGE,
            )
        }
        if (dto.citations.size != dto.citations.distinct().size) {
            return ParsedResponse.Invalid(
                AiDocumentQaResponseFailureReason.DUPLICATE_CITATION,
                DUPLICATE_CITATION_MESSAGE,
            )
        }
        val suppliedById = excerpts.associateBy { it.excerptId.value }
        if (dto.citations.any { it !in suppliedById }) {
            return ParsedResponse.Invalid(
                AiDocumentQaResponseFailureReason.UNKNOWN_CITATION,
                UNKNOWN_CITATION_MESSAGE,
            )
        }
        val citedIds = dto.citations.toSet()
        val citations = excerpts
            .filter { it.excerptId.value in citedIds }
            .map { AiDocumentQaCitation(it.excerptId, it.pageNumber) }
        return ParsedResponse.Valid(answer = dto.answer, citations = citations)
    }

    private fun buildUserMessage(request: AiDocumentQaRequest): String = buildString {
        append("Question:\n")
        append(request.question)
        append("\n\nExcerpts:\n")
        for (excerpt in request.excerpts) {
            append('[').append(excerpt.excerptId.value).append(']')
            excerpt.pageNumber?.let { append(" page=").append(it) }
            append('\n').append(excerpt.text).append("\n\n")
        }
    }

    private fun messagesFor(instruction: String, userMessage: String): List<AiMessage> = listOf(
        AiMessage(
            role = AiMessageRole.SYSTEM,
            parts = listOf(AiInputPart.Text(instruction)),
        ),
        AiMessage(
            role = AiMessageRole.USER,
            parts = listOf(AiInputPart.Text(userMessage)),
        ),
    )

    private companion object {
        val REQUIRED_CAPABILITIES: Set<AiCapability> = setOf(
            AiCapability.TEXT,
            AiCapability.STRUCTURED_OUTPUT,
        )
        val QA_RESPONSE_FORMAT: AiResponseFormat.JsonSchema = AiResponseFormat.JsonSchema(
            name = "document_qa_answer",
            schemaJson = """{"type":"object","additionalProperties":false,""" +
                """"required":["answer","citations"],"properties":{""" +
                """"answer":{"type":"string"},"citations":{"type":"array",""" +
                """"items":{"type":"string"}}}}""",
            strict = true,
        )
        val QA_JSON: Json = Json {
            ignoreUnknownKeys = false
            isLenient = false
        }
        const val QA_INSTRUCTION: String =
            "Answer the user's question using only the supplied document excerpts. Every factual " +
                "claim must be supported by the excerpts. Use only excerpt IDs shown in the " +
                "excerpts as citations; never invent citation IDs, page numbers, quotations, or " +
                "facts. Do not use outside knowledge. If the excerpts do not contain enough " +
                "information to answer, say that the supplied excerpts do not contain the " +
                "answer and return an empty citations array. Return the structured JSON object " +
                "with the answer and the citation IDs it uses."
        const val PROVIDER_NOT_REGISTERED_MESSAGE: String = "Provider is not registered"
        const val PROVIDER_STRUCTURED_OUTPUT_MESSAGE: String =
            "Selected provider does not support structured document Q&A output"
        const val CREDENTIAL_NOT_FOUND_MESSAGE: String = "Selected credential does not exist"
        const val CREDENTIAL_UNREADABLE_MESSAGE: String =
            "Could not decrypt the selected credential"
        const val CREDENTIAL_PROVIDER_MISMATCH_MESSAGE: String =
            "Selected credential does not match the provider"
        const val MALFORMED_JSON_MESSAGE: String =
            "Provider response was not valid document Q&A JSON"
        const val EMPTY_ANSWER_MESSAGE: String = "Provider returned an empty answer"
        const val ANSWER_TOO_LONG_MESSAGE: String =
            "Provider answer exceeds the maximum length"
        const val TOO_MANY_CITATIONS_MESSAGE: String =
            "Provider returned more citations than supplied excerpts"
        const val DUPLICATE_CITATION_MESSAGE: String =
            "Provider returned duplicate citation IDs"
        const val UNKNOWN_CITATION_MESSAGE: String =
            "Provider cited an excerpt ID that was not supplied"
    }
}
