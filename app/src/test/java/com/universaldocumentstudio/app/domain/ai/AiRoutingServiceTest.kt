package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRoutingServiceTest {

    @Test
    fun `unconfigured routing resolves to not configured and never chooses a provider`() = runTest {
        val service = newService()

        assertEquals(AiRoutingResolution.NotConfigured(AiTaskKind.REWRITE), service.resolve(AiTaskKind.REWRITE))
        assertEquals(AiRoutingResolution.NotConfigured(AiTaskKind.VISION), service.resolve(AiTaskKind.VISION))
        assertEquals(
            AiRoutingStateResult.Loaded(AiRoutingConfiguration()),
            service.configuration(),
        )
    }

    @Test
    fun `global default applies to every task without an override and exposes the credential label`() =
        runTest {
            val store = FakeRoutingStore()
            val vault = FakeVault(defaultCredentials())
            val service = newService(store = store, vault = vault)

            val updated = service.setGlobalDefault(OPENAI_SELECTION)

            assertEquals(AiRoutingUpdateResult.Updated(AiRoutingConfiguration(globalDefault = OPENAI_SELECTION)), updated)
            assertEquals(
                AiRoutingResolution.Resolved(
                    taskKind = AiTaskKind.REWRITE,
                    selection = OPENAI_SELECTION,
                    source = AiSelectionSource.GLOBAL_DEFAULT,
                    credentialLabel = "Work",
                ),
                service.resolve(AiTaskKind.REWRITE),
            )
            assertEquals(
                AiRoutingResolution.Resolved(
                    taskKind = AiTaskKind.DOCUMENT_QA,
                    selection = OPENAI_SELECTION,
                    source = AiSelectionSource.GLOBAL_DEFAULT,
                    credentialLabel = "Work",
                ),
                service.resolve(AiTaskKind.DOCUMENT_QA),
            )
            assertEquals(1, store.writes)
            assertEquals(0, vault.revealCalls)
        }

    @Test
    fun `task override takes precedence and clearing restores the global default`() = runTest {
        val service = newService()
        service.setGlobalDefault(OPENAI_SELECTION)

        val updated = service.setTaskOverride(AiTaskKind.TRANSLATION, ANTHROPIC_SELECTION)

        assertEquals(
            AiRoutingUpdateResult.Updated(
                AiRoutingConfiguration(
                    globalDefault = OPENAI_SELECTION,
                    taskOverrides = mapOf(AiTaskKind.TRANSLATION to ANTHROPIC_SELECTION),
                ),
            ),
            updated,
        )
        assertEquals(
            AiRoutingResolution.Resolved(
                taskKind = AiTaskKind.TRANSLATION,
                selection = ANTHROPIC_SELECTION,
                source = AiSelectionSource.TASK_OVERRIDE,
                credentialLabel = "Claude key",
            ),
            service.resolve(AiTaskKind.TRANSLATION),
        )
        assertEquals(
            AiSelectionSource.GLOBAL_DEFAULT,
            (service.resolve(AiTaskKind.GRAMMAR) as AiRoutingResolution.Resolved).source,
        )

        service.clearTaskOverride(AiTaskKind.TRANSLATION)

        assertEquals(
            AiRoutingResolution.Resolved(
                taskKind = AiTaskKind.TRANSLATION,
                selection = OPENAI_SELECTION,
                source = AiSelectionSource.GLOBAL_DEFAULT,
                credentialLabel = "Work",
            ),
            service.resolve(AiTaskKind.TRANSLATION),
        )
        service.clearGlobalDefault()
        assertEquals(
            AiRoutingResolution.NotConfigured(AiTaskKind.TRANSLATION),
            service.resolve(AiTaskKind.TRANSLATION),
        )
    }

    @Test
    fun `an override works without a global default and does not configure other tasks`() = runTest {
        val service = newService()

        service.setTaskOverride(AiTaskKind.REWRITE, ANTHROPIC_SELECTION)

        assertEquals(
            AiRoutingResolution.Resolved(
                taskKind = AiTaskKind.REWRITE,
                selection = ANTHROPIC_SELECTION,
                source = AiSelectionSource.TASK_OVERRIDE,
                credentialLabel = "Claude key",
            ),
            service.resolve(AiTaskKind.REWRITE),
        )
        assertEquals(AiRoutingResolution.NotConfigured(AiTaskKind.GRAMMAR), service.resolve(AiTaskKind.GRAMMAR))
        assertEquals(AiRoutingResolution.NotConfigured(AiTaskKind.VISION), service.resolve(AiTaskKind.VISION))
    }

    @Test
    fun `invalid override configuration fails instead of falling back to the global default`() = runTest {
        val store = FakeRoutingStore()
        val vault = FakeVault(defaultCredentials())
        val service = newService(store = store, vault = vault)
        service.setGlobalDefault(OPENAI_SELECTION)
        service.setTaskOverride(AiTaskKind.TRANSLATION, ANTHROPIC_SELECTION)

        vault.current.value = defaultCredentials().filterNot { it.credentialId == ApiKeyCredentialId("cred-4") }

        assertEquals(
            AiRoutingResolution.Failed(
                taskKind = AiTaskKind.TRANSLATION,
                source = AiSelectionSource.TASK_OVERRIDE,
                reason = AiRoutingFailureReason.CREDENTIAL_NOT_FOUND,
                message = "Selected credential does not exist",
            ),
            service.resolve(AiTaskKind.TRANSLATION),
        )
        assertEquals(
            AiSelectionSource.GLOBAL_DEFAULT,
            (service.resolve(AiTaskKind.GRAMMAR) as AiRoutingResolution.Resolved).source,
        )

        store.configuration = AiRoutingConfiguration(
            globalDefault = OPENAI_SELECTION,
            taskOverrides = mapOf(
                AiTaskKind.TRANSLATION to AiModelSelection(
                    providerId = AiProviderId("openai"),
                    modelId = AiModelId("gpt-4o"),
                    credentialId = ApiKeyCredentialId("cred-3"),
                ),
            ),
        )
        assertEquals(
            AiRoutingFailureReason.CREDENTIAL_PROVIDER_MISMATCH,
            (service.resolve(AiTaskKind.TRANSLATION) as AiRoutingResolution.Failed).reason,
        )
        assertEquals(
            AiSelectionSource.GLOBAL_DEFAULT,
            (service.resolve(AiTaskKind.GRAMMAR) as AiRoutingResolution.Resolved).source,
        )
    }

    @Test
    fun `seeded selections for unregistered providers fail without fallback`() = runTest {
        val store = FakeRoutingStore(
            AiRoutingConfiguration(
                globalDefault = AiModelSelection(
                    providerId = AiProviderId("unknown"),
                    modelId = AiModelId("some-model"),
                    credentialId = ApiKeyCredentialId("cred-1"),
                ),
            ),
        )
        val service = newService(store = store)

        val resolution = service.resolve(AiTaskKind.REWRITE)

        assertEquals(
            AiRoutingResolution.Failed(
                taskKind = AiTaskKind.REWRITE,
                source = AiSelectionSource.GLOBAL_DEFAULT,
                reason = AiRoutingFailureReason.PROVIDER_NOT_REGISTERED,
                message = "Provider is not registered",
            ),
            resolution,
        )
    }

    @Test
    fun `saving rejects invalid selections and unsupported task capabilities without writing`() = runTest {
        val store = FakeRoutingStore()
        val service = newService(store = store)

        assertEquals(
            AiRoutingFailureReason.PROVIDER_NOT_REGISTERED,
            (service.setGlobalDefault(selection("unknown", "some-model", "cred-1")) as AiRoutingUpdateResult.Failed).reason,
        )
        assertEquals(
            AiRoutingFailureReason.CREDENTIAL_NOT_FOUND,
            (service.setGlobalDefault(selection("openai", "gpt-4o", "missing")) as AiRoutingUpdateResult.Failed).reason,
        )
        assertEquals(
            AiRoutingFailureReason.CREDENTIAL_PROVIDER_MISMATCH,
            (service.setGlobalDefault(selection("openai", "gpt-4o", "cred-4")) as AiRoutingUpdateResult.Failed).reason,
        )
        assertEquals(
            AiRoutingFailureReason.CAPABILITY_UNSUPPORTED,
            (service.setTaskOverride(AiTaskKind.VISION, OPENAI_SELECTION) as AiRoutingUpdateResult.Failed).reason,
        )
        assertEquals(0, store.writes)
        assertEquals(AiRoutingStateResult.Loaded(AiRoutingConfiguration()), service.configuration())

        val saved = service.setTaskOverride(AiTaskKind.VISION, VISIONARY_SELECTION)

        assertEquals(
            AiRoutingUpdateResult.Updated(
                AiRoutingConfiguration(taskOverrides = mapOf(AiTaskKind.VISION to VISIONARY_SELECTION)),
            ),
            saved,
        )
        assertEquals(
            AiRoutingResolution.Resolved(
                taskKind = AiTaskKind.VISION,
                selection = VISIONARY_SELECTION,
                source = AiSelectionSource.TASK_OVERRIDE,
                credentialLabel = "Vision key",
            ),
            service.resolve(AiTaskKind.VISION),
        )
    }

    @Test
    fun `a global default without a task capability fails that task instead of switching`() = runTest {
        val service = newService()
        service.setGlobalDefault(OPENAI_SELECTION)

        assertEquals(
            AiRoutingResolution.Failed(
                taskKind = AiTaskKind.VISION,
                source = AiSelectionSource.GLOBAL_DEFAULT,
                reason = AiRoutingFailureReason.CAPABILITY_UNSUPPORTED,
                message = "Provider does not support the required capabilities",
            ),
            service.resolve(AiTaskKind.VISION),
        )
        assertTrue(service.resolve(AiTaskKind.REWRITE) is AiRoutingResolution.Resolved)

        service.setTaskOverride(AiTaskKind.VISION, VISIONARY_SELECTION)
        assertEquals(
            AiSelectionSource.TASK_OVERRIDE,
            (service.resolve(AiTaskKind.VISION) as AiRoutingResolution.Resolved).source,
        )
    }

    @Test
    fun `repeating a selection or clearing an absent value does not write`() = runTest {
        val store = FakeRoutingStore()
        val service = newService(store = store)

        service.setGlobalDefault(OPENAI_SELECTION)
        assertEquals(1, store.writes)
        service.setGlobalDefault(OPENAI_SELECTION)
        assertEquals(1, store.writes)

        service.clearGlobalDefault()
        assertEquals(2, store.writes)
        service.clearGlobalDefault()
        assertEquals(2, store.writes)

        service.setTaskOverride(AiTaskKind.GRAMMAR, ANTHROPIC_SELECTION)
        assertEquals(3, store.writes)
        service.setTaskOverride(AiTaskKind.GRAMMAR, ANTHROPIC_SELECTION)
        assertEquals(3, store.writes)

        service.clearTaskOverride(AiTaskKind.GRAMMAR)
        assertEquals(4, store.writes)
        service.clearTaskOverride(AiTaskKind.GRAMMAR)
        assertEquals(4, store.writes)
        service.clearTaskOverride(AiTaskKind.REWRITE)
        assertEquals(4, store.writes)
    }

    @Test
    fun `unreadable configuration fails every operation and write failure keeps previous state`() = runTest {
        val unreadableStore = FakeRoutingStore(configuration = null)
        val unreadable = newService(store = unreadableStore)

        assertEquals(
            AiRoutingStateResult.Failed(
                AiRoutingFailureReason.STORAGE_FAILURE,
                "Routing configuration is unreadable",
            ),
            unreadable.configuration(),
        )
        assertEquals(
            AiRoutingResolution.Failed(
                taskKind = AiTaskKind.REWRITE,
                source = null,
                reason = AiRoutingFailureReason.STORAGE_FAILURE,
                message = "Routing configuration is unreadable",
            ),
            unreadable.resolve(AiTaskKind.REWRITE),
        )
        listOf(
            unreadable.setGlobalDefault(OPENAI_SELECTION),
            unreadable.clearGlobalDefault(),
            unreadable.setTaskOverride(AiTaskKind.REWRITE, OPENAI_SELECTION),
            unreadable.clearTaskOverride(AiTaskKind.REWRITE),
        ).forEach { result ->
            assertTrue(result is AiRoutingUpdateResult.Failed)
            assertEquals(AiRoutingFailureReason.STORAGE_FAILURE, (result as AiRoutingUpdateResult.Failed).reason)
        }
        assertEquals(0, unreadableStore.writes)

        val failingStore = FakeRoutingStore(failWrites = true)
        val failing = newService(store = failingStore)
        val result = failing.setGlobalDefault(OPENAI_SELECTION)

        assertEquals(
            AiRoutingUpdateResult.Failed(
                AiRoutingFailureReason.STORAGE_FAILURE,
                "Could not save routing configuration",
            ),
            result,
        )
        assertEquals(AiRoutingConfiguration(), failingStore.configuration)
        assertEquals(AiRoutingResolution.NotConfigured(AiTaskKind.REWRITE), failing.resolve(AiTaskKind.REWRITE))
    }

    private fun newService(
        store: FakeRoutingStore = FakeRoutingStore(),
        vault: FakeVault = FakeVault(defaultCredentials()),
        registry: AiProviderRegistry = defaultRegistry(),
    ): AiRoutingService = AiRoutingService(store = store, vault = vault, registry = registry)

    private fun defaultRegistry(): AiProviderRegistry = AiProviderRegistry(
        listOf(
            FakeAdapter("openai", setOf(AiCapability.TEXT)),
            FakeAdapter("anthropic", setOf(AiCapability.TEXT)),
            FakeAdapter("visionary", setOf(AiCapability.TEXT, AiCapability.VISION)),
        ),
    )

    private fun defaultCredentials(): List<ApiKeyCredential> = listOf(
        credential("cred-1", "openai", "Work"),
        credential("cred-2", "openai", "Personal"),
        credential("cred-3", "visionary", "Vision key"),
        credential("cred-4", "anthropic", "Claude key"),
    )

    private fun credential(id: String, provider: String, label: String) = ApiKeyCredential(
        credentialId = ApiKeyCredentialId(id),
        providerId = AiProviderId(provider),
        userLabel = label,
        createdAtEpochMillis = 1_000L,
        updatedAtEpochMillis = 1_000L,
    )

    private fun selection(provider: String, model: String, credential: String) = AiModelSelection(
        providerId = AiProviderId(provider),
        modelId = AiModelId(model),
        credentialId = ApiKeyCredentialId(credential),
    )

    private class FakeRoutingStore(
        var configuration: AiRoutingConfiguration? = AiRoutingConfiguration(),
        var failWrites: Boolean = false,
    ) : AiRoutingStore {
        var writes: Int = 0
            private set

        override suspend fun read(): AiRoutingConfiguration? = configuration

        override suspend fun write(configuration: AiRoutingConfiguration): Boolean {
            writes++
            if (failWrites) return false
            this.configuration = configuration
            return true
        }
    }

    private class FakeVault(initial: List<ApiKeyCredential>) : ApiKeyVault {
        val current = MutableStateFlow(initial)
        var revealCalls: Int = 0
            private set

        override val credentials: Flow<List<ApiKeyCredential>> = current

        override suspend fun save(request: ApiKeySaveRequest): ApiKeySaveResult = error("not used")

        override suspend fun reveal(credentialId: ApiKeyCredentialId): ApiKeyRevealResult {
            revealCalls++
            error("not used")
        }

        override suspend fun delete(credentialId: ApiKeyCredentialId): ApiKeyDeleteResult = error("not used")

        override suspend fun selectDefault(credentialId: ApiKeyCredentialId): ApiKeyDefaultResult =
            error("not used")

        override suspend fun clearDefault(providerId: AiProviderId): ApiKeyDefaultResult = error("not used")

        override suspend fun rename(
            credentialId: ApiKeyCredentialId,
            userLabel: String,
        ): ApiKeyRenameResult = error("not used")

        override suspend fun updateHealth(
            credentialId: ApiKeyCredentialId,
            healthStatus: ApiKeyHealthStatus,
            lastTestedAtEpochMillis: Long?,
        ) = error("not used")
    }

    private class FakeAdapter(
        providerId: String,
        capabilities: Set<AiCapability>,
    ) : AiProviderAdapter {
        override val descriptor: AiProviderDescriptor = AiProviderDescriptor(
            providerId = AiProviderId(providerId),
            displayName = providerId,
            capabilities = capabilities,
            supportsModelDiscovery = false,
        )

        override suspend fun generate(request: AiGenerationRequest): AiGenerationResult = error("not used")

        override fun stream(request: AiGenerationRequest): Flow<AiStreamEvent> = error("not used")
    }

    private companion object {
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
        val VISIONARY_SELECTION = AiModelSelection(
            providerId = AiProviderId("visionary"),
            modelId = AiModelId("vision-model"),
            credentialId = ApiKeyCredentialId("cred-3"),
        )
    }
}
