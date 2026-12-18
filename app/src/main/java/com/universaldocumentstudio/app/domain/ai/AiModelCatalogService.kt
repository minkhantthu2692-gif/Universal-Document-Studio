package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Compose-free catalog coordinator for discovery, cache state, favorites and user-entered models.
 *
 * The service resolves only the exact requested provider adapter from [registry]. It calls a
 * provider's [AiModelDiscoverySource] only when the adapter exists, its descriptor advertises
 * model discovery and the adapter implements the discovery boundary. It never falls back to a
 * built-in catalog or another provider. A failed or unsupported refresh leaves the previous cached
 * snapshot and user metadata unchanged. Cancellation from a discovery source propagates.
 */
class AiModelCatalogService(
    private val registry: AiProviderRegistry,
    private val store: AiModelCatalogStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val cacheTtlMillis: Long = DEFAULT_CACHE_TTL_MILLIS,
) {
    init {
        require(cacheTtlMillis in 1L..MAX_CACHE_TTL_MILLIS) {
            "cacheTtlMillis must be 1-$MAX_CACHE_TTL_MILLIS"
        }
    }

    private val mutex = Mutex()

    /** Reads the current cached state for [providerId]; absent or unreadable storage is empty. */
    suspend fun state(providerId: AiProviderId): AiModelCatalogState = store.read(providerId)

    /** Returns the cached snapshot for [providerId], including a stale one, without refreshing. */
    suspend fun cachedSnapshot(providerId: AiProviderId): AiModelCatalogSnapshot? =
        store.read(providerId).snapshot

    /** True when [snapshot] has reached its expiry instant at the current service clock. */
    fun isExpired(snapshot: AiModelCatalogSnapshot): Boolean = snapshot.isExpiredAt(clock())

    /**
     * Fetches the provider's model catalog through its discovery source and caches it.
     *
     * The credential must belong to [providerId]. Missing registration or a credential mismatch
     * returns a typed failure. A provider without discovery support returns [Unsupported]. A
     * provider failure is passed through unchanged. A successful snapshot uses the service clock
     * and TTL and replaces only the cached snapshot, preserving favorites, recently used models and
     * user-entered model IDs.
     */
    suspend fun refresh(
        providerId: AiProviderId,
        auth: AiProviderAuth,
    ): AiModelCatalogRefreshResult {
        if (auth.providerId != providerId) {
            return AiModelCatalogRefreshResult.Failure(
                AiProviderError(
                    AiProviderErrorKind.INVALID_REQUEST,
                    "Credential does not belong to this provider",
                ),
            )
        }
        val adapter = registry.adapterFor(providerId)
            ?: return AiModelCatalogRefreshResult.Failure(
                AiProviderError(AiProviderErrorKind.INVALID_REQUEST, "Provider is not registered"),
            )
        if (!adapter.descriptor.supportsModelDiscovery) {
            return AiModelCatalogRefreshResult.Unsupported(providerId)
        }
        val source = adapter as? AiModelDiscoverySource
            ?: return AiModelCatalogRefreshResult.Unsupported(providerId)
        val discovered = when (val result = source.discoverModels(auth)) {
            is AiModelDiscoveryResult.Success -> result
            AiModelDiscoveryResult.Unsupported -> return AiModelCatalogRefreshResult.Unsupported(providerId)
            is AiModelDiscoveryResult.Failure -> return AiModelCatalogRefreshResult.Failure(result.error)
        }
        val now = clock()
        if (now < 0L) {
            return AiModelCatalogRefreshResult.Failure(
                AiProviderError(AiProviderErrorKind.UNKNOWN, "Clock is invalid"),
            )
        }
        val expiresAt = try {
            Math.addExact(now, cacheTtlMillis)
        } catch (error: ArithmeticException) {
            return AiModelCatalogRefreshResult.Failure(
                AiProviderError(AiProviderErrorKind.UNKNOWN, "Clock is invalid"),
            )
        }
        val snapshot = AiModelCatalogSnapshot(
            providerId = providerId,
            apiVersion = discovered.apiVersion,
            models = discovered.models,
            fetchedAtEpochMillis = now,
            expiresAtEpochMillis = expiresAt,
        )
        val cached = mutex.withLock {
            val current = store.read(providerId)
            store.write(current.copy(snapshot = snapshot))
        }
        return AiModelCatalogRefreshResult.Refreshed(snapshot, cached)
    }

    /** Adds a user-entered model ID for a provider without discovery or unlisted models. */
    suspend fun addUserEnteredModel(
        providerId: AiProviderId,
        modelId: AiModelId,
    ): AiModelCatalogUpdateResult = update(providerId) { state ->
        val known = state.userEnteredModels.contains(modelId) ||
            state.snapshot?.models?.any { it.modelId == modelId } == true
        when {
            known -> state
            state.userEnteredModels.size >= AiModelCatalogState.MAX_USER_ENTERED_MODELS -> null
            else -> state.copy(userEnteredModels = state.userEnteredModels + modelId)
        }
    }

    /** Removes a user-entered model ID; removing an absent ID is a successful no-op. */
    suspend fun removeUserEnteredModel(
        providerId: AiProviderId,
        modelId: AiModelId,
    ): AiModelCatalogUpdateResult = update(providerId) { state ->
        if (modelId in state.userEnteredModels) {
            state.copy(userEnteredModels = state.userEnteredModels - modelId)
        } else {
            state
        }
    }

    /** Marks or unmarks [modelId] as a favorite for the provider catalog. */
    suspend fun setFavorite(
        providerId: AiProviderId,
        modelId: AiModelId,
        favorite: Boolean,
    ): AiModelCatalogUpdateResult = update(providerId) { state ->
        if (favorite) {
            when {
                modelId in state.favorites -> state
                state.favorites.size >= AiModelCatalogState.MAX_FAVORITES -> null
                else -> state.copy(favorites = state.favorites + modelId)
            }
        } else if (modelId in state.favorites) {
            state.copy(favorites = state.favorites - modelId)
        } else {
            state
        }
    }

    /** Moves [modelId] to the front of the bounded recently-used list. */
    suspend fun recordModelUse(
        providerId: AiProviderId,
        modelId: AiModelId,
    ): AiModelCatalogUpdateResult = update(providerId) { state ->
        val next = (listOf(modelId) + state.recentlyUsed.filterNot { it == modelId })
            .take(AiModelCatalogState.MAX_RECENTLY_USED)
        if (next == state.recentlyUsed) state else state.copy(recentlyUsed = next)
    }

    /**
     * Applies [transform] to the stored state. A `null` result reports a limit failure; an unchanged
     * state is returned without a write.
     */
    private suspend fun update(
        providerId: AiProviderId,
        transform: (AiModelCatalogState) -> AiModelCatalogState?,
    ): AiModelCatalogUpdateResult = mutex.withLock {
        val current = store.read(providerId)
        val updated = transform(current)
            ?: return@withLock AiModelCatalogUpdateResult.Failed(
                AiModelCatalogUpdateFailureReason.LIMIT_REACHED,
                "Model catalog limit reached",
            )
        if (updated == current) {
            return@withLock AiModelCatalogUpdateResult.Updated(current)
        }
        if (!store.write(updated)) {
            return@withLock AiModelCatalogUpdateResult.Failed(
                AiModelCatalogUpdateFailureReason.STORAGE_FAILURE,
                "Could not save model catalog",
            )
        }
        AiModelCatalogUpdateResult.Updated(updated)
    }

    companion object {
        const val DEFAULT_CACHE_TTL_MILLIS: Long = 24L * 60L * 60L * 1_000L
        const val MAX_CACHE_TTL_MILLIS: Long = 30L * 24L * 60L * 60L * 1_000L
    }
}
