package com.universaldocumentstudio.app.domain.ai

/**
 * Identifier of one supplied document excerpt used to ground document Q&A citations.
 *
 * Identifiers are caller-supplied printable ASCII tokens. They are returned as citation
 * references only and are never interpreted as content, ordering or provider metadata.
 */
data class AiDocumentExcerptId(val value: String) {
    init {
        require(value.length in 1..MAX_LENGTH) {
            "excerpt id must be 1-$MAX_LENGTH characters"
        }
        require(PATTERN.matches(value)) {
            "excerpt id must contain only ASCII letters, digits, '.', '_' or '-' and start alphanumerically"
        }
    }

    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH: Int = 64
        private val PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
    }
}

/**
 * One supplied document excerpt for a Q&A request.
 *
 * [text] is kept verbatim after non-blank/bounds validation; [pageNumber] is an optional 0-based
 * source page number. The generated `toString` reports only metadata so logging cannot expose
 * document text.
 */
data class AiDocumentExcerpt(
    val excerptId: AiDocumentExcerptId,
    val text: String,
    val pageNumber: Int? = null,
) {
    init {
        require(text.isNotBlank()) { "excerpt text must not be blank" }
        require(text.length <= MAX_EXCERPT_TEXT_CHARS) {
            "excerpt text must be at most $MAX_EXCERPT_TEXT_CHARS characters"
        }
        require(pageNumber == null || pageNumber in 0..MAX_PAGE_NUMBER) {
            "pageNumber must be 0-$MAX_PAGE_NUMBER"
        }
    }

    override fun toString(): String =
        "AiDocumentExcerpt(excerptId=$excerptId, textCharacters=${text.length}, " +
            "pageNumber=$pageNumber)"

    companion object {
        const val MAX_EXCERPT_TEXT_CHARS: Int = 50_000
        const val MAX_PAGE_NUMBER: Int = 1_000_000
    }
}

/**
 * One document Q&A request over explicit excerpts and a question.
 *
 * Only caller-supplied excerpts are sent; no document or page is loaded implicitly and no
 * retrieval is performed. [question] and excerpt text stay verbatim after non-blank/bounds
 * validation. Excerpt IDs must be unique and total excerpt text is bounded. [toString] reports
 * only counts and page numbers, never question or document text.
 */
data class AiDocumentQaRequest(
    val question: String,
    val excerpts: List<AiDocumentExcerpt>,
) {
    init {
        require(question.isNotBlank()) { "question must not be blank" }
        require(question.length <= MAX_QUESTION_CHARS) {
            "question must be at most $MAX_QUESTION_CHARS characters"
        }
        require(excerpts.isNotEmpty()) { "at least one document excerpt is required" }
        require(excerpts.size <= MAX_EXCERPTS) {
            "at most $MAX_EXCERPTS excerpts are allowed"
        }
        require(excerpts.map { it.excerptId }.distinct().size == excerpts.size) {
            "excerpt IDs must be unique"
        }
        require(totalExcerptCharacters <= MAX_TOTAL_EXCERPT_CHARS) {
            "total excerpt text must be at most $MAX_TOTAL_EXCERPT_CHARS characters"
        }
    }

    /** Total excerpt text characters; excludes question and formatting overhead. */
    val totalExcerptCharacters: Int
        get() = excerpts.sumOf { it.text.length }

    /** Sorted unique source page numbers present on the excerpts. */
    val pageNumbers: List<Int>
        get() = excerpts.mapNotNull { it.pageNumber }.distinct().sorted()

    override fun toString(): String =
        "AiDocumentQaRequest(questionCharacters=${question.length}, excerpts=${excerpts.size}, " +
            "excerptCharacters=$totalExcerptCharacters, pageNumbers=$pageNumbers)"

    companion object {
        const val MAX_QUESTION_CHARS: Int = 4_000
        const val MAX_EXCERPTS: Int = 50
        const val MAX_TOTAL_EXCERPT_CHARS: Int = 200_000
    }
}

/**
 * One citation validated against a supplied excerpt and mapped back to its source page.
 *
 * A citation never includes excerpt text; callers can resolve [excerptId] against the request
 * they supplied. [pageNumber] is `null` when the cited excerpt had no known page.
 */
data class AiDocumentQaCitation(
    val excerptId: AiDocumentExcerptId,
    val pageNumber: Int? = null,
) {
    init {
        require(pageNumber == null || pageNumber in 0..AiDocumentExcerpt.MAX_PAGE_NUMBER) {
            "pageNumber must be 0-${AiDocumentExcerpt.MAX_PAGE_NUMBER}"
        }
    }
}

