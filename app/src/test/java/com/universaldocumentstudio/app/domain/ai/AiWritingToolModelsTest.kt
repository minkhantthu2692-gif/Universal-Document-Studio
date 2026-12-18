package com.universaldocumentstudio.app.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiWritingToolModelsTest {

    @Test
    fun `tools map to their exact routing task kinds`() {
        assertEquals(AiTaskKind.REWRITE, AiWritingTool.REWRITE.taskKind)
        assertEquals(AiTaskKind.GRAMMAR, AiWritingTool.GRAMMAR.taskKind)
        assertEquals(AiTaskKind.TRANSLATION, AiWritingTool.TRANSLATION.taskKind)
        assertEquals(3, AiWritingTool.entries.size)
    }

    @Test
    fun `language labels reject blank untrimmed controlled and oversized values`() {
        assertEquals("Myanmar (Burmese)", AiLanguageLabel("Myanmar (Burmese)").value)
        assertEquals("မြန်မာ", AiLanguageLabel("မြန်မာ").value)
        assertEquals("a".repeat(AiLanguageLabel.MAX_LENGTH), AiLanguageLabel("a".repeat(AiLanguageLabel.MAX_LENGTH)).value)

        assertThrows(IllegalArgumentException::class.java) { AiLanguageLabel("") }
        assertThrows(IllegalArgumentException::class.java) { AiLanguageLabel("   ") }
        assertThrows(IllegalArgumentException::class.java) { AiLanguageLabel(" English") }
        assertThrows(IllegalArgumentException::class.java) { AiLanguageLabel("English ") }
        assertThrows(IllegalArgumentException::class.java) { AiLanguageLabel("Eng\nlish") }
        assertThrows(IllegalArgumentException::class.java) {
            AiLanguageLabel("a".repeat(AiLanguageLabel.MAX_LENGTH + 1))
        }
    }

    @Test
    fun `requests keep source text verbatim and validate bounds`() {
        val source = "  Hello,  world!\n"
        val rewrite = AiWritingToolRequest.Rewrite(source)
        assertEquals(source, rewrite.sourceText)
        assertEquals(AiRewriteTone.PRESERVE, rewrite.tone)
        assertEquals(AiWritingTool.REWRITE, rewrite.tool)

        val grammar = AiWritingToolRequest.Grammar(source)
        assertEquals(source, grammar.sourceText)
        assertEquals(AiWritingTool.GRAMMAR, grammar.tool)

        val translation = AiWritingToolRequest.Translation(
            sourceText = source,
            targetLanguage = AiLanguageLabel("Burmese"),
        )
        assertEquals(source, translation.sourceText)
        assertEquals(AiLanguageLabel("Burmese"), translation.targetLanguage)
        assertNull(translation.sourceLanguage)
        assertEquals(AiWritingTool.TRANSLATION, translation.tool)

        val maxText = "a".repeat(AiWritingToolRequest.MAX_SOURCE_TEXT_CHARS)
        assertEquals(maxText.length, AiWritingToolRequest.Grammar(maxText).sourceText.length)

        assertThrows(IllegalArgumentException::class.java) { AiWritingToolRequest.Rewrite("") }
        assertThrows(IllegalArgumentException::class.java) { AiWritingToolRequest.Grammar(" \n\t") }
        assertThrows(IllegalArgumentException::class.java) {
            AiWritingToolRequest.Translation(
                sourceText = " ",
                targetLanguage = AiLanguageLabel("Burmese"),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiWritingToolRequest.Grammar(maxText + "a")
        }
    }

    @Test
    fun `request toString never exposes document content`() {
        val sensitive = "CONFIDENTIAL-DOCUMENT-TEXT-12345"
        val rewrite = AiWritingToolRequest.Rewrite("$sensitive rewrite")
        val grammar = AiWritingToolRequest.Grammar("$sensitive grammar")
        val translation = AiWritingToolRequest.Translation(
            sourceText = "$sensitive translation",
            targetLanguage = AiLanguageLabel("Burmese"),
            sourceLanguage = AiLanguageLabel("English"),
        )

        listOf(rewrite, grammar, translation).forEach { request ->
            val rendered = request.toString()
            assertFalse(rendered.contains("CONFIDENTIAL-DOCUMENT-TEXT-12345"))
            assertTrue(rendered.contains("textCharacters="))
            assertTrue(rendered.contains(request.tool.name))
        }
    }

    @Test
    fun `result invariants reject invalid payloads`() {
        assertThrows(IllegalArgumentException::class.java) {
            AiWritingToolResult.Failed(
                reason = AiWritingToolFailureReason.PREVIEW_FAILURE,
                message = " ",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiWritingToolResult.Unsupported(
                preview = dummyPreview(),
                missingCapabilities = emptySet(),
                updatedCounters = AiRequestUsageCounters(),
            )
        }
    }

    private fun dummyPreview(): AiRequestPreview {
        val settings = AiUsageGuardrailSettings()
        val preview = AiRequestPreviewBuilder.build(
            AiRequestPreviewRequest(
                taskKind = AiTaskKind.REWRITE,
                providerId = AiProviderId("openai"),
                modelId = AiModelId("gpt-4o"),
                credentialId = ApiKeyCredentialId("cred-1"),
                credentialLabel = "Work",
                scopes = listOf(
                    AiContentScope(
                        kind = AiContentScopeKind.SELECTED_TEXT,
                        itemCount = 1,
                        textCharacters = 10,
                    ),
                ),
            ),
            settings,
        )
        return (preview as AiRequestPreviewResult.Built).preview
    }
}
