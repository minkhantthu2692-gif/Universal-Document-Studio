package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiCapability
import com.universaldocumentstudio.app.domain.ai.AiCatalogModel
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogSnapshot
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogState
import com.universaldocumentstudio.app.domain.ai.AiModelId
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileAiModelCatalogStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `write and read round trip catalog state across store instances`() = runTest {
        val root = temporaryFolder.newFolder("catalog")
        val store = FileAiModelCatalogStore(root, Dispatchers.IO)
        val state = state("openai", snapshot("openai"))

        assertTrue(store.write(state))
        assertEquals(state, store.read(AiProviderId("openai")))
        assertEquals(
            AiModelCatalogState(AiProviderId("anthropic")),
            store.read(AiProviderId("anthropic")),
        )

        val reopened = FileAiModelCatalogStore(root, Dispatchers.IO)
        assertEquals(state, reopened.read(AiProviderId("openai")))
        val catalogFile = File(root, FileAiModelCatalogStore.CATALOG_FILE_NAME)
        assertTrue(catalogFile.isFile)
        assertEquals(listOf(FileAiModelCatalogStore.CATALOG_FILE_NAME), root.list()!!.toList())
    }

    @Test
    fun `multiple providers are isolated and replacement keeps other state`() = runTest {
        val root = temporaryFolder.newFolder("catalog")
        val store = FileAiModelCatalogStore(root, Dispatchers.IO)
        val openai = state("openai", snapshot("openai"))
        val anthropic = state("anthropic", snapshot("anthropic"))
        assertTrue(store.write(openai))
        assertTrue(store.write(anthropic))

        val replaced = AiModelCatalogState(
            providerId = AiProviderId("openai"),
            snapshot = AiModelCatalogSnapshot(
                providerId = AiProviderId("openai"),
                apiVersion = "v2",
                models = listOf(AiCatalogModel(AiModelId("new-model"))),
                fetchedAtEpochMillis = 5_000L,
                expiresAtEpochMillis = 6_000L,
            ),
            userEnteredModels = openai.userEnteredModels,
            favorites = openai.favorites,
            recentlyUsed = openai.recentlyUsed,
        )
        assertTrue(store.write(replaced))

        assertEquals(replaced, store.read(AiProviderId("openai")))
        assertEquals(anthropic, store.read(AiProviderId("anthropic")))
    }

    @Test
    fun `corrupt oversized or unsupported catalog files fail closed`() = runTest {
        val root = temporaryFolder.newFolder("catalog")
        val store = FileAiModelCatalogStore(root, Dispatchers.IO)
        val provider = AiProviderId("openai")
        val catalogFile = File(root, FileAiModelCatalogStore.CATALOG_FILE_NAME)
        assertTrue(store.write(state("openai", snapshot("openai"))))

        catalogFile.writeText("{broken")
        assertEquals(AiModelCatalogState(provider), store.read(provider))

        catalogFile.writeText("""{"version":99,"providers":[]}""")
        assertEquals(AiModelCatalogState(provider), store.read(provider))

        catalogFile.writeText(
            """{"version":1,"providers":[{"providerId":"openai","snapshot":{"models":[],"fetchedAtEpochMillis":2000,"expiresAtEpochMillis":1000}}]}""",
        )
        assertEquals(AiModelCatalogState(provider), store.read(provider))

        catalogFile.writeBytes(ByteArray((AiModelCatalogCodec.MAX_FILE_BYTES + 1L).toInt()) { 'a'.code.toByte() })
        assertEquals(AiModelCatalogState(provider), store.read(provider))

        val repaired = state("anthropic", snapshot("anthropic"))
        assertTrue(store.write(repaired))
        assertEquals(repaired, store.read(AiProviderId("anthropic")))
        assertEquals(AiModelCatalogState(provider), store.read(provider))
    }

    @Test
    fun `write failure returns false without crashing`() = runTest {
        val rootFile = temporaryFolder.newFile("catalog-root")
        val store = FileAiModelCatalogStore(rootFile, Dispatchers.IO)
        val state = state("openai", snapshot("openai"))

        assertFalse(store.write(state))
        assertEquals(AiModelCatalogState(AiProviderId("openai")), store.read(AiProviderId("openai")))
        assertTrue(rootFile.isFile)
    }

    private fun state(providerId: String, snapshot: AiModelCatalogSnapshot): AiModelCatalogState =
        AiModelCatalogState(
            providerId = AiProviderId(providerId),
            snapshot = snapshot,
            userEnteredModels = listOf(AiModelId("manual-model")),
            favorites = setOf(AiModelId("manual-model")),
            recentlyUsed = listOf(AiModelId("manual-model")),
        )

    private fun snapshot(providerId: String): AiModelCatalogSnapshot = AiModelCatalogSnapshot(
        providerId = AiProviderId(providerId),
        apiVersion = "v1",
        models = listOf(
            AiCatalogModel(
                modelId = AiModelId("gpt-4o"),
                displayName = "GPT-4o",
                capabilities = setOf(AiCapability.TEXT, AiCapability.VISION),
            ),
            AiCatalogModel(modelId = AiModelId("unknown-model")),
        ),
        fetchedAtEpochMillis = 1_000L,
        expiresAtEpochMillis = 2_000L,
    )
}
