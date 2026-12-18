package com.universaldocumentstudio.app.domain.ai

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Compose-free coordinator for global AI defaults and per-task overrides.
 *
 * It stores configuration through [AiRoutingStore], validates selections against the exact
 * provider adapter in [registry] and non-secret credential metadata in [vault], and resolves a task
 * kind by precedence: task override first, then global default, otherwise not configured. It never
 * switches to another provider, model or credential when a configured selection is invalid, and it
 * never reads or reveals a secret. Reads and writes are serialized by a mutex.
 */
class AiRoutingService(
    private val store: AiRoutingStore,
    private val vault: ApiKeyVault,
    private val registry: AiProviderRegistry,
) {
    private val mutex = Mutex()

    /** Reads the stored configuration; unreadable storage is a typed failure, not an empty default. */
    suspend fun configuration(): AiRoutingStateResult = mutex.withLock {
        store.read()?.let { AiRoutingStateResult.Loaded(it) }
            ?: AiRoutingStateResult.Failed(
                AiRoutingFailureReason.STORAGE_FAILURE,
                UNREADABLE_MESSAGE,
            )
    }

    /**
     * Sets the global default after validating that the provider is registered and the credential
     * exists for that provider. A provider without every task capability may still be the global
     * default; resolving a task whose capability it lacks returns a typed failure instead of
     * switching. Repeating the current default is a successful no-op.
     */
    suspend fun setGlobalDefault(selection: AiModelSelection): AiRoutingUpdateResult = mutex.withLock {
        val current = store.read() ?: return@withLock unreadableConfiguration()
        val validation = validate(selection, GLOBAL_DEFAULT_CAPABILITIES)
        if (validation is Validation.Invalid) {
            return@withLock AiRoutingUpdateResult.Failed(validation.reason, validation.message)
        }
        if (current.globalDefault == selection) return@withLock AiRoutingUpdateResult.Updated(current)
        persist(current.copy(globalDefault = selection))
    }

    /** Clears the global default; clearing an absent default is a successful no-op. */
    suspend fun clearGlobalDefault(): AiRoutingUpdateResult = mutex.withLock {
        val current = store.read() ?: return@withLock unreadableConfiguration()
        if (current.globalDefault == null) return@withLock AiRoutingUpdateResult.Updated(current)
        persist(current.copy(globalDefault = null))
    }

    /**
     * Sets an override for exactly [taskKind] after validating provider, credential and the task
     * kind's required capabilities. Other task kinds and the global default are unchanged.
     * Repeating the current override is a successful no-op.
     */
    suspend fun setTaskOverride(
        taskKind: AiTaskKind,
        selection: AiModelSelection,
    ): AiRoutingUpdateResult = mutex.withLock {
        val current = store.read() ?: return@withLock unreadableConfiguration()
        val validation = validate(selection, taskKind.requiredCapabilities())
        if (validation is Validation.Invalid) {
            return@withLock AiRoutingUpdateResult.Failed(validation.reason, validation.message)
        }
        if (current.taskOverrides[taskKind] == selection) {
            return@withLock AiRoutingUpdateResult.Updated(current)
        }
        persist(current.copy(taskOverrides = current.taskOverrides + (taskKind to selection)))
    }

    /** Clears the override for exactly [taskKind]; clearing an absent override is a no-op. */
    suspend fun clearTaskOverride(taskKind: AiTaskKind): AiRoutingUpdateResult = mutex.withLock {
        val current = store.read() ?: return@withLock unreadableConfiguration()
        if (taskKind !in current.taskOverrides) return@withLock AiRoutingUpdateResult.Updated(current)
        persist(current.copy(taskOverrides = current.taskOverrides - taskKind))
    }

    /**
     * Resolves the provider, model and credential for [taskKind].
     *
     * A task override takes precedence over the global default. The chosen selection is validated
     * against the registry and vault metadata (registered provider, existing credential for that
     * provider, and the task kind's required capabilities). Any failure returns [AiRoutingResolution.Failed]
     * with the source level; no other level, provider, model or credential is tried.
     */
    suspend fun resolve(taskKind: AiTaskKind): AiRoutingResolution = mutex.withLock {
        val configuration = store.read()
            ?: return@withLock AiRoutingResolution.Failed(
                taskKind = taskKind,
                source = null,
                reason = AiRoutingFailureReason.STORAGE_FAILURE,
                message = UNREADABLE_MESSAGE,
            )
        val route = configuration.routeFor(taskKind)
            ?: return@withLock AiRoutingResolution.NotConfigured(taskKind)
        return@withLock when (val validation = validate(route.selection, taskKind.requiredCapabilities())) {
            is Validation.Valid -> AiRoutingResolution.Resolved(
                taskKind = taskKind,
                selection = route.selection,
                source = route.source,
                credentialLabel = validation.credentialLabel,
            )

            is Validation.Invalid -> AiRoutingResolution.Failed(
                taskKind = taskKind,
                source = route.source,
                reason = validation.reason,
                message = validation.message,
            )
        }
    }

    private suspend fun validate(
        selection: AiModelSelection,
        requiredCapabilities: Set<AiCapability>,
    ): Validation {
        val adapter = registry.adapterFor(selection.providerId)
            ?: return Validation.Invalid(
                AiRoutingFailureReason.PROVIDER_NOT_REGISTERED,
                "Provider is not registered",
            )
        val credential = vault.credentials.first()
            .firstOrNull { it.credentialId == selection.credentialId }
            ?: return Validation.Invalid(
                AiRoutingFailureReason.CREDENTIAL_NOT_FOUND,
                "Selected credential does not exist",
            )
        if (credential.providerId != selection.providerId) {
            return Validation.Invalid(
                AiRoutingFailureReason.CREDENTIAL_PROVIDER_MISMATCH,
                "Selected credential belongs to another provider",
            )
        }
        if (!adapter.descriptor.capabilities.containsAll(requiredCapabilities)) {
            return Validation.Invalid(
                AiRoutingFailureReason.CAPABILITY_UNSUPPORTED,
                "Provider does not support the required capabilities",
            )
        }
        return Validation.Valid(credential.userLabel)
    }

    private suspend fun persist(next: AiRoutingConfiguration): AiRoutingUpdateResult =
        if (store.write(next)) {
            AiRoutingUpdateResult.Updated(next)
        } else {
            AiRoutingUpdateResult.Failed(
                AiRoutingFailureReason.STORAGE_FAILURE,
                "Could not save routing configuration",
            )
        }

    private fun unreadableConfiguration(): AiRoutingUpdateResult = AiRoutingUpdateResult.Failed(
        AiRoutingFailureReason.STORAGE_FAILURE,
        UNREADABLE_MESSAGE,
    )

    private sealed interface Validation {
        data class Valid(val credentialLabel: String) : Validation

        data class Invalid(
            val reason: AiRoutingFailureReason,
            val message: String,
        ) : Validation
    }

    private companion object {
        const val UNREADABLE_MESSAGE: String = "Routing configuration is unreadable"
        val GLOBAL_DEFAULT_CAPABILITIES: Set<AiCapability> = setOf(AiCapability.TEXT)
    }
}
