package com.universaldocumentstudio.app.domain.ai

/**
 * Kind of document content an AI request can include.
 *
 * Scopes are explicit and metadata-only: they describe how much content is selected without
 * carrying document text, bytes or prompts, so previews can be displayed and logged safely.
 */
enum class AiContentScopeKind {
    SELECTED_TEXT,
    SELECTED_ELEMENT,
    CURRENT_PAGE,
    EXCERPTS,
    FULL_DOCUMENT,
    IMAGE,
    VISION_CONTENT,
    ;

    /** Whether this scope kind itself describes image/vision input. */
    val isImageKind: Boolean
        get() = this == IMAGE || this == VISION_CONTENT
}

/**
 * Bounded, metadata-only description of one content scope that will be sent.
 *
 * No document text, prompt text, image bytes or secrets are stored here: only counts, byte sizes
 * and bounded 0-based page numbers. A scope must describe at least some content.
 */
data class AiContentScope(
    val kind: AiContentScopeKind,
    val itemCount: Int,
    val textCharacters: Int = 0,
    val imageCount: Int = 0,
    val imageBytes: Long = 0L,
    val pageNumbers: List<Int> = emptyList(),
) {
    init {
        require(itemCount in 1..MAX_ITEMS) { "itemCount must be 1-$MAX_ITEMS" }
        require(textCharacters in 0..MAX_TEXT_CHARACTERS) {
            "textCharacters must be 0-$MAX_TEXT_CHARACTERS"
        }
        require(imageCount in 0..MAX_IMAGES) { "imageCount must be 0-$MAX_IMAGES" }
        require(imageBytes in 0L..MAX_IMAGE_BYTES) { "imageBytes must be 0-$MAX_IMAGE_BYTES" }
        require((imageCount == 0) == (imageBytes == 0L)) {
            "imageBytes must be positive exactly when images are present"
        }
        require(!kind.isImageKind || imageCount >= 1) {
            "image scope kinds require at least one image"
        }
        require(textCharacters > 0 || imageCount > 0) {
            "a content scope must describe text or image content"
        }
        require(pageNumbers.size <= MAX_PAGES) { "pageNumbers must contain at most $MAX_PAGES entries" }
        require(pageNumbers.all { it >= 0 }) { "pageNumbers must not be negative" }
        require(pageNumbers == pageNumbers.sorted().distinct()) {
            "pageNumbers must be sorted and unique"
        }
    }

    /** True when this scope includes document text characters. */
    val includesDocumentText: Boolean
        get() = textCharacters > 0 || !kind.isImageKind

    /** True when this scope includes image or vision content. */
    val includesImageContent: Boolean
        get() = imageCount > 0 || kind.isImageKind

    /** Full-document and image/vision scopes are privacy-sensitive and need confirmation. */
    val isPrivacySensitive: Boolean
        get() = kind == AiContentScopeKind.FULL_DOCUMENT || includesImageContent

    /** Builds a privacy-safe summary that contains counts and page numbers only. */
    fun summary(): AiScopeSummary = AiScopeSummary(
        kind = kind,
        itemCount = itemCount,
        textCharacters = textCharacters,
        imageCount = imageCount,
        imageBytes = imageBytes,
        pageNumbers = pageNumbers,
        includesDocumentText = includesDocumentText,
        includesImageContent = includesImageContent,
        privacySensitive = isPrivacySensitive,
    )

    override fun toString(): String =
        "AiContentScope(kind=$kind, itemCount=$itemCount, textCharacters=$textCharacters, " +
            "imageCount=$imageCount, imageBytes=$imageBytes, pageNumbers=$pageNumbers)"

    companion object {
        const val MAX_ITEMS: Int = 10_000
        const val MAX_TEXT_CHARACTERS: Int = AiGenerationRequest.MAX_TOTAL_TEXT_CHARS.toInt()
        const val MAX_IMAGES: Int = 1_000
        const val MAX_IMAGE_BYTES: Long = AiGenerationRequest.MAX_TOTAL_IMAGE_BYTES
        const val MAX_PAGES: Int = 500
    }
}

