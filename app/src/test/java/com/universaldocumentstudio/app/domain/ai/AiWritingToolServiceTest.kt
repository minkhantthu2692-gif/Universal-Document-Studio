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

class AiWritingToolServiceTest {

    @Test
    fun `unconfigured routing returns not configured without reveal or provider call`() = runTest {
        val fixture = fixture(configuration = AiRoutingConfiguration())

        val result = fixture.service.execute(
            request = AiWritingToolRequest.Rewrite("Hello world"),
            counters = AiRequestUsageCounters(),
            currentEpochDay = DAY,
        )

        assertEquals(AiWritingToolResult.NotConfigured(AiWritingTool.REWRITE), result)
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, fixture.adapter("openai").generateCalls)
    }

    @Test
    fun `preview returns route scope and prompt metadata without reveal call or consumption`() = runTest {
        val adapter = FakeAdapter("openai")
        val fixture = fixture(adapters = listOf(adapter))

        val ready = fixture.service.preview(
            AiWritingToolRequest.Rewrite("Hello world", AiRewriteTone.CONCISE),
        ) as AiWritingToolPreviewResult.Ready

        assertEquals(AiTaskKind.REWRITE, ready.preview.taskKind)
        assertEquals(OPENAI_SELECTION.providerId, ready.preview.providerId)
        assertEquals(OPENAI_SELECTION.modelId, ready.preview.modelId)
        assertEquals(OPENAI_SELECTION.credentialId, ready.preview.credentialId)
        assertEquals("Work", ready.preview.credentialLabel)
        assertEquals(
            AiContentScope(
                kind = AiContentScopeKind.SELECTED_TEXT,
                itemCount = 1,
                textCharacters = "Hello world".length,
            ),
            ready.preview.scopes.single(),
        )
        assertTrue(ready.preview.promptCharacters > 0)
        assertFalse(ready.preview.requiresConfirmation)
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, adapter.generateCalls)

        assertEquals(
            AiWritingToolPreviewResult.NotConfigured(AiWritingTool.GRAMMAR),
            fixture(
                configuration = AiRoutingConfiguration(),
            ).service.preview(AiWritingToolRequest.Grammar("Hello")),
        )
        val failed = fixture(settings = null).service.preview(
            AiWritingToolRequest.Grammar("Hello"),
        ) as AiWritingToolPreviewResult.Failed
        assertEquals(AiWritingToolFailureReason.GUARDRAIL_STORAGE_FAILURE, failed.reason)
    }

    @Test
    fun `rewrite resolves route builds messages previews and consumes only one request`() = runTest {
        val adapter = FakeAdapter(
            providerId = "openai",
            result = success("openai", "gpt-4o", "Rewritten text"),
        )
        val settings = AiUsageGuardrailSettings(maxOutputTokens = 4_096)
        val fixture = fixture(adapters = listOf(adapter), settings = settings)
        val source = "Please  rewrite this.\n"
        val counters = AiRequestUsageCounters(
            sessionRequests = 1,
            dailyRequests = 3,
            dailyEpochDay = DAY,
        )

        val result = fixture.service.execute(
            request = AiWritingToolRequest.Rewrite(source, AiRewriteTone.FORMAL),
            counters = counters,
            currentEpochDay = DAY,
        )

        val completed = result as AiWritingToolResult.Completed
        assertEquals(AiWritingTool.REWRITE, completed.tool)
        assertEquals("Rewritten text", completed.suggestedText)
        assertEquals(AiProviderId("openai"), completed.respondedProviderId)
        assertEquals(AiModelId("gpt-4o"), completed.respondedModelId)
        assertEquals(AiFinishReason.STOP, completed.finishReason)
        assertEquals(AiTokenUsage.Reported(inputTokens = 12, outputTokens = 4), completed.usage)
        assertTrue(completed.routeMatched)
        assertEquals(counters.copy(sessionRequests = 2, dailyRequests = 4), completed.updatedCounters)

        val preview = completed.preview
        assertEquals(AiTaskKind.REWRITE, preview.taskKind)
        assertEquals(OPENAI_SELECTION.providerId, preview.providerId)
        assertEquals(OPENAI_SELECTION.modelId, preview.modelId)
        assertEquals(OPENAI_SELECTION.credentialId, preview.credentialId)
        assertEquals("Work", preview.credentialLabel)
        assertEquals(
            listOf(
                AiContentScope(
                    kind = AiContentScopeKind.SELECTED_TEXT,
                    itemCount = 1,
                    textCharacters = source.length,
                ),
            ),
            preview.scopes,
        )
        assertEquals(4_096, preview.maxOutputTokens)
        assertFalse(preview.requiresConfirmation)

        val captured = adapter.requests.single()
        assertEquals(OPENAI_SELECTION.modelId, captured.modelId)
        assertEquals(OPENAI_SELECTION.providerId, captured.auth.providerId)
        assertEquals(OPENAI_SELECTION.credentialId, captured.auth.credentialId)
        assertEquals(AiResponseFormat.Text, captured.responseFormat)
        assertEquals(preview.maxOutputTokens, captured.parameters.maxOutputTokens)
        assertEquals(2, captured.messages.size)
        assertEquals(AiMessageRole.SYSTEM, captured.messages[0].role)
        val instruction = (captured.messages[0].parts.single() as AiInputPart.Text).text
        assertTrue(instruction.contains("Rewrite the provided text."))
        assertTrue(instruction.contains("Use a formal tone."))
        assertEquals(instruction.length, preview.promptCharacters)
        assertEquals(AiMessageRole.USER, captured.messages[1].role)
        assertEquals(
            source,
            (captured.messages[1].parts.single() as AiInputPart.Text).text,
        )
        assertFalse(captured.auth.toString().contains(SECRET_VALUE))
        assertFalse(completed.toString().contains("Rewritten text"))
        assertEquals(1, fixture.vault.revealCalls)
        assertEquals(1, adapter.generateCalls)
    }

    @Test
    fun `grammar and translation use their prompts and translation honors task override`() = runTest {
        val openai = FakeAdapter(
            providerId = "openai",
            result = success("openai", "gpt-4o", "Grammar fixed"),
        )
        val anthropic = FakeAdapter(
            providerId = "anthropic",
            result = success("anthropic", "claude-model", "Translated text"),
        )
        val fixture = fixture(
            adapters = listOf(openai, anthropic),
            configuration = AiRoutingConfiguration(
                globalDefault = OPENAI_SELECTION,
                taskOverrides = mapOf(AiTaskKind.TRANSLATION to ANTHROPIC_SELECTION),
            ),
        )
        var counters = AiRequestUsageCounters(dailyEpochDay = DAY)

        val grammar = fixture.service.execute(
            request = AiWritingToolRequest.Grammar("teh text"),
            counters = counters,
            currentEpochDay = DAY,
        )
        counters = (grammar as AiWritingToolResult.Completed).updatedCounters
        val grammarRequest = openai.requests.single()
        val grammarInstruction =
            (grammarRequest.messages[0].parts.single() as AiInputPart.Text).text
        assertTrue(grammarInstruction.contains("Correct the grammar"))
        assertEquals(AiTaskKind.GRAMMAR, grammar.preview.taskKind)
        assertEquals(1, grammar.updatedCounters.sessionRequests)

        val translation = fixture.service.execute(
            request = AiWritingToolRequest.Translation(
                sourceText = "Hello world",
                targetLanguage = AiLanguageLabel("Burmese"),
                sourceLanguage = AiLanguageLabel("English"),
            ),
            counters = counters,
            currentEpochDay = DAY,
        )
        val translated = translation as AiWritingToolResult.Completed
        val translationRequest = anthropic.requests.single()
        val translationInstruction =
            (translationRequest.messages[0].parts.single() as AiInputPart.Text).text
        assertTrue(translationInstruction.contains("Translate the provided text into Burmese."))
        assertTrue(translationInstruction.contains("Source language: English"))
        assertEquals(AiTaskKind.TRANSLATION, translated.preview.taskKind)
        assertEquals(AiProviderId("anthropic"), translated.preview.providerId)
        assertEquals(AiModelId("claude-model"), translated.preview.modelId)
        assertEquals("Claude key", translated.preview.credentialLabel)
        assertEquals("Translated text", translated.suggestedText)
        assertEquals(1, openai.generateCalls)
        assertEquals(1, anthropic.generateCalls)
        assertEquals(2, translated.updatedCounters.sessionRequests)
    }

    @Test
    fun `large selected text requires confirmation before reveal or provider call`() = runTest {
        val adapter = FakeAdapter(
            providerId = "openai",
            result = success("openai", "gpt-4o", "Suggested"),
        )
        val fixture = fixture(adapters = listOf(adapter))
        val source = "a".repeat(AiUsageGuardrailPolicy.LARGE_CONTEXT_CHARACTERS.toInt())
        val counters = AiRequestUsageCounters(dailyEpochDay = DAY)

        val pending = fixture.service.execute(
            request = AiWritingToolRequest.Grammar(source),
            counters = counters,
            currentEpochDay = DAY,
        )

        val confirmation = pending as AiWritingToolResult.ConfirmationRequired
        assertTrue(AiConfirmationReason.LARGE_CONTEXT in confirmation.preview.confirmationReasons)
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, adapter.generateCalls)

        val approved = fixture.service.execute(
            request = AiWritingToolRequest.Grammar(source),
            counters = counters,
            currentEpochDay = DAY,
            confirmedReasons = setOf(AiConfirmationReason.LARGE_CONTEXT),
        )
        val completed = approved as AiWritingToolResult.Completed
        assertEquals(counters.copy(sessionRequests = 1, dailyRequests = 1), completed.updatedCounters)
        assertEquals(1, fixture.vault.revealCalls)
        assertEquals(1, adapter.generateCalls)
    }

    @Test
    fun `exhausted budget rejects before reveal or provider call`() = runTest {
        val fixture = fixture(settings = AiUsageGuardrailSettings(sessionRequestBudget = 1))
        val counters = AiRequestUsageCounters(sessionRequests = 1, dailyEpochDay = DAY)

        val result = fixture.service.execute(
            request = AiWritingToolRequest.Grammar("Hello"),
            counters = counters,
            currentEpochDay = DAY,
        )

        val rejected = result as AiWritingToolResult.Rejected
        assertEquals(AiGuardrailRejectionReason.SESSION_BUDGET_EXHAUSTED, rejected.reason)
        assertTrue(rejected.message.contains("Session request budget"))
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, fixture.adapter("openai").generateCalls)
    }

    @Test
    fun `unreadable guardrail settings fail closed with no reveal or provider call`() = runTest {
        val fixture = fixture(settings = null)

        val result = fixture.service.execute(
            request = AiWritingToolRequest.Grammar("Hello"),
            counters = AiRequestUsageCounters(),
            currentEpochDay = DAY,
        )

        val failed = result as AiWritingToolResult.Failed
        assertEquals(AiWritingToolFailureReason.GUARDRAIL_STORAGE_FAILURE, failed.reason)
        assertEquals("Usage guardrail settings are unreadable", failed.message)
        assertNull(failed.preview)
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, fixture.adapter("openai").generateCalls)
    }

    @Test
    fun `routing failure returns typed failure without reveal or provider call`() = runTest {
        val fixture = fixture(
            configuration = AiRoutingConfiguration(
                globalDefault = AiModelSelection(
                    providerId = AiProviderId("openai"),
                    modelId = AiModelId("gpt-4o"),
                    credentialId = ApiKeyCredentialId("missing"),
                ),
            ),
        )

        val result = fixture.service.execute(
            request = AiWritingToolRequest.Rewrite("Hello"),
            counters = AiRequestUsageCounters(),
            currentEpochDay = DAY,
        )

        val failed = result as AiWritingToolResult.Failed
        assertEquals(AiWritingToolFailureReason.ROUTING_FAILURE, failed.reason)
        assertEquals("Selected credential does not exist", failed.message)
        assertNull(failed.preview)
        assertEquals(0, fixture.vault.revealCalls)
        assertEquals(0, fixture.adapter("openai").generateCalls)
    }

    @Test
    fun `credential reveal failures and provider mismatch fail before provider call`() = runTest {
        val notFound = fixture(
            revealResult = ApiKeyRevealResult.NotFound(ApiKeyCredentialId("cred-1")),
        )
        val notFoundResult = notFound.service.execute(
            AiWritingToolRequest.Grammar("Hello"),
            AiRequestUsageCounters(),
            DAY,
        ) as AiWritingToolResult.Failed
        assertEquals(AiWritingToolFailureReason.CREDENTIAL_REVEAL_FAILURE, notFoundResult.reason)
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
            AiWritingToolRequest.Grammar("Hello"),
            AiRequestUsageCounters(),
            DAY,
        ) as AiWritingToolResult.Failed
        assertEquals(AiWritingToolFailureReason.CREDENTIAL_REVEAL_FAILURE, unreadableResult.reason)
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
            AiWritingToolRequest.Grammar("Hello"),
            AiRequestUsageCounters(),
            DAY,
        ) as AiWritingToolResult.Failed
        assertEquals(AiWritingToolFailureReason.CREDENTIAL_REVEAL_FAILURE, mismatchResult.reason)
        assertEquals("Selected credential does not match the provider", mismatchResult.message)
        assertNotNull(mismatchResult.preview)
        assertEquals(0, mismatched.adapter("openai").generateCalls)
    }

    @Test
    fun `provider failure and unsupported consume counters and preserve typed errors`() = runTest {
        val failureAdapter = FakeAdapter(
            providerId = "openai",
            result = AiGenerationResult.Failure(
                AiProviderError(AiProviderErrorKind.RATE_LIMITED, "Rate limited"),
            ),
        )
        val failureFixture = fixture(adapters = listOf(failureAdapter))
        val counters = AiRequestUsageCounters(dailyEpochDay = DAY)

        val failed = failureFixture.service.execute(
            AiWritingToolRequest.Grammar("Hello"),
            counters,
            DAY,
        ) as AiWritingToolResult.ProviderFailed
        assertEquals(AiProviderErrorKind.RATE_LIMITED, failed.error.kind)
        assertEquals("Rate limited", failed.error.message)
        assertEquals(counters.copy(sessionRequests = 1, dailyRequests = 1), failed.updatedCounters)
        assertEquals(1, failureFixture.vault.revealCalls)
        assertEquals(1, failureAdapter.generateCalls)

        val unsupportedAdapter = FakeAdapter(
            providerId = "openai",
            result = AiGenerationResult.Unsupported(setOf(AiCapability.TEXT)),
        )
        val unsupportedFixture = fixture(adapters = listOf(unsupportedAdapter))
        val unsupported = unsupportedFixture.service.execute(
            AiWritingToolRequest.Grammar("Hello"),
            counters,
            DAY,
        ) as AiWritingToolResult.Unsupported
        assertEquals(setOf(AiCapability.TEXT), unsupported.missingCapabilities)
        assertEquals(counters.copy(sessionRequests = 1, dailyRequests = 1), unsupported.updatedCounters)
        assertEquals(1, unsupportedFixture.vault.revealCalls)
        assertEquals(1, unsupportedAdapter.generateCalls)
    }

    @Test
    fun `actual provider and model mismatch is exposed instead of hidden`() = runTest {
        val adapter = FakeAdapter(
            providerId = "openai",
            result = AiGenerationResult.Success(
                AiGenerationResponse(
                    providerId = AiProviderId("openai"),
                    modelId = AiModelId("other-model"),
                    text = "Suggestion",
                    finishReason = AiFinishReason.LENGTH,
                    usage = AiTokenUsage.Unknown,
                ),
            ),
        )
        val fixture = fixture(adapters = listOf(adapter))

        val result = fixture.service.execute(
            AiWritingToolRequest.Grammar("Hello"),
            AiRequestUsageCounters(dailyEpochDay = DAY),
            DAY,
        )

        val completed = result as AiWritingToolResult.Completed
        assertFalse(completed.routeMatched)
        assertEquals(AiModelId("other-model"), completed.respondedModelId)
        assertEquals(AiFinishReason.LENGTH, completed.finishReason)
        assertEquals(AiTokenUsage.Unknown, completed.usage)
        assertEquals("Suggestion", completed.suggestedText)
    }

    @Test
    fun `cancellation propagates from reveal and provider call`() = runTest {
        val cancelReveal = fixture(cancelReveal = true)
        val revealResult = runCatching {
            cancelReveal.service.execute(
                AiWritingToolRequest.Grammar("Hello"),
                AiRequestUsageCounters(),
                DAY,
            )
        }
        assertTrue(revealResult.exceptionOrNull() is CancellationException)
        assertEquals(0, cancelReveal.adapter("openai").generateCalls)

        val cancellingAdapter = FakeAdapter(
            providerId = "openai",
            generateError = CancellationException("cancelled"),
        )
        val cancelGenerate = fixture(adapters = listOf(cancellingAdapter))
        val generateResult = runCatching {
            cancelGenerate.service.execute(
                AiWritingToolRequest.Grammar("Hello"),
                AiRequestUsageCounters(),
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
        adapters: List<FakeAdapter> = listOf(FakeAdapter("openai")),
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
            service = AiWritingToolService(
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
        val service: AiWritingToolService,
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
        capabilities: Set<AiCapability> = setOf(AiCapability.TEXT),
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
        val ANTHROPIC_SELECTION = AiModelSelection(
            providerId = AiProviderId("anthropic"),
            modelId = AiModelId("claude-model"),
            credentialId = ApiKeyCredentialId("cred-4"),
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
