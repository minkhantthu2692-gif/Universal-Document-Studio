package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiModelId
import com.universaldocumentstudio.app.domain.ai.AiModelSelection
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import com.universaldocumentstudio.app.domain.ai.AiRoutingConfiguration
import com.universaldocumentstudio.app.domain.ai.AiTaskKind
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredentialId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRoutingCodecTest {

    @Test
    fun `round trip preserves global default and task overrides deterministically`() {
        val global = selection("openai", "gpt-4o", "cred-1")
        val translation = selection("anthropic", "claude-model", "cred-2")
        val vision = selection("visionary", "vision-model", "cred-3")
        val configuration = AiRoutingConfiguration(
            globalDefault = global,
            taskOverrides = mapOf(
                AiTaskKind.VISION to vision,
                AiTaskKind.TRANSLATION to translation,
            ),
        )

        val raw = AiRoutingCodec.encode(configuration)

        assertEquals(configuration, AiRoutingCodec.decode(raw))
        assertEquals(raw, AiRoutingCodec.encode(configuration))
        assertTrue(raw.contains("\"version\":${AiRoutingCodec.CURRENT_VERSION}"))
        assertTrue(raw.indexOf("TRANSLATION") < raw.indexOf("VISION"))
        assertFalse(raw.contains("secret", ignoreCase = true))
        assertFalse(raw.contains("apiKey", ignoreCase = true))
    }

    @Test
    fun `empty and override only configurations round trip`() {
        val empty = AiRoutingConfiguration()
        val overrideOnly = AiRoutingConfiguration(
            taskOverrides = mapOf(
                AiTaskKind.REWRITE to selection("anthropic", "claude-model", "cred-2"),
            ),
        )

        assertEquals(empty, AiRoutingCodec.decode(AiRoutingCodec.encode(empty)))
        assertEquals(overrideOnly, AiRoutingCodec.decode(AiRoutingCodec.encode(overrideOnly)))
    }

    @Test
    fun `blank malformed missing and unsupported versions decode to null`() {
        assertNull(AiRoutingCodec.decode(""))
        assertNull(AiRoutingCodec.decode("   "))
        assertNull(AiRoutingCodec.decode("{not json"))
        assertNull(
            AiRoutingCodec.decode("""{"globalDefault":null,"taskOverrides":[]}"""),
        )
        assertNull(
            AiRoutingCodec.decode("""{"version":0,"globalDefault":null,"taskOverrides":[]}"""),
        )
        assertNull(
            AiRoutingCodec.decode("""{"version":2,"globalDefault":null,"taskOverrides":[]}"""),
        )
        assertNull(
            AiRoutingCodec.decode("""{"version":1,"globalDefault":null,"taskOverrides":"not-a-list"}"""),
        )
    }

    @Test
    fun `unknown duplicate and invalid entries fail closed`() {
        val validSelection = """{"providerId":"openai","credentialId":"cred-1","modelId":"gpt-4o"}"""
        val invalidConfigurations = listOf(
            """{"version":1,"globalDefault":$validSelection,"taskOverrides":[{"taskKind":"SUMMARIZE","selection":$validSelection}]}""",
            """{"version":1,"globalDefault":$validSelection,"taskOverrides":[{"taskKind":"REWRITE","selection":$validSelection},{"taskKind":"REWRITE","selection":$validSelection}]}""",
            """{"version":1,"globalDefault":{"providerId":"OpenAI","credentialId":"cred-1","modelId":"gpt-4o"},"taskOverrides":[]}""",
            """{"version":1,"globalDefault":{"providerId":"openai","credentialId":"../escape","modelId":"gpt-4o"},"taskOverrides":[]}""",
            """{"version":1,"globalDefault":{"providerId":"openai","credentialId":"cred-1","modelId":"bad model"},"taskOverrides":[]}""",
            """{"version":1,"globalDefault":{"providerId":"openai","credentialId":"cred-1","modelId":"ключ"},"taskOverrides":[]}""",
            """{"version":1,"globalDefault":{"providerId":"openai","modelId":"gpt-4o"},"taskOverrides":[]}""",
            """{"version":1,"globalDefault":$validSelection,"taskOverrides":[{"taskKind":"REWRITE"}]}""",
        )

        invalidConfigurations.forEach { invalid ->
            assertNull("Expected rejection for $invalid", AiRoutingCodec.decode(invalid))
        }
    }

    @Test
    fun `unknown fields are tolerated`() {
        val configuration = AiRoutingConfiguration(
            globalDefault = selection("openai", "gpt-4o", "cred-1"),
        )
        val raw = AiRoutingCodec.encode(configuration)
            .replaceFirst("{", """{"futureField":true,""")

        assertEquals(configuration, AiRoutingCodec.decode(raw))
    }

    private fun selection(provider: String, model: String, credential: String) = AiModelSelection(
        providerId = AiProviderId(provider),
        modelId = AiModelId(model),
        credentialId = ApiKeyCredentialId(credential),
    )
}
