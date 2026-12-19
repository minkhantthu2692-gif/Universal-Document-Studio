package com.universaldocumentstudio.app.ui.settings.ai

import com.universaldocumentstudio.app.data.ai.FileAiModelCatalogStore
import com.universaldocumentstudio.app.data.ai.FileAiRoutingStore
import com.universaldocumentstudio.app.data.ai.FileAiUsageGuardrailStore
import com.universaldocumentstudio.app.data.ai.FileApiKeyVault
import com.universaldocumentstudio.app.data.ai.SecretCipher
import com.universaldocumentstudio.app.data.ai.SecretCipherException
import com.universaldocumentstudio.app.data.ai.SecretCipherFailureReason
import com.universaldocumentstudio.app.domain.ai.AiCapability
import com.universaldocumentstudio.app.domain.ai.AiCatalogModel
import com.universaldocumentstudio.app.domain.ai.AiGenerationRequest
import com.universaldocumentstudio.app.domain.ai.AiGenerationResult
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogService
import com.universaldocumentstudio.app.domain.ai.AiModelDiscoveryResult
import com.universaldocumentstudio.app.domain.ai.AiModelDiscoverySource
import com.universaldocumentstudio.app.domain.ai.AiModelId
import com.universaldocumentstudio.app.domain.ai.AiProviderAdapter
import com.universaldocumentstudio.app.domain.ai.AiProviderAuth
import com.universaldocumentstudio.app.domain.ai.AiProviderDescriptor
import com.universaldocumentstudio.app.domain.ai.AiProviderError
import com.universaldocumentstudio.app.domain.ai.AiProviderErrorKind
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import com.universaldocumentstudio.app.domain.ai.AiProviderRegistry
import com.universaldocumentstudio.app.domain.ai.AiRoutingFailureReason
import com.universaldocumentstudio.app.domain.ai.AiRoutingService
import com.universaldocumentstudio.app.domain.ai.AiSelectionSource
import com.universaldocumentstudio.app.domain.ai.AiStreamEvent
import com.universaldocumentstudio.app.domain.ai.AiTaskKind
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailService
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailSettings
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailStateResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@OptIn(ExperimentalCoroutinesApi::class)
class AiProvidersSettingsViewModelTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private var now = 1_000_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads registered providers and unconfigured routing with default limits`() = runTest(dispatcher) {
        val viewModel = createViewModel(
            adapters = listOf(
                FakeAdapter("acme", "Acme AI", setOf(AiCapability.TEXT), supportsDiscovery = true),
            ),
        )

        val state = viewModel.state.value
        assertEquals(1, state.providers.size)
        assertEquals("acme", state.selectedProviderId)
        assertEquals("Acme AI", state.selectedProvider?.displayName)
        assertEquals(listOf(AiCapability.TEXT), state.selectedProvider?.capabilities)
        assertTrue(state.selectedProvider?.supportsModelDiscovery == true)
        assertTrue(state.keys.isEmpty())
        assertTrue(state.catalog.models.isEmpty())
        assertFalse(state.routing.isLoading)
        assertFalse(state.routing.loadFailed)
        assertNull(state.routing.globalDefault)
        assertEquals(AiTaskKind.entries.size, state.routing.taskRoutes.size)
        assertTrue(
            state.routing.taskRoutes.values.all { it == AiTaskRouteUiState.NotConfigured },
        )
        assertFalse(state.guardrails.isLoading)
        assertEquals(AiUsageGuardrailSettings(), state.guardrails.saved)
        assertEquals(
            AiUsageGuardrailSettings.DEFAULT_MAX_OUTPUT_TOKENS.toString(),
            state.guardrails.maxOutputTokensInput,
        )
        assertEquals("", state.guardrails.sessionBudgetInput)
        assertEquals("", state.guardrails.dailyBudgetInput)
    }

    @Test
    fun `empty registry keeps an honest no provider state while limits still work`() = runTest(dispatcher) {
        val harness = createHarness(adapters = emptyList())
        val viewModel = harness.viewModel

        assertTrue(viewModel.state.value.providers.isEmpty())
        assertNull(viewModel.state.value.selectedProviderId)
        assertNull(viewModel.state.value.catalog.providerId)
        assertFalse(viewModel.state.value.guardrails.isLoading)

        viewModel.updateMaxOutputTokens("4096")
        viewModel.updateSessionBudget("25")
        viewModel.updateDailyBudget("")
        viewModel.saveGuardrails()

        val saved = viewModel.state.value.guardrails
        assertTrue(saved.saveSucceeded)
        assertFalse(saved.saveFailed)
        assertEquals(
            AiUsageGuardrailSettings(
                maxOutputTokens = 4096,
                sessionRequestBudget = 25,
                dailyRequestBudget = null,
            ),
            saved.saved,
        )
        assertEquals(
            AiUsageGuardrailStateResult.Loaded(saved.saved),
            harness.guardrails.settings(),
        )
    }

    @Test
    fun `saves multiple keys per provider without putting secrets into state`() = runTest(dispatcher) {
        val harness = createHarness(
            adapters = listOf(fakeAdapter("acme")),
        )
        val viewModel = harness.viewModel
        val workSecret = "sk-work-0123456789abcdef"
        val personalSecret = "sk-personal-9876543210fedcba"

        viewModel.saveKey("Work", workSecret)
        assertEquals(AiKeyNotice.Saved("Work"), viewModel.state.value.keyNotice)
        viewModel.saveKey("Personal", personalSecret)

        val state = viewModel.state.value
        assertEquals(listOf("Work", "Personal"), state.keys.map { it.label })
        assertTrue(state.keys.all { it.providerId == "acme" })
        assertTrue(state.keys.none { it.selectedAsDefault })
        assertFalse(state.toString().contains(workSecret))
        assertFalse(state.toString().contains(personalSecret))
        assertEquals(2, harness.cipher.sealCount)
    }

    @Test
    fun `default selection rename and delete never promote another key`() = runTest(dispatcher) {
        val viewModel = createHarness(adapters = listOf(fakeAdapter("acme"))).viewModel
        viewModel.saveKey("Work", "sk-work-0123456789abcdef")
        viewModel.saveKey("Personal", "sk-personal-9876543210fedcba")
        val first = viewModel.state.value.keys.first { it.label == "Work" }
        val second = viewModel.state.value.keys.first { it.label == "Personal" }

        viewModel.selectDefaultKey(first.credentialId)
        assertEquals(
            listOf(first.credentialId),
            viewModel.state.value.keys.filter { it.selectedAsDefault }.map { it.credentialId },
        )

        viewModel.selectDefaultKey(second.credentialId)
        assertEquals(
            listOf(second.credentialId),
            viewModel.state.value.keys.filter { it.selectedAsDefault }.map { it.credentialId },
        )

        viewModel.renameKey(second.credentialId, "Main")
        val renamed = viewModel.state.value.keys.first { it.credentialId == second.credentialId }
        assertEquals("Main", renamed.label)
        assertTrue(renamed.selectedAsDefault)
        assertEquals(AiKeyNotice.Renamed("Main"), viewModel.state.value.keyNotice)

        viewModel.deleteKey(second.credentialId)
        val remaining = viewModel.state.value.keys
        assertEquals(listOf(first.credentialId), remaining.map { it.credentialId })
        assertFalse(remaining.single().selectedAsDefault)
        assertEquals(AiKeyNotice.Deleted("Main"), viewModel.state.value.keyNotice)
    }

    @Test
    fun `key validation errors map to typed failures and store nothing`() = runTest(dispatcher) {
        val harness = createHarness(adapters = listOf(fakeAdapter("acme")))
        val viewModel = harness.viewModel

        viewModel.saveKey("Work", "")
        assertEquals(
            AiKeyNotice.Failed(AiKeyFailureKind.EMPTY_SECRET),
            viewModel.state.value.keyNotice,
        )

        viewModel.saveKey("Work", "sk-with space")
        assertEquals(
            AiKeyNotice.Failed(AiKeyFailureKind.INVALID_SECRET),
            viewModel.state.value.keyNotice,
        )

        viewModel.saveKey("   ", "sk-valid-0123456789abcdef")
        assertEquals(
            AiKeyNotice.Failed(AiKeyFailureKind.INVALID_LABEL),
            viewModel.state.value.keyNotice,
        )

        assertTrue(viewModel.state.value.keys.isEmpty())
        assertEquals(0, harness.cipher.sealCount)
    }

    @Test
    fun `refresh discovers models with the default key and keeps them on failure`() = runTest(dispatcher) {
        var discovery: suspend (AiProviderAuth) -> AiModelDiscoveryResult = {
            AiModelDiscoveryResult.Success(
                models = listOf(
                    AiCatalogModel(
                        modelId = AiModelId("acme-large"),
                        displayName = "Acme Large",
                        capabilities = setOf(AiCapability.TEXT, AiCapability.VISION),
                    ),
                ),
                apiVersion = "2026-01",
            )
        }
        val adapter = FakeAdapter(
            providerId = "acme",
            displayName = "Acme AI",
            capabilities = setOf(AiCapability.TEXT, AiCapability.VISION),
            supportsDiscovery = true,
            discovery = { auth -> discovery(auth) },
        )
        val viewModel = createHarness(adapters = listOf(adapter)).viewModel

        viewModel.refreshModels()
        assertEquals(
            AiCatalogNotice.DefaultKeyRequired,
            viewModel.state.value.catalog.notice,
        )
        assertEquals(0, adapter.discoveryCalls)

        viewModel.saveKey("Work", "sk-work-0123456789abcdef")
        val key = viewModel.state.value.keys.single()
        viewModel.selectDefaultKey(key.credentialId)
        viewModel.refreshModels()

        var state = viewModel.state.value
        assertEquals(AiCatalogNotice.Refreshed(modelCount = 1, cached = true), state.catalog.notice)
        assertEquals(listOf("acme-large"), state.catalog.models.map { it.modelId })
        assertFalse(state.catalog.models.single().isUserEntered)
        assertEquals(
            listOf(AiCapability.TEXT, AiCapability.VISION),
            state.catalog.models.single().capabilities,
        )
        assertEquals(now, state.catalog.fetchedAtEpochMillis)
        assertNotNull(state.catalog.expiresAtEpochMillis)
        assertFalse(state.catalog.expired)
        assertEquals(1, adapter.discoveryCalls)

        now += 2_000L
        discovery = {
            AiModelDiscoveryResult.Failure(AiProviderError(AiProviderErrorKind.NETWORK, "offline"))
        }
        viewModel.refreshModels()

        state = viewModel.state.value
        assertEquals(
            AiCatalogNotice.RefreshFailed(AiProviderErrorKind.NETWORK),
            state.catalog.notice,
        )
        assertEquals(listOf("acme-large"), state.catalog.models.map { it.modelId })
        assertTrue(adapter.discoveryCalls >= 2)
    }

    @Test
    fun `providers without discovery use labelled manual model entries`() = runTest(dispatcher) {
        val adapter = FakeAdapter(
            providerId = "manual",
            displayName = "Manual Provider",
            capabilities = setOf(AiCapability.TEXT),
            supportsDiscovery = false,
        )
        val viewModel = createHarness(adapters = listOf(adapter)).viewModel
        viewModel.saveKey("Work", "sk-work-0123456789abcdef")
        val key = viewModel.state.value.keys.single()
        viewModel.selectDefaultKey(key.credentialId)

        viewModel.refreshModels()
        assertEquals(
            AiCatalogNotice.DiscoveryUnsupported,
            viewModel.state.value.catalog.notice,
        )
        assertEquals(0, adapter.discoveryCalls)

        viewModel.addUserEnteredModel("custom-model")
        var state = viewModel.state.value
        assertEquals(AiCatalogNotice.ModelAdded("custom-model"), state.catalog.notice)
        val model = state.catalog.models.single()
        assertTrue(model.isUserEntered)
        assertEquals("custom-model", model.modelId)
        assertNull(model.capabilities)
        assertEquals("custom-model", state.routing.draft.modelId)

        viewModel.addUserEnteredModel("bad model id")
        assertEquals(AiCatalogNotice.InvalidModelId, viewModel.state.value.catalog.notice)

        viewModel.removeUserEnteredModel("custom-model")
        state = viewModel.state.value
        assertEquals(AiCatalogNotice.ModelRemoved("custom-model"), state.catalog.notice)
        assertTrue(state.catalog.models.isEmpty())
        assertNull(state.routing.draft.modelId)
    }

    @Test
    fun `routing sets global default task overrides and clears without silent switching`() =
        runTest(dispatcher) {
            val adapter = FakeAdapter(
                providerId = "acme",
                displayName = "Acme AI",
                capabilities = setOf(AiCapability.TEXT, AiCapability.VISION),
                supportsDiscovery = true,
            )
            val viewModel = createHarness(adapters = listOf(adapter)).viewModel
            viewModel.saveKey("Work", "sk-work-0123456789abcdef")
            val key = viewModel.state.value.keys.single()
            viewModel.selectDefaultKey(key.credentialId)
            viewModel.addUserEnteredModel("acme-model")
            assertEquals(key.credentialId, viewModel.state.value.routing.draft.credentialId)
            assertEquals("acme-model", viewModel.state.value.routing.draft.modelId)

            viewModel.saveRoute()
            var state = viewModel.state.value
            assertEquals(AiRoutingNotice.GlobalSaved, state.routing.notice)
            val expected = AiSelectionUi("acme", "acme-model", key.credentialId)
            assertEquals(expected, state.routing.globalDefault)
            val rewriteRoute = state.routing.taskRoutes.getValue(AiTaskKind.REWRITE)
            assertTrue(rewriteRoute is AiTaskRouteUiState.Resolved)
            rewriteRoute as AiTaskRouteUiState.Resolved
            assertEquals(AiSelectionSource.GLOBAL_DEFAULT, rewriteRoute.source)
            assertEquals("Work", rewriteRoute.credentialLabel)
            assertEquals(expected, rewriteRoute.selection)

            viewModel.selectRouteTarget(AiRouteTarget.Task(AiTaskKind.TRANSLATION))
            viewModel.saveRoute()
            state = viewModel.state.value
            assertEquals(
                AiRoutingNotice.TaskSaved(AiTaskKind.TRANSLATION),
                state.routing.notice,
            )
            val translation = state.routing.taskRoutes.getValue(AiTaskKind.TRANSLATION)
            assertTrue(translation is AiTaskRouteUiState.Resolved)
            assertEquals(
                AiSelectionSource.TASK_OVERRIDE,
                (translation as AiTaskRouteUiState.Resolved).source,
            )
            val rewriteAfter = state.routing.taskRoutes.getValue(AiTaskKind.REWRITE)
            assertEquals(
                AiSelectionSource.GLOBAL_DEFAULT,
                (rewriteAfter as AiTaskRouteUiState.Resolved).source,
            )

            viewModel.clearRoute()
            state = viewModel.state.value
            assertEquals(
                AiRoutingNotice.TaskCleared(AiTaskKind.TRANSLATION),
                state.routing.notice,
            )
            val translationAfter = state.routing.taskRoutes.getValue(AiTaskKind.TRANSLATION)
            assertEquals(
                AiSelectionSource.GLOBAL_DEFAULT,
                (translationAfter as AiTaskRouteUiState.Resolved).source,
            )

            viewModel.selectRouteTarget(AiRouteTarget.GlobalDefault)
            viewModel.clearRoute()
            state = viewModel.state.value
            assertEquals(AiRoutingNotice.GlobalCleared, state.routing.notice)
            assertNull(state.routing.globalDefault)
            assertTrue(
                state.routing.taskRoutes.values.all { it == AiTaskRouteUiState.NotConfigured },
            )
        }

    @Test
    fun `routing rejects a task whose capabilities the provider lacks`() = runTest(dispatcher) {
        val adapter = FakeAdapter(
            providerId = "acme",
            displayName = "Acme AI",
            capabilities = setOf(AiCapability.TEXT),
            supportsDiscovery = false,
        )
        val viewModel = createHarness(adapters = listOf(adapter)).viewModel
        viewModel.saveKey("Work", "sk-work-0123456789abcdef")
        val key = viewModel.state.value.keys.single()
        viewModel.selectDefaultKey(key.credentialId)
        viewModel.addUserEnteredModel("acme-text")
        viewModel.selectRouteTarget(AiRouteTarget.Task(AiTaskKind.VISION))

        viewModel.saveRoute()

        val state = viewModel.state.value
        assertEquals(
            AiRoutingNotice.Failed(AiRoutingFailureReason.CAPABILITY_UNSUPPORTED),
            state.routing.notice,
        )
        assertNull(state.routing.globalDefault)
        assertTrue(
            state.routing.taskRoutes.values.all { it == AiTaskRouteUiState.NotConfigured },
        )
    }

    @Test
    fun `deleting the selected route credential surfaces a typed routing failure`() =
        runTest(dispatcher) {
            val viewModel = createHarness(adapters = listOf(fakeAdapter("acme", discovery = true))).viewModel
            viewModel.saveKey("Work", "sk-work-0123456789abcdef")
            val key = viewModel.state.value.keys.single()
            viewModel.selectDefaultKey(key.credentialId)
            viewModel.addUserEnteredModel("acme-model")
            viewModel.saveRoute()
            assertEquals(
                AiSelectionSource.GLOBAL_DEFAULT,
                (viewModel.state.value.routing.taskRoutes.getValue(AiTaskKind.REWRITE)
                    as AiTaskRouteUiState.Resolved).source,
            )

            viewModel.deleteKey(key.credentialId)

            val route = viewModel.state.value.routing.taskRoutes.getValue(AiTaskKind.REWRITE)
            assertEquals(
                AiTaskRouteUiState.Failed(AiRoutingFailureReason.CREDENTIAL_NOT_FOUND),
                route,
            )
        }

    @Test
    fun `guardrail inputs validate save and reset defaults`() = runTest(dispatcher) {
        val harness = createHarness(adapters = listOf(fakeAdapter("acme")))
        val viewModel = harness.viewModel

        viewModel.updateMaxOutputTokens("0")
        viewModel.saveGuardrails()
        assertEquals(
            AiGuardrailInputError.MAX_OUTPUT_TOKENS,
            viewModel.state.value.guardrails.inputError,
        )

        viewModel.updateMaxOutputTokens("1024")
        viewModel.updateSessionBudget("10001")
        viewModel.saveGuardrails()
        assertEquals(
            AiGuardrailInputError.SESSION_REQUEST_BUDGET,
            viewModel.state.value.guardrails.inputError,
        )

        viewModel.updateSessionBudget("")
        viewModel.updateDailyBudget("abc")
        viewModel.saveGuardrails()
        assertEquals(
            AiGuardrailInputError.DAILY_REQUEST_BUDGET,
            viewModel.state.value.guardrails.inputError,
        )

        viewModel.updateDailyBudget("10")
        viewModel.saveGuardrails()
        val saved = viewModel.state.value.guardrails
        assertEquals(
            AiUsageGuardrailSettings(
                maxOutputTokens = 1024,
                sessionRequestBudget = null,
                dailyRequestBudget = 10,
            ),
            saved.saved,
        )
        assertTrue(saved.saveSucceeded)
        assertEquals("10", saved.dailyBudgetInput)

        viewModel.resetGuardrails()
        val reset = viewModel.state.value.guardrails
        assertEquals(AiUsageGuardrailSettings(), reset.saved)
        assertEquals(
            AiUsageGuardrailSettings.DEFAULT_MAX_OUTPUT_TOKENS.toString(),
            reset.maxOutputTokensInput,
        )
        assertEquals("", reset.dailyBudgetInput)
        assertEquals(
            AiUsageGuardrailStateResult.Loaded(AiUsageGuardrailSettings()),
            harness.guardrails.settings(),
        )
    }

    @Test
    fun `provider chips switch provider scope and reset draft`() = runTest(dispatcher) {
        val viewModel = createHarness(
            adapters = listOf(
                fakeAdapter("acme", "Acme AI", discovery = true),
                fakeAdapter("other", "Other AI", discovery = false),
            ),
        ).viewModel
        viewModel.saveKey("Acme key", "sk-acme-0123456789abcdef")
        viewModel.addUserEnteredModel("acme-model")

        viewModel.selectProvider("other")

        val state = viewModel.state.value
        assertEquals("other", state.selectedProviderId)
        assertTrue(state.selectedProviderKeys.isEmpty())
        assertNull(state.routing.draft.credentialId)
        assertNull(state.routing.draft.modelId)
        assertTrue(state.catalog.models.isEmpty())
        assertEquals("other", state.catalog.providerId)
    }

    private fun fakeAdapter(
        providerId: String,
        displayName: String = providerId.replaceFirstChar { it.uppercase() },
        discovery: Boolean = false,
    ): FakeAdapter = FakeAdapter(
        providerId = providerId,
        displayName = displayName,
        capabilities = setOf(AiCapability.TEXT),
        supportsDiscovery = discovery,
    )

    private fun createHarness(adapters: List<FakeAdapter>): Harness {
        val root = temporaryFolder.newFolder()
        val cipher = TestSecretCipher()
        val registry = AiProviderRegistry(adapters)
        val vault = FileApiKeyVault(
            rootDirectory = File(root, "vault"),
            cipher = cipher,
            clock = { now },
            ioDispatcher = Dispatchers.Unconfined,
        )
        val catalogStore = FileAiModelCatalogStore(
            rootDirectory = File(root, "catalog"),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val routingStore = FileAiRoutingStore(
            rootDirectory = File(root, "routing"),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val guardrailStore = FileAiUsageGuardrailStore(
            rootDirectory = File(root, "guardrails"),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val catalog = AiModelCatalogService(
            registry = registry,
            store = catalogStore,
            clock = { now },
        )
        val routing = AiRoutingService(
            store = routingStore,
            vault = vault,
            registry = registry,
        )
        val guardrails = AiUsageGuardrailService(store = guardrailStore)
        val viewModel = AiProvidersSettingsViewModel(
            registry = registry,
            vault = vault,
            catalog = catalog,
            routing = routing,
            guardrails = guardrails,
            clock = { now },
        )
        return Harness(
            viewModel = viewModel,
            cipher = cipher,
            vault = vault,
            guardrails = guardrails,
            routing = routing,
            catalog = catalog,
        )
    }

    private fun createViewModel(adapters: List<FakeAdapter>): AiProvidersSettingsViewModel =
        createHarness(adapters).viewModel

    private data class Harness(
        val viewModel: AiProvidersSettingsViewModel,
        val cipher: TestSecretCipher,
        val vault: FileApiKeyVault,
        val guardrails: AiUsageGuardrailService,
        val routing: AiRoutingService,
        val catalog: AiModelCatalogService,
    )

    private class FakeAdapter(
        providerId: String,
        displayName: String,
        capabilities: Set<AiCapability>,
        supportsDiscovery: Boolean,
        private val discovery: suspend (AiProviderAuth) -> AiModelDiscoveryResult = {
            AiModelDiscoveryResult.Unsupported
        },
    ) : AiProviderAdapter, AiModelDiscoverySource {
        var discoveryCalls: Int = 0
            private set

        override val descriptor: AiProviderDescriptor = AiProviderDescriptor(
            providerId = AiProviderId(providerId),
            displayName = displayName,
            capabilities = capabilities,
            supportsModelDiscovery = supportsDiscovery,
        )

        override suspend fun discoverModels(auth: AiProviderAuth): AiModelDiscoveryResult {
            discoveryCalls++
            return discovery(auth)
        }

        override suspend fun generate(request: AiGenerationRequest): AiGenerationResult =
            error("not used")

        override fun stream(request: AiGenerationRequest): Flow<AiStreamEvent> = emptyFlow()
    }

    private class TestSecretCipher : SecretCipher {
        var sealCount: Int = 0
            private set

        override fun seal(plaintext: ByteArray): ByteArray {
            sealCount++
            val iv = ByteArray(IV_BYTES).also { RANDOM.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, KEY, GCMParameterSpec(TAG_BITS, iv))
            }
            return iv + cipher.doFinal(plaintext)
        }

        override fun open(sealed: ByteArray): ByteArray {
            if (sealed.size < IV_BYTES + MIN_CIPHERTEXT_BYTES) {
                throw SecretCipherException(SecretCipherFailureReason.INVALID_FORMAT, "invalid format")
            }
            return try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(
                        Cipher.DECRYPT_MODE,
                        KEY,
                        GCMParameterSpec(TAG_BITS, sealed.copyOfRange(0, IV_BYTES)),
                    )
                }
                cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
            } catch (error: AEADBadTagException) {
                throw SecretCipherException(
                    SecretCipherFailureReason.DECRYPTION_FAILED,
                    "authentication failed",
                    error,
                )
            }
        }

        private companion object {
            private const val IV_BYTES = 12
            private const val TAG_BITS = 128
            private const val MIN_CIPHERTEXT_BYTES = 16
            private val KEY = SecretKeySpec(
                ByteArray(32) { index -> (index * 7 + 3).toByte() },
                "AES",
            )
            private val RANDOM = SecureRandom()
        }
    }
}
