package com.universaldocumentstudio.app.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiModelCatalogModelsTest {

    @Test
    fun `catalog models validate display names and label user entered entries`() {
        val discovered = AiCatalogModel(
            modelId = AiModelId("gpt-4o"),
            displayName = "GPT-4o",
            capabilities = setOf(AiCapability.TEXT, AiCapability.VISION),
        )
        assertEquals(AiModelCatalogOrigin.DISCOVERED, discovered.origin)
        assertFalse(discovered.isUserEntered)

        val manual = AiCatalogModel.userEntered(AiModelId("local-model-v1"))
        assertEquals(AiModelCatalogOrigin.USER_ENTERED, manual.origin)
        assertTrue(manual.isUserEntered)
        assertNull(manual.displayName)
        assertNull(manual.capabilities)
        assertNull(discovered.copy(capabilities = null).capabilities)
        assertEquals(emptySet<AiCapability>(), discovered.copy(capabilities = emptySet()).capabilities)

        listOf("", "   ", "a".repeat(81), "GPT\n4o", "GPT\u00004o").forEach { invalid ->
            assertRejected("Expected display name rejection for '$invalid'") {
                discovered.copy(displayName = invalid)
            }
        }
        assertRejected("User-entered models must not declare capabilities") {
            manual.copy(capabilities = setOf(AiCapability.TEXT))
        }
    }

    @Test
    fun `catalog snapshots validate provider metadata models and timestamps`() {
        val snapshot = snapshot()
        assertFalse(snapshot.isExpiredAt(1_999L))
        assertTrue(snapshot.isExpiredAt(2_000L))
        assertTrue(snapshot.isExpiredAt(2_001L))

        assertRejected("Duplicate models must be rejected") {
            snapshot.copy(models = listOf(model("gpt-4o"), model("gpt-4o")))
        }
        assertRejected("User-entered entries must not be stored in a snapshot") {
            snapshot.copy(models = listOf(AiCatalogModel.userEntered(AiModelId("manual-model"))))
        }
        listOf("", "   ", "v1\n", "v".repeat(81)).forEach { invalid ->
            assertRejected("Expected apiVersion rejection for '$invalid'") {
                snapshot.copy(apiVersion = invalid)
            }
        }
        assertRejected("Negative fetch time must be rejected") {
            snapshot.copy(fetchedAtEpochMillis = -1L)
        }
        assertRejected("Expiry at fetch time must be rejected") {
            snapshot.copy(expiresAtEpochMillis = snapshot.fetchedAtEpochMillis)
        }
        assertRejected("Expiry before fetch time must be rejected") {
            snapshot.copy(expiresAtEpochMillis = snapshot.fetchedAtEpochMillis - 1L)
        }
        assertRejected("Too many models must be rejected") {
            snapshot.copy(
                models = List(AiModelCatalogSnapshot.MAX_MODELS + 1) { index ->
                    model("model-$index")
                },
            )
        }
        AiModelCatalogSnapshot(
            providerId = AiProviderId("openai"),
            apiVersion = null,
            models = emptyList(),
            fetchedAtEpochMillis = 0L,
            expiresAtEpochMillis = 1L,
        )
    }

    @Test
    fun `discovery results accept honest payloads and reject malformed success`() {
        val success = AiModelDiscoveryResult.Success(
            models = listOf(model("gpt-4o"), model("text-1")),
            apiVersion = "2024-10-21",
        )
        assertEquals(2, success.models.size)
        assertEquals(AiModelDiscoveryResult.Unsupported, AiModelDiscoveryResult.Unsupported)
        val failure = AiModelDiscoveryResult.Failure(
            AiProviderError(AiProviderErrorKind.NETWORK, "Offline"),
        )
        assertEquals(AiProviderErrorKind.NETWORK, failure.error.kind)

        assertRejected("Duplicate models must be rejected") {
            AiModelDiscoveryResult.Success(listOf(model("gpt-4o"), model("gpt-4o")))
        }
        assertRejected("User-entered entries must not be reported as discovered") {
            AiModelDiscoveryResult.Success(
                listOf(AiCatalogModel.userEntered(AiModelId("manual-model"))),
            )
        }
        assertRejected("Invalid API version must be rejected") {
            AiModelDiscoveryResult.Success(listOf(model("gpt-4o")), apiVersion = " ")
        }
        assertRejected("Oversized discovery payload must be rejected") {
            AiModelDiscoveryResult.Success(
                List(AiModelCatalogSnapshot.MAX_MODELS + 1) { index -> model("model-$index") },
            )
        }
    }

    @Test
    fun `catalog query filters search and capabilities and orders favorites then recent`() {
        val provider = AiProviderId("openai")
        val snapshot = AiModelCatalogSnapshot(
            providerId = provider,
            apiVersion = "v1",
            models = listOf(
                AiCatalogModel(
                    AiModelId("gpt-4o"),
                    "GPT-4o",
                    setOf(AiCapability.TEXT, AiCapability.VISION),
                ),
                AiCatalogModel(AiModelId("text-1"), "Text One", setOf(AiCapability.TEXT)),
                AiCatalogModel(AiModelId("unknown-model")),
                AiCatalogModel(AiModelId("embed-1"), null, emptySet()),
            ),
            fetchedAtEpochMillis = 1_000L,
            expiresAtEpochMillis = 2_000L,
        )
        val state = AiModelCatalogState(
            providerId = provider,
            snapshot = snapshot,
            userEnteredModels = listOf(AiModelId("gpt-4o"), AiModelId("my-manual-model")),
            favorites = setOf(AiModelId("text-1")),
            recentlyUsed = listOf(AiModelId("unknown-model"), AiModelId("gpt-4o")),
        )

        val all = state.query()
        assertEquals(
            listOf("text-1", "unknown-model", "gpt-4o", "embed-1", "my-manual-model"),
            all.map { it.modelId.value },
        )
        assertEquals(
            AiModelCatalogOrigin.DISCOVERED,
            all.first { it.modelId.value == "gpt-4o" }.origin,
        )
        assertTrue(all.last().isUserEntered)

        assertEquals(
            listOf("text-1", "gpt-4o"),
            state.query(AiModelCatalogQuery(requiredCapabilities = setOf(AiCapability.TEXT)))
                .map { it.modelId.value },
        )
        assertEquals(
            listOf("gpt-4o"),
            state.query(
                AiModelCatalogQuery(
                    requiredCapabilities = setOf(AiCapability.TEXT, AiCapability.VISION),
                ),
            ).map { it.modelId.value },
        )
        assertEquals(
            listOf("gpt-4o"),
            state.query(AiModelCatalogQuery(requiredCapabilities = setOf(AiCapability.VISION)))
                .map { it.modelId.value },
        )
        assertEquals(
            listOf("gpt-4o"),
            state.query(AiModelCatalogQuery(search = "  gpt  ")).map { it.modelId.value },
        )
        assertEquals(
            listOf("text-1"),
            state.query(AiModelCatalogQuery(search = "one")).map { it.modelId.value },
        )
        assertEquals(
            listOf("my-manual-model"),
            state.query(AiModelCatalogQuery(search = "MANUAL")).map { it.modelId.value },
        )
        assertEquals(
            listOf("text-1"),
            state.query(
                AiModelCatalogQuery(search = "1", requiredCapabilities = setOf(AiCapability.TEXT)),
            ).map { it.modelId.value },
        )
    }

    @Test
    fun `catalog state enforces provider match unique lists and bounds`() {
        val provider = AiProviderId("openai")
        assertTrue(AiModelCatalogState.empty(provider).isEmpty)
        val state = AiModelCatalogState(providerId = provider, snapshot = snapshot())
        assertFalse(state.isEmpty)

        assertRejected("Snapshot from another provider must be rejected") {
            state.copy(snapshot = snapshot(providerId = "anthropic"))
        }
        assertRejected("Duplicate user-entered models must be rejected") {
            state.copy(userEnteredModels = listOf(AiModelId("a"), AiModelId("a")))
        }
        assertRejected("Too many user-entered models must be rejected") {
            state.copy(
                userEnteredModels = List(AiModelCatalogState.MAX_USER_ENTERED_MODELS + 1) {
                    AiModelId("manual-$it")
                },
            )
        }
        assertRejected("Duplicate recently used models must be rejected") {
            state.copy(recentlyUsed = listOf(AiModelId("a"), AiModelId("a")))
        }
        assertRejected("Too many recently used models must be rejected") {
            state.copy(
                recentlyUsed = List(AiModelCatalogState.MAX_RECENTLY_USED + 1) {
                    AiModelId("recent-$it")
                },
            )
        }
        assertRejected("Too many favorites must be rejected") {
            state.copy(
                favorites = List(AiModelCatalogState.MAX_FAVORITES + 1) { AiModelId("fav-$it") }
                    .toSet(),
            )
        }
        assertRejected("Oversized search must be rejected") {
            AiModelCatalogQuery(search = "a".repeat(AiModelCatalogQuery.MAX_SEARCH_LENGTH + 1))
        }
        assertRejected("Update failure messages must be bounded") {
            AiModelCatalogUpdateResult.Failed(
                AiModelCatalogUpdateFailureReason.STORAGE_FAILURE,
                " ",
            )
        }
    }

    private fun model(
        modelId: String,
        displayName: String? = null,
        capabilities: Set<AiCapability>? = null,
    ): AiCatalogModel = AiCatalogModel(
        modelId = AiModelId(modelId),
        displayName = displayName,
        capabilities = capabilities,
    )

    private fun snapshot(
        providerId: String = "openai",
        models: List<AiCatalogModel> = listOf(model("gpt-4o")),
    ): AiModelCatalogSnapshot = AiModelCatalogSnapshot(
        providerId = AiProviderId(providerId),
        apiVersion = "v1",
        models = models,
        fetchedAtEpochMillis = 1_000L,
        expiresAtEpochMillis = 2_000L,
    )

    private fun assertRejected(message: String, block: () -> Unit) {
        val error = runCatching(block).exceptionOrNull()
        assertTrue("$message but got $error", error is IllegalArgumentException)
    }
}
