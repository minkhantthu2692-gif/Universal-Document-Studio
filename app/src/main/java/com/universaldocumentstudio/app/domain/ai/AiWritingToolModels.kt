package com.universaldocumentstudio.app.domain.ai

/** Writing and translation tool kinds, each mapped to its routing task kind. */
enum class AiWritingTool(val taskKind: AiTaskKind) {
    REWRITE(AiTaskKind.REWRITE),
    GRAMMAR(AiTaskKind.GRAMMAR),
    TRANSLATION(AiTaskKind.TRANSLATION),
}

/** Requested tone for [AiWritingToolRequest.Rewrite]. */
enum class AiRewriteTone {
    PRESERVE,
    FORMAL,
    CASUAL,
    CONCISE,
    CLEARER,
}

/**
 * User-facing language label for translation prompts.
 *
 * The label is kept verbatim after validation: surrounding whitespace and control characters are
 * rejected rather than trimmed, and non-ASCII script names are allowed. No language catalog is
 * built in and no language is inferred.
 */
data class AiLanguageLabel(val value: String) {
    init {
        require(value.isNotBlank()) { "language label must not be blank" }
        require(value == value.trim()) { "language label must be trimmed" }
        require(value.length <= MAX_LENGTH) { "language label must be at most $MAX_LENGTH characters" }
        require(value.none { it.isISOControl() }) {
            "language label must not contain control characters"
        }
    }

    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH: Int = 50
    }
}

/**
 * One writing or translation request over selected text.
 *
 * [sourceText] is kept verbatim; only non-blank text up to [MAX_SOURCE_TEXT_CHARS] is accepted.
 * Requests cover selected text only, so they never imply full-document or image transfer. The
 * generated `toString` is overridden to avoid printing document content.
 */
sealed interface AiWritingToolRequest {
    val tool: AiWritingTool
    val sourceText: String

    data class Rewrite(
        override val sourceText: String,
        val tone: AiRewriteTone = AiRewriteTone.PRESERVE,
    ) : AiWritingToolRequest {
        init {
            requireSourceText(sourceText)
        }

        override val tool: AiWritingTool get() = AiWritingTool.REWRITE

        override fun toString(): String =
            "AiWritingToolRequest.Rewrite(tool=${tool.name}, textCharacters=${sourceText.length}, " +
                "tone=$tone)"
    }

    data class Grammar(
        override val sourceText: String,
    ) : AiWritingToolRequest {
        init {
            requireSourceText(sourceText)
        }

        override val tool: AiWritingTool get() = AiWritingTool.GRAMMAR

        override fun toString(): String =
            "AiWritingToolRequest.Grammar(tool=${tool.name}, textCharacters=${sourceText.length})"
    }

    data class Translation(
        override val sourceText: String,
        val targetLanguage: AiLanguageLabel,
        val sourceLanguage: AiLanguageLabel? = null,
    ) : AiWritingToolRequest {
        init {
            requireSourceText(sourceText)
        }

        override val tool: AiWritingTool get() = AiWritingTool.TRANSLATION

        override fun toString(): String =
            "AiWritingToolRequest.Translation(tool=${tool.name}, " +
                "textCharacters=${sourceText.length}, targetLanguage=$targetLanguage, " +
                "sourceLanguage=$sourceLanguage)"
    }

    companion object {
        const val MAX_SOURCE_TEXT_CHARS: Int = 200_000

        private fun requireSourceText(text: String) {
            require(text.isNotBlank()) { "source text must not be blank" }
            require(text.length <= MAX_SOURCE_TEXT_CHARS) {
                "source text must be at most $MAX_SOURCE_TEXT_CHARS characters"
            }
        }
    }
}

/** Why a writing or translation request failed before any provider attempt. */
enum class AiWritingToolFailureReason {
    ROUTING_FAILURE,
    GUARDRAIL_STORAGE_FAILURE,
    PREVIEW_FAILURE,
    CREDENTIAL_REVEAL_FAILURE,
}

/**
 * Typed outcome of building a privacy-safe preview without revealing credentials, consuming
 * counters or calling a provider. Callers can display the preview before [AiWritingToolService.execute].
 */
sealed interface AiWritingToolPreviewResult {
    data class Ready(val preview: AiRequestPreview) : AiWritingToolPreviewResult

    data class NotConfigured(val tool: AiWritingTool) : AiWritingToolPreviewResult

    data class Failed(
        val reason: AiWritingToolFailureReason,
        val message: String,
    ) : AiWritingToolPreviewResult {
        init {
            requireGuardrailMessage(message)
        }
    }
}

/**
 * Typed outcome of executing a writing or translation request.
 *
 * [Completed] returns the provider's suggestion verbatim with the actual provider/model that
 * answered; it never applies the suggestion. [ConfirmationRequired], [Rejected], [NotConfigured]
 * and [Failed] happen before any credential reveal, budget consumption or provider call.
 * [ProviderFailed] and [Unsupported] happen after an approved attempt consumed one request.
 */
sealed interface AiWritingToolResult {
    data class Completed(
        val tool: AiWritingTool,
        val preview: AiRequestPreview,
        val suggestedText: String,
        val respondedProviderId: AiProviderId,
        val respondedModelId: AiModelId,
        val finishReason: AiFinishReason,
        val usage: AiTokenUsage,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiWritingToolResult {
        init {
            require(suggestedText.length <= AiGenerationResponse.MAX_RESPONSE_CHARS) {
                "suggested text must be at most ${AiGenerationResponse.MAX_RESPONSE_CHARS} characters"
            }
        }

        /** True only when the provider answered with the exact provider and model requested. */
        val routeMatched: Boolean
            get() = respondedProviderId == preview.providerId && respondedModelId == preview.modelId

        override fun toString(): String =
            "AiWritingToolResult.Completed(tool=$tool, providerId=${respondedProviderId.value}, " +
                "modelId=${respondedModelId.value}, suggestedCharacters=${suggestedText.length}, " +
                "finishReason=$finishReason, usage=$usage, updatedCounters=$updatedCounters)"
    }

    data class ConfirmationRequired(
        val preview: AiRequestPreview,
    ) : AiWritingToolResult

    data class Rejected(
        val preview: AiRequestPreview,
        val reason: AiGuardrailRejectionReason,
        val message: String,
    ) : AiWritingToolResult {
        init {
            requireGuardrailMessage(message)
        }
    }

    data class NotConfigured(
        val tool: AiWritingTool,
    ) : AiWritingToolResult

    data class Failed(
        val reason: AiWritingToolFailureReason,
        val message: String,
        val preview: AiRequestPreview? = null,
    ) : AiWritingToolResult {
        init {
            requireGuardrailMessage(message)
        }
    }

    data class ProviderFailed(
        val preview: AiRequestPreview,
        val error: AiProviderError,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiWritingToolResult

    data class Unsupported(
        val preview: AiRequestPreview,
        val missingCapabilities: Set<AiCapability>,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiWritingToolResult {
        init {
            require(missingCapabilities.isNotEmpty()) {
                "missingCapabilities must not be empty"
            }
        }
    }
}
