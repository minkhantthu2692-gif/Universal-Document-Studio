package com.universaldocumentstudio.app.domain.ai

/** Bounded generation settings for one provider request. */
data class AiGenerationParameters(
    val maxOutputTokens: Int,
    val temperature: Double? = null,
) {
    init {
        require(maxOutputTokens in 1..MAX_OUTPUT_TOKENS) {
            "maxOutputTokens must be 1-$MAX_OUTPUT_TOKENS"
        }
        require(
            temperature == null ||
                (temperature.isFinite() && temperature in 0.0..MAX_TEMPERATURE),
        ) {
            "temperature must be finite and within 0.0-$MAX_TEMPERATURE"
        }
    }

    companion object {
        const val MAX_OUTPUT_TOKENS: Int = 100_000
        const val MAX_TEMPERATURE: Double = 2.0
    }
}

/**
 * Credential reference passed to one adapter call.
 *
 * The secret comes from [ApiKeyVault] at call time and is never persisted or logged by the
 * adapter contract. [toString] is redacted so logging a request cannot expose the key.
 */
data class AiProviderAuth(
    val credentialId: ApiKeyCredentialId,
    val providerId: AiProviderId,
    val secret: ApiKeySecret,
) {
    override fun toString(): String =
        "AiProviderAuth(credentialId=${credentialId.value}, providerId=${providerId.value}, " +
            "secret=***)"
}

/**
 * One provider-neutral generation request.
 *
 * The caller supplies the exact provider, model and credential; adapters must not substitute a
 * different provider or model. Conversation and content sizes are bounded so an accidental
 * unbounded document cannot be handed to an adapter. [requiredCapabilities] derives the
 * capabilities the content needs (excluding `STREAMING`, which is added by a streaming call).
 */
data class AiGenerationRequest(
    val auth: AiProviderAuth,
    val modelId: AiModelId,
    val messages: List<AiMessage>,
    val parameters: AiGenerationParameters,
    val responseFormat: AiResponseFormat = AiResponseFormat.Text,
    val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
    init {
        require(messages.isNotEmpty()) { "messages must not be empty" }
        require(messages.size <= MAX_MESSAGES) { "at most $MAX_MESSAGES messages are allowed" }
        require(timeoutMillis in MIN_TIMEOUT_MILLIS..MAX_TIMEOUT_MILLIS) {
            "timeoutMillis must be $MIN_TIMEOUT_MILLIS-$MAX_TIMEOUT_MILLIS"
        }
        var textChars = 0L
        var imageBytes = 0L
        for (message in messages) {
            for (part in message.parts) {
                when (part) {
                    is AiInputPart.Text -> textChars += part.text.length
                    is AiInputPart.Image -> imageBytes += part.sizeBytes
                }
            }
        }
        require(textChars <= MAX_TOTAL_TEXT_CHARS) {
            "request text must be at most $MAX_TOTAL_TEXT_CHARS characters"
        }
        require(imageBytes <= MAX_TOTAL_IMAGE_BYTES) {
            "request images must be at most $MAX_TOTAL_IMAGE_BYTES bytes"
        }
    }

    /**
     * Capabilities this request needs from a generation adapter: always `TEXT`, plus `VISION`
     * when any image part is present and `STRUCTURED_OUTPUT` for a JSON-schema response format.
     * `STREAMING` is only required by [AiProviderAdapter.stream].
     */
    fun requiredCapabilities(): Set<AiCapability> {
        val required = linkedSetOf(AiCapability.TEXT)
        if (messages.any { message -> message.parts.any { it is AiInputPart.Image } }) {
            required += AiCapability.VISION
        }
        if (responseFormat is AiResponseFormat.JsonSchema) {
            required += AiCapability.STRUCTURED_OUTPUT
        }
        return required
    }

    companion object {
        const val MAX_MESSAGES: Int = 512
        const val MAX_TOTAL_TEXT_CHARS: Long = 8_000_000L
        const val MAX_TOTAL_IMAGE_BYTES: Long = 32L * 1024L * 1024L
        const val MIN_TIMEOUT_MILLIS: Long = 1_000L
        const val MAX_TIMEOUT_MILLIS: Long = 600_000L
        const val DEFAULT_TIMEOUT_MILLIS: Long = 60_000L
    }
}

/**
 * Complete provider reply.
 *
 * [providerId] and [modelId] report who answered. If a provider answers with a different model
 * than requested, this record shows the actual model instead of hiding the substitution.
 * [text] is returned verbatim and bounded; structured replies stay JSON text that the caller
 * must validate.
 */
data class AiGenerationResponse(
    val providerId: AiProviderId,
    val modelId: AiModelId,
    val text: String,
    val finishReason: AiFinishReason,
    val usage: AiTokenUsage = AiTokenUsage.Unknown,
) {
    init {
        require(text.length <= MAX_RESPONSE_CHARS) {
            "response text must be at most $MAX_RESPONSE_CHARS characters"
        }
    }

    companion object {
        const val MAX_RESPONSE_CHARS: Int = 4_000_000
    }
}

/** Typed outcome of a non-streaming generation call. */
sealed interface AiGenerationResult {
    data class Success(val response: AiGenerationResponse) : AiGenerationResult

    /** The adapter does not advertise one or more capabilities the request needs. */
    data class Unsupported(val missingCapabilities: Set<AiCapability>) : AiGenerationResult {
        init {
            require(missingCapabilities.isNotEmpty()) {
                "missingCapabilities must not be empty"
            }
        }
    }

    data class Failure(val error: AiProviderError) : AiGenerationResult
}

/**
 * Event emitted by a streaming generation call.
 *
 * A stream emits zero or more [TextDelta] events and then exactly one terminal event:
 * [Completed], [Failed] or [Unsupported]. Cancellation propagates as `CancellationException`
 * instead of a terminal event.
 */
sealed interface AiStreamEvent {
    data class TextDelta(val text: String) : AiStreamEvent {
        init {
            require(text.isNotEmpty()) { "text delta must not be empty" }
            require(text.length <= AiGenerationResponse.MAX_RESPONSE_CHARS) {
                "text delta must be at most ${AiGenerationResponse.MAX_RESPONSE_CHARS} characters"
            }
        }
    }

    data class Completed(val response: AiGenerationResponse) : AiStreamEvent

    data class Unsupported(val missingCapabilities: Set<AiCapability>) : AiStreamEvent {
        init {
            require(missingCapabilities.isNotEmpty()) {
                "missingCapabilities must not be empty"
            }
        }
    }

    data class Failed(val error: AiProviderError) : AiStreamEvent
}