/**
 * Privacy-safe formatting of one content scope.
 *
 * [format] is deterministic, bounded and contains only enum names, counts and page numbers. It
 * never contains document text or secrets.
 */
data class AiScopeSummary(
    val kind: AiContentScopeKind,
    val itemCount: Int,
    val textCharacters: Int,
    val imageCount: Int,
    val imageBytes: Long,
    val pageNumbers: List<Int>,
    val includesDocumentText: Boolean,
    val includesImageContent: Boolean,
    val privacySensitive: Boolean,
) {
    fun format(): String = buildString {
        append(kind.name)
        append(": items=").append(itemCount)
        if (textCharacters > 0) append(", characters=").append(textCharacters)
        if (imageCount > 0) append(", images=").append(imageCount)
        if (imageBytes > 0) append(", imageBytes=").append(imageBytes)
        if (pageNumbers.isNotEmpty()) append(", pages=").append(pageNumbers.joinToString(","))
        if (privacySensitive) append(" [privacy-sensitive]")
    }

    override fun toString(): String = format()
}

/**
 * How an input-context estimate was derived. Estimates are generic character heuristics and never
 * claim a provider-specific tokenizer.
 */
enum class AiContextEstimateMethod {
    CHARACTER_HEURISTIC,
}

/**
 * Preflight input-context estimate.
 *
 * [Unknown] is explicit when no generic estimate is possible (for example image-only content).
 * [CharacterBased] estimates text tokens only with a documented non-provider heuristic; image
 * token cost is never estimated and [imageContentUnestimated] records that limit.
 */
sealed interface AiContextEstimate {
    data object Unknown : AiContextEstimate

    data class CharacterBased(
        val textCharacters: Int,
        val estimatedTextTokens: Long,
        val imageCount: Int,
        val imageContentUnestimated: Boolean,
        val method: AiContextEstimateMethod = AiContextEstimateMethod.CHARACTER_HEURISTIC,
    ) : AiContextEstimate {
        init {
            require(textCharacters in 1..AiRequestPreview.MAX_TOTAL_TEXT_CHARACTERS) {
                "textCharacters must be 1-${AiRequestPreview.MAX_TOTAL_TEXT_CHARACTERS}"
            }
            require(estimatedTextTokens in 1..MAX_ESTIMATED_TOKENS) {
                "estimatedTextTokens must be 1-$MAX_ESTIMATED_TOKENS"
            }
            require(imageCount in 0..AiRequestPreview.MAX_TOTAL_IMAGE_COUNT) {
                "imageCount must be 0-${AiRequestPreview.MAX_TOTAL_IMAGE_COUNT}"
            }
            require(!imageContentUnestimated || imageCount > 0) {
                "imageContentUnestimated requires image content"
            }
            require(method == AiContextEstimateMethod.CHARACTER_HEURISTIC) {
                "only the character heuristic is supported"
            }
        }

        companion object {
            const val MAX_ESTIMATED_TOKENS: Long = 1_000_000_000L
        }
    }
}

/**
 * Generic preflight context estimator.
 *
 * It divides text characters by [CHARACTERS_PER_ESTIMATED_TOKEN] (rounding up) and labels the
 * result a heuristic. It does not approximate image tokens and returns [AiContextEstimate.Unknown]
 * when only image content is present.
 */
object AiContextEstimator {
    const val CHARACTERS_PER_ESTIMATED_TOKEN: Int = 4

