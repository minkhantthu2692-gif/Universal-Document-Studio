package com.universaldocumentstudio.app.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRoutingModelsTest {

    @Test
    fun `task kinds require text and vision only for vision tasks`() {
        AiTaskKind.entries.forEach { kind ->
            val expected = if (kind == AiTaskKind.VISION) {
                setOf(AiCapability.TEXT, AiCapability.VISION)
            } else {
                setOf(AiCapability.TEXT)
            }
            assertEquals(expected, kind.requiredCapabilities())
        }
        assertEquals(
            listOf(
                "REWRITE",
                "GRAMMAR",
                "TRANSLATION",
                "DOCUMENT_QA",
                "VISION",
                "FIGURE_ASSISTANCE",
                "TABLE_ASSISTANCE",
                "CHART_ASSISTANCE",
            ),
            AiTaskKind.entries.map { it.name },
        )
    }

    @Test
    fun `task overrides take precedence over global default and absence is not configured`() {
        val global = selection("openai", "gpt-4o", "cred-1")
        val override = selection("anthropic", "claude-model", "cred-2")
        val empty = AiRoutingConfiguration()

        assertTrue(empty.isEmpty)
        assertNull(empty.routeFor(AiTaskKind.REWRITE))
        assertNull(AiRoutingConfiguration(globalDefault = null).routeFor(AiTaskKind.VISION))

        val onlyGlobal = AiRoutingConfiguration(globalDefault = global)
        assertEquals(
            AiRouteSelection(global, AiSelectionSource.GLOBAL_DEFAULT),
            onlyGlobal.routeFor(AiTaskKind.REWRITE),
        )

        val configured = AiRoutingConfiguration(
            globalDefault = global,
            taskOverrides = mapOf(AiTaskKind.TRANSLATION to override),
        )
        assertEquals(
            AiRouteSelection(override, AiSelectionSource.TASK_OVERRIDE),
            configured.routeFor(AiTaskKind.TRANSLATION),
        )
        assertEquals(
            AiRouteSelection(global, AiSelectionSource.GLOBAL_DEFAULT),
            configured.routeFor(AiTaskKind.GRAMMAR),
        )
        assertFalse(configured.isEmpty)
        assertFalse(configured.copy(globalDefault = null).isEmpty)

        val onlyOverride = AiRoutingConfiguration(
            taskOverrides = mapOf(AiTaskKind.REWRITE to override),
        )
        assertEquals(
            AiRouteSelection(override, AiSelectionSource.TASK_OVERRIDE),
            onlyOverride.routeFor(AiTaskKind.REWRITE),
        )
        assertNull(onlyOverride.routeFor(AiTaskKind.GRAMMAR))
    }

    @Test
    fun `failure results reject blank oversized or control character messages`() {
        val creators: List<(String) -> Any> = listOf(
            { message -> AiRoutingStateResult.Failed(AiRoutingFailureReason.STORAGE_FAILURE, message) },
            { message -> AiRoutingUpdateResult.Failed(AiRoutingFailureReason.STORAGE_FAILURE, message) },
            { message ->
                AiRoutingResolution.Failed(
                    taskKind = AiTaskKind.REWRITE,
                    source = null,
                    reason = AiRoutingFailureReason.STORAGE_FAILURE,
                    message = message,
                )
            },
        )
        listOf("", "   ", "a".repeat(AiProviderError.MAX_MESSAGE_LENGTH + 1), "bad\nmessage").forEach { invalid ->
            creators.forEach { create ->
                val error = runCatching { create(invalid) }.exceptionOrNull()
                assertTrue("Expected rejection for '$invalid'", error is IllegalArgumentException)
            }
        }
        creators.forEach { create ->
            create("valid message")
        }
    }

    private fun selection(provider: String, model: String, credential: String) = AiModelSelection(
        providerId = AiProviderId(provider),
        modelId = AiModelId(model),
        credentialId = ApiKeyCredentialId(credential),
    )
}
