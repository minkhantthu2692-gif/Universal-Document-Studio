package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiModelCatalogServiceTest {

    @Test
    fun `refresh caches a timestamped snapshot and preserves user metadata`() = runTest {
        val provider = AiProviderId("openai")
        val oldSnapshot = snapshot(fetchedAt = 1_000L, expiresAt = 2_000L)
        val initial = AiModelCatalogState(
            providerId = provider,
            snapshot = oldSnapshot,
            userEnteredModels = listOf(AiModelId("manual-model")),
            favorites = setOf(AiModelId("manual-model")),
            recentlyUsed = listOf(AiModelId("manual-model")),
        )
        val store = FakeCatalogStore(mapOf(provider to initial))
        val adapter = FakeDiscoveryAdapter(
            descriptor = descriptor("openai", supportsModelDiscovery = true),
            discovery = {
                AiModelDiscoveryResult.Success(
                    models = listOf(
                        discoveredModel("gpt-4o", capabilities = setOf(AiCapability.TEXT)),
                        discoveredModel("vision-1", capabilities = setOf(AiCapability.TEXT, AiCapability.VISION)),
                    ),
                    apiVersion = "2024-10-21",
                )
            },
        )
        var now = 10_000L
        val service = AiModelCatalogService(
            registry = AiProviderRegistry(listOf(adapter)),
            store = store,
            clock = { now },
            cacheTtlMillis = 5_000L,
        )

        val credentials = auth("openai")
        val result = service.refresh(provider, credentials)

        assertTrue(result is AiModelCatalogRefreshResult.Refreshed)
        val refreshed = result as AiModelCatalogRefreshResult.Refreshed
        assertTrue(refreshed.cached)
        val expectedSnapshot = AiModelCatalogSnapshot(
            providerId = provider,
            apiVersion = "2024-10-21",
            models = listOf(
                discoveredModel("gpt-4o", capabilities = setOf(AiCapability.TEXT)),
                discoveredModel("vision-1", capabilities = setOf(AiCapability.TEXT, AiCapability.VISION)),
            ),
            fetchedAtEpochMillis = 10_000L,
            expiresAtEpochMillis = 15_000L,
        )
        assertEquals(expectedSnapshot, refreshed.snapshot)
        assertEquals(1, adapter.discoveryCalls)
        assertTrue(credentials === adapter.lastAuth)
        assertEquals(expectedSnapshot, service.cachedSnapshot(provider))
        val stored = service.state(provider)
        assertEquals(listOf(AiModelId("manual-model")), stored.userEnteredModels)
        assertEquals(setOf(AiModelId("manual-model")), stored.favorites)
        assertEquals(listOf(AiModelId("manual-model")), stored.recentlyUsed)
        assertFalse(service.isExpired(expectedSnapshot))
        now = 15_000L
        assertTrue(service.isExpired(expectedSnapshot))
    }

    @Test
    fun `refresh reports unsupported providers without calling discovery or changing cache`() = runTest {
        val provider = AiProviderId("openai")
        val existing = snapshot()
        val store = FakeCatalogStore(mapOf(provider to AiModelCatalogState(provider, existing)))
        val disabledAdapter = FakeDiscoveryAdapter(
            descriptor = descriptor("openai", supportsModelDiscovery = false),
        )
        val disabledService = AiModelCatalogService(
            registry = AiProviderRegistry(listOf(disabledAdapter)),
            store = store,
        )
        assertEquals(
            AiModelCatalogRefreshResult.Unsupported(provider),
            disabledService.refresh(provider, auth("openai")),
        )
        assertEquals(0, disabledAdapter.discoveryCalls)
        assertEquals(0, store.writes)
        assertEquals(existing, store.states[provider]?.snapshot)

        val nonSourceService = AiModelCatalogService(
            registry = AiProviderRegistry(
                listOf(NonDiscoveryAdapter(descriptor("openai", supportsModelDiscovery = true))),
            ),
            store = store,
        )
        assertEquals(
            AiModelCatalogRefreshResult.Unsupported(provider),
            nonSourceService.refresh(provider, auth("openai")),
        )
        assertEquals(0, store.writes)
        assertEquals(existing, store.states[provider]?.snapshot)
    }

    @Test
    fun `refresh passes provider failures through and keeps the previous cache`() = runTest {
        val provider = AiProviderId("openai")
        val existing = snapshot()
        val store = FakeCatalogStore(mapOf(provider to AiModelCatalogState(provider, existing)))
        val error = AiProviderError(AiProviderErrorKind.RATE_LIMITED, "Too many requests")
        val adapter = FakeDiscoveryAdapter(
            descriptor = descriptor("openai", supportsModelDiscovery = true),
            discovery = { AiModelDiscoveryResult.Failure(error) },
        )
        val service = AiModelCatalogService(AiProviderRegistry(listOf(adapter)), store)

        assertEquals(
            AiModelCatalogRefreshResult.Failure(error),
            service.refresh(provider, auth("openai")),
        )
        assertEquals(1, adapter.discoveryCalls)
        assertEquals(0, store.writes)
        assertEquals(existing, service.cachedSnapshot(provider))

        val unsupportedAdapter = FakeDiscoveryAdapter(
            descriptor = descriptor("openai", supportsModelDiscovery = true),
            discovery = { AiModelDiscoveryResult.Unsupported },
        )
        val unsupportedService = AiModelCatalogService(
            AiProviderRegistry(listOf(unsupportedAdapter)),
            store,
        )
        assertEquals(
            AiModelCatalogRefreshResult.Unsupported(provider),
            unsupportedService.refresh(provider, auth("openai")),
        )
        assertEquals(existing, unsupportedService.cachedSnapshot(provider))
    }

    @Test
    fun `refresh rejects unregistered providers and mismatched credentials`() = runTest {
        val openai = AiProviderId("openai")
        val anthropic = AiProviderId("anthropic")
        val adapter = FakeDiscoveryAdapter(descriptor("openai", supportsModelDiscovery = true))
        val store = FakeCatalogStore()
        val service = AiModelCatalogService(AiProviderRegistry(listOf(adapter)), store)

        val unregistered = service.refresh(anthropic, auth("anthropic"))
        assertTrue(unregistered is AiModelCatalogRefreshResult.Failure)
        assertEquals(
            AiProviderErrorKind.INVALID_REQUEST,
            (unregistered as AiModelCatalogRefreshResult.Failure).error.kind,
        )

        val mismatch = service.refresh(openai, auth("anthropic"))
        assertTrue(mismatch is AiModelCatalogRefreshResult.Failure)
        assertEquals(
            AiProviderErrorKind.INVALID_REQUEST,
            (mismatch as AiModelCatalogRefreshResult.Failure).error.kind,
        )
        assertEquals(0, adapter.discoveryCalls)
        assertEquals(0, store.writes)
    }

    @Test
    fun `refresh reports uncached success honestly and rejects an invalid clock`() = runTest {
        val provider = AiProviderId("openai")
        val existing = snapshot()
        val store = FakeCatalogStore(mapOf(provider to AiModelCatalogState(provider, existing)))
        store.failWrites = true
        val adapter = FakeDiscoveryAdapter(descriptor("openai", supportsModelDiscovery = true))
        var now = 10_000L
        val service = AiModelCatalogService(
            registry = AiProviderRegistry(listOf(adapter)),
            store = store,
            clock = { now },
            cacheTtlMillis = 5_000L,
        )

        val uncached = service.refresh(provider, auth("openai"))
        assertTrue(uncached is AiModelCatalogRefreshResult.Refreshed)
        assertFalse((uncached as AiModelCatalogRefreshResult.Refreshed).cached)
        assertEquals(existing, service.cachedSnapshot(provider))

        now = -1L
        val invalidClock = service.refresh(provider, auth("openai"))
        assertTrue(invalidClock is AiModelCatalogRefreshResult.Failure)
        assertEquals(
            AiProviderErrorKind.UNKNOWN,
            (invalidClock as AiModelCatalogRefreshResult.Failure).error.kind,
        )
    }

    @Test
    fun `catalog metadata updates enforce limits and report storage failures`() = runTest {
        val provider = AiProviderId("openai")
        val store = FakeCatalogStore()
        val service = AiModelCatalogService(AiProviderRegistry(emptyList()), store)

        val added = service.addUserEnteredModel(provider, AiModelId("manual-model"))
        assertTrue(added is AiModelCatalogUpdateResult.Updated)
        var state = (added as AiModelCatalogUpdateResult.Updated).state
        assertEquals(listOf(AiModelId("manual-model")), state.userEnteredModels)
        assertTrue(state.query().single().isUserEntered)
        assertEquals(1, store.writes)

        val duplicate = service.addUserEnteredModel(provider, AiModelId("manual-model"))
        assertTrue(duplicate is AiModelCatalogUpdateResult.Updated)
        assertEquals(1, store.writes)

        val favorite = service.setFavorite(provider, AiModelId("manual-model"), true)
        assertTrue(favorite is AiModelCatalogUpdateResult.Updated)
        state = (favorite as AiModelCatalogUpdateResult.Updated).state
        assertEquals(setOf(AiModelId("manual-model")), state.favorites)
        val unfavorite = service.setFavorite(provider, AiModelId("manual-model"), false)
        state = (unfavorite as AiModelCatalogUpdateResult.Updated).state
        assertTrue(state.favorites.isEmpty())

        service.recordModelUse(provider, AiModelId("a"))
        service.recordModelUse(provider, AiModelId("b"))
        val used = service.recordModelUse(provider, AiModelId("a"))
        state = (used as AiModelCatalogUpdateResult.Updated).state
        assertEquals(listOf(AiModelId("a"), AiModelId("b")), state.recentlyUsed)

        val removed = service.removeUserEnteredModel(provider, AiModelId("manual-model"))
        state = (removed as AiModelCatalogUpdateResult.Updated).state
        assertTrue(state.userEnteredModels.isEmpty())
        val removeMissing = service.removeUserEnteredModel(provider, AiModelId("missing"))
        assertTrue(removeMissing is AiModelCatalogUpdateResult.Updated)

        store.failWrites = true
        val failed = service.addUserEnteredModel(provider, AiModelId("manual-2"))
        assertTrue(failed is AiModelCatalogUpdateResult.Failed)
        assertEquals(
            AiModelCatalogUpdateFailureReason.STORAGE_FAILURE,
            (failed as AiModelCatalogUpdateResult.Failed).reason,
        )
        assertTrue(service.state(provider).userEnteredModels.isEmpty())

        val fullUserEntered = AiModelCatalogState(
            providerId = provider,
            userEnteredModels = List(AiModelCatalogState.MAX_USER_ENTERED_MODELS) {
                AiModelId("manual-$it")
            },
        )
        val fullFavorites = AiModelCatalogState(
            providerId = provider,
            favorites = List(AiModelCatalogState.MAX_FAVORITES) { AiModelId("fav-$it") }.toSet(),
        )
        val fullRecent = AiModelCatalogState(
            providerId = provider,
            recentlyUsed = List(AiModelCatalogState.MAX_RECENTLY_USED) {
                AiModelId("recent-$it")
            },
        )
        store.failWrites = false
        store.states[provider] = fullUserEntered
        val userLimit = service.addUserEnteredModel(provider, AiModelId("one-more"))
        assertEquals(
            AiModelCatalogUpdateFailureReason.LIMIT_REACHED,
            (userLimit as AiModelCatalogUpdateResult.Failed).reason,
        )
        store.states[provider] = fullFavorites
        val favoriteLimit = service.setFavorite(provider, AiModelId("one-more"), true)
        assertEquals(
            AiModelCatalogUpdateFailureReason.LIMIT_REACHED,
            (favoriteLimit as AiModelCatalogUpdateResult.Failed).reason,
        )
        store.states[provider] = fullRecent
        val recent = service.recordModelUse(provider, AiModelId("newest"))
        state = (recent as AiModelCatalogUpdateResult.Updated).state
        assertEquals(AiModelCatalogState.MAX_RECENTLY_USED, state.recentlyUsed.size)
        assertEquals(AiModelId("newest"), state.recentlyUsed.first())
        assertEquals(AiModelId("recent-48"), state.recentlyUsed.last())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `cancellation propagates from discovery without caching or a typed failure`() = runTest {
        val provider = AiProviderId("openai")
        val adapter = FakeDiscoveryAdapter(
            descriptor = descriptor("openai", supportsModelDiscovery = true),
            discovery = { awaitCancellation() },
        )
        val store = FakeCatalogStore()
        val service = AiModelCatalogService(
            registry = AiProviderRegistry(listOf(adapter)),
            store = store,
            clock = { 1_000L },
            cacheTtlMillis = 5_000L,
        )

        val deferred = async { service.refresh(provider, auth("openai")) }
        runCurrent()
        deferred.cancel()

        assertTrue(deferred.isCancelled)
        val error = runCatching { deferred.await() }.exceptionOrNull()
        assertTrue("Expected CancellationException but got $error", error is CancellationException)
        assertEquals(0, store.writes)
        assertNull(store.states[provider])
    }

    private fun descriptor(
        providerId: String,
        supportsModelDiscovery: Boolean,
    ): AiProviderDescriptor = AiProviderDescriptor(
        providerId = AiProviderId(providerId),
        displayName = providerId.replaceFirstChar { it.uppercase() },
        capabilities = setOf(AiCapability.TEXT),
        supportsModelDiscovery = supportsModelDiscovery,
    )

    private fun auth(providerId: String): AiProviderAuth = AiProviderAuth(
        credentialId = ApiKeyCredentialId("cred-1"),
        providerId = AiProviderId(providerId),
        secret = ApiKeySecret.of("sk-test-secret-0123456789"),
    )

    private fun discoveredModel(
        modelId: String,
        capabilities: Set<AiCapability>? = null,
    ): AiCatalogModel = AiCatalogModel(
        modelId = AiModelId(modelId),
        capabilities = capabilities,
    )

    private fun snapshot(
        fetchedAt: Long = 1_000L,
        expiresAt: Long = 2_000L,
    ): AiModelCatalogSnapshot = AiModelCatalogSnapshot(
        providerId = AiProviderId("openai"),
        apiVersion = "v1",
        models = listOf(discoveredModel("old-model")),
        fetchedAtEpochMillis = fetchedAt,
        expiresAtEpochMillis = expiresAt,
    )

    private class FakeCatalogStore(
        initial: Map<AiProviderId, AiModelCatalogState> = emptyMap(),
    ) : AiModelCatalogStore {
        val states: MutableMap<AiProviderId, AiModelCatalogState> = initial.toMutableMap()
        var failWrites: Boolean = false
        var writes: Int = 0
            private set

        override suspend fun read(providerId: AiProviderId): AiModelCatalogState =
            states[providerId] ?: AiModelCatalogState(providerId)

        override suspend fun write(state: AiModelCatalogState): Boolean {
            if (failWrites) return false
            writes++
            states[state.providerId] = state
            return true
        }
    }

    private class FakeDiscoveryAdapter(
        override val descriptor: AiProviderDescriptor,
        private val discovery: suspend (AiProviderAuth) -> AiModelDiscoveryResult = {
            AiModelDiscoveryResult.Success(
                models = listOf(AiCatalogModel(AiModelId("gpt-4o"))),
                apiVersion = "2024-10-21",
            )
        },
    ) : AiProviderAdapter, AiModelDiscoverySource {
        var discoveryCalls: Int = 0
            private set
        var lastAuth: AiProviderAuth? = null
            private set

        override suspend fun discoverModels(auth: AiProviderAuth): AiModelDiscoveryResult {
            discoveryCalls++
            lastAuth = auth
            return discovery(auth)
        }

        override suspend fun generate(request: AiGenerationRequest): AiGenerationResult =
            throw AssertionError("Generation is not used by catalog tests")

        override fun stream(request: AiGenerationRequest): Flow<AiStreamEvent> = emptyFlow()
    }

    private class NonDiscoveryAdapter(
        override val descriptor: AiProviderDescriptor,
    ) : AiProviderAdapter {
        override suspend fun generate(request: AiGenerationRequest): AiGenerationResult =
            throw AssertionError("Generation is not used by catalog tests")

        override fun stream(request: AiGenerationRequest): Flow<AiStreamEvent> = emptyFlow()
    }
}
