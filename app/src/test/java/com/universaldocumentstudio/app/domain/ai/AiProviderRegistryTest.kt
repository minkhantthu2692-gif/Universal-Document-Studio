package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProviderRegistryTest {

    @Test
    fun `registry resolves exact providers and never falls back`() {
        val openai = FakeAdapter(descriptor("openai", setOf(AiCapability.TEXT, AiCapability.VISION)))
        val anthropic = FakeAdapter(descriptor("anthropic", setOf(AiCapability.TEXT)))
        val registry = AiProviderRegistry(listOf(openai, anthropic))

        assertSame(openai, registry.adapterFor(AiProviderId("openai")))
        assertSame(anthropic, registry.adapterFor(AiProviderId("anthropic")))
        assertNull(registry.adapterFor(AiProviderId("unregistered")))
        assertEquals(listOf("anthropic", "openai"), registry.descriptors().map { it.providerId.value })

        val empty = AiProviderRegistry(emptyList())
        assertNull(empty.adapterFor(AiProviderId("openai")))
        assertTrue(empty.descriptors().isEmpty())
    }

    @Test
    fun `registry rejects duplicate provider ids`() {
        val first = FakeAdapter(descriptor("openai", setOf(AiCapability.TEXT)))
        val second = FakeAdapter(descriptor("openai", setOf(AiCapability.TEXT, AiCapability.STREAMING)))

        val error = runCatching { AiProviderRegistry(listOf(first, second)) }.exceptionOrNull()

        assertTrue("Expected duplicate rejection but got $error", error is IllegalArgumentException)
    }

    @Test
    fun `registry capability check requires the exact requested provider and all capabilities`() {
        val adapter = FakeAdapter(descriptor("openai", setOf(AiCapability.TEXT, AiCapability.VISION)))
        val registry = AiProviderRegistry(listOf(adapter))

        assertTrue(registry.supports(AiProviderId("openai"), setOf(AiCapability.TEXT)))
        assertTrue(registry.supports(AiProviderId("openai"), setOf(AiCapability.TEXT, AiCapability.VISION)))
        assertTrue(registry.supports(AiProviderId("openai"), emptySet()))
        assertFalse(registry.supports(AiProviderId("openai"), setOf(AiCapability.TEXT, AiCapability.STREAMING)))
        assertFalse(registry.supports(AiProviderId("other"), setOf(AiCapability.TEXT)))
    }

    @Test
    fun `capability helpers report only the missing capabilities`() {
        val textAndSchema = FakeAdapter(
            descriptor("openai", setOf(AiCapability.TEXT, AiCapability.STRUCTURED_OUTPUT)),
        )
        val textRequest = request()
        val visionRequest = request(
            messages = listOf(
                AiMessage(
                    AiMessageRole.USER,
                    listOf(AiInputPart.Image("image/png", byteArrayOf(1, 2, 3))),
                ),
            ),
        )
        val schema = AiResponseFormat.JsonSchema("answer", """{"type":"object"}""")

        assertTrue(textAndSchema.missingCapabilities(textRequest).isEmpty())
        assertEquals(
            setOf(AiCapability.STREAMING),
            textAndSchema.missingStreamingCapabilities(textRequest),
        )
        assertEquals(setOf(AiCapability.VISION), textAndSchema.missingCapabilities(visionRequest))
        assertEquals(
            setOf(AiCapability.VISION, AiCapability.STREAMING),
            textAndSchema.missingStreamingCapabilities(visionRequest),
        )
        assertTrue(textAndSchema.missingCapabilities(request(responseFormat = schema)).isEmpty())

        val full = FakeAdapter(
            descriptor(
                "full",
                setOf(
                    AiCapability.TEXT,
                    AiCapability.VISION,
                    AiCapability.STRUCTURED_OUTPUT,
                    AiCapability.STREAMING,
                ),
            ),
        )
        assertTrue(full.missingStreamingCapabilities(visionRequest).isEmpty())
    }

    @Test
    fun `fake adapter carries success unsupported failure and stream events through the contract`() = runTest {
        val response = AiGenerationResponse(
            providerId = AiProviderId("openai"),
            modelId = AiModelId("test-model"),
            text = "Hello",
            finishReason = AiFinishReason.STOP,
            usage = AiTokenUsage.Reported(inputTokens = 4, outputTokens = 2),
        )
        val successAdapter = FakeAdapter(
            descriptor("openai", setOf(AiCapability.TEXT, AiCapability.STREAMING)),
            generateResult = AiGenerationResult.Success(response),
            streamEvents = listOf(
                AiStreamEvent.TextDelta("Hel"),
                AiStreamEvent.TextDelta("lo"),
                AiStreamEvent.Completed(response),
            ),
        )
        val request = request()
        assertEquals(AiGenerationResult.Success(response), successAdapter.generate(request))
        assertEquals(request, successAdapter.lastRequest)
        assertEquals(
            listOf(
                AiStreamEvent.TextDelta("Hel"),
                AiStreamEvent.TextDelta("lo"),
                AiStreamEvent.Completed(response),
            ),
            successAdapter.stream(request).toList(),
        )

        val unsupportedAdapter = FakeAdapter(
            descriptor("openai", setOf(AiCapability.TEXT)),
            generateResult = AiGenerationResult.Unsupported(setOf(AiCapability.VISION)),
            streamEvents = listOf(AiStreamEvent.Unsupported(setOf(AiCapability.STREAMING))),
        )
        assertEquals(
            AiGenerationResult.Unsupported(setOf(AiCapability.VISION)),
            unsupportedAdapter.generate(request),
        )
        assertEquals(
            listOf(AiStreamEvent.Unsupported(setOf(AiCapability.STREAMING))),
            unsupportedAdapter.stream(request).toList(),
        )

        val error = AiProviderError(AiProviderErrorKind.AUTHENTICATION, "Invalid key")
        val failureAdapter = FakeAdapter(
            descriptor("openai", setOf(AiCapability.TEXT)),
            generateResult = AiGenerationResult.Failure(error),
            streamEvents = listOf(AiStreamEvent.Failed(error)),
        )
        assertEquals(AiGenerationResult.Failure(error), failureAdapter.generate(request))
        assertEquals(listOf(AiStreamEvent.Failed(error)), failureAdapter.stream(request).toList())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `cancellation propagates from a suspending adapter without a typed failure`() = runTest {
        val adapter = SuspendingAdapter(descriptor("openai", setOf(AiCapability.TEXT)))
        val deferred = async { adapter.generate(request()) }
        runCurrent()

        deferred.cancel()

        assertTrue(deferred.isCancelled)
        val error = runCatching { deferred.await() }.exceptionOrNull()
        assertTrue("Expected CancellationException but got $error", error is CancellationException)
    }

    private fun descriptor(providerId: String, capabilities: Set<AiCapability>): AiProviderDescriptor =
        AiProviderDescriptor(
            providerId = AiProviderId(providerId),
            displayName = providerId.replaceFirstChar { it.uppercase() },
            capabilities = capabilities,
            supportsModelDiscovery = false,
        )

    private fun request(
        messages: List<AiMessage> = listOf(
            AiMessage(AiMessageRole.USER, listOf(AiInputPart.Text("Hello"))),
        ),
        responseFormat: AiResponseFormat = AiResponseFormat.Text,
    ): AiGenerationRequest = AiGenerationRequest(
        auth = AiProviderAuth(
            credentialId = ApiKeyCredentialId("cred-1"),
            providerId = AiProviderId("openai"),
            secret = ApiKeySecret.of("sk-test-secret-0123456789"),
        ),
        modelId = AiModelId("test-model"),
        messages = messages,
        parameters = AiGenerationParameters(maxOutputTokens = 256),
        responseFormat = responseFormat,
    )

    private class FakeAdapter(
        override val descriptor: AiProviderDescriptor,
        private val generateResult: AiGenerationResult = AiGenerationResult.Failure(
            AiProviderError(AiProviderErrorKind.UNKNOWN, "No result configured"),
        ),
        private val streamEvents: List<AiStreamEvent> = emptyList(),
    ) : AiProviderAdapter {
        var lastRequest: AiGenerationRequest? = null
            private set

        override suspend fun generate(request: AiGenerationRequest): AiGenerationResult {
            lastRequest = request
            return generateResult
        }

        override fun stream(request: AiGenerationRequest): Flow<AiStreamEvent> = flow {
            lastRequest = request
            for (event in streamEvents) emit(event)
        }
    }

    private class SuspendingAdapter(
        override val descriptor: AiProviderDescriptor,
    ) : AiProviderAdapter {
        override suspend fun generate(request: AiGenerationRequest): AiGenerationResult =
            awaitCancellation()

        override fun stream(request: AiGenerationRequest): Flow<AiStreamEvent> = emptyFlow()
    }
}
