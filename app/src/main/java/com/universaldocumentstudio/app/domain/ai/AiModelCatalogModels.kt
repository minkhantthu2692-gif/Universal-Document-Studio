package com.universaldocumentstudio.app.domain.ai

/**
 * Origin of one model catalog entry.
 *
 * [DISCOVERED] entries come from a provider's model listing. [USER_ENTERED] entries are a model
 * identifier typed by the user, kept for providers that do not support discovery and for models
 * that a provider does not list. A UI must label user-entered entries as manually entered and
 * must not present them as provider-confirmed models or infer capabilities for them.
 */
enum class AiModelCatalogOrigin {
    DISCOVERED,
    USER_ENTERED,
}

/**
 * One model shown in the catalog of a provider.
 *
 * [capabilities] is `null` when the provider or user did not declare capabilities. `null` means
 * unknown and is never treated as support; an empty set means capabilities were declared and none
 * were reported. [origin] is the display and filtering label; no model list is built in.
 */
data class AiCatalogModel(
    val modelId: AiModelId,
    val displayName: String? = null,
    val capabilities: Set<AiCapability>? = null,
    val origin: AiModelCatalogOrigin = AiModelCatalogOrigin.DISCOVERED,
) {
    init {
        require(
            displayName == null ||
                (displayName.isNotBlank() &&
                    displayName.length <= MAX_DISPLAY_NAME_LENGTH &&
                    displayName.none { it.isISOControl() }),
        ) {
            "displayName must be null or 1-$MAX_DISPLAY_NAME_LENGTH characters without control characters"
        }
        require(
            origin != AiModelCatalogOrigin.USER_ENTERED || capabilities == null,
        ) {
            "user-entered models must not declare capabilities"
        }
    }

    /** True when this entry is a manually entered model identifier. */
    val isUserEntered: Boolean get() = origin == AiModelCatalogOrigin.USER_ENTERED

    companion object {
        const val MAX_DISPLAY_NAME_LENGTH: Int = 80

        /** Creates a labelled manual entry for a user-entered [modelId] with unknown capabilities. */
        fun userEntered(modelId: AiModelId): AiCatalogModel = AiCatalogModel(
            modelId = modelId,
            displayName = null,
            capabilities = null,
            origin = AiModelCatalogOrigin.USER_ENTERED,
        )
    }
}

/** Search and capability filter applied to a catalog. [search] matches model ID or display name. */
data class AiModelCatalogQuery(
    val search: String = "",
    val requiredCapabilities: Set<AiCapability> = emptySet(),
) {
    init {
        require(search.length <= MAX_SEARCH_LENGTH) {
            "search must be at most $MAX_SEARCH_LENGTH characters"
        }
    }

    companion object {
        const val MAX_SEARCH_LENGTH: Int = 200
    }
}

/**
 * Immutable cache record of one provider's discovered model catalog.
 *
 * The record carries the provider id, an optional provider-reported API version, the discovered
 * models and explicit fetch/expiry timestamps. Expiry is informative: the cache never refreshes
 * silently, and a caller must not invent models when a snapshot is stale or discovery fails.
 */
data class AiModelCatalogSnapshot(
    val providerId: AiProviderId,
    val apiVersion: String? = null,
    val models: List<AiCatalogModel>,
    val fetchedAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
) {
    init {
        require(models.size <= MAX_MODELS) { "models must contain at most $MAX_MODELS entries" }
        require(models.all { it.origin == AiModelCatalogOrigin.DISCOVERED }) {
            "snapshot models must be discovered entries"
        }
        require(models.map { it.modelId }.distinct().size == models.size) {
            "snapshot models must have unique model ids"
        }
        require(apiVersion == null || isValidApiVersion(apiVersion)) {
            "apiVersion must be 1-$MAX_API_VERSION_LENGTH characters without control characters"
        }
        require(fetchedAtEpochMillis >= 0L) { "fetchedAtEpochMillis must not be negative" }
        require(expiresAtEpochMillis > fetchedAtEpochMillis) {
            "expiresAtEpochMillis must be after fetchedAtEpochMillis"
        }
    }

    /** True when [nowEpochMillis] is at or after the snapshot expiry instant. */
    fun isExpiredAt(nowEpochMillis: Long): Boolean = nowEpochMillis >= expiresAtEpochMillis

    companion object {
        const val MAX_MODELS: Int = 2_000
        const val MAX_API_VERSION_LENGTH: Int = 80

        fun isValidApiVersion(apiVersion: String): Boolean =
            apiVersion.isNotBlank() &&
                apiVersion.length <= MAX_API_VERSION_LENGTH &&
                apiVersion.none { it.isISOControl() }
    }
}