    fun estimate(scopes: List<AiContentScope>, promptCharacters: Int): AiContextEstimate {
        require(promptCharacters in 0..AiRequestPreview.MAX_TOTAL_TEXT_CHARACTERS) {
            "promptCharacters must be 0-${AiRequestPreview.MAX_TOTAL_TEXT_CHARACTERS}"
        }
        val textTotal = promptCharacters.toLong() + scopes.sumOf { it.textCharacters.toLong() }
        require(textTotal <= AiRequestPreview.MAX_TOTAL_TEXT_CHARACTERS) {
            "total text characters exceed ${AiRequestPreview.MAX_TOTAL_TEXT_CHARACTERS}"
        }
        val imageTotal = scopes.sumOf { it.imageCount.toLong() }
        require(imageTotal <= AiRequestPreview.MAX_TOTAL_IMAGE_COUNT) {
            "total image count exceeds ${AiRequestPreview.MAX_TOTAL_IMAGE_COUNT}"
        }
        if (textTotal == 0L) return AiContextEstimate.Unknown
        val tokens = (textTotal + CHARACTERS_PER_ESTIMATED_TOKEN - 1) / CHARACTERS_PER_ESTIMATED_TOKEN
        return AiContextEstimate.CharacterBased(
            textCharacters = textTotal.toInt(),
            estimatedTextTokens = tokens,
            imageCount = imageTotal.toInt(),
            imageContentUnestimated = imageTotal > 0L,
        )
    }
}

/**
 * Provider context window limit.
 *
 * [Unknown] is explicit and is never guessed from a model name, catalog entry or provider.
 */
sealed interface AiContextLimit {
    data object Unknown : AiContextLimit

    data class Known(val maxInputTokens: Long) : AiContextLimit {
        init {
            require(maxInputTokens in 1..MAX_INPUT_TOKENS) {
                "maxInputTokens must be 1-$MAX_INPUT_TOKENS"
            }
        }

        companion object {
            const val MAX_INPUT_TOKENS: Long = 100_000_000L
        }
    }
}

/** Why a preflight context check could not be completed. */
enum class AiContextCheckUnknownReason {
    ESTIMATE_UNKNOWN,
    CONTEXT_LIMIT_UNKNOWN,
    BOTH_UNKNOWN,
    IMAGE_CONTENT_UNESTIMATED,
}

/** Typed result of comparing a context estimate with a provider limit. */
sealed interface AiContextCheck {
    data class WithinLimit(
        val estimatedTextTokens: Long,
        val maxInputTokens: Long,
    ) : AiContextCheck

    data class ExceedsLimit(
        val estimatedTextTokens: Long,
        val maxInputTokens: Long,
    ) : AiContextCheck

    /**
     * The fit could not be confirmed. Callers must keep this state explicit instead of treating
     * it as within limit.
     */
    data class NotChecked(val reason: AiContextCheckUnknownReason) : AiContextCheck
}

/** Compares a context estimate and provider limit without fabricating missing values. */
object AiContextPreflight {
    fun check(estimate: AiContextEstimate, limit: AiContextLimit): AiContextCheck {
        val knownLimit = limit as? AiContextLimit.Known
        return when (estimate) {
            AiContextEstimate.Unknown -> when (limit) {
                AiContextLimit.Unknown -> AiContextCheck.NotChecked(
                    AiContextCheckUnknownReason.BOTH_UNKNOWN,
                )
                is AiContextLimit.Known -> AiContextCheck.NotChecked(
                    AiContextCheckUnknownReason.ESTIMATE_UNKNOWN,
                )
            }

            is AiContextEstimate.CharacterBased -> when (knownLimit) {
                null -> AiContextCheck.NotChecked(AiContextCheckUnknownReason.CONTEXT_LIMIT_UNKNOWN)
                else -> when {
                    estimate.estimatedTextTokens > knownLimit.maxInputTokens ->
                        AiContextCheck.ExceedsLimit(
                            estimatedTextTokens = estimate.estimatedTextTokens,
                            maxInputTokens = knownLimit.maxInputTokens,
                        )
                    estimate.imageContentUnestimated -> AiContextCheck.NotChecked(
                        AiContextCheckUnknownReason.IMAGE_CONTENT_UNESTIMATED,
                    )
                    else -> AiContextCheck.WithinLimit(
                        estimatedTextTokens = estimate.estimatedTextTokens,
                        maxInputTokens = knownLimit.maxInputTokens,
                    )
                }
            }
        }
    }
}

/** Why a request preview requires explicit user confirmation before transfer. */
enum class AiConfirmationReason {
    FULL_DOCUMENT_SCOPE,
    IMAGE_OR_VISION_CONTENT,
    LARGE_CONTEXT,
    LARGE_OUTPUT,
}

