package com.universaldocumentstudio.app.domain.ai

/** Task categories that can override the global AI selection. No provider or model list is built in. */
enum class AiTaskKind {
    REWRITE,
    GRAMMAR,
    TRANSLATION,
    DOCUMENT_QA,
    VISION,
    FIGURE_ASSISTANCE,
    TABLE_ASSISTANCE,
    CHART_ASSISTANCE,
    ;

    /**
     * Capabilities a provider must advertise to serve this task kind. Every task needs text
     * generation; [VISION] also needs image input. Nothing here selects a provider or model.
     */
    fun requiredCapabilities(): Set<AiCapability> =
        if (this == VISION) {
            setOf(AiCapability.TEXT, AiCapability.VISION)
        } else {
            setOf(AiCapability.TEXT)
        }
}

/**
 * One explicit AI choice: provider, model and stored credential.
 *
 * All three parts are required, so a selection can never leave the model or credential implicit.
 * Selections are stored as given; model IDs may be discovered or user-entered, and no catalog
 * membership or automatic substitution is applied here.
 */
data class AiModelSelection(
    val providerId: AiProviderId,
    val modelId: AiModelId,
    val credentialId: ApiKeyCredentialId,
)

/** Which configuration level supplied a resolved selection. */
enum class AiSelectionSource {
    GLOBAL_DEFAULT,
    TASK_OVERRIDE,
}

/** A selection together with the configuration level that supplied it. */
data class AiRouteSelection(
    val selection: AiModelSelection,
    val source: AiSelectionSource,
)

/**
 * Global AI default plus optional per-task overrides.
 *
 * [globalDefault] and [taskOverrides] are stored separately. A task override takes precedence for
 * its task kind; every other task kind uses [globalDefault]. Absence of both means AI is not
 * configured and must not be substituted silently.
 */
data class AiRoutingConfiguration(
    val globalDefault: AiModelSelection? = null,
    val taskOverrides: Map<AiTaskKind, AiModelSelection> = emptyMap(),
) {
    init {
        require(taskOverrides.size <= AiTaskKind.entries.size) {
            "at most ${AiTaskKind.entries.size} task overrides are allowed"
        }
    }

    val isEmpty: Boolean
        get() = globalDefault == null && taskOverrides.isEmpty()

    /** Returns the effective route for [taskKind], or `null` when nothing is configured. */
    fun routeFor(taskKind: AiTaskKind): AiRouteSelection? {
        taskOverrides[taskKind]?.let { selection ->
            return AiRouteSelection(selection, AiSelectionSource.TASK_OVERRIDE)
        }
        globalDefault?.let { selection ->
            return AiRouteSelection(selection, AiSelectionSource.GLOBAL_DEFAULT)
        }
        return null
    }
}

/** Typed reasons a routing configuration change or resolution is rejected. */
enum class AiRoutingFailureReason {
    PROVIDER_NOT_REGISTERED,
    CREDENTIAL_NOT_FOUND,
    CREDENTIAL_PROVIDER_MISMATCH,
    CAPABILITY_UNSUPPORTED,
    STORAGE_FAILURE,
}

/** Typed outcome of reading the stored routing configuration. */
sealed interface AiRoutingStateResult {
    data class Loaded(val configuration: AiRoutingConfiguration) : AiRoutingStateResult

    data class Failed(
        val reason: AiRoutingFailureReason,
        val message: String,
    ) : AiRoutingStateResult {
        init {
            requireFailureMessage(message)
        }
    }
}

/** Typed outcome of changing the global default or one task override. */
sealed interface AiRoutingUpdateResult {
    data class Updated(val configuration: AiRoutingConfiguration) : AiRoutingUpdateResult

    data class Failed(
        val reason: AiRoutingFailureReason,
        val message: String,
    ) : AiRoutingUpdateResult {
        init {
            requireFailureMessage(message)
        }
    }
}

/**
 * Typed outcome of resolving which provider, model and credential serve a task kind.
 *
 * [NotConfigured] means neither an override nor a global default exists. A configured selection
 * that cannot be resolved returns [Failed] instead of falling back to another level, provider,
 * model or credential.
 */
sealed interface AiRoutingResolution {
    data class Resolved(
        val taskKind: AiTaskKind,
        val selection: AiModelSelection,
        val source: AiSelectionSource,
        val credentialLabel: String,
    ) : AiRoutingResolution

    data class NotConfigured(val taskKind: AiTaskKind) : AiRoutingResolution

    data class Failed(
        val taskKind: AiTaskKind,
        val source: AiSelectionSource?,
        val reason: AiRoutingFailureReason,
        val message: String,
    ) : AiRoutingResolution {
        init {
            requireFailureMessage(message)
        }
    }
}

/**
 * Persistence boundary for global AI defaults and per-task overrides.
 *
 * [read] returns an empty configuration when nothing is stored and `null` when stored data cannot
 * be read (corrupt, oversized, unsupported version or invalid fields), so callers fail closed
 * instead of treating unreadable preferences as "not configured". [write] replaces the stored
 * configuration and returns `false` on storage failure without modifying existing data.
 */
interface AiRoutingStore {
    suspend fun read(): AiRoutingConfiguration?

    suspend fun write(configuration: AiRoutingConfiguration): Boolean
}

private fun requireFailureMessage(message: String) {
    require(message.isNotBlank() && message.length <= AiProviderError.MAX_MESSAGE_LENGTH) {
        "message must be 1-${AiProviderError.MAX_MESSAGE_LENGTH} characters"
    }
    require(message.none { it.isISOControl() }) {
        "message must not contain control characters"
    }
}
