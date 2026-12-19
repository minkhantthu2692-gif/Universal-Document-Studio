package com.universaldocumentstudio.app.ui.settings.ai

import com.universaldocumentstudio.app.domain.ai.AiCapability
import com.universaldocumentstudio.app.domain.ai.AiProviderErrorKind
import com.universaldocumentstudio.app.domain.ai.AiRoutingFailureReason
import com.universaldocumentstudio.app.domain.ai.AiSelectionSource
import com.universaldocumentstudio.app.domain.ai.AiTaskKind
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailSettings
import com.universaldocumentstudio.app.domain.ai.ApiKeyHealthStatus

/** One registered provider descriptor shown by the AI settings screen. No built-in catalog. */
data class AiProviderSettingsInfo(
    val providerId: String,
    val displayName: String,
    val capabilities: List<AiCapability>,
    val supportsModelDiscovery: Boolean,
)

/** Non-secret credential metadata for display. Secrets never enter the UI state. */
data class AiKeySettingsInfo(
    val credentialId: String,
    val providerId: String,
    val label: String,
    val selectedAsDefault: Boolean,
    val healthStatus: ApiKeyHealthStatus,
    val lastTestedAtEpochMillis: Long?,
)

/** One catalog model row with its origin preserved (provider-reported or user-entered). */
data class AiCatalogModelInfo(
    val modelId: String,
    val displayName: String?,
    val capabilities: List<AiCapability>?,
    val isUserEntered: Boolean,
)

enum class AiKeyFailureKind {
    EMPTY_SECRET,
    INVALID_SECRET,
    SECRET_TOO_LONG,
    INVALID_LABEL,
    CREDENTIAL_LIMIT_REACHED,
    CRYPTO_UNAVAILABLE,
    CORRUPTED_SECRET,
    NOT_FOUND,
    STORAGE_FAILURE,
}

sealed interface AiKeyNotice {
    data class Saved(val label: String) : AiKeyNotice

    data class Renamed(val label: String) : AiKeyNotice

    data class Deleted(val label: String) : AiKeyNotice

    data class DefaultChanged(val providerId: String) : AiKeyNotice

    data class Failed(val reason: AiKeyFailureKind) : AiKeyNotice
}

sealed interface AiCatalogNotice {
    data class Refreshed(val modelCount: Int, val cached: Boolean) : AiCatalogNotice

    data object DiscoveryUnsupported : AiCatalogNotice

    data class RefreshFailed(val kind: AiProviderErrorKind) : AiCatalogNotice

    data object DefaultKeyRequired : AiCatalogNotice

    data object KeyUnavailable : AiCatalogNotice

    data object InvalidModelId : AiCatalogNotice

    data class ModelAdded(val modelId: String) : AiCatalogNotice

    data class ModelRemoved(val modelId: String) : AiCatalogNotice

    data object CatalogLimitReached : AiCatalogNotice

    data object CatalogStorageFailed : AiCatalogNotice
}

data class AiCatalogUiState(
    val providerId: String? = null,
    val models: List<AiCatalogModelInfo> = emptyList(),
    val fetchedAtEpochMillis: Long? = null,
    val expiresAtEpochMillis: Long? = null,
    val expired: Boolean = false,
    val isRefreshing: Boolean = false,
    val notice: AiCatalogNotice? = null,
)

/** A provider/model/credential choice without display-only labels. */
data class AiSelectionUi(
    val providerId: String,
    val modelId: String,
    val credentialId: String,
)

sealed interface AiRouteTarget {
    data object GlobalDefault : AiRouteTarget

    data class Task(val kind: AiTaskKind) : AiRouteTarget
}

data class AiRouteDraftUi(
    val credentialId: String? = null,
    val modelId: String? = null,
    val target: AiRouteTarget = AiRouteTarget.GlobalDefault,
) {
    val isComplete: Boolean
        get() = credentialId != null && modelId != null
}

sealed interface AiTaskRouteUiState {
    data object NotConfigured : AiTaskRouteUiState

    data class Resolved(
        val selection: AiSelectionUi,
        val source: AiSelectionSource,
        val credentialLabel: String,
    ) : AiTaskRouteUiState

    data class Failed(val reason: AiRoutingFailureReason) : AiTaskRouteUiState
}

sealed interface AiRoutingNotice {
    data object GlobalSaved : AiRoutingNotice

    data object GlobalCleared : AiRoutingNotice

    data class TaskSaved(val kind: AiTaskKind) : AiRoutingNotice

    data class TaskCleared(val kind: AiTaskKind) : AiRoutingNotice

    data class Failed(val reason: AiRoutingFailureReason) : AiRoutingNotice
}

data class AiRoutingUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val globalDefault: AiSelectionUi? = null,
    val taskRoutes: Map<AiTaskKind, AiTaskRouteUiState> = emptyMap(),
    val draft: AiRouteDraftUi = AiRouteDraftUi(),
    val isSaving: Boolean = false,
    val notice: AiRoutingNotice? = null,
)

enum class AiGuardrailInputError {
    MAX_OUTPUT_TOKENS,
    SESSION_REQUEST_BUDGET,
    DAILY_REQUEST_BUDGET,
}

data class AiGuardrailsUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val saved: AiUsageGuardrailSettings = AiUsageGuardrailSettings(),
    val maxOutputTokensInput: String =
        AiUsageGuardrailSettings.DEFAULT_MAX_OUTPUT_TOKENS.toString(),
    val sessionBudgetInput: String = "",
    val dailyBudgetInput: String = "",
    val inputError: AiGuardrailInputError? = null,
    val isSaving: Boolean = false,
    val saveFailed: Boolean = false,
    val saveSucceeded: Boolean = false,
)

/**
 * Immutable state of the AI & Providers settings screen.
 *
 * It contains only non-secret metadata. Secret text from the add-key field is passed straight to
 * the vault and is never copied into this state.
 */
data class AiProvidersSettingsUiState(
    val providers: List<AiProviderSettingsInfo> = emptyList(),
    val selectedProviderId: String? = null,
    val keys: List<AiKeySettingsInfo> = emptyList(),
    val keyNotice: AiKeyNotice? = null,
    val catalog: AiCatalogUiState = AiCatalogUiState(),
    val routing: AiRoutingUiState = AiRoutingUiState(),
    val guardrails: AiGuardrailsUiState = AiGuardrailsUiState(),
) {
    val selectedProvider: AiProviderSettingsInfo?
        get() = providers.firstOrNull { it.providerId == selectedProviderId }

    val selectedProviderKeys: List<AiKeySettingsInfo>
        get() = keys.filter { it.providerId == selectedProviderId }

    val selectedProviderDefaultKey: AiKeySettingsInfo?
        get() = selectedProviderKeys.firstOrNull { it.selectedAsDefault }

    val hasDefaultKeyForSelectedProvider: Boolean
        get() = selectedProviderDefaultKey != null
}
