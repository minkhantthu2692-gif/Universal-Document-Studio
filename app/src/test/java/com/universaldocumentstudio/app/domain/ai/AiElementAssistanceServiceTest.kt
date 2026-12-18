package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiElementAssistanceServiceTest {

    @Test
    fun `unconfigured routing returns not configured without reveal or provider call`() = runTest {
        val fixture = fixture(configuration = AiRoutingConfiguration())
        val counters = AiRequestUsageCounters()

        assertEquals(
            AiElementAssistancePreviewResult.NotConfigured,
            fixture.service.preview(textTableRequest()),
        )
        assertEquals(
            AiElementAssistanceResult.NotConfigured,
            fixture.service.execute(textTableRequest(), counters, DAY),
        )
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, fixture.adapter("openai").generateCalls)
    }

    @Test
    fun `preview reports selected element and image scopes plus prompt accounting without side effects`() =
        runTest {
            val adapter = visualAdapter("openai")
            val fixture = fixture(adapters = listOf(adapter))
            val request = imageTableRequest()
            val context = request.contextText!!

            val ready = fixture.service.preview(request) as AiElementAssistancePreviewResult.Ready

            assertEquals(AiTaskKind.TABLE_ASSISTANCE, ready.preview.taskKind)
            assertEquals(OPENAI_SELECTION.providerId, ready.preview.providerId)
            assertEquals(OPENAI_SELECTION.modelId, ready.preview.modelId)
            assertEquals(OPENAI_SELECTION.credentialId, ready.preview.credentialId)
            assertEquals("Work", ready.preview.credentialLabel)
            assertEquals(
                listOf(
                    AiContentScope(
                        kind = AiContentScopeKind.SELECTED_ELEMENT,
                        itemCount = 1,
                        textCharacters = context.length,
                    ),
                    AiContentScope(
                        kind = AiContentScopeKind.IMAGE,
                        itemCount = 1,
                        imageCount = 1,
                        imageBytes = request.image!!.sizeBytes.toLong(),
                    ),
                ),
                ready.preview.scopes,
            )
            assertTrue(ready.preview.promptCharacters > context.length)
            assertEquals(
                ready.preview.promptCharacters.toLong() + context.length,
                ready.preview.totalTextCharacters,
            )
            assertTrue(ready.preview.requiresConfirmation)
            assertEquals(
                setOf(AiConfirmationReason.IMAGE_OR_VISION_CONTENT),
                ready.preview.confirmationReasons,
            )
            assertEquals(0, fixture.vault.revealCalls)
            assertEquals(0, adapter.generateCalls)
        }

    @Test
    fun `text only table request completes with structured summary and reviewable suggestions`() =
        runTest {
            val summary = "The table lists two rows with item totals."
            val firstSuggestion = "Clarify the Total column header."
            val secondSuggestion = "State the currency and units for totals."
            val adapter = structuredAdapter(
                "openai",
                result = success(
                    "openai",
                    "gpt-4o",
                    """{"summary":"$summary","suggestions":["$firstSuggestion","$secondSuggestion"]}""",
                ),
            )
            val fixture = fixture(adapters = listOf(adapter))
            val request = textTableRequest()
            val context = request.contextText!!
            val counters = AiRequestUsageCounters(
                sessionRequests = 1,
                dailyRequests = 3,
                dailyEpochDay = DAY,
            )

            val completed = fixture.service.execute(request, counters, DAY)
                as AiElementAssistanceResult.Completed

            assertEquals(summary, completed.summary)
            assertEquals(
                listOf(firstSuggestion, secondSuggestion),
                completed.suggestions.map { it.text },
            )
            assertEquals(AiProviderId("openai"), completed.respondedProviderId)
            assertEquals(AiModelId("gpt-4o"), completed.respondedModelId)
            assertEquals(AiFinishReason.STOP, completed.finishReason)
            assertEquals(
                AiTokenUsage.Reported(inputTokens = 12, outputTokens = 4),
                completed.usage,
            )
            assertTrue(completed.routeMatched)
            assertEquals(
                counters.copy(sessionRequests = 2, dailyRequests = 4),
                completed.updatedCounters,
            )

            val preview = completed.preview
            assertEquals(AiTaskKind.TABLE_ASSISTANCE, preview.taskKind)
            assertEquals(
                listOf(
                    AiContentScope(
                        kind = AiContentScopeKind.SELECTED_ELEMENT,
                        itemCount = 1,
                        textCharacters = context.length,
                    ),
                ),
                preview.scopes,
            )
            assertEquals(2_048, preview.maxOutputTokens)
            assertFalse(preview.requiresConfirmation)

            val captured = adapter.requests.single()
            assertEquals(OPENAI_SELECTION.modelId, captured.modelId)
            assertEquals(OPENAI_SELECTION.providerId, captured.auth.providerId)
            assertEquals(OPENAI_SELECTION.credentialId, captured.auth.credentialId)
            assertEquals(AiGenerationParameters(maxOutputTokens = 2_048), captured.parameters)
            val format = captured.responseFormat as AiResponseFormat.JsonSchema
            assertEquals("element_assistance", format.name)
            assertTrue(format.strict)
            assertTrue(format.schemaJson.contains("\"additionalProperties\":false"))
            assertTrue(format.schemaJson.contains("\"summary\""))
            assertTrue(format.schemaJson.contains("\"suggestions\""))
            assertEquals(2, captured.messages.size)
            assertEquals(AiMessageRole.SYSTEM, captured.messages[0].role)
            val instruction = (captured.messages[0].parts.single() as AiInputPart.Text).text
            assertTrue(instruction.contains("selected table from its image and/or provided table text"))
            assertTrue(instruction.contains("proposals for human review only"))
            assertTrue(instruction.contains("never invent missing cells or values"))
            assertTrue(instruction.contains("structured JSON object"))
            assertEquals(AiMessageRole.USER, captured.messages[1].role)
            assertEquals(1, captured.messages[1].parts.size)
            val userMessage = (captured.messages[1].parts.single() as AiInputPart.Text).text
            assertTrue(
                userMessage.startsWith(
                    "Selected table element.\n\nSelected element text/data:\n$context",
                ),
            )
            assertFalse(userMessage.contains("image is attached"))
            val expectedPromptCharacters =
                instruction.length + (userMessage.length - context.length)
            assertEquals(expectedPromptCharacters, preview.promptCharacters)
            assertEquals(
                (instruction.length + userMessage.length).toLong(),
                preview.totalTextCharacters,
            )
            assertFalse(captured.auth.toString().contains(SECRET_VALUE))
            assertFalse(completed.toString().contains(summary))
            assertFalse(completed.toString().contains(firstSuggestion))
            assertEquals(1, fixture.vault.revealCalls)
            assertEquals(1, adapter.generateCalls)
        }

    @Test
    fun `figure image requires confirmation before reveal and sends the selected image`() = runTest {
        val adapter = visualAdapter(
            "openai",
            result = success("openai", "gpt-4o", """{"summary":"A line chart rises.","suggestions":[]}"""),
        )
        val fixture = fixture(adapters = listOf(adapter))
        val imageBytes = byteArrayOf(9, 8, 7, 6)
        val request = AiElementAssistanceRequest(
            tool = AiElementAssistanceTool.FIGURE,
            image = AiInputPart.Image("image/png", imageBytes),
        )
        val counters = AiRequestUsageCounters(dailyEpochDay = DAY)

        val confirmation = fixture.service.execute(request, counters, DAY)
            as AiElementAssistanceResult.ConfirmationRequired
        assertTrue(AiConfirmationReason.IMAGE_OR_VISION_CONTENT in confirmation.preview.confirmationReasons)
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, adapter.generateCalls)

        val completed = fixture.service.execute(
            request = request,
            counters = counters,
            currentEpochDay = DAY,
            confirmedReasons = setOf(AiConfirmationReason.IMAGE_OR_VISION_CONTENT),
        ) as AiElementAssistanceResult.Completed
        assertEquals("A line chart rises.", completed.summary)
        assertTrue(completed.suggestions.isEmpty())
        assertEquals(
            setOf(AiCapability.TEXT, AiCapability.STRUCTURED_OUTPUT, AiCapability.VISION),
            request.requiredCapabilities(),
        )
        assertEquals(
            counters.copy(sessionRequests = 1, dailyRequests = 1),
            completed.updatedCounters,
        )
        assertEquals(
            listOf(
                AiContentScope(
                    kind = AiContentScopeKind.IMAGE,
                    itemCount = 1,
                    imageCount = 1,
                    imageBytes = imageBytes.size.toLong(),
                ),
            ),
            completed.preview.scopes,
        )

        val captured = adapter.requests.single()
        val instruction = (captured.messages[0].parts.single() as AiInputPart.Text).text
        assertTrue(instruction.contains("selected figure image"))
        assertTrue(instruction.contains("never invent details"))
        val userParts = captured.messages[1].parts
        assertEquals(2, userParts.size)
        val userText = (userParts[0] as AiInputPart.Text).text
        assertEquals(
            "Selected figure element.\n\nA selected element image is attached.",
            userText,
        )
        val sentImage = userParts[1] as AiInputPart.Image
        assertEquals("image/png", sentImage.mimeType)
        assertTrue(sentImage.copyBytes().contentEquals(imageBytes))
        assertEquals(
            instruction.length + userText.length,
            completed.preview.promptCharacters,
        )
        assertEquals(
            completed.preview.promptCharacters.toLong(),
            completed.preview.totalTextCharacters,
        )
        assertEquals(1, fixture.vault.revealCalls)
        assertEquals(1, adapter.generateCalls)
    }

    @Test
    fun `missing image or structured output capability fails before reveal confirmation or call`() =
        runTest {
            val visualMissing = structuredAdapter("openai")
            val visualFixture = fixture(adapters = listOf(visualMissing))
            val imageRequest = imageTableRequest()

            val previewFailed = visualFixture.service.preview(imageRequest)
                as AiElementAssistancePreviewResult.Failed
            assertEquals(AiElementAssistanceFailureReason.PROVIDER_UNSUPPORTED, previewFailed.reason)
            assertEquals(
                "Selected provider lacks required capabilities: VISION",
                previewFailed.message,
            )
            val failed = visualFixture.service.execute(
                imageRequest,
                AiRequestUsageCounters(dailyEpochDay = DAY),
                DAY,
            ) as AiElementAssistanceResult.Failed
            assertEquals(AiElementAssistanceFailureReason.PROVIDER_UNSUPPORTED, failed.reason)
            assertNull(failed.preview)
            assertEquals(0, visualFixture.vault.revealCalls)
            assertEquals(0, visualMissing.generateCalls)

            val structuredMissing = FakeAdapter(
                providerId = "openai",
                capabilities = setOf(AiCapability.TEXT, AiCapability.VISION),
            )
            val structuredFixture = fixture(adapters = listOf(structuredMissing))
            val tableRequest = textTableRequest()

            val structuredPreview = structuredFixture.service.preview(tableRequest)
                as AiElementAssistancePreviewResult.Failed
            assertEquals(
                AiElementAssistanceFailureReason.PROVIDER_UNSUPPORTED,
                structuredPreview.reason,
            )
            assertEquals(
                "Selected provider lacks required capabilities: STRUCTURED_OUTPUT",
                structuredPreview.message,
            )
            val structuredFailed = structuredFixture.service.execute(
                tableRequest,
                AiRequestUsageCounters(dailyEpochDay = DAY),
                DAY,
            ) as AiElementAssistanceResult.Failed
            assertEquals(AiElementAssistanceFailureReason.PROVIDER_UNSUPPORTED, structuredFailed.reason)
            assertNull(structuredFailed.preview)
            assertEquals(0, structuredFixture.vault.revealCalls)
            assertEquals(0, structuredMissing.generateCalls)
        }

    @Test
    fun `guardrail storage budget and routing failures perform no provider call`() = runTest {
        val unreadable = fixture(settings = null)
        val unreadablePreview = unreadable.service.preview(textTableRequest())
            as AiElementAssistancePreviewResult.Failed
        assertEquals(
            AiElementAssistanceFailureReason.GUARDRAIL_STORAGE_FAILURE,
            unreadablePreview.reason,
        )
        val unreadableResult = unreadable.service.execute(
            textTableRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiElementAssistanceResult.Failed
        assertEquals(
            AiElementAssistanceFailureReason.GUARDRAIL_STORAGE_FAILURE,
            unreadableResult.reason,
        )
        assertEquals("Usage guardrail settings are unreadable", unreadableResult.message)
        assertNull(unreadableResult.preview)
        assertEquals(0, unreadable.vault.revealCalls)
        assertEquals(0, unreadable.adapter("openai").generateCalls)

        val budgeted = fixture(settings = AiUsageGuardrailSettings(sessionRequestBudget = 1))
        val rejected = budgeted.service.execute(
            textTableRequest(),
            AiRequestUsageCounters(sessionRequests = 1, dailyEpochDay = DAY),
            DAY,
        ) as AiElementAssistanceResult.Rejected
        assertEquals(AiGuardrailRejectionReason.SESSION_BUDGET_EXHAUSTED, rejected.reason)
        assertEquals(0, budgeted.vault.revealCalls)
        assertEquals(0, budgeted.adapter("openai").generateCalls)

        val routingFailed = fixture(
            configuration = AiRoutingConfiguration(
                globalDefault = AiModelSelection(
                    providerId = AiProviderId("openai"),
                    modelId = AiModelId("gpt-4o"),
                    credentialId = ApiKeyCredentialId("missing"),
                ),
            ),
        )
        val failed = routingFailed.service.execute(
            textTableRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiElementAssistanceResult.Failed
        assertEquals(AiElementAssistanceFailureReason.ROUTING_FAILURE, failed.reason)
        assertEquals("Selected credential does not exist", failed.message)
        assertNull(failed.preview)
        assertEquals(0, routingFailed.vault.revealCalls)
        assertEquals(0, routingFailed.adapter("openai").generateCalls)
    }

    @Test
    fun `credential reveal failures fail before provider call and keep preview`() = runTest {
        val notFound = fixture(
            revealResult = ApiKeyRevealResult.NotFound(ApiKeyCredentialId("cred-1")),
        )
        val notFoundResult = notFound.service.execute(
            textTableRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiElementAssistanceResult.Failed
        assertEquals(AiElementAssistanceFailureReason.CREDENTIAL_REVEAL_FAILURE, notFoundResult.reason)
        assertEquals("Selected credential does not exist", notFoundResult.message)
        assertNotNull(notFoundResult.preview)
        assertEquals(0, notFound.adapter("openai").generateCalls)

        val unreadable = fixture(
            revealResult = ApiKeyRevealResult.Failed(
                ApiKeyVaultFailureReason.CORRUPTED_SECRET,
                "damaged secret payload",
            ),
        )
        val unreadableResult = unreadable.service.execute(
            textTableRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiElementAssistanceResult.Failed
        assertEquals(AiElementAssistanceFailureReason.CREDENTIAL_REVEAL_FAILURE, unreadableResult.reason)
        assertEquals("Could not decrypt the selected credential", unreadableResult.message)
        assertNotNull(unreadableResult.preview)
        assertFalse(unreadableResult.message.contains("damaged secret payload"))
        assertEquals(0, unreadable.adapter("openai").generateCalls)

        val mismatched = fixture(
            revealResult = ApiKeyRevealResult.Revealed(
                credential = credential("cred-4", "anthropic", "Claude key"),
                secret = ApiKeySecret.of("other-secret"),
            ),
        )
        val mismatchResult = mismatched.service.execute(
            textTableRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiElementAssistanceResult.Failed
        assertEquals(AiElementAssistanceFailureReason.CREDENTIAL_REVEAL_FAILURE, mismatchResult.reason)
        assertEquals("Selected credential does not match the provider", mismatchResult.message)
        assertNotNull(mismatchResult.preview)
        assertEquals(0, mismatched.adapter("openai").generateCalls)
    }

    @Test
    fun `invalid structured replies are rejected after one consumed attempt`() = runTest {
        val longSummary = "z".repeat(AiElementAssistanceResult.MAX_SUMMARY_CHARS + 1)
        val longSuggestion = "q".repeat(AiElementAssistanceSuggestion.MAX_TEXT_CHARS + 1)
        val cases = listOf(
            Triple(
                "not-json",
                AiElementAssistanceResponseFailureReason.MALFORMED_JSON,
                "Provider response was not valid element assistance JSON",
            ),
            Triple(
                """{"summary":"S","suggestions":[],"extra":true}""",
                AiElementAssistanceResponseFailureReason.MALFORMED_JSON,
                "Provider response was not valid element assistance JSON",
            ),
            Triple(
                """{"summary":" \n\t","suggestions":[]}""",
                AiElementAssistanceResponseFailureReason.EMPTY_SUMMARY,
                "Provider returned an empty summary",
            ),
            Triple(
                """{"summary":"$longSummary","suggestions":[]}""",
                AiElementAssistanceResponseFailureReason.SUMMARY_TOO_LONG,
                "Provider summary exceeds the maximum length",
            ),
            Triple(
                """{"summary":"S","suggestions":["1","2","3","4","5","6"]}""",
                AiElementAssistanceResponseFailureReason.TOO_MANY_SUGGESTIONS,
                "Provider returned too many suggestions",
            ),
            Triple(
                """{"summary":"S","suggestions":["Good"," \n"]}""",
                AiElementAssistanceResponseFailureReason.EMPTY_SUGGESTION,
                "Provider returned an empty suggestion",
            ),
            Triple(
                """{"summary":"S","suggestions":["$longSuggestion"]}""",
                AiElementAssistanceResponseFailureReason.SUGGESTION_TOO_LONG,
                "Provider suggestion exceeds the maximum length",
            ),
            Triple(
                """{"summary":"S","suggestions":["Same","Same"]}""",
                AiElementAssistanceResponseFailureReason.DUPLICATE_SUGGESTION,
                "Provider returned duplicate suggestions",
            ),
        )
        val counters = AiRequestUsageCounters(dailyEpochDay = DAY)

        for ((text, expectedReason, expectedMessage) in cases) {
            val adapter = structuredAdapter("openai", result = success("openai", "gpt-4o", text))
            val fixture = fixture(adapters = listOf(adapter))

            val result = fixture.service.execute(textTableRequest(), counters, DAY)
            val invalid = result as AiElementAssistanceResult.InvalidResponse
            assertEquals("unexpected reason for $text", expectedReason, invalid.reason)
            assertEquals("unexpected message for $text", expectedMessage, invalid.message)
            assertEquals(
                counters.copy(sessionRequests = 1, dailyRequests = 1),
                invalid.updatedCounters,
            )
            assertEquals(1, fixture.vault.revealCalls)
            assertEquals(1, adapter.generateCalls)
            assertFalse(invalid.toString().contains("zzzzzzzzzzzzzzzzzzzz"))
        }
    }

    @Test
    fun `provider failure and adapter unsupported after approval consume counters`() = runTest {
        val failureAdapter = structuredAdapter(
            "openai",
            result = AiGenerationResult.Failure(
                AiProviderError(AiProviderErrorKind.RATE_LIMITED, "Rate limited"),
            ),
        )
        val failureFixture = fixture(adapters = listOf(failureAdapter))
        val counters = AiRequestUsageCounters(dailyEpochDay = DAY)

        val failed = failureFixture.service.execute(textTableRequest(), counters, DAY)
            as AiElementAssistanceResult.ProviderFailed
        assertEquals(AiProviderErrorKind.RATE_LIMITED, failed.error.kind)
        assertEquals("Rate limited", failed.error.message)
        assertEquals(counters.copy(sessionRequests = 1, dailyRequests = 1), failed.updatedCounters)
        assertEquals(1, failureFixture.vault.revealCalls)
        assertEquals(1, failureAdapter.generateCalls)

        val unsupportedAdapter = structuredAdapter(
            "openai",
            result = AiGenerationResult.Unsupported(setOf(AiCapability.STRUCTURED_OUTPUT)),
        )
        val unsupportedFixture = fixture(adapters = listOf(unsupportedAdapter))
        val unsupported = unsupportedFixture.service.execute(textTableRequest(), counters, DAY)
            as AiElementAssistanceResult.Unsupported
        assertEquals(setOf(AiCapability.STRUCTURED_OUTPUT), unsupported.missingCapabilities)
        assertEquals(
            counters.copy(sessionRequests = 1, dailyRequests = 1),
            unsupported.updatedCounters,
        )
        assertEquals(1, unsupportedFixture.vault.revealCalls)
        assertEquals(1, unsupportedAdapter.generateCalls)
    }

    @Test
    fun `actual provider and model mismatch is exposed and cancellation propagates`() = runTest {
        val mismatchAdapter = structuredAdapter(
            "openai",
            result = AiGenerationResult.Success(
                AiGenerationResponse(
                    providerId = AiProviderId("openai"),
                    modelId = AiModelId("other-model"),
                    text = """{"summary":"Summary","suggestions":[]}""",
                    finishReason = AiFinishReason.LENGTH,
                    usage = AiTokenUsage.Unknown,
                ),
            ),
        )
        val mismatchFixture = fixture(adapters = listOf(mismatchAdapter))
        val completed = mismatchFixture.service.execute(
            textTableRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiElementAssistanceResult.Completed
        assertFalse(completed.routeMatched)
        assertEquals(AiModelId("other-model"), completed.respondedModelId)
        assertEquals(AiFinishReason.LENGTH, completed.finishReason)
        assertEquals(AiTokenUsage.Unknown, completed.usage)
        assertEquals("Summary", completed.summary)

        val cancelReveal = fixture(cancelReveal = true)
        val revealResult = runCatching {
            cancelReveal.service.execute(
                textTableRequest(),
                AiRequestUsageCounters(dailyEpochDay = DAY),
                DAY,
            )
        }
        assertTrue(revealResult.exceptionOrNull() is CancellationException)
        assertEquals(0, cancelReveal.adapter("openai").generateCalls)

        val cancellingAdapter = structuredAdapter(
            "openai",
            generateError = CancellationException("cancelled"),
        )
        val cancelGenerate = fixture(adapters = listOf(cancellingAdapter))
        val generateResult = runCatching {
            cancelGenerate.service.execute(
                textTableRequest(),
                AiRequestUsageCounters(dailyEpochDay = DAY),
                DAY,
            )
        }
        assertTrue(generateResult.exceptionOrNull() is CancellationException)
        assertEquals(1, cancelGenerate.vault.revealCalls)
        assertEquals(1, cancellingAdapter.generateCalls)
    }

    @Test
    fun `chart text and image preview sends both scopes and the chart instruction`() = runTest {
        val adapter = visualAdapter(
            "openai",
            result = success(
                "openai",
                "gpt-4o",
                """{"summary":"Sales grew from 1 to 2.","suggestions":["Add axis units."]}""",
            ),
        )
        val fixture = fixture(adapters = listOf(adapter))
        val request = AiElementAssistanceRequest(
            tool = AiElementAssistanceTool.CHART,
            image = AiInputPart.Image("image/jpeg", byteArrayOf(4, 5, 6)),
            contextText = "Q1: 1\nQ2: 2",
        )

        val completed = fixture.service.execute(
            request,
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
            confirmedReasons = setOf(AiConfirmationReason.IMAGE_OR_VISION_CONTENT),
        ) as AiElementAssistanceResult.Completed

        assertEquals(AiTaskKind.CHART_ASSISTANCE, completed.preview.taskKind)
        assertEquals(
            listOf(
                AiContentScopeKind.SELECTED_ELEMENT,
                AiContentScopeKind.IMAGE,
            ),
            completed.preview.scopes.map { it.kind },
        )
        val instruction = (adapter.requests.single().messages[0].parts.single() as AiInputPart.Text).text
        assertTrue(instruction.contains("selected chart from its image and/or provided chart data"))
        assertTrue(instruction.contains("never invent values"))
    }

    private fun fixture(
        configuration: AiRoutingConfiguration = AiRoutingConfiguration(
            globalDefault = OPENAI_SELECTION,
        ),
        settings: AiUsageGuardrailSettings? = AiUsageGuardrailSettings(),
        credentials: List<ApiKeyCredential> = defaultCredentials(),
        adapters: List<FakeAdapter> = listOf(structuredAdapter("openai")),
        revealResult: ApiKeyRevealResult? = null,
        cancelReveal: Boolean = false,
    ): Fixture {
        val vault = FakeVault(credentials, revealResult, cancelReveal)
        val routingStore = FakeRoutingStore(configuration)
        val guardrailStore = FakeGuardrailStore(settings)
        val registry = AiProviderRegistry(adapters)
        val routing = AiRoutingService(store = routingStore, vault = vault, registry = registry)
        val guardrails = AiUsageGuardrailService(guardrailStore)
        return Fixture(
            service = AiElementAssistanceService(
                routing = routing,
                vault = vault,
                registry = registry,
                guardrails = guardrails,
            ),
            vault = vault,
            routingStore = routingStore,
            guardrailStore = guardrailStore,
            adapters = adapters,
        )
    }

    private data class Fixture(
        val service: AiElementAssistanceService,
        val vault: FakeVault,
        val routingStore: FakeRoutingStore,
        val guardrailStore: FakeGuardrailStore,
        val adapters: List<FakeAdapter>,
    ) {
        fun adapter(providerId: String): FakeAdapter =
            adapters.first { it.descriptor.providerId == AiProviderId(providerId) }
    }

    private class FakeRoutingStore(
        var configuration: AiRoutingConfiguration?,
    ) : AiRoutingStore {
        override suspend fun read(): AiRoutingConfiguration? = configuration

        override suspend fun write(configuration: AiRoutingConfiguration): Boolean {
            this.configuration = configuration
            return true
        }
    }

    private class FakeGuardrailStore(
        var stored: AiUsageGuardrailSettings?,
    ) : AiUsageGuardrailStore {
        override suspend fun read(): AiUsageGuardrailSettings? = stored

        override suspend fun write(settings: AiUsageGuardrailSettings): Boolean {
            stored = settings
            return true
        }
    }

    private class FakeVault(
        initial: List<ApiKeyCredential>,
        private val revealResult: ApiKeyRevealResult?,
        private val cancelReveal: Boolean,
    ) : ApiKeyVault {
        val current = MutableStateFlow(initial)
        var revealCalls: Int = 0
            private set

        override val credentials: Flow<List<ApiKeyCredential>> = current

        override suspend fun save(request: ApiKeySaveRequest): ApiKeySaveResult = error("not used")

        override suspend fun reveal(credentialId: ApiKeyCredentialId): ApiKeyRevealResult {
            revealCalls++
            if (cancelReveal) throw CancellationException("cancelled")
            revealResult?.let { return it }
            val credential = current.value.firstOrNull { it.credentialId == credentialId }
                ?: return ApiKeyRevealResult.NotFound(credentialId)
            return ApiKeyRevealResult.Revealed(credential, ApiKeySecret.of(SECRET_VALUE))
        }

        override suspend fun delete(credentialId: ApiKeyCredentialId): ApiKeyDeleteResult =
            error("not used")

        override suspend fun selectDefault(credentialId: ApiKeyCredentialId): ApiKeyDefaultResult =
            error("not used")

        override suspend fun clearDefault(providerId: AiProviderId): ApiKeyDefaultResult =
            error("not used")

        override suspend fun rename(
            credentialId: ApiKeyCredentialId,
            userLabel: String,
        ): ApiKeyRenameResult = error("not used")

        override suspend fun updateHealth(
            credentialId: ApiKeyCredentialId,
            healthStatus: ApiKeyHealthStatus,
            lastTestedAtEpochMillis: Long?,
        ): ApiKeyHealthUpdateResult = error("not used")
    }

    private class FakeAdapter(
        providerId: String,
        capabilities: Set<AiCapability> = setOf(
            AiCapability.TEXT,
            AiCapability.STRUCTURED_OUTPUT,
        ),
        var result: AiGenerationResult? = null,
        var generateError: Throwable? = null,
    ) : AiProviderAdapter {
        override val descriptor: AiProviderDescriptor = AiProviderDescriptor(
            providerId = AiProviderId(providerId),
            displayName = providerId,
            capabilities = capabilities,
            supportsModelDiscovery = false,
        )

        val requests: MutableList<AiGenerationRequest> = mutableListOf()
        var generateCalls: Int = 0
            private set

        override suspend fun generate(request: AiGenerationRequest): AiGenerationResult {
            generateCalls++
            requests += request
            generateError?.let { throw it }
            return result ?: error("no result configured")
        }

        override fun stream(request: AiGenerationRequest): Flow<AiStreamEvent> = error("not used")
    }

    private companion object {
        const val DAY: Long = 20_000L
        const val SECRET_VALUE: String = "test-secret-value"

        val OPENAI_SELECTION = AiModelSelection(
            providerId = AiProviderId("openai"),
            modelId = AiModelId("gpt-4o"),
            credentialId = ApiKeyCredentialId("cred-1"),
        )

        fun textTableRequest(): AiElementAssistanceRequest = AiElementAssistanceRequest(
            tool = AiElementAssistanceTool.TABLE,
            contextText = "Item,Total\nA,10\nB,20",
        )

        fun imageTableRequest(): AiElementAssistanceRequest = AiElementAssistanceRequest(
            tool = AiElementAssistanceTool.TABLE,
            image = AiInputPart.Image("image/png", byteArrayOf(1, 2, 3)),
            contextText = "Row 1,10\nRow 2,20",
        )

        fun structuredAdapter(
            providerId: String,
            result: AiGenerationResult? = null,
            generateError: Throwable? = null,
        ): FakeAdapter = FakeAdapter(
            providerId = providerId,
            capabilities = setOf(AiCapability.TEXT, AiCapability.STRUCTURED_OUTPUT),
            result = result,
            generateError = generateError,
        )

        fun visualAdapter(
            providerId: String,
            result: AiGenerationResult? = null,
            generateError: Throwable? = null,
        ): FakeAdapter = FakeAdapter(
            providerId = providerId,
            capabilities = setOf(
                AiCapability.TEXT,
                AiCapability.STRUCTURED_OUTPUT,
                AiCapability.VISION,
            ),
            result = result,
            generateError = generateError,
        )

        fun success(providerId: String, modelId: String, text: String): AiGenerationResult =
            AiGenerationResult.Success(
                AiGenerationResponse(
                    providerId = AiProviderId(providerId),
                    modelId = AiModelId(modelId),
                    text = text,
                    finishReason = AiFinishReason.STOP,
                    usage = AiTokenUsage.Reported(inputTokens = 12, outputTokens = 4),
                ),
            )

        fun defaultCredentials(): List<ApiKeyCredential> = listOf(
            credential("cred-1", "openai", "Work"),
            credential("cred-2", "openai", "Personal"),
            credential("cred-4", "anthropic", "Claude key"),
        )

        fun credential(id: String, provider: String, label: String) = ApiKeyCredential(
            credentialId = ApiKeyCredentialId(id),
            providerId = AiProviderId(provider),
            userLabel = label,
            createdAtEpochMillis = 1_000L,
            updatedAtEpochMillis = 1_000L,
        )
    }
}
