package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiCapability
import com.universaldocumentstudio.app.domain.ai.AiCatalogModel
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogOrigin
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogSnapshot
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogState
import com.universaldocumentstudio.app.domain.ai.AiModelId
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class AiModelCatalogEnvelope(
    val version: Int = AiModelCatalogCodec.CURRENT_VERSION,
    val providers: List<StoredProviderCatalog> = emptyList(),
)

@Serializable
internal data class StoredProviderCatalog(
    val providerId: String,
    val snapshot: StoredModelCatalogSnapshot? = null,
    val userEnteredModels: List<String> = emptyList(),
    val favorites: List<String> = emptyList(),
    val recentlyUsed: List<String> = emptyList(),
) {
    /** Converts to domain state; throws [IllegalArgumentException] when stored data is invalid. */
    fun toDomain(): AiModelCatalogState {
        val provider = AiProviderId(providerId)
        val parsedFavorites = favorites.map { AiModelId(it) }
        if (parsedFavorites.distinct().size != parsedFavorites.size) {
            throw IllegalArgumentException("duplicate favorite model id")
        }
        return AiModelCatalogState(
            providerId = provider,
            snapshot = snapshot?.toDomain(provider),
            userEnteredModels = userEnteredModels.map { AiModelId(it) },
            favorites = parsedFavorites.toSet(),
            recentlyUsed = recentlyUsed.map { AiModelId(it) },
        )
    }
}

@Serializable
internal data class StoredModelCatalogSnapshot(
    val apiVersion: String? = null,
    val models: List<StoredCatalogModel> = emptyList(),
    val fetchedAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
) {
    fun toDomain(provider: AiProviderId): AiModelCatalogSnapshot = AiModelCatalogSnapshot(
        providerId = provider,
        apiVersion = apiVersion,
        models = models.map { it.toDomain() },
        fetchedAtEpochMillis = fetchedAtEpochMillis,
        expiresAtEpochMillis = expiresAtEpochMillis,
    )
}

@Serializable
internal data class StoredCatalogModel(
    val modelId: String,
    val displayName: String? = null,
    val capabilities: List<String>? = null,
) {
    fun toDomain(): AiCatalogModel {
        val parsedCapabilities = capabilities?.map { name ->
            AiCapability.entries.firstOrNull { it.name == name }
                ?: throw IllegalArgumentException("unknown capability")
        }
        if (parsedCapabilities != null && parsedCapabilities.distinct().size != parsedCapabilities.size) {
            throw IllegalArgumentException("duplicate capability")
        }
        return AiCatalogModel(
            modelId = AiModelId(modelId),
            displayName = displayName,
            capabilities = parsedCapabilities?.toSet(),
            origin = AiModelCatalogOrigin.DISCOVERED,
        )
    }
}

/**
 * Versioned JSON envelope for the non-secret model catalog cache.
 *
 * Encoding sorts providers, favorites and declared capability names for deterministic files.
 * Decoding returns `null` for blank, malformed, unsupported-version or structurally invalid data
 * so the store fails closed to empty state instead of returning a partial or invented catalog.
 * Unknown JSON fields are ignored for forward compatibility.
 */
internal object AiModelCatalogCodec {
    const val CURRENT_VERSION: Int = 1
    const val MAX_FILE_BYTES: Long = 2L * 1024L * 1024L

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(states: Collection<AiModelCatalogState>): String {
        val providers = states
            .sortedBy { it.providerId.value }
            .map { state ->
                StoredProviderCatalog(
                    providerId = state.providerId.value,
                    snapshot = state.snapshot?.toStored(),
                    userEnteredModels = state.userEnteredModels.map { it.value },
                    favorites = state.favorites.map { it.value }.sorted(),
                    recentlyUsed = state.recentlyUsed.map { it.value },
                )
            }
        return json.encodeToString(
            AiModelCatalogEnvelope.serializer(),
            AiModelCatalogEnvelope(providers = providers),
        )
    }

    fun decode(raw: String): List<AiModelCatalogState>? {
        if (raw.isBlank()) return null
        val envelope = try {
            json.decodeFromString(AiModelCatalogEnvelope.serializer(), raw)
        } catch (error: SerializationException) {
            return null
        } catch (error: IllegalArgumentException) {
            return null
        }
        if (envelope.version != CURRENT_VERSION) return null
        val states = ArrayList<AiModelCatalogState>(envelope.providers.size)
        for (stored in envelope.providers) {
            val state = try {
                stored.toDomain()
            } catch (error: IllegalArgumentException) {
                return null
            }
            states += state
        }
        if (states.map { it.providerId }.toSet().size != states.size) return null
        return states
    }

    private fun AiModelCatalogSnapshot.toStored(): StoredModelCatalogSnapshot =
        StoredModelCatalogSnapshot(
            apiVersion = apiVersion,
            models = models.map { model ->
                StoredCatalogModel(
                    modelId = model.modelId.value,
                    displayName = model.displayName,
                    capabilities = model.capabilities?.map { it.name }?.sorted(),
                )
            },
            fetchedAtEpochMillis = fetchedAtEpochMillis,
            expiresAtEpochMillis = expiresAtEpochMillis,
        )
}