/** Typed reasons a request preview cannot be built. */
enum class AiPreviewFailureReason {
    NO_CONTENT_SCOPE,
    SCOPE_LIMIT_EXCEEDED,
    DUPLICATE_SCOPE_KIND,
    CONTENT_TOO_LARGE,
    OUTPUT_TOKEN_LIMIT_EXCEEDED,
}

/** Typed outcome of building a request preview. */
sealed interface AiRequestPreviewResult {
    data class Built(val preview: AiRequestPreview) : AiRequestPreviewResult

    data class Failed(
        val reason: AiPreviewFailureReason,
        val message: String,
    ) : AiRequestPreviewResult {
        init {
            requireGuardrailMessage(message)
        }
    }
}

/**
 * Complete, privacy-safe preview of an AI request before any content is transferred.
 *
 * It carries only scope metadata, the caller-visible provider/model/credential identity, the
 * generic context estimate and explicit unknown states, the effective output-token limit and the
 * confirmation reasons derived from policy. It never stores document text, prompt text or secrets.
 */
data class AiRequestPreview(
    val taskKind: AiTaskKind,
    val providerId: AiProviderId,
    val modelId: AiModelId,
    val credentialId: ApiKeyCredentialId,
    val credentialLabel: String,
    val scopes: List<AiContentScope>,
    val promptCharacters: Int,
    val contextEstimate: AiContextEstimate,
    val contextLimit: AiContextLimit,
    val contextCheck: AiContextCheck,
    val maxOutputTokens: Int,
    val confirmationReasons: Set<AiConfirmationReason>,
) {
    init {
        require(scopes.isNotEmpty()) { "scopes must not be empty" }
        require(scopes.size <= MAX_SCOPES) { "at most $MAX_SCOPES scopes are allowed" }
        require(scopes.map { it.kind }.distinct().size == scopes.size) {
            "scopes must have unique kinds"
        }
        require(ApiKeyValidation.normalizeLabel(credentialLabel) == credentialLabel) {
            "credentialLabel must be a trimmed 1-${ApiKeyValidation.MAX_LABEL_LENGTH} character printable label"
        }
        require(promptCharacters in 0..MAX_TOTAL_TEXT_CHARACTERS) {
            "promptCharacters must be 0-$MAX_TOTAL_TEXT_CHARACTERS"
        }
        val totalText = promptCharacters.toLong() + scopes.sumOf { it.textCharacters.toLong() }
        require(totalText <= MAX_TOTAL_TEXT_CHARACTERS) {
            "total text characters exceed $MAX_TOTAL_TEXT_CHARACTERS"
        }
        val totalImages = scopes.sumOf { it.imageCount.toLong() }
        require(totalImages <= MAX_TOTAL_IMAGE_COUNT) {
            "total image count exceeds $MAX_TOTAL_IMAGE_COUNT"
        }
        require(maxOutputTokens in 1..AiGenerationParameters.MAX_OUTPUT_TOKENS) {
            "maxOutputTokens must be 1-${AiGenerationParameters.MAX_OUTPUT_TOKENS}"
        }
        val expectedEstimate = AiContextEstimator.estimate(scopes, promptCharacters)
        require(contextEstimate == expectedEstimate) {
            "contextEstimate must match scopes and prompt"
        }
        require(contextCheck == AiContextPreflight.check(contextEstimate, contextLimit)) {
            "contextCheck must match context estimate and limit"
        }
        val expectedReasons = requiredConfirmationReasons(
            scopes = scopes,
            totalTextCharacters = totalText,
            estimate = contextEstimate,
            maxOutputTokens = maxOutputTokens,
        )
        require(confirmationReasons == expectedReasons) {
            "confirmationReasons must match the guardrail policy"
        }
    }

    /** True when at least one confirmation reason must be acknowledged before transfer. */
    val requiresConfirmation: Boolean get() = confirmationReasons.isNotEmpty()

    /** Total text characters in scopes plus any prompt text. */
    val totalTextCharacters: Long
        get() = promptCharacters.toLong() + scopes.sumOf { it.textCharacters.toLong() }

    val totalImageCount: Int get() = scopes.sumOf { it.imageCount }
    val totalImageBytes: Long get() = scopes.sumOf { it.imageBytes }

    val includesFullDocument: Boolean
        get() = scopes.any { it.kind == AiContentScopeKind.FULL_DOCUMENT }

    val includesImageContent: Boolean
        get() = scopes.any { it.includesImageContent }

    /** Privacy-safe summaries for every scope in declaration order. */
    val scopeSummaries: List<AiScopeSummary> get() = scopes.map { it.summary() }

    /** Joins [scopeSummaries] into a single bounded, content-free description. */
    fun formattedScopeSummary(): String = scopeSummaries.joinToString("; ") { it.format() }

    override fun toString(): String =
        "AiRequestPreview(taskKind=$taskKind, providerId=${providerId.value}, " +
            "modelId=${modelId.value}, credentialId=${credentialId.value}, " +
            "scopes=[${formattedScopeSummary()}], contextCheck=$contextCheck, " +
            "maxOutputTokens=$maxOutputTokens, requiresConfirmation=$requiresConfirmation, " +
            "confirmationReasons=$confirmationReasons)"

    companion object {
        const val MAX_SCOPES: Int = 7
        const val MAX_TOTAL_TEXT_CHARACTERS: Int =
            AiGenerationRequest.MAX_TOTAL_TEXT_CHARS.toInt()
        const val MAX_TOTAL_IMAGE_COUNT: Int = 10_000

        /**
         * Derives the confirmation reasons from scope shape and policy thresholds. It never
         * depends on document text, only on counts and scope kinds.
         */
        fun requiredConfirmationReasons(
            scopes: List<AiContentScope>,
            totalTextCharacters: Long,
            estimate: AiContextEstimate,
            maxOutputTokens: Int,
        ): Set<AiConfirmationReason> {
            val reasons = linkedSetOf<AiConfirmationReason>()
            if (scopes.any { it.kind == AiContentScopeKind.FULL_DOCUMENT }) {
                reasons += AiConfirmationReason.FULL_DOCUMENT_SCOPE
            }
            if (scopes.any { it.includesImageContent }) {
                reasons += AiConfirmationReason.IMAGE_OR_VISION_CONTENT
            }
            val estimatedTokens = (estimate as? AiContextEstimate.CharacterBased)?.estimatedTextTokens
            if ((estimatedTokens != null &&
                    estimatedTokens >= AiUsageGuardrailPolicy.LARGE_CONTEXT_ESTIMATED_TOKENS) ||
                totalTextCharacters >= AiUsageGuardrailPolicy.LARGE_CONTEXT_CHARACTERS
            ) {
                reasons += AiConfirmationReason.LARGE_CONTEXT
            }
            if (maxOutputTokens > AiUsageGuardrailPolicy.LARGE_OUTPUT_TOKENS) {
                reasons += AiConfirmationReason.LARGE_OUTPUT
            }
            return reasons
        }
    }
}

