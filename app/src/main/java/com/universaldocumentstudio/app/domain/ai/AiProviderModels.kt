package com.universaldocumentstudio.app.domain.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * Capability a provider adapter can offer and a request can require.
 *
 * `TEXT` is text-in/text-out generation and is mandatory for every generation adapter.
 * `VISION` adds image input, `STRUCTURED_OUTPUT` adds JSON-schema-constrained replies and
 * `STREAMING` adds incremental text events. Capability sets drive explicit routing; a caller must
 * never silently switch to a provider or model that lacks a required capability.
 */
enum class AiCapability {
    TEXT,
    VISION,
    STRUCTURED_OUTPUT,
    STREAMING,
}

/**
 * Identifier of a provider model, for example `gpt-4o` or `models/gemini-2.5-pro`.
 *
 * Model identifiers are caller-supplied and never validated against a hard-coded catalog.
 * Surrounding whitespace, control characters and non-ASCII characters are rejected instead of
 * being trimmed, so a user-entered identifier is used exactly as given.
 */
data class AiModelId(val value: String) {
    init {
        require(value.length in 1..MAX_LENGTH) { "model id must be 1-$MAX_LENGTH characters" }
        require(value.all { it.code in MIN_CHAR..MAX_CHAR }) {
            "model id must contain only printable ASCII characters without spaces"
        }
    }

    companion object {
        const val MAX_LENGTH: Int = 200
        private const val MIN_CHAR = 0x21
        private const val MAX_CHAR = 0x7E
    }
}

/**
 * Static metadata for one provider adapter.
 *
 * [supportsModelDiscovery] records whether the provider exposes a dynamic model endpoint; catalog
 * fetching and caching belong to P5.3. No display name, endpoint or model list is built in here.
 */
data class AiProviderDescriptor(
    val providerId: AiProviderId,
    val displayName: String,
    val capabilities: Set<AiCapability>,
    val supportsModelDiscovery: Boolean,
) {
    init {
        require(displayName.isNotBlank() && displayName.length <= MAX_DISPLAY_NAME_LENGTH) {
            "displayName must be 1-$MAX_DISPLAY_NAME_LENGTH characters"
        }
        require(displayName.none { it.isISOControl() }) {
            "displayName must not contain control characters"
        }
        require(AiCapability.TEXT in capabilities) {
            "a generation adapter must advertise TEXT capability"
        }
    }

    companion object {
        const val MAX_DISPLAY_NAME_LENGTH: Int = 80
    }
}

/** One piece of message content sent to a provider. */
sealed interface AiInputPart {
    /** UTF-8 text exactly as supplied; content is never trimmed or rewritten by the contract. */
    data class Text(val text: String) : AiInputPart {
        init {
            require(text.isNotEmpty()) { "text part must not be empty" }
            require(text.length <= MAX_TEXT_CHARS) {
                "text part must be at most $MAX_TEXT_CHARS characters"
            }
        }

        companion object {
            const val MAX_TEXT_CHARS: Int = 4_000_000
        }
    }

    /**
     * Inline image content for vision requests.
     *
     * Bytes are copied on construction and on [copyBytes] so callers cannot mutate stored content
     * through the array they passed in. [toString] reports only MIME type and size, never bytes.
     */
    class Image(
        val mimeType: String,
        bytes: ByteArray,
    ) : AiInputPart {
        private val data: ByteArray = bytes.copyOf()

        init {
            require(mimeType in ALLOWED_MIME_TYPES) {
                "mimeType must be one of $ALLOWED_MIME_TYPES"
            }
            require(data.isNotEmpty()) { "image bytes must not be empty" }
            require(data.size <= MAX_IMAGE_BYTES) {
                "image bytes must be at most $MAX_IMAGE_BYTES"
            }
        }

        val sizeBytes: Int get() = data.size

        /** Returns a copy of the image bytes; the caller owns the returned array. */
        fun copyBytes(): ByteArray = data.copyOf()

        override fun equals(other: Any?): Boolean =
            other is Image && mimeType == other.mimeType && data.contentEquals(other.data)

        override fun hashCode(): Int = 31 * mimeType.hashCode() + data.contentHashCode()

        override fun toString(): String = "Image(mimeType=$mimeType, sizeBytes=${data.size})"

        companion object {
            const val MAX_IMAGE_BYTES: Int = 16 * 1024 * 1024
            val ALLOWED_MIME_TYPES: Set<String> = setOf(
                "image/png",
                "image/jpeg",
                "image/webp",
                "image/gif",
            )
        }
    }
}

