package com.universaldocumentstudio.app.domain.ai

/** Selected element kinds supported by AI assistance, each mapped to its routing task kind. */
enum class AiElementAssistanceTool(val taskKind: AiTaskKind) {
    FIGURE(AiTaskKind.FIGURE_ASSISTANCE),
    TABLE(AiTaskKind.TABLE_ASSISTANCE),
    CHART(AiTaskKind.CHART_ASSISTANCE),
}

/**
 * One assistance request over a selected figure, table or chart element.
 *
 * [image] may be a selected element image within [AiInputPart.Image] limits. [contextText] may
 * carry selected element text/data (table text, chart labels/data or figure context) verbatim up
 * to [MAX_CONTEXT_TEXT_CHARS] characters. Figure requests require an image; every request requires
 * at least one of image or context text. No document is loaded implicitly and [toString] reports
 * only metadata, never element text or image bytes.
 */
data class AiElementAssistanceRequest(
    val tool: AiElementAssistanceTool,
    val image: AiInputPart.Image? = null,
    val contextText: String? = null,
) {
    init {
        require(tool != AiElementAssistanceTool.FIGURE || image != null) {
            "figure assistance requires a selected image"
        }
        require(image != null || contextText != null) {
            "element assistance requires an image or text context"
        }
        require(
            contextText == null ||
                (contextText.isNotBlank() && contextText.length <= MAX_CONTEXT_TEXT_CHARS),
        ) {
            "context text must be non-blank and at most $MAX_CONTEXT_TEXT_CHARS characters"
        }
    }

    /**
     * Capabilities an adapter needs for this request: `TEXT` and `STRUCTURED_OUTPUT`, plus
     * `VISION` when a selected image is attached.
     */
    fun requiredCapabilities(): Set<AiCapability> {
        val required = linkedSetOf(AiCapability.TEXT, AiCapability.STRUCTURED_OUTPUT)
        if (image != null) required += AiCapability.VISION
        return required
    }

    override fun toString(): String =
        "AiElementAssistanceRequest(tool=$tool, image=${image?.toString() ?: "none"}, " +
            "contextCharacters=${contextText?.length ?: 0})"

    companion object {
        const val MAX_CONTEXT_TEXT_CHARS: Int = 50_000
    }
}

/**
 * One reviewable suggestion returned by element assistance.
 *
 * Suggestions are proposals for human review only and are never applied automatically.
 * [toString] reports only its length so generated element content is not logged accidentally.
 */
data class AiElementAssistanceSuggestion(val text: String) {
    init {
        require(text.isNotBlank()) { "suggestion text must not be blank" }
        require(text.length <= MAX_TEXT_CHARS) {
            "suggestion text must be at most $MAX_TEXT_CHARS characters"
        }
    }

    override fun toString(): String = "AiElementAssistanceSuggestion(textCharacters=${text.length})"

    companion object {
        const val MAX_TEXT_CHARS: Int = 1_000
    }
}

/** Why element assistance failed before any provider attempt. */
enum class AiElementAssistanceFailureReason {
    ROUTING_FAILURE,
    GUARDRAIL_STORAGE_FAILURE,
    PREVIEW_FAILURE,
    PROVIDER_UNSUPPORTED,
    CREDENTIAL_REVEAL_FAILURE,
}

/** Why a provider's structured element-assistance reply was rejected instead of surfaced. */
enum class AiElementAssistanceResponseFailureReason {
    MALFORMED_JSON,
    EMPTY_SUMMARY,
    SUMMARY_TOO_LONG,
    TOO_MANY_SUGGESTIONS,
    EMPTY_SUGGESTION,
    SUGGESTION_TOO_LONG,
    DUPLICATE_SUGGESTION,
}

/**
 * Typed outcome of building a privacy-safe preview without revealing credentials, consuming
 * counters or calling a provider.
 */
sealed interface AiElementAssistancePreviewResult {
    data class Ready(val preview: AiRequestPreview) : AiElementAssistancePreviewResult

    data object NotConfigured : AiElementAssistancePreviewResult

    data class Failed(
        val reason: AiElementAssistanceFailureReason,
        val message: String,
    ) : AiElementAssistancePreviewResult {
        init {
            requireGuardrailMessage(message)
        }
    }
}

/**
 * Typed outcome of executing a figure/table/chart assistance request.
 *
 * [Completed] carries the provider's summary and suggestions for human review only; nothing is
 * applied to the document. [ConfirmationRequired], [Rejected], [NotConfigured] and [Failed]
 * happen before any credential reveal, budget consumption or provider call. [ProviderFailed],
 * [Unsupported] and [InvalidResponse] happen after an approved attempt consumed one request.
 */
sealed interface AiElementAssistanceResult {
    data class Completed(
        val preview: AiRequestPreview,
        val summary: String,
        val suggestions: List<AiElementAssistanceSuggestion>,
        val respondedProviderId: AiProviderId,
        val respondedModelId: AiModelId,
        val finishReason: AiFinishReason,
        val usage: AiTokenUsage,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiElementAssistanceResult {
        init {
            require(summary.isNotBlank()) { "summary must not be blank" }
            require(summary.length <= MAX_SUMMARY_CHARS) {
                "summary must be at most $MAX_SUMMARY_CHARS characters"
            }
            require(suggestions.size <= MAX_SUGGESTIONS) {
                "at most $MAX_SUGGESTIONS suggestions are allowed"
            }
            require(suggestions.map { it.text }.distinct().size == suggestions.size) {
                "suggestions must not contain duplicates"
            }
        }

        /** True only when the provider answered with the exact provider and model requested. */
        val routeMatched: Boolean
            get() = respondedProviderId == preview.providerId && respondedModelId == preview.modelId

        override fun toString(): String =
            "AiElementAssistanceResult.Completed(providerId=${respondedProviderId.value}, " +
                "modelId=${respondedModelId.value}, summaryCharacters=${summary.length}, " +
                "suggestions=${suggestions.size}, finishReason=$finishReason, usage=$usage, " +
                "updatedCounters=$updatedCounters)"
    }

    data class ConfirmationRequired(
        val preview: AiRequestPreview,
    ) : AiElementAssistanceResult

    data class Rejected(
        val preview: AiRequestPreview,
        val reason: AiGuardrailRejectionReason,
        val message: String,
    ) : AiElementAssistanceResult {
        init {
            requireGuardrailMessage(message)
        }
    }

    data object NotConfigured : AiElementAssistanceResult

    data class Failed(
        val reason: AiElementAssistanceFailureReason,
        val message: String,
        val preview: AiRequestPreview? = null,
    ) : AiElementAssistanceResult {
        init {
            requireGuardrailMessage(message)
        }
    }

    data class ProviderFailed(
        val preview: AiRequestPreview,
        val error: AiProviderError,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiElementAssistanceResult

    data class Unsupported(
        val preview: AiRequestPreview,
        val missingCapabilities: Set<AiCapability>,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiElementAssistanceResult {
        init {
            require(missingCapabilities.isNotEmpty()) {
                "missingCapabilities must not be empty"
            }
        }
    }

    data class InvalidResponse(
        val preview: AiRequestPreview,
        val reason: AiElementAssistanceResponseFailureReason,
        val message: String,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiElementAssistanceResult {
        init {
            requireGuardrailMessage(message)
        }
    }

    companion object {
        const val MAX_SUMMARY_CHARS: Int = 4_000
        const val MAX_SUGGESTIONS: Int = 5
    }
}
