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

class AiDocumentQaServiceTest {

    @Test
    fun `unconfigured routing returns not configured without reveal or provider call`() = runTest {
        val fixture = fixture(configuration = AiRoutingConfiguration())
        val counters = AiRequestUsageCounters()

        assertEquals(
            AiDocumentQaPreviewResult.NotConfigured,
            fixture.service.preview(sampleRequest()),
        )
        assertEquals(
            AiDocumentQaResult.NotConfigured,
            fixture.service.execute(sampleRequest(), counters, DAY),
        )
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, fixture.adapter("openai").generateCalls)
    }

    @Test
    fun `preview returns excerpts scope page metadata and prompt counts without side effects`() = runTest {
        val adapter = structuredAdapter("openai")
        val fixture = fixture(adapters = listOf(adapter))
        val request = AiDocumentQaRequest(
            question = "What is the total?",
            excerpts = listOf(
                AiDocumentExcerpt(AiDocumentExcerptId("e1"), "Total: 42", pageNumber = 2),
                AiDocumentExcerpt(AiDocumentExcerptId("e2"), "No page"),
                AiDocumentExcerpt(AiDocumentExcerptId("e3"), "Cover", pageNumber = 0),
            ),
        )

        val ready = fixture.service.preview(request) as AiDocumentQaPreviewResult.Ready

        assertEquals(AiTaskKind.DOCUMENT_QA, ready.preview.taskKind)
        assertEquals(OPENAI_SELECTION.providerId, ready.preview.providerId)
        assertEquals(OPENAI_SELECTION.modelId, ready.preview.modelId)
        assertEquals(OPENAI_SELECTION.credentialId, ready.preview.credentialId)
        assertEquals("Work", ready.preview.credentialLabel)
        assertEquals(
            AiContentScope(
                kind = AiContentScopeKind.EXCERPTS,
                itemCount = 3,
                textCharacters = request.totalExcerptCharacters,
                pageNumbers = listOf(0, 2),
            ),
            ready.preview.scopes.single(),
        )
        assertTrue(ready.preview.promptCharacters > request.question.length)
        assertEquals(
            ready.preview.promptCharacters.toLong() + request.totalExcerptCharacters,
            ready.preview.totalTextCharacters,
        )
        assertFalse(ready.preview.requiresConfirmation)
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, adapter.generateCalls)
    }

    @Test
    fun `successful Q and A sends structured grounded messages and maps validated citations`() = runTest {
        val adapter = structuredAdapter(
            "openai",
            result = success(
                providerId = "openai",
                modelId = "gpt-4o",
                text = """{"answer":"The total is 42.","citations":["e3","e1"]}""",
            ),
        )
        val fixture = fixture(adapters = listOf(adapter))
        val request = AiDocumentQaRequest(
            question = "  What is the total?\n",
            excerpts = listOf(
                AiDocumentExcerpt(AiDocumentExcerptId("e1"), "Total: 42", pageNumber = 2),
                AiDocumentExcerpt(AiDocumentExcerptId("e2"), "Appendix text"),
                AiDocumentExcerpt(AiDocumentExcerptId("e3"), "Cover page", pageNumber = 0),
            ),
        )
        val counters = AiRequestUsageCounters(
            sessionRequests = 1,
            dailyRequests = 3,
            dailyEpochDay = DAY,
        )

        val result = fixture.service.execute(request, counters, DAY)

        val completed = result as AiDocumentQaResult.Completed
        assertEquals("The total is 42.", completed.answer)
        assertEquals(
            listOf(
                AiDocumentQaCitation(AiDocumentExcerptId("e1"), pageNumber = 2),
                AiDocumentQaCitation(AiDocumentExcerptId("e3"), pageNumber = 0),
            ),
            completed.citations,
        )
        assertEquals(AiProviderId("openai"), completed.respondedProviderId)
        assertEquals(AiModelId("gpt-4o"), completed.respondedModelId)
        assertEquals(AiFinishReason.STOP, completed.finishReason)
        assertEquals(AiTokenUsage.Reported(inputTokens = 12, outputTokens = 4), completed.usage)
        assertTrue(completed.routeMatched)
        assertEquals(
            counters.copy(sessionRequests = 2, dailyRequests = 4),
            completed.updatedCounters,
        )

        val preview = completed.preview
        assertEquals(AiTaskKind.DOCUMENT_QA, preview.taskKind)
        assertEquals(AiContentScopeKind.EXCERPTS, preview.scopes.single().kind)
        assertEquals(3, preview.scopes.single().itemCount)
        assertEquals(request.totalExcerptCharacters, preview.scopes.single().textCharacters)
        assertEquals(listOf(0, 2), preview.scopes.single().pageNumbers)
        assertEquals(2_048, preview.maxOutputTokens)
        assertFalse(preview.requiresConfirmation)

        val captured = adapter.requests.single()
        assertEquals(OPENAI_SELECTION.modelId, captured.modelId)
        assertEquals(OPENAI_SELECTION.providerId, captured.auth.providerId)
        assertEquals(OPENAI_SELECTION.credentialId, captured.auth.credentialId)
        assertEquals(AiGenerationParameters(maxOutputTokens = 2_048), captured.parameters)
        val format = captured.responseFormat as AiResponseFormat.JsonSchema
        assertEquals("document_qa_answer", format.name)
        assertTrue(format.strict)
        assertTrue(format.schemaJson.contains("\"answer\""))
        assertTrue(format.schemaJson.contains("\"citations\""))
        assertEquals(2, captured.messages.size)
        assertEquals(AiMessageRole.SYSTEM, captured.messages[0].role)
        val instruction = (captured.messages[0].parts.single() as AiInputPart.Text).text
        assertTrue(instruction.contains("only the supplied document excerpts"))
        assertTrue(instruction.contains("never invent citation IDs"))
        assertTrue(instruction.contains("structured JSON"))
        assertEquals(AiMessageRole.USER, captured.messages[1].role)
        val userMessage = (captured.messages[1].parts.single() as AiInputPart.Text).text
        assertTrue(userMessage.startsWith("Question:\n  What is the total?\n"))
        assertTrue(userMessage.contains("[e1] page=2\nTotal: 42"))
        assertTrue(userMessage.contains("[e2]\nAppendix text"))
        assertTrue(userMessage.contains("[e3] page=0\nCover page"))
        val expectedPromptCharacters =
            instruction.length + (userMessage.length - request.totalExcerptCharacters)
        assertEquals(expectedPromptCharacters, preview.promptCharacters)
        assertEquals(
            (instruction.length + userMessage.length).toLong(),
            preview.totalTextCharacters,
        )
        assertFalse(captured.auth.toString().contains(SECRET_VALUE))
        assertFalse(completed.toString().contains("The total is 42."))
        assertFalse(completed.toString().contains("e1"))
        assertEquals(1, fixture.vault.revealCalls)
        assertEquals(1, adapter.generateCalls)
    }

    @Test
    fun `provider without structured output fails before reveal confirmation or call`() = runTest {
        val adapter = FakeAdapter(
            providerId = "openai",
            capabilities = setOf(AiCapability.TEXT),
        )
        val fixture = fixture(adapters = listOf(adapter))

        val preview = fixture.service.preview(sampleRequest()) as AiDocumentQaPreviewResult.Failed
        assertEquals(AiDocumentQaFailureReason.PROVIDER_UNSUPPORTED, preview.reason)
        assertEquals("Selected provider does not support structured document Q&A output", preview.message)

        val result = fixture.service.execute(
            sampleRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiDocumentQaResult.Failed
        assertEquals(AiDocumentQaFailureReason.PROVIDER_UNSUPPORTED, result.reason)
        assertNull(result.preview)
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, adapter.generateCalls)
    }

    @Test
    fun `large excerpts require confirmation before reveal and then complete`() = runTest {
        val adapter = structuredAdapter(
            "openai",
            result = success("openai", "gpt-4o", """{"answer":"Summary","citations":[]}"""),
        )
        val fixture = fixture(adapters = listOf(adapter))
        val request = AiDocumentQaRequest(
            question = "Summarize",
            excerpts = (1..3).map {
                AiDocumentExcerpt(
                    AiDocumentExcerptId("e$it"),
                    "a".repeat(AiDocumentExcerpt.MAX_EXCERPT_TEXT_CHARS),
                    pageNumber = it - 1,
                )
            },
        )
        val counters = AiRequestUsageCounters(dailyEpochDay = DAY)

        val pending = fixture.service.execute(request, counters, DAY)
        val confirmation = pending as AiDocumentQaResult.ConfirmationRequired
        assertTrue(
            AiConfirmationReason.LARGE_CONTEXT in confirmation.preview.confirmationReasons,
        )
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, adapter.generateCalls)

        val approved = fixture.service.execute(
            request = request,
            counters = counters,
            currentEpochDay = DAY,
            confirmedReasons = setOf(AiConfirmationReason.LARGE_CONTEXT),
        )
        val completed = approved as AiDocumentQaResult.Completed
        assertEquals("Summary", completed.answer)
        assertTrue(completed.citations.isEmpty())
        assertEquals(counters.copy(sessionRequests = 1, dailyRequests = 1), completed.updatedCounters)
        assertEquals(1, fixture.vault.revealCalls)
        assertEquals(1, adapter.generateCalls)
    }

    @Test
    fun `guardrail storage budget and routing failures perform no provider call`() = runTest {
        val unreadable = fixture(settings = null)
        val unreadablePreview =
            unreadable.service.preview(sampleRequest()) as AiDocumentQaPreviewResult.Failed
        assertEquals(AiDocumentQaFailureReason.GUARDRAIL_STORAGE_FAILURE, unreadablePreview.reason)
        val unreadableResult = unreadable.service.execute(
            sampleRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiDocumentQaResult.Failed
        assertEquals(AiDocumentQaFailureReason.GUARDRAIL_STORAGE_FAILURE, unreadableResult.reason)
        assertEquals("Usage guardrail settings are unreadable", unreadableResult.message)
        assertNull(unreadableResult.preview)
        assertEquals(0, unreadable.vault.revealCalls)
        assertEquals(0, unreadable.adapter("openai").generateCalls)

        val budgeted = fixture(settings = AiUsageGuardrailSettings(sessionRequestBudget = 1))
        val rejected = budgeted.service.execute(
            sampleRequest(),
            AiRequestUsageCounters(sessionRequests = 1, dailyEpochDay = DAY),
            DAY,
        ) as AiDocumentQaResult.Rejected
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
            sampleRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiDocumentQaResult.Failed
        assertEquals(AiDocumentQaFailureReason.ROUTING_FAILURE, failed.reason)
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
            sampleRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiDocumentQaResult.Failed
        assertEquals(AiDocumentQaFailureReason.CREDENTIAL_REVEAL_FAILURE, notFoundResult.reason)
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
            sampleRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiDocumentQaResult.Failed
        assertEquals(AiDocumentQaFailureReason.CREDENTIAL_REVEAL_FAILURE, unreadableResult.reason)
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
            sampleRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiDocumentQaResult.Failed
        assertEquals(AiDocumentQaFailureReason.CREDENTIAL_REVEAL_FAILURE, mismatchResult.reason)
        assertEquals("Selected credential does not match the provider", mismatchResult.message)
        assertNotNull(mismatchResult.preview)
        assertEquals(0, mismatched.adapter("openai").generateCalls)
    }

    @Test
    fun `invalid structured replies are rejected after one consumed attempt`() = runTest {
        val request = AiDocumentQaRequest(
            question = "Question",
            excerpts = listOf(
                AiDocumentExcerpt(AiDocumentExcerptId("e1"), "First"),
                AiDocumentExcerpt(AiDocumentExcerptId("e2"), "Second"),
            ),
        )
        val cases = listOf(
            Triple(
                "not-json",
                AiDocumentQaResponseFailureReason.MALFORMED_JSON,
                "Provider response was not valid document Q&A JSON",
            ),
            Triple(
                """{"answer":"A","citations":[],"extra":true}""",
                AiDocumentQaResponseFailureReason.MALFORMED_JSON,
                "Provider response was not valid document Q&A JSON",
            ),
            Triple(
                """{"answer":" \n\t","citations":[]}""",
                AiDocumentQaResponseFailureReason.EMPTY_ANSWER,
                "Provider returned an empty answer",
            ),
            Triple(
                """{"answer":"${"a".repeat(AiDocumentQaResult.MAX_ANSWER_CHARS + 1)}","citations":[]}""",
                AiDocumentQaResponseFailureReason.ANSWER_TOO_LONG,
                "Provider answer exceeds the maximum length",
            ),
            Triple(
                """{"answer":"A","citations":["e1","e2","e3"]}""",
                AiDocumentQaResponseFailureReason.TOO_MANY_CITATIONS,
                "Provider returned more citations than supplied excerpts",
            ),
            Triple(
                """{"answer":"A","citations":["e1","e1"]}""",
                AiDocumentQaResponseFailureReason.DUPLICATE_CITATION,
                "Provider returned duplicate citation IDs",
            ),
            Triple(
                """{"answer":"A","citations":["missing"]}""",
                AiDocumentQaResponseFailureReason.UNKNOWN_CITATION,
                "Provider cited an excerpt ID that was not supplied",
            ),
        )
        val counters = AiRequestUsageCounters(dailyEpochDay = DAY)

        for ((text, expectedReason, expectedMessage) in cases) {
            val adapter = structuredAdapter("openai", result = success("openai", "gpt-4o", text))
            val fixture = fixture(adapters = listOf(adapter))

            val result = fixture.service.execute(request, counters, DAY)
            val invalid = result as AiDocumentQaResult.InvalidResponse
            assertEquals("unexpected reason for $text", expectedReason, invalid.reason)
            assertEquals("unexpected message for $text", expectedMessage, invalid.message)
            assertEquals(counters.copy(sessionRequests = 1, dailyRequests = 1), invalid.updatedCounters)
            assertEquals(1, fixture.vault.revealCalls)
            assertEquals(1, adapter.generateCalls)
            assertFalse(invalid.toString().contains("a".repeat(20)))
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

        val failed = failureFixture.service.execute(sampleRequest(), counters, DAY)
            as AiDocumentQaResult.ProviderFailed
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
        val unsupported = unsupportedFixture.service.execute(sampleRequest(), counters, DAY)
            as AiDocumentQaResult.Unsupported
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
                    text = """{"answer":"Answer","citations":[]}""",
                    finishReason = AiFinishReason.LENGTH,
                    usage = AiTokenUsage.Unknown,
                ),
            ),
        )
        val mismatchFixture = fixture(adapters = listOf(mismatchAdapter))
        val completed = mismatchFixture.service.execute(
            sampleRequest(),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        ) as AiDocumentQaResult.Completed
        assertFalse(completed.routeMatched)
        assertEquals(AiModelId("other-model"), completed.respondedModelId)
        assertEquals(AiFinishReason.LENGTH, completed.finishReason)
        assertEquals(AiTokenUsage.Unknown, completed.usage)
        assertEquals("Answer", completed.answer)

        val cancelReveal = fixture(cancelReveal = true)
        val revealResult = runCatching {
            cancelReveal.service.execute(
                sampleRequest(),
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
                sampleRequest(),
                AiRequestUsageCounters(dailyEpochDay = DAY),
                DAY,
            )
        }
        assertTrue(generateResult.exceptionOrNull() is CancellationException)
        assertEquals(1, cancelGenerate.vault.revealCalls)
        assertEquals(1, cancellingAdapter.generateCalls)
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
            service = AiDocumentQaService(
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
        val service: AiDocumentQaService,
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

        fun sampleRequest(): AiDocumentQaRequest = AiDocumentQaRequest(
            question = "What is the total?",
            excerpts = listOf(
                AiDocumentExcerpt(AiDocumentExcerptId("e1"), "Total: 42", pageNumber = 2),
                AiDocumentExcerpt(AiDocumentExcerptId("e2"), "Appendix"),
            ),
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
