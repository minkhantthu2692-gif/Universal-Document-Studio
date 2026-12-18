package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiCapability
import com.universaldocumentstudio.app.domain.ai.AiCatalogModel
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogSnapshot
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogState
import com.universaldocumentstudio.app.domain.ai.AiModelId
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiModelCatalogCodecTest {

    @Test
    fun `codec round trips snapshots and user metadata`() {
        val state = AiModelCatalogState(
            providerId = AiProviderId("openai"),
            snapshot = AiModelCatalogSnapshot(
                providerId = AiProviderId("openai"),
                apiVersion = "2024-10-21",
                models = listOf(
                    AiCatalogModel(
                        AiModelId("gpt-4o"),
                        "GPT-4o",
                        setOf(AiCapability.TEXT, AiCapability.VISION),
                    ),
                    AiCatalogModel(AiModelId("unknown-model")),
                    AiCatalogModel(AiModelId("embed-1"), null, emptySet()),
                ),
                fetchedAtEpochMillis = 1_000L,
                expiresAtEpochMillis = 2_000L,
            ),
            userEnteredModels = listOf(AiModelId("manual-model")),
            favorites = setOf(AiModelId("manual-model"), AiModelId("gpt-4o")),
            recentlyUsed = listOf(AiModelId("manual-model"), AiModelId("gpt-4o")),
        )

        val encoded = AiModelCatalogCodec.encode(listOf(state))
        val decoded = AiModelCatalogCodec.decode(encoded)

        assertEquals(listOf(state), decoded)
        assertTrue(encoded.contains("\"version\":1"))
        assertTrue(encoded.contains("\"TEXT\""))
        assertTrue(encoded.contains("\"VISION\""))
    }

    @Test
    fun `encoding is deterministic regardless of input order and favorites are sorted`() {
        val openai = AiModelCatalogState(
            providerId = AiProviderId("openai"),
            favorites = setOf(AiModelId("model-b"), AiModelId("model-a")),
        )
        val anthropic = AiModelCatalogState(
            providerId = AiProviderId("anthropic"),
            userEnteredModels = listOf(AiModelId("manual-model")),
        )

        val first = AiModelCatalogCodec.encode(listOf(openai, anthropic))
        val second = AiModelCatalogCodec.encode(listOf(anthropic, openai))

        assertEquals(first, second)
        assertTrue(first.indexOf("anthropic") < first.indexOf("openai"))
        assertTrue(first.indexOf("model-a") < first.indexOf("model-b"))
    }

    @Test
    fun `decoding tolerates unknown fields and empty catalog files`() {
        val raw = """
            {
              "version": 1,
              "unknownEnvelopeField": true,
              "providers": [
                {
                  "providerId": "openai",
                  "snapshot": {
                    "apiVersion": "v1",
                    "models": [{"modelId": "gpt-4o"}],
                    "fetchedAtEpochMillis": 1000,
                    "expiresAtEpochMillis": 2000,
                    "unknownSnapshotField": 1
                  },
                  "userEnteredModels": [],
                  "favorites": ["gpt-4o"],
                  "recentlyUsed": [],
                  "unknownProviderField": "ignored"
                }
              ]
            }
        """.trimIndent()

        val decoded = AiModelCatalogCodec.decode(raw)
        assertEquals(1, decoded?.size)
        val state = decoded!!.single()
        assertEquals(AiProviderId("openai"), state.providerId)
        assertEquals("v1", state.snapshot?.apiVersion)
        assertEquals(listOf(AiModelId("gpt-4o")), state.snapshot?.models?.map { it.modelId })
        assertNull(state.snapshot?.models?.single()?.capabilities)
        assertEquals(setOf(AiModelId("gpt-4o")), state.favorites)

        assertEquals(emptyList<AiModelCatalogState>(), AiModelCatalogCodec.decode("""{"version":1}"""))
    }

    @Test
    fun `decoding rejects malformed unsupported and invalid catalog data`() {
        val invalidPayloads = listOf(
            "",
            "   ",
            "{",
            "[]",
            """{"version":2,"providers":[]}""",
            """{"version":1,"providers":[{"providerId":"openai"},{"providerId":"openai"}]}""",
            """{"version":1,"providers":[{"providerId":"OpenAI"}]}""",
            """{"version":1,"providers":[{"providerId":"openai","userEnteredModels":["bad id"]}]}""",
            """{"version":1,"providers":[{"providerId":"openai","favorites":["a","a"]}]}""",
            """{"version":1,"providers":[{"providerId":"openai","recentlyUsed":["a","a"]}]}""",
            """{"version":1,"providers":[{"providerId":"openai","snapshot":{"models":[{"modelId":"gpt-4o"}],"fetchedAtEpochMillis":-1,"expiresAtEpochMillis":2000}}]}""",
            """{"version":1,"providers":[{"providerId":"openai","snapshot":{"models":[{"modelId":"gpt-4o"}],"fetchedAtEpochMillis":2000,"expiresAtEpochMillis":2000}}]}""",
            """{"version":1,"providers":[{"providerId":"openai","snapshot":{"apiVersion":"  ","models":[],"fetchedAtEpochMillis":1000,"expiresAtEpochMillis":2000}}]}""",
            """{"version":1,"providers":[{"providerId":"openai","snapshot":{"models":[{"modelId":"gpt-4o"},{"modelId":"gpt-4o"}],"fetchedAtEpochMillis":1000,"expiresAtEpochMillis":2000}}]}""",
            """{"version":1,"providers":[{"providerId":"openai","snapshot":{"models":[{"modelId":"gpt-4o","capabilities":["AUDIO"]}],"fetchedAtEpochMillis":1000,"expiresAtEpochMillis":2000}}]}""",
            """{"version":1,"providers":[{"providerId":"openai","snapshot":{"models":[{"modelId":"gpt-4o","capabilities":["TEXT","TEXT"]}],"fetchedAtEpochMillis":1000,"expiresAtEpochMillis":2000}}]}""",
            """{"version":1,"providers":[{"providerId":"openai","snapshot":{"models":[{"modelId":"bad id"}],"fetchedAtEpochMillis":1000,"expiresAtEpochMillis":2000}}]}""",
            """{"version":1,"providers":[{"providerId":"openai","snapshot":{"models":[{"modelId":"gpt-4o","displayName":""}],"fetchedAtEpochMillis":1000,"expiresAtEpochMillis":2000}}]}""",
        )

        invalidPayloads.forEach { raw ->
            assertNull("Expected null for payload: $raw", AiModelCatalogCodec.decode(raw))
        }
    }
}