/**
 * Input describing the request a caller wants to preview.
 *
 * [scopes] may be empty or contain duplicate kinds so the builder can return a typed failure.
 * [requestedOutputTokens] defaults to the configured maximum when `null`; [contextLimit] stays
 * [AiContextLimit.Unknown] unless the caller has real provider metadata.
 */
data class AiRequestPreviewRequest(
    val taskKind: AiTaskKind,
    val providerId: AiProviderId,
    val modelId: AiModelId,
    val credentialId: ApiKeyCredentialId,
    val credentialLabel: String,
    val scopes: List<AiContentScope>,
    val promptCharacters: Int = 0,
    val contextLimit: AiContextLimit = AiContextLimit.Unknown,
    val requestedOutputTokens: Int? = null,
) {
    init {
        require(ApiKeyValidation.normalizeLabel(credentialLabel) == credentialLabel) {
            "credentialLabel must be a trimmed 1-${ApiKeyValidation.MAX_LABEL_LENGTH} character printable label"
        }
        require(promptCharacters in 0..AiRequestPreview.MAX_TOTAL_TEXT_CHARACTERS) {
            "promptCharacters must be 0-${AiRequestPreview.MAX_TOTAL_TEXT_CHARACTERS}"
        }
        require(scopes.size <= MAX_INPUT_SCOPES) {
            "at most $MAX_INPUT_SCOPES input scopes are accepted"
        }
        require(
            requestedOutputTokens == null ||
                requestedOutputTokens in 1..AiGenerationParameters.MAX_OUTPUT_TOKENS,
        ) {
            "requestedOutputTokens must be 1-${AiGenerationParameters.MAX_OUTPUT_TOKENS}"
        }
    }

    companion object {
        const val MAX_INPUT_SCOPES: Int = 64
    }
}

