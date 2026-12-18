package com.universaldocumentstudio.app.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProviderModelsTest {

    @Test
    fun `model ids accept stable identifiers and reject unsafe input`() {
        listOf(
            "gpt-4o",
            "openai/gpt-4.1-mini",
            "models/gemini-2.5-pro",
            "claude-sonnet-4@20260101",
            "a".repeat(200),
        ).forEach { valid ->
            assertEquals(valid, AiModelId(valid).value)
        }
        listOf("", " gpt-4", "gpt 4", "gpt-4\n", "gpt-4\t", "gpt\u0000", "модель", "a".repeat(201))
            .forEach { invalid ->
                assertRejected("Expected rejection for model id '$invalid'") { AiModelId(invalid) }
            }
    }

    @Test
    fun `provider descriptors require text capability and a valid display name`() {
        val valid = AiProviderDescriptor(
            providerId = AiProviderId("openai"),
            displayName = "OpenAI",
            capabilities = setOf(AiCapability.TEXT, AiCapability.VISION),
            supportsModelDiscovery = true,
        )
        assertEquals(setOf(AiCapability.TEXT, AiCapability.VISION), valid.capabilities)
        assertTrue(valid.supportsModelDiscovery)

        assertRejected("A generation adapter without TEXT must be rejected") {
            AiProviderDescriptor(
                providerId = AiProviderId("openai"),
                displayName = "OpenAI",
                capabilities = setOf(AiCapability.VISION),
                supportsModelDiscovery = false,
            )
        }
        listOf("", "   ", "a".repeat(81), "OpenAI\n", "OpenAI\u0000").forEach { invalidName ->
            assertRejected("Expected display name rejection for '$invalidName'") {
                AiProviderDescriptor(
                    providerId = AiProviderId("openai"),
                    displayName = invalidName,
                    capabilities = setOf(AiCapability.TEXT),
                    supportsModelDiscovery = false,
                )
            }
        }
    }

    @Test
    fun `message parts validate text and image bounds`() {
        assertEquals("hello", AiInputPart.Text("hello").text)
        assertRejected("Empty text part must be rejected") { AiInputPart.Text("") }
        assertRejected("Oversized text part must be rejected") {
            AiInputPart.Text("a".repeat(AiInputPart.Text.MAX_TEXT_CHARS + 1))
        }
        assertEquals(
            AiInputPart.Text.MAX_TEXT_CHARS,
            AiInputPart.Text("a".repeat(AiInputPart.Text.MAX_TEXT_CHARS)).text.length,
        )

        val bytes = byteArrayOf(1, 2, 3, 4)
        val image = AiInputPart.Image("image/png", bytes)
        assertEquals("image/png", image.mimeType)
        assertEquals(4, image.sizeBytes)
        bytes[0] = 9
        assertEquals(1.toByte(), image.copyBytes()[0])
        val copy = image.copyBytes()
        assertNotSame(copy, image.copyBytes())
        assertEquals(image, AiInputPart.Image("image/png", byteArrayOf(1, 2, 3, 4)))
        assertEquals(image.hashCode(), AiInputPart.Image("image/png", byteArrayOf(1, 2, 3, 4)).hashCode())
        assertEquals("Image(mimeType=image/png, sizeBytes=4)", image.toString())
        assertFalse(image.toString().contains("1, 2, 3"))

        listOf("application/pdf", "image/jpg", "IMAGE/PNG", "image/svg+xml", "").forEach { mime ->
            assertRejected("Expected MIME rejection for '$mime'") {
                AiInputPart.Image(mime, byteArrayOf(1))
            }
        }
        assertRejected("Empty image bytes must be rejected") {
            AiInputPart.Image("image/png", ByteArray(0))
        }
        assertRejected("Oversized image bytes must be rejected") {
            AiInputPart.Image("image/png", ByteArray(AiInputPart.Image.MAX_IMAGE_BYTES + 1))
        }

        assertRejected("Message without parts must be rejected") {
            AiMessage(AiMessageRole.USER, emptyList())
        }
        val message = AiMessage(AiMessageRole.USER, listOf(AiInputPart.Text("hi"), image))
        assertEquals(2, message.parts.size)
        assertEquals(AiMessageRole.USER, message.role)
    }

    @Test
    fun `generation parameters validate token and temperature bounds`() {
        assertEquals(1, AiGenerationParameters(maxOutputTokens = 1).maxOutputTokens)
        assertEquals(
            AiGenerationParameters.MAX_OUTPUT_TOKENS,
            AiGenerationParameters(maxOutputTokens = AiGenerationParameters.MAX_OUTPUT_TOKENS).maxOutputTokens,
        )
        assertEquals(0.0, AiGenerationParameters(maxOutputTokens = 10, temperature = 0.0).temperature)
        assertEquals(
            AiGenerationParameters.MAX_TEMPERATURE,
            AiGenerationParameters(maxOutputTokens = 10, temperature = AiGenerationParameters.MAX_TEMPERATURE).temperature,
        )
        assertEquals(null, AiGenerationParameters(maxOutputTokens = 10).temperature)

        listOf(0, -1, AiGenerationParameters.MAX_OUTPUT_TOKENS + 1).forEach { invalid ->
            assertRejected("Expected maxOutputTokens rejection for $invalid") {
                AiGenerationParameters(maxOutputTokens = invalid)
            }
        }
        listOf(-0.01, 2.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { invalid ->
            assertRejected("Expected temperature rejection for $invalid") {
                AiGenerationParameters(maxOutputTokens = 10, temperature = invalid)
            }
        }
    }

    @Test
    fun `requests validate messages timeout and total content limits`() {
        val minimal = request()
        assertEquals(setOf(AiCapability.TEXT), minimal.requiredCapabilities())
        assertEquals(AiGenerationRequest.DEFAULT_TIMEOUT_MILLIS, minimal.timeoutMillis)

        assertRejected("Empty conversation must be rejected") {
            request(messages = emptyList())
        }
        assertRejected("Too many messages must be rejected") {
            request(
                messages = List(AiGenerationRequest.MAX_MESSAGES + 1) {
                    AiMessage(AiMessageRole.USER, listOf(AiInputPart.Text("x")))
                },
            )
        }
        val fullConversation = request(
            messages = List(AiGenerationRequest.MAX_MESSAGES) {
                AiMessage(AiMessageRole.USER, listOf(AiInputPart.Text("x")))
            },
        )
        assertEquals(AiGenerationRequest.MAX_MESSAGES, fullConversation.messages.size)

        listOf(
            AiGenerationRequest.MIN_TIMEOUT_MILLIS - 1,
            AiGenerationRequest.MAX_TIMEOUT_MILLIS + 1,
        ).forEach { invalid ->
            assertRejected("Expected timeout rejection for $invalid") {
                request(timeoutMillis = invalid)
            }
        }
        request(timeoutMillis = AiGenerationRequest.MIN_TIMEOUT_MILLIS)
        request(timeoutMillis = AiGenerationRequest.MAX_TIMEOUT_MILLIS)

        val part = "a".repeat(AiInputPart.Text.MAX_TEXT_CHARS)
        assertRejected("Total request text above the limit must be rejected") {
            request(
                messages = listOf(
                    AiMessage(AiMessageRole.USER, listOf(AiInputPart.Text(part))),
                    AiMessage(AiMessageRole.USER, listOf(AiInputPart.Text(part))),
                    AiMessage(AiMessageRole.USER, listOf(AiInputPart.Text("x"))),
                ),
            )
        }
        val acceptedText = request(
            messages = listOf(
                AiMessage(AiMessageRole.USER, listOf(AiInputPart.Text(part))),
                AiMessage(AiMessageRole.ASSISTANT, listOf(AiInputPart.Text(part))),
            ),
        )
        assertEquals(setOf(AiCapability.TEXT), acceptedText.requiredCapabilities())

        val maxImage = AiInputPart.Image("image/jpeg", ByteArray(AiInputPart.Image.MAX_IMAGE_BYTES) { 1 })
        assertRejected("Total request image bytes above the limit must be rejected") {
            request(
                messages = listOf(
                    AiMessage(AiMessageRole.USER, listOf(maxImage, maxImage)),
                    AiMessage(AiMessageRole.USER, listOf(AiInputPart.Image("image/jpeg", byteArrayOf(1)))),
                ),
            )
        }
    }

    @Test
    fun `required capabilities reflect images and structured output but not streaming`() {
        val image = AiInputPart.Image("image/webp", byteArrayOf(7, 8, 9))
        assertEquals(
            setOf(AiCapability.TEXT, AiCapability.VISION),
            request(
                messages = listOf(
                    AiMessage(
                        AiMessageRole.USER,
                        listOf(AiInputPart.Text("describe"), image),
                    ),
                ),
            ).requiredCapabilities(),
        )
        val schema = AiResponseFormat.JsonSchema("answer", """{"type":"object"}""")
        assertEquals(
            setOf(AiCapability.TEXT, AiCapability.STRUCTURED_OUTPUT),
            request(responseFormat = schema).requiredCapabilities(),
        )
        assertEquals(
            setOf(AiCapability.TEXT, AiCapability.VISION, AiCapability.STRUCTURED_OUTPUT),
            request(
                messages = listOf(AiMessage(AiMessageRole.USER, listOf(image))),
                responseFormat = schema,
            ).requiredCapabilities(),
        )
        assertFalse(AiCapability.STREAMING in request().requiredCapabilities())
    }

    @Test
    fun `json schema response format validates name and object schema`() {
        assertEquals(AiResponseFormat.Text, AiResponseFormat.Text)
        val schema = AiResponseFormat.JsonSchema(
            name = "translation_result",
            schemaJson = """{"type":"object","properties":{"text":{"type":"string"}}}""",
        )
        assertTrue(schema.strict)
        assertFalse(schema.copy(strict = false).strict)
        AiResponseFormat.JsonSchema("A-b_1", """{"type":"object"}""")

        listOf("", "bad name", "bad/name", "a".repeat(65)).forEach { invalid ->
            assertRejected("Expected schema name rejection for '$invalid'") {
                AiResponseFormat.JsonSchema(invalid, """{"type":"object"}""")
            }
        }
        listOf("", "   ", "{", "[]", "\"value\"", "null", "42").forEach { invalid ->
            assertRejected("Expected schema JSON rejection for '$invalid'") {
                AiResponseFormat.JsonSchema("answer", invalid)
            }
        }
        assertRejected("Oversized schema JSON must be rejected") {
            AiResponseFormat.JsonSchema(
                "answer",
                "{\"type\":\"object\",\"description\":\"" + "x".repeat(65 * 1024) + "\"}",
            )
        }
    }

    @Test
    fun `auth and request formatting redact the secret`() {
        val secretValue = "sk-test-secret-0123456789abcdef"
        val auth = auth(secretValue)
        assertFalse(auth.toString().contains(secretValue))
        assertTrue(auth.toString().contains("secret=***"))
        assertTrue(auth.toString().contains("cred-1"))
        assertTrue(auth.toString().contains("openai"))
        assertFalse(request().toString().contains(secretValue))
    }

    @Test
    fun `token usage stays unknown unless the provider reports counts`() {
        assertEquals(AiTokenUsage.Unknown, AiTokenUsage.Unknown)
        assertEquals(null, (AiTokenUsage.Reported(inputTokens = 10)).totalTokens)
        assertEquals(null, (AiTokenUsage.Reported(outputTokens = 20)).totalTokens)
        assertEquals(30L, (AiTokenUsage.Reported(inputTokens = 10, outputTokens = 20)).totalTokens)
        assertEquals(0L, (AiTokenUsage.Reported(inputTokens = 0, outputTokens = 0)).totalTokens)
        assertEquals(10L, AiTokenUsage.Reported(inputTokens = 10).inputTokens)
        assertEquals(null, AiTokenUsage.Reported(outputTokens = 5).inputTokens)

        assertRejected("Usage with no counts must be rejected") { AiTokenUsage.Reported() }
        assertRejected("Negative input tokens must be rejected") {
            AiTokenUsage.Reported(inputTokens = -1)
        }
        assertRejected("Negative output tokens must be rejected") {
            AiTokenUsage.Reported(outputTokens = -1)
        }
        assertRejected("Oversized token count must be rejected") {
            AiTokenUsage.Reported(inputTokens = AiTokenUsage.Reported.MAX_TOKENS + 1)
        }
    }

    @Test
    fun `provider errors reject empty oversized or control messages`() {
        val error = AiProviderError(AiProviderErrorKind.RATE_LIMITED, "Rate limit reached")
        assertEquals(AiProviderErrorKind.RATE_LIMITED, error.kind)
        assertEquals(
            AiProviderError.MAX_MESSAGE_LENGTH,
            AiProviderError(AiProviderErrorKind.UNKNOWN, "a".repeat(AiProviderError.MAX_MESSAGE_LENGTH))
                .message.length,
        )
        assertRejected("Blank error message must be rejected") {
            AiProviderError(AiProviderErrorKind.UNKNOWN, "   ")
        }
        assertRejected("Oversized error message must be rejected") {
            AiProviderError(AiProviderErrorKind.UNKNOWN, "a".repeat(AiProviderError.MAX_MESSAGE_LENGTH + 1))
        }
        listOf("bad\nmessage", "bad\tmessage", "bad\u0000message").forEach { invalid ->
            assertRejected("Control characters must be rejected") {
                AiProviderError(AiProviderErrorKind.UNKNOWN, invalid)
            }
        }
    }

    @Test
    fun `responses results and stream events keep bounded invariants`() {
        val response = AiGenerationResponse(
            providerId = AiProviderId("openai"),
            modelId = AiModelId("gpt-4o"),
            text = "answer",
            finishReason = AiFinishReason.STOP,
        )
        assertEquals(AiTokenUsage.Unknown, response.usage)
        assertEquals(
            AiFinishReason.CONTENT_FILTER,
            response.copy(text = "", finishReason = AiFinishReason.CONTENT_FILTER).finishReason,
        )
        assertRejected("Oversized response text must be rejected") {
            response.copy(text = "a".repeat(AiGenerationResponse.MAX_RESPONSE_CHARS + 1))
        }

        assertEquals(
            AiGenerationResult.Success(response),
            AiGenerationResult.Success(response),
        )
        assertRejected("Unsupported result without missing capabilities must be rejected") {
            AiGenerationResult.Unsupported(emptySet())
        }
        assertEquals(
            setOf(AiCapability.VISION),
            (AiGenerationResult.Unsupported(setOf(AiCapability.VISION)) as AiGenerationResult.Unsupported)
                .missingCapabilities,
        )
        val failureError = AiProviderError(AiProviderErrorKind.TIMEOUT, "Request timed out")
        val failure: AiGenerationResult = AiGenerationResult.Failure(failureError)
        assertTrue(failure is AiGenerationResult.Failure)
        assertEquals(failureError, (failure as AiGenerationResult.Failure).error)

        assertEquals("Hel", (AiStreamEvent.TextDelta("Hel") as AiStreamEvent.TextDelta).text)
        assertRejected("Empty stream delta must be rejected") { AiStreamEvent.TextDelta("") }
        assertRejected("Unsupported stream event without missing capabilities must be rejected") {
            AiStreamEvent.Unsupported(emptySet())
        }
        assertEquals(AiStreamEvent.Completed(response), AiStreamEvent.Completed(response))
        assertEquals(
            AiStreamEvent.Failed(AiProviderError(AiProviderErrorKind.NETWORK, "Offline")),
            AiStreamEvent.Failed(AiProviderError(AiProviderErrorKind.NETWORK, "Offline")),
        )
    }

    private fun request(
        messages: List<AiMessage> = listOf(
            AiMessage(AiMessageRole.USER, listOf(AiInputPart.Text("Hello"))),
        ),
        responseFormat: AiResponseFormat = AiResponseFormat.Text,
        parameters: AiGenerationParameters = AiGenerationParameters(maxOutputTokens = 256),
        timeoutMillis: Long = AiGenerationRequest.DEFAULT_TIMEOUT_MILLIS,
    ): AiGenerationRequest = AiGenerationRequest(
        auth = auth(),
        modelId = AiModelId("test-model"),
        messages = messages,
        parameters = parameters,
        responseFormat = responseFormat,
        timeoutMillis = timeoutMillis,
    )

    private fun auth(secretValue: String = "sk-test-secret-0123456789"): AiProviderAuth =
        AiProviderAuth(
            credentialId = ApiKeyCredentialId("cred-1"),
            providerId = AiProviderId("openai"),
            secret = ApiKeySecret.of(secretValue),
        )

    private fun assertRejected(message: String, block: () -> Unit) {
        val error = runCatching(block).exceptionOrNull()
        assertTrue("$message but got $error", error is IllegalArgumentException)
    }
}