/**
 * Cached catalog state plus user catalog metadata for exactly one provider.
 *
 * [snapshot] is the last successful discovery, which is kept unchanged when a refresh fails or
 * when discovery is unsupported. [userEnteredModels], [favorites] and [recentlyUsed] are user
 * metadata and may mention model IDs that are absent from the current snapshot. [query] merges
 * discovered and user-entered entries without hiding their origin.
 */
data class AiModelCatalogState(
    val providerId: AiProviderId,
    val snapshot: AiModelCatalogSnapshot? = null,
    val userEnteredModels: List<AiModelId> = emptyList(),
    val favorites: Set<AiModelId> = emptySet(),
    val recentlyUsed: List<AiModelId> = emptyList(),
) {
    init {
        require(snapshot == null || snapshot.providerId == providerId) {
            "snapshot must belong to the state provider"
        }
        require(userEnteredModels.size <= MAX_USER_ENTERED_MODELS) {
            "at most $MAX_USER_ENTERED_MODELS user-entered models are allowed"
        }
        require(userEnteredModels.distinct().size == userEnteredModels.size) {
            "userEnteredModels must not contain duplicates"
        }
        require(favorites.size <= MAX_FAVORITES) { "at most $MAX_FAVORITES favorites are allowed" }
        require(recentlyUsed.size <= MAX_RECENTLY_USED) {
            "at most $MAX_RECENTLY_USED recently used models are allowed"
        }
        require(recentlyUsed.distinct().size == recentlyUsed.size) {
            "recentlyUsed must not contain duplicates"
        }
    }

    val isEmpty: Boolean
        get() = snapshot == null &&
            userEnteredModels.isEmpty() &&
            favorites.isEmpty() &&
            recentlyUsed.isEmpty()

    /**
     * Returns catalog entries matching [query], combining discovered models with labelled
     * user-entered models. A user-entered ID that a discovered snapshot already lists keeps the
     * discovered entry once. Search is a trimmed, case-insensitive substring match on the model ID
     * or display name. A capability filter keeps only entries whose declared capabilities contain
     * every required capability, so unknown or user-entered capabilities never match. Favorites
     * sort first, then recently used models in most-recent-first order, then by model ID.
     */
    fun query(query: AiModelCatalogQuery = AiModelCatalogQuery()): List<AiCatalogModel> {
        val discovered = snapshot?.models.orEmpty()
        val discoveredIds = discovered.mapTo(HashSet()) { it.modelId }
        val manual = userEnteredModels
            .filterNot { it in discoveredIds }
            .map(AiCatalogModel::userEntered)
        val needle = query.search.trim()
        val recentRank = HashMap<AiModelId, Int>()
        for ((index, modelId) in recentlyUsed.withIndex()) {
            recentRank.putIfAbsent(modelId, index)
        }
        return (discovered + manual)
            .asSequence()
            .filter { model ->
                val matchesSearch = needle.isEmpty() ||
                    model.modelId.value.contains(needle, ignoreCase = true) ||
                    model.displayName?.contains(needle, ignoreCase = true) == true
                if (!matchesSearch) return@filter false
                if (query.requiredCapabilities.isEmpty()) return@filter true
                val declared = model.capabilities ?: return@filter false
                declared.containsAll(query.requiredCapabilities)
            }
            .sortedWith(
                compareBy<AiCatalogModel>(
                    { it.modelId !in favorites },
                    { recentRank[it.modelId] ?: Int.MAX_VALUE },
                    { it.modelId.value },
                ),
            )
            .toList()
    }

    companion object {
        const val MAX_USER_ENTERED_MODELS: Int = 100
        const val MAX_FAVORITES: Int = 500
        const val MAX_RECENTLY_USED: Int = 50

        fun empty(providerId: AiProviderId): AiModelCatalogState = AiModelCatalogState(providerId)
    }
}