/**
 * Builds a validated [AiRequestPreview] from a preview request and guardrail settings.
 *
 * The builder rejects empty content scopes, duplicate scope kinds, oversized content and output
 * requests above the configured maximum with typed failures. It canonicalizes scope order by
 * kind so the preview is deterministic.
 */
object AiRequestPreviewBuilder {
    fun build(
        request: AiRequestPreviewRequest,
        settings: AiUsageGuardrailSettings,
    ): AiRequestPreviewResult {
        if (request.scopes.isEmpty()) {
            return AiRequestPreviewResult.Failed(
                AiPreviewFailureReason.NO_CONTENT_SCOPE,
                "Request has no content scope",
            )
        }
        if (request.scopes.size > AiRequestPreview.MAX_SCOPES) {
            return AiRequestPreviewResult.Failed(
                AiPreviewFailureReason.SCOPE_LIMIT_EXCEEDED,
                "Request has more than ${AiRequestPreview.MAX_SCOPES} content scopes",
            )
        }
        if (request.scopes.map { it.kind }.distinct().size != request.scopes.size) {
            return AiRequestPreviewResult.Failed(
                AiPreviewFailureReason.DUPLICATE_SCOPE_KIND,
                "Request contains duplicate content scope kinds",
            )
        }
        val totalText = request.promptCharacters.toLong() +
            request.scopes.sumOf { it.textCharacters.toLong() }
        val totalImages = request.scopes.sumOf { it.imageCount.toLong() }
        if (totalText > AiRequestPreview.MAX_TOTAL_TEXT_CHARACTERS ||
            totalImages > AiRequestPreview.MAX_TOTAL_IMAGE_COUNT
        ) {
            return AiRequestPreviewResult.Failed(
                AiPreviewFailureReason.CONTENT_TOO_LARGE,
                "Request content exceeds preview limits",
            )
        }
        val maxOutputTokens = request.requestedOutputTokens ?: settings.maxOutputTokens
        if (maxOutputTokens > settings.maxOutputTokens) {
            return AiRequestPreviewResult.Failed(
                AiPreviewFailureReason.OUTPUT_TOKEN_LIMIT_EXCEEDED,
                "Requested output tokens exceed the configured maximum",
            )
        }
        val canonicalScopes = request.scopes.sortedBy { it.kind.ordinal }
        val estimate = AiContextEstimator.estimate(canonicalScopes, request.promptCharacters)
        val check = AiContextPreflight.check(estimate, request.contextLimit)
        val reasons = AiRequestPreview.requiredConfirmationReasons(
            scopes = canonicalScopes,
            totalTextCharacters = totalText,
            estimate = estimate,
            maxOutputTokens = maxOutputTokens,
        )
        return AiRequestPreviewResult.Built(
            AiRequestPreview(
                taskKind = request.taskKind,
                providerId = request.providerId,
                modelId = request.modelId,
                credentialId = request.credentialId,
                credentialLabel = request.credentialLabel,
                scopes = canonicalScopes,
                promptCharacters = request.promptCharacters,
                contextEstimate = estimate,
                contextLimit = request.contextLimit,
                contextCheck = check,
                maxOutputTokens = maxOutputTokens,
                confirmationReasons = reasons,
            ),
        )
    }
}
