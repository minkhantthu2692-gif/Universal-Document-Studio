package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiUsageGuardrailCodecTest {

    @Test
    fun `round trip preserves guardrail settings deterministically without secrets or content`() {
        val settings = AiUsageGuardrailSettings(
            maxOutputTokens = 4_096,
            sessionRequestBudget = 5,
            dailyRequestBudget = 20,
        )

        val raw = AiUsageGuardrailCodec.encode(settings)

        assertEquals(settings, AiUsageGuardrailCodec.decode(raw))
        assertEquals(raw, AiUsageGuardrailCodec.encode(settings))
        assertTrue(raw.contains("\"version\":${AiUsageGuardrailCodec.CURRENT_VERSION}"))
        assertTrue(raw.contains("\"maxOutputTokens\":4096"))
        assertTrue(raw.contains("\"sessionRequestBudget\":5"))
        assertTrue(raw.contains("\"dailyRequestBudget\":20"))
        val lowered = raw.lowercase()
        assertFalse(lowered.contains("secret"))
        assertFalse(lowered.contains("apikey"))
        assertFalse(lowered.contains("password"))
        assertFalse(lowered.contains("document"))
        assertFalse(lowered.contains("prompt"))

        val defaults = AiUsageGuardrailSettings()
        assertEquals(defaults, AiUsageGuardrailCodec.decode(AiUsageGuardrailCodec.encode(defaults)))
        assertEquals(
            """{"version":1,"maxOutputTokens":2048,"sessionRequestBudget":null,"dailyRequestBudget":null}""",
            AiUsageGuardrailCodec.encode(defaults),
        )
    }

    @Test
    fun `unknown fields are tolerated`() {
        val settings = AiUsageGuardrailSettings(
            maxOutputTokens = 1_024,
            dailyRequestBudget = 3,
        )
        val raw = AiUsageGuardrailCodec.encode(settings)
            .replaceFirst("{", """{"futureField":true,""")

        assertEquals(settings, AiUsageGuardrailCodec.decode(raw))
    }

    @Test
    fun `blank malformed missing and unsupported data decode to null`() {
        assertNull(AiUsageGuardrailCodec.decode(""))
        assertNull(AiUsageGuardrailCodec.decode("   "))
        assertNull(AiUsageGuardrailCodec.decode("{not json"))
        assertNull(AiUsageGuardrailCodec.decode("""{"maxOutputTokens":2048}"""))
        assertNull(
            AiUsageGuardrailCodec.decode(
                """{"version":0,"maxOutputTokens":2048,"sessionRequestBudget":null,"dailyRequestBudget":null}""",
            ),
        )
        assertNull(
            AiUsageGuardrailCodec.decode(
                """{"version":2,"maxOutputTokens":2048,"sessionRequestBudget":null,"dailyRequestBudget":null}""",
            ),
        )
        assertNull(
            AiUsageGuardrailCodec.decode(
                """{"version":1,"maxOutputTokens":"many","sessionRequestBudget":null,"dailyRequestBudget":null}""",
            ),
        )
        assertNull(
            AiUsageGuardrailCodec.decode(
                """{"version":1,"maxOutputTokens":null,"sessionRequestBudget":null,"dailyRequestBudget":null}""",
            ),
        )
    }

    @Test
    fun `invalid values fail closed`() {
        val invalid = listOf(
            """{"version":1,"maxOutputTokens":0,"sessionRequestBudget":null,"dailyRequestBudget":null}""",
            """{"version":1,"maxOutputTokens":100001,"sessionRequestBudget":null,"dailyRequestBudget":null}""",
            """{"version":1,"maxOutputTokens":-5,"sessionRequestBudget":null,"dailyRequestBudget":null}""",
            """{"version":1,"maxOutputTokens":2048,"sessionRequestBudget":0,"dailyRequestBudget":null}""",
            """{"version":1,"maxOutputTokens":2048,"sessionRequestBudget":null,"dailyRequestBudget":0}""",
            """{"version":1,"maxOutputTokens":2048,"sessionRequestBudget":10001,"dailyRequestBudget":null}""",
            """{"version":1,"maxOutputTokens":2048,"sessionRequestBudget":null,"dailyRequestBudget":-1}""",
            """{"version":1,"maxOutputTokens":2048,"sessionRequestBudget":null,"dailyRequestBudget":1000000000000}""",
        )
        invalid.forEach { raw ->
            assertNull("Expected rejection for $raw", AiUsageGuardrailCodec.decode(raw))
        }
    }
}