/**
 * Result of one provider model discovery call.
 *
 * [Success] carries only data reported by the provider; models whose capabilities are not exposed
 * must leave [AiCatalogModel.capabilities] `null`. [Unsupported] means the provider has no model
 * listing endpoint, so the caller may ask the user for a model ID and label it as user-entered.
 * Cancellation propagates as `CancellationException` instead of a typed result.
 */
sealed interface AiModelDiscoveryResult {
    data class Success(
        val models: List<AiCatalogModel>,
        val apiVersion: String? = null,
    ) : AiModelDiscoveryResult {
        init {
            require(models.size <= AiModelCatalogSnapshot.MAX_MODELS) {
                "models must contain at most ${AiModelCatalogSnapshot.MAX_MODELS} entries"
            }
            require(models.all { it.origin == AiModelCatalogOrigin.DISCOVERED }) {
                "discovered models must be discovered entries"
            }
            require(models.map { it.modelId }.distinct().size == models.size) {
                "discovered models must have unique model ids"
            }
            require(
                apiVersion == null || AiModelCatalogSnapshot.isValidApiVersion(apiVersion),
            ) {
                "apiVersion must be 1-${AiModelCatalogSnapshot.MAX_API_VERSION_LENGTH} " +
                    "characters without control characters"
            }
        }
    }

    data object Unsupported : AiModelDiscoveryResult

    data class Failure(val error: AiProviderError) : AiModelDiscoveryResult
}

/**
 * Replaceable provider boundary for dynamic model discovery.
 *
 * A [AiProviderAdapter] implements this interface when its descriptor sets
 * [AiProviderDescriptor.supportsModelDiscovery]. Implementations must query the provider's model
 * listing with the exact [AiProviderAuth] credential, return only models the provider reports, use
 * `Unsupported` when no listing endpoint exists, report typed failures, propagate cancellation,
 * never retry silently and never log credential material.
 */
interface AiModelDiscoverySource {
    suspend fun discoverModels(auth: AiProviderAuth): AiModelDiscoveryResult
}

/** Typed outcome of refreshing a provider catalog through `AiModelCatalogService`. */
sealed interface AiModelCatalogRefreshResult {
    /**
     * Discovery succeeded and [snapshot] was built with the service clock and TTL. [cached] is
     * `false` when the snapshot could not be saved to the catalog store; the previous cached state
     * remains stored and the fresh snapshot is still returned.
     */
    data class Refreshed(
        val snapshot: AiModelCatalogSnapshot,
        val cached: Boolean,
    ) : AiModelCatalogRefreshResult

    /** The provider has no discovery support; the caller may accept a user-entered model ID. */
    data class Unsupported(val providerId: AiProviderId) : AiModelCatalogRefreshResult

    data class Failure(val error: AiProviderError) : AiModelCatalogRefreshResult
}

/** Why a user catalog metadata update did not persist. */
enum class AiModelCatalogUpdateFailureReason {
    STORAGE_FAILURE,
    LIMIT_REACHED,
}

/** Typed outcome of changing favorites, recently used models or user-entered models. */
sealed interface AiModelCatalogUpdateResult {
    data class Updated(val state: AiModelCatalogState) : AiModelCatalogUpdateResult

    data class Failed(
        val reason: AiModelCatalogUpdateFailureReason,
        val message: String,
    ) : AiModelCatalogUpdateResult {
        init {
            require(message.isNotBlank() && message.length <= AiProviderError.MAX_MESSAGE_LENGTH) {
                "message must be 1-${AiProviderError.MAX_MESSAGE_LENGTH} characters"
            }
            require(message.none { it.isISOControl() }) {
                "message must not contain control characters"
            }
        }
    }
}

/**
 * Persistence boundary for per-provider catalog state.
 *
 * [read] returns an empty state for an absent or unreadable record instead of throwing or inventing
 * models. [write] replaces the state for its provider and returns `false` on storage failure.
 */
interface AiModelCatalogStore {
    suspend fun read(providerId: AiProviderId): AiModelCatalogState

    suspend fun write(state: AiModelCatalogState): Boolean
}