/** Why document Q&A failed before any provider attempt. */
enum class AiDocumentQaFailureReason {
    ROUTING_FAILURE,
    GUARDRAIL_STORAGE_FAILURE,
    PREVIEW_FAILURE,
    PROVIDER_UNSUPPORTED,
    CREDENTIAL_REVEAL_FAILURE,
}

/** Why a provider's structured Q&A reply was rejected instead of surfaced. */
enum class AiDocumentQaResponseFailureReason {
    MALFORMED_JSON,
    EMPTY_ANSWER,
    ANSWER_TOO_LONG,
    TOO_MANY_CITATIONS,
    DUPLICATE_CITATION,
    UNKNOWN_CITATION,
}

/**
 * Typed outcome of building a privacy-safe preview without revealing credentials, consuming
 * counters or calling a provider. Callers can display the preview before [AiDocumentQaService.execute].
 */
sealed interface AiDocumentQaPreviewResult {
    data class Ready(val preview: AiRequestPreview) : AiDocumentQaPreviewResult

    data object NotConfigured : AiDocumentQaPreviewResult

    data class Failed(
        val reason: AiDocumentQaFailureReason,
        val message: String,
    ) : AiDocumentQaPreviewResult {
        init {
            requireGuardrailMessage(message)
        }
    }
}

/**
 * Typed outcome of executing a document Q&A request.
 *
 * [Completed] carries the provider's answer and citations that were validated against the
 * supplied excerpt IDs; it never modifies the document. [ConfirmationRequired], [Rejected],
 * [NotConfigured] and [Failed] happen before any credential reveal, budget consumption or
 * provider call. [ProviderFailed], [Unsupported] and [InvalidResponse] happen after an approved
 * attempt consumed one request.
 */
sealed interface AiDocumentQaResult {
    data class Completed(
        val preview: AiRequestPreview,
        val answer: String,
        val citations: List<AiDocumentQaCitation>,
        val respondedProviderId: AiProviderId,
        val respondedModelId: AiModelId,
        val finishReason: AiFinishReason,
        val usage: AiTokenUsage,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiDocumentQaResult {
        init {
            require(answer.isNotBlank()) { "answer must not be blank" }
            require(answer.length <= MAX_ANSWER_CHARS) {
                "answer must be at most $MAX_ANSWER_CHARS characters"
            }
        }

        /** True only when the provider answered with the exact provider and model requested. */
        val routeMatched: Boolean
            get() = respondedProviderId == preview.providerId && respondedModelId == preview.modelId

        override fun toString(): String =
            "AiDocumentQaResult.Completed(providerId=${respondedProviderId.value}, " +
                "modelId=${respondedModelId.value}, answerCharacters=${answer.length}, " +
                "citations=${citations.size}, finishReason=$finishReason, usage=$usage, " +
                "updatedCounters=$updatedCounters)"
    }

    data class ConfirmationRequired(
        val preview: AiRequestPreview,
    ) : AiDocumentQaResult

    data class Rejected(
        val preview: AiRequestPreview,
        val reason: AiGuardrailRejectionReason,
        val message: String,
    ) : AiDocumentQaResult {
        init {
            requireGuardrailMessage(message)
        }
    }

    data object NotConfigured : AiDocumentQaResult

    data class Failed(
        val reason: AiDocumentQaFailureReason,
        val message: String,
        val preview: AiRequestPreview? = null,
    ) : AiDocumentQaResult {
        init {
            requireGuardrailMessage(message)
        }
    }

    data class ProviderFailed(
        val preview: AiRequestPreview,
        val error: AiProviderError,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiDocumentQaResult

    data class Unsupported(
        val preview: AiRequestPreview,
        val missingCapabilities: Set<AiCapability>,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiDocumentQaResult {
        init {
            require(missingCapabilities.isNotEmpty()) {
                "missingCapabilities must not be empty"
            }
        }
    }

    data class InvalidResponse(
        val preview: AiRequestPreview,
        val reason: AiDocumentQaResponseFailureReason,
        val message: String,
        val updatedCounters: AiRequestUsageCounters,
    ) : AiDocumentQaResult {
        init {
            requireGuardrailMessage(message)
        }
    }

    companion object {
        const val MAX_ANSWER_CHARS: Int = 20_000
    }
}
