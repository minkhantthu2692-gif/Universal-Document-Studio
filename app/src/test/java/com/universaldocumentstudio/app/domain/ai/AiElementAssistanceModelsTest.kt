package com.universaldocumentstudio.app.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiElementAssistanceModelsTest {

    @Test
    fun `tools map to their exact routing task kinds and derive required capabilities`() {
        assertEquals(AiTaskKind.FIGURE_ASSISTANCE, AiElementAssistanceTool.FIGURE.taskKind)
        assertEquals(AiTaskKind.TABLE_ASSISTANCE, AiElementAssistanceTool.TABLE.taskKind)
        assertEquals(AiTaskKind.CHART_ASSISTANCE, AiElementAssistanceTool.CHART.taskKind)
        assertEquals(3, AiElementAssistanceTool.entries.size)

        val textOnly = AiElementAssistanceRequest(
            tool = AiElementAssistanceTool.TABLE,
            contextText = "Name,Total\nA,1",
        )
        assertEquals(
            setOf(AiCapability.TEXT, AiCapability.STRUCTURED_OUTPUT),
            textOnly.requiredCapabilities(),
        )
        val withImage = AiElementAssistanceRequest(
            tool = AiElementAssistanceTool.CHART,
            image = image(),
            contextText = "Q1,Q2\n1,2",
        )
        assertEquals(
            setOf(AiCapability.TEXT, AiCapability.STRUCTURED_OUTPUT, AiCapability.VISION),
            withImage.requiredCapabilities(),
        )
    }

    @Test
    fun `request validates tool input requirements and preserves context verbatim`() {
        val context = "  Row 1\t10, 20\n"
        val figure = AiElementAssistanceRequest(
            tool = AiElementAssistanceTool.FIGURE,
            image = image(byteArrayOf(1, 2, 3)),
            contextText = context,
        )
        assertEquals(context, figure.contextText)
        assertEquals(3, figure.image?.sizeBytes)
        val tableImageOnly = AiElementAssistanceRequest(
            tool = AiElementAssistanceTool.TABLE,
            image = image(),
        )
        assertEquals(null, tableImageOnly.contextText)
        val tableTextOnly = AiElementAssistanceRequest(
            tool = AiElementAssistanceTool.TABLE,
            contextText = "a,b\n1,2",
        )
        assertEquals(null, tableTextOnly.image)
        val maxContext = "x".repeat(AiElementAssistanceRequest.MAX_CONTEXT_TEXT_CHARS)
        assertEquals(
            maxContext.length,
            AiElementAssistanceRequest(
                tool = AiElementAssistanceTool.CHART,
                contextText = maxContext,
            ).contextText?.length,
        )

        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceRequest(
                tool = AiElementAssistanceTool.FIGURE,
                contextText = "Figure caption only",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceRequest(tool = AiElementAssistanceTool.FIGURE)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceRequest(tool = AiElementAssistanceTool.TABLE)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceRequest(tool = AiElementAssistanceTool.CHART)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceRequest(
                tool = AiElementAssistanceTool.TABLE,
                contextText = " \n\t",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceRequest(
                tool = AiElementAssistanceTool.TABLE,
                contextText = maxContext + "x",
            )
        }
    }

    @Test
    fun `request suggestion and completed result toString never expose element content`() {
        val sensitiveContext = "CONFIDENTIAL-TABLE-CONTEXT-77"
        val request = AiElementAssistanceRequest(
            tool = AiElementAssistanceTool.TABLE,
            image = image("SECRET-IMAGE-BYTES".toByteArray()),
            contextText = sensitiveContext,
        )
        val renderedRequest = request.toString()
        assertFalse(renderedRequest.contains(sensitiveContext))
        assertFalse(renderedRequest.contains("SECRET-IMAGE-BYTES"))
        assertTrue(renderedRequest.contains("contextCharacters="))
        assertTrue(renderedRequest.contains("sizeBytes=18"))

        val sensitiveSuggestion = "CONFIDENTIAL-SUGGESTION-88"
        val suggestion = AiElementAssistanceSuggestion(sensitiveSuggestion)
        assertEquals(sensitiveSuggestion, suggestion.text)
        assertFalse(suggestion.toString().contains(sensitiveSuggestion))
        assertTrue(suggestion.toString().contains("textCharacters="))

        val summary = "CONFIDENTIAL-SUMMARY-99"
        val completed = AiElementAssistanceResult.Completed(
            preview = dummyPreview(),
            summary = summary,
            suggestions = listOf(suggestion),
            respondedProviderId = AiProviderId("openai"),
            respondedModelId = AiModelId("gpt-4o"),
            finishReason = AiFinishReason.STOP,
            usage = AiTokenUsage.Unknown,
            updatedCounters = AiRequestUsageCounters(),
        )
        assertTrue(completed.routeMatched)
        assertFalse(completed.toString().contains(summary))
        assertFalse(completed.toString().contains(sensitiveSuggestion))
        assertTrue(completed.toString().contains("summaryCharacters=${summary.length}"))
        assertTrue(completed.toString().contains("suggestions=1"))
    }

    @Test
    fun `result invariants reject invalid summaries and suggestions`() {
        val suggestion = AiElementAssistanceSuggestion("Suggestion")
        val completed = AiElementAssistanceResult.Completed(
            preview = dummyPreview(),
            summary = "Summary",
            suggestions = listOf(suggestion),
            respondedProviderId = AiProviderId("openai"),
            respondedModelId = AiModelId("gpt-4o"),
            finishReason = AiFinishReason.STOP,
            usage = AiTokenUsage.Unknown,
            updatedCounters = AiRequestUsageCounters(),
        )
        assertThrows(IllegalArgumentException::class.java) { completed.copy(summary = " ") }
        assertThrows(IllegalArgumentException::class.java) {
            completed.copy(summary = "a".repeat(AiElementAssistanceResult.MAX_SUMMARY_CHARS + 1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            completed.copy(
                suggestions = (1..AiElementAssistanceResult.MAX_SUGGESTIONS + 1).map {
                    AiElementAssistanceSuggestion("Suggestion $it")
                },
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            completed.copy(suggestions = listOf(suggestion, suggestion))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceSuggestion("")
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceSuggestion(
                "a".repeat(AiElementAssistanceSuggestion.MAX_TEXT_CHARS + 1),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceResult.Failed(
                AiElementAssistanceFailureReason.PREVIEW_FAILURE,
                " ",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistancePreviewResult.Failed(
                AiElementAssistanceFailureReason.ROUTING_FAILURE,
                "bad\nmessage",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceResult.InvalidResponse(
                preview = dummyPreview(),
                reason = AiElementAssistanceResponseFailureReason.MALFORMED_JSON,
                message = "",
                updatedCounters = AiRequestUsageCounters(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiElementAssistanceResult.Unsupported(
                preview = dummyPreview(),
                missingCapabilities = emptySet(),
                updatedCounters = AiRequestUsageCounters(),
            )
        }
    }

    private fun image(bytes: ByteArray = byteArrayOf(1, 2, 3)): AiInputPart.Image =
        AiInputPart.Image("image/png", bytes)

    private fun dummyPreview(): AiRequestPreview {
        val preview = AiRequestPreviewBuilder.build(
            AiRequestPreviewRequest(
                taskKind = AiTaskKind.TABLE_ASSISTANCE,
                providerId = AiProviderId("openai"),
                modelId = AiModelId("gpt-4o"),
                credentialId = ApiKeyCredentialId("cred-1"),
                credentialLabel = "Work",
                scopes = listOf(
                    AiContentScope(
                        kind = AiContentScopeKind.SELECTED_ELEMENT,
                        itemCount = 1,
                        textCharacters = 10,
                    ),
                ),
            ),
            AiUsageGuardrailSettings(),
        )
        return (preview as AiRequestPreviewResult.Built).preview
    }
}
