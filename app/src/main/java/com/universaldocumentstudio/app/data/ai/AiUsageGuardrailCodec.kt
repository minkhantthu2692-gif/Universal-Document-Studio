package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
internal data class AiUsageGuardrailEnvelope(
    val version: Int,
    val maxOutputTokens: Int,
    val sessionRequestBudget: Int? = null,
    val dailyRequestBudget: Int? = null,
)

/**
 * Versioned JSON envelope for usage guardrail settings.
 *
 * Only the output-token maximum and optional session/daily budgets are stored; no credentials,
 * secrets or document content exist in this format. Decoding returns `null` for blank, malformed,
 * missing or unsupported-version data and for out-of-range values so callers fail closed. Unknown
 * JSON fields are ignored for forward compatibility.
 */
internal object AiUsageGuardrailCodec {
    const val CURRENT_VERSION: Int = 1
    const val MAX_FILE_BYTES: Long = 16L * 1024L

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(settings: AiUsageGuardrailSettings): String = json.encodeToString(
        AiUsageGuardrailEnvelope.serializer(),
        AiUsageGuardrailEnvelope(
            version = CURRENT_VERSION,
            maxOutputTokens = settings.maxOutputTokens,
            sessionRequestBudget = settings.sessionRequestBudget,
            dailyRequestBudget = settings.dailyRequestBudget,
        ),
    )

    fun decode(raw: String): AiUsageGuardrailSettings? {
        if (raw.isBlank()) return null
        val envelope = try {
            json.decodeFromString(AiUsageGuardrailEnvelope.serializer(), raw)
        } catch (error: SerializationException) {
            return null
        } catch (error: IllegalArgumentException) {
            return null
        }
        if (envelope.version != CURRENT_VERSION) return null
        return try {
            AiUsageGuardrailSettings(
                maxOutputTokens = envelope.maxOutputTokens,
                sessionRequestBudget = envelope.sessionRequestBudget,
                dailyRequestBudget = envelope.dailyRequestBudget,
            )
        } catch (error: IllegalArgumentException) {
            null
        }
    }
}