/** Conversation role of one message. Tool/function roles are not part of this contract. */
enum class AiMessageRole {
    SYSTEM,
    USER,
    ASSISTANT,
}

/** One conversation message with at least one content part. */
data class AiMessage(
    val role: AiMessageRole,
    val parts: List<AiInputPart>,
) {
    init {
        require(parts.isNotEmpty()) { "message must contain at least one part" }
    }
}

/**
 * Requested shape of the model reply.
 *
 * [JsonSchema] asks for structured output constrained by a JSON schema. The schema text is kept
 * verbatim after validating that it is a bounded JSON object; it is never rewritten or completed.
 */
sealed interface AiResponseFormat {
    data object Text : AiResponseFormat

    data class JsonSchema(
        val name: String,
        val schemaJson: String,
        val strict: Boolean = true,
    ) : AiResponseFormat {
        init {
            require(SCHEMA_NAME_PATTERN.matches(name)) {
                "schema name must be 1-64 letters, digits, '_' or '-'"
            }
            require(schemaJson.isNotBlank() && schemaJson.length <= MAX_SCHEMA_CHARS) {
                "schemaJson must be 1-$MAX_SCHEMA_CHARS characters"
            }
            val element = runCatching { Json.parseToJsonElement(schemaJson) }.getOrNull()
            require(element is JsonObject) { "schemaJson must be a JSON object" }
        }

        companion object {
            const val MAX_SCHEMA_CHARS: Int = 64 * 1024
            private val SCHEMA_NAME_PATTERN = Regex("[A-Za-z0-9_-]{1,64}")
        }
    }
}

/** Why the provider stopped generating. [OTHER] covers provider-specific reasons not modeled here. */
enum class AiFinishReason {
    STOP,
    LENGTH,
    CONTENT_FILTER,
    OTHER,
}

/**
 * Token usage reported by the provider.
 *
 * [Unknown] is explicit: when a provider does not return counts, no value is invented or
 * estimated. [Reported.totalTokens] is computed only when both input and output counts are known.
 */
sealed interface AiTokenUsage {
    data object Unknown : AiTokenUsage

    data class Reported(
        val inputTokens: Long? = null,
        val outputTokens: Long? = null,
    ) : AiTokenUsage {
        init {
            require(inputTokens != null || outputTokens != null) {
                "at least one token count must be reported"
            }
            require(inputTokens == null || inputTokens in 0..MAX_TOKENS) {
                "inputTokens must be within 0-$MAX_TOKENS"
            }
            require(outputTokens == null || outputTokens in 0..MAX_TOKENS) {
                "outputTokens must be within 0-$MAX_TOKENS"
            }
        }

        /** Sum of reported input and output tokens, or `null` when only one count is present. */
        val totalTokens: Long?
            get() = if (inputTokens != null && outputTokens != null) {
                inputTokens + outputTokens
            } else {
                null
            }

        companion object {
            const val MAX_TOKENS: Long = 1_000_000_000L
        }
    }
}

/**
 * Typed cause of a provider call failure.
 *
 * Kinds keep authentication, rate limits, quota, model availability, connectivity, timeout and
 * provider outage distinct so later diagnostics (P5.6) and usage protection (P5.7) never
 * fabricate or merge different conditions. [CONTENT_FILTERED] is a policy refusal, not a transport
 * failure. Cancellation is not a failure kind: adapters must propagate `CancellationException`.
 */
enum class AiProviderErrorKind {
    INVALID_REQUEST,
    CAPABILITY_UNSUPPORTED,
    AUTHENTICATION,
    RATE_LIMITED,
    QUOTA_EXCEEDED,
    MODEL_UNAVAILABLE,
    CONTEXT_LIMIT_EXCEEDED,
    CONTENT_FILTERED,
    NETWORK,
    TIMEOUT,
    OUTAGE,
    INVALID_RESPONSE,
    UNKNOWN,
}

/** One typed provider failure. [message] must be short, control-free and never contain secrets. */
data class AiProviderError(
    val kind: AiProviderErrorKind,
    val message: String,
) {
    init {
        require(message.isNotBlank() && message.length <= MAX_MESSAGE_LENGTH) {
            "message must be 1-$MAX_MESSAGE_LENGTH characters"
        }
        require(message.none { it.isISOControl() }) {
            "message must not contain control characters"
        }
    }

    companion object {
        const val MAX_MESSAGE_LENGTH: Int = 300
    }
}
