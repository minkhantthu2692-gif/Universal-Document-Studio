package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiModelId
import com.universaldocumentstudio.app.domain.ai.AiModelSelection
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import com.universaldocumentstudio.app.domain.ai.AiRoutingConfiguration
import com.universaldocumentstudio.app.domain.ai.AiTaskKind
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredentialId
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class AiRoutingEnvelope(
    val version: Int,
    val globalDefault: StoredAiModelSelection? = null,
    val taskOverrides: List<StoredTaskOverride> = emptyList(),
)

@Serializable
internal data class StoredAiModelSelection(
    val providerId: String,
    val credentialId: String,
    val modelId: String,
) {
    fun toDomain(): AiModelSelection = AiModelSelection(
        providerId = AiProviderId(providerId),
        modelId = AiModelId(modelId),
        credentialId = ApiKeyCredentialId(credentialId),
    )
}

@Serializable
internal data class StoredTaskOverride(
    val taskKind: String,
    val selection: StoredAiModelSelection,
) {
    fun toDomain(): Pair<AiTaskKind, AiModelSelection> {
        val kind = AiTaskKind.entries.firstOrNull { it.name == taskKind }
            ?: throw IllegalArgumentException("unknown task kind")
        return kind to selection.toDomain()
    }
}

/**
 * Versioned JSON envelope for global AI defaults and per-task overrides.
 *
 * Encoding sorts task overrides by enum order for deterministic files. Decoding returns `null` for
 * blank, malformed, missing or unsupported version, unknown or duplicate task kinds and invalid
 * ids so the store fails closed instead of returning partial or invented configuration. Unknown
 * JSON fields are ignored for forward compatibility. No secret or document content is stored.
 */
internal object AiRoutingCodec {
    const val CURRENT_VERSION: Int = 1
    const val MAX_FILE_BYTES: Long = 64L * 1024L

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(configuration: AiRoutingConfiguration): String {
        val overrides = configuration.taskOverrides.entries
            .sortedBy { it.key.ordinal }
            .map { (taskKind, selection) ->
                StoredTaskOverride(
                    taskKind = taskKind.name,
                    selection = selection.toStored(),
                )
            }
        return json.encodeToString(
            AiRoutingEnvelope.serializer(),
            AiRoutingEnvelope(
                version = CURRENT_VERSION,
                globalDefault = configuration.globalDefault?.toStored(),
                taskOverrides = overrides,
            ),
        )
    }

    fun decode(raw: String): AiRoutingConfiguration? {
        if (raw.isBlank()) return null
        val envelope = try {
            json.decodeFromString(AiRoutingEnvelope.serializer(), raw)
        } catch (error: SerializationException) {
            return null
        } catch (error: IllegalArgumentException) {
            return null
        }
        if (envelope.version != CURRENT_VERSION) return null
        val overrides = LinkedHashMap<AiTaskKind, AiModelSelection>()
        for (stored in envelope.taskOverrides) {
            val (taskKind, selection) = try {
                stored.toDomain()
            } catch (error: IllegalArgumentException) {
                return null
            }
            if (overrides.put(taskKind, selection) != null) return null
        }
        val globalDefault = try {
            envelope.globalDefault?.toDomain()
        } catch (error: IllegalArgumentException) {
            return null
        }
        return AiRoutingConfiguration(
            globalDefault = globalDefault,
            taskOverrides = overrides,
        )
    }

    private fun AiModelSelection.toStored(): StoredAiModelSelection = StoredAiModelSelection(
        providerId = providerId.value,
        credentialId = credentialId.value,
        modelId = modelId.value,
    )
}
