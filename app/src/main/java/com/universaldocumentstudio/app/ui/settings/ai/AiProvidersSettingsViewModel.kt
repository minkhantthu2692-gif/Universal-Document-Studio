package com.universaldocumentstudio.app.ui.settings.ai

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.ai.FileAiModelCatalogStore
import com.universaldocumentstudio.app.data.ai.FileAiRoutingStore
import com.universaldocumentstudio.app.data.ai.FileAiUsageGuardrailStore
import com.universaldocumentstudio.app.data.ai.FileApiKeyVault
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogService
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogUpdateFailureReason
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogUpdateResult
import com.universaldocumentstudio.app.domain.ai.AiModelId
import com.universaldocumentstudio.app.domain.ai.AiModelSelection
import com.universaldocumentstudio.app.domain.ai.AiProviderAuth
import com.universaldocumentstudio.app.domain.ai.AiProviderErrorKind
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import com.universaldocumentstudio.app.domain.ai.AiProviderRegistry
import com.universaldocumentstudio.app.domain.ai.AiRoutingResolution
import com.universaldocumentstudio.app.domain.ai.AiRoutingService
import com.universaldocumentstudio.app.domain.ai.AiRoutingStateResult
import com.universaldocumentstudio.app.domain.ai.AiRoutingUpdateResult
import com.universaldocumentstudio.app.domain.ai.AiTaskKind
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailService
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailSettings
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailStateResult
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailUpdateResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredential
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredentialId
import com.universaldocumentstudio.app.domain.ai.ApiKeyDefaultResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyDeleteResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyRenameResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyRevealResult
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveRejectionReason
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveRequest
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveResult
import com.universaldocumentstudio.app.domain.ai.ApiKeySecret
import com.universaldocumentstudio.app.domain.ai.ApiKeyVault
import com.universaldocumentstudio.app.domain.ai.ApiKeyVaultFailureReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State holder for the optional AI & Providers settings screen.
 *
 * It coordinates only the existing Compose-free Phase 5 contracts: the encrypted key vault, the
 * dynamic model catalog, routing defaults/overrides, and usage guardrails. Secrets are passed to
 * the vault and never copied into [state], logged or stored in UI state; credential metadata and
 * request previews are non-secret. Health values are displayed exactly as stored and are never
 * inferred. No AI setting is required for import, extraction, editing or export.
 */
class AiProvidersSettingsViewModel(
    private val registry: AiProviderRegistry,
    private val vault: ApiKeyVault,
    private val catalog: AiModelCatalogService,
    private val routing: AiRoutingService,
    private val guardrails: AiUsageGuardrailService,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {
    private val _state = MutableStateFlow(AiProvidersSettingsUiState())
    val state: StateFlow<AiProvidersSettingsUiState> = _state.asStateFlow()

    init {
        val providers = registry.descriptors().map { descriptor ->
            AiProviderSettingsInfo(
                providerId = descriptor.providerId.value,
                displayName = descriptor.displayName,
                capabilities = descriptor.capabilities.sortedBy { it.name },
                supportsModelDiscovery = descriptor.supportsModelDiscovery,
            )
        }
        _state.update {
            it.copy(
                providers = providers,
                selectedProviderId = providers.firstOrNull()?.providerId,
            )
        }
        viewModelScope.launch {
            vault.credentials.collect { credentials -> onCredentials(credentials) }
        }
        viewModelScope.launch {
            loadCatalogAndDraft()
            loadRouting()
            loadGuardrails()
        }
    }

    fun retryRouting() {
        viewModelScope.launch { loadRouting() }
    }

    fun retryGuardrails() {
        viewModelScope.launch { loadGuardrails() }
    }

    fun selectProvider(providerId: String) {
        val current = _state.value
        if (current.providers.none { it.providerId == providerId }) return
        if (current.selectedProviderId == providerId) return
        viewModelScope.launch {
            val providerKeys = current.keys.filter { it.providerId == providerId }
            val credentialId = providerKeys.firstOrNull { it.selectedAsDefault }?.credentialId
                ?: providerKeys.firstOrNull()?.credentialId
            _state.update {
                it.copy(
                    selectedProviderId = providerId,
                    keyNotice = null,
                    catalog = AiCatalogUiState(providerId = providerId),
                    routing = it.routing.copy(
                        draft = AiRouteDraftUi(credentialId = credentialId),
                        notice = null,
                    ),
                )
            }
            loadCatalogAndDraft()
        }
    }

    fun saveKey(label: String, secret: String) {
        val providerId = _state.value.selectedProviderId ?: return
        viewModelScope.launch {
            _state.update { it.copy(keyNotice = null) }
            val notice = try {
                val saved = vault.save(
                    ApiKeySaveRequest(
                        providerId = AiProviderId(providerId),
                        userLabel = label,
                        secret = ApiKeySecret.of(secret),
                    ),
                )
                when (saved) {
                    is ApiKeySaveResult.Saved -> AiKeyNotice.Saved(saved.credential.userLabel)
                    is ApiKeySaveResult.Rejected ->
                        AiKeyNotice.Failed(mapSaveRejection(saved.rejection.reason))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AiKeyNotice.Failed(AiKeyFailureKind.STORAGE_FAILURE)
            }
            _state.update { it.copy(keyNotice = notice) }
        }
    }

    fun renameKey(credentialId: String, label: String) {
        val id = credentialIdOrNull(credentialId) ?: return
        viewModelScope.launch {
            _state.update { it.copy(keyNotice = null) }
            val notice = when (val result = vault.rename(id, label)) {
                is ApiKeyRenameResult.Renamed -> AiKeyNotice.Renamed(result.credential.userLabel)
                is ApiKeyRenameResult.InvalidLabel ->
                    AiKeyNotice.Failed(AiKeyFailureKind.INVALID_LABEL)
                is ApiKeyRenameResult.NotFound -> AiKeyNotice.Failed(AiKeyFailureKind.NOT_FOUND)
                is ApiKeyRenameResult.Failed ->
                    AiKeyNotice.Failed(mapVaultFailure(result.reason))
            }
            _state.update { it.copy(keyNotice = notice) }
        }
    }

    fun deleteKey(credentialId: String) {
        val id = credentialIdOrNull(credentialId) ?: return
        viewModelScope.launch {
            _state.update { it.copy(keyNotice = null) }
            val notice = when (val result = vault.delete(id)) {
                is ApiKeyDeleteResult.Deleted -> AiKeyNotice.Deleted(result.credential.userLabel)
                is ApiKeyDeleteResult.NotFound -> AiKeyNotice.Failed(AiKeyFailureKind.NOT_FOUND)
                is ApiKeyDeleteResult.Failed ->
                    AiKeyNotice.Failed(mapVaultFailure(result.reason))
            }
            _state.update { it.copy(keyNotice = notice) }
        }
    }

    fun selectDefaultKey(credentialId: String) {
        val id = credentialIdOrNull(credentialId) ?: return
        viewModelScope.launch {
            _state.update { it.copy(keyNotice = null) }
            val notice = when (val result = vault.selectDefault(id)) {
                is ApiKeyDefaultResult.Updated ->
                    AiKeyNotice.DefaultChanged(result.providerId.value)
                is ApiKeyDefaultResult.NotFound -> AiKeyNotice.Failed(AiKeyFailureKind.NOT_FOUND)
                is ApiKeyDefaultResult.Failed ->
                    AiKeyNotice.Failed(mapVaultFailure(result.reason))
            }
            _state.update { it.copy(keyNotice = notice) }
        }
    }

    fun clearDefaultKey() {
        val providerId = _state.value.selectedProviderId ?: return
        viewModelScope.launch {
            _state.update { it.copy(keyNotice = null) }
            val notice = when (val result = vault.clearDefault(AiProviderId(providerId))) {
                is ApiKeyDefaultResult.Updated ->
                    AiKeyNotice.DefaultChanged(result.providerId.value)
                is ApiKeyDefaultResult.NotFound -> AiKeyNotice.Failed(AiKeyFailureKind.NOT_FOUND)
                is ApiKeyDefaultResult.Failed ->
                    AiKeyNotice.Failed(mapVaultFailure(result.reason))
            }
            _state.update { it.copy(keyNotice = notice) }
        }
    }

    fun refreshModels() {
        val current = _state.value
        val providerId = current.selectedProviderId ?: return
        if (current.catalog.isRefreshing) return
        val defaultKey = current.selectedProviderDefaultKey
        if (defaultKey == null) {
            _state.update {
                it.copy(catalog = it.catalog.copy(notice = AiCatalogNotice.DefaultKeyRequired))
            }
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(catalog = it.catalog.copy(isRefreshing = true, notice = null))
            }
            val notice = try {
                when (val revealed = vault.reveal(ApiKeyCredentialId(defaultKey.credentialId))) {
                    is ApiKeyRevealResult.Revealed -> {
                        val auth = AiProviderAuth(
                            credentialId = revealed.credential.credentialId,
                            providerId = revealed.credential.providerId,
                            secret = revealed.secret,
                        )
                        when (val refreshed = catalog.refresh(AiProviderId(providerId), auth)) {
                            is com.universaldocumentstudio.app.domain.ai.AiModelCatalogRefreshResult.Refreshed -> {
                                loadCatalogAndDraft()
                                AiCatalogNotice.Refreshed(
                                    modelCount = refreshed.snapshot.models.size,
                                    cached = refreshed.cached,
                                )
                            }

                            is com.universaldocumentstudio.app.domain.ai.AiModelCatalogRefreshResult.Unsupported ->
                                AiCatalogNotice.DiscoveryUnsupported

                            is com.universaldocumentstudio.app.domain.ai.AiModelCatalogRefreshResult.Failure ->
                                AiCatalogNotice.RefreshFailed(refreshed.error.kind)
                        }
                    }

                    is ApiKeyRevealResult.NotFound -> AiCatalogNotice.KeyUnavailable
                    is ApiKeyRevealResult.Failed -> AiCatalogNotice.KeyUnavailable
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AiCatalogNotice.RefreshFailed(AiProviderErrorKind.UNKNOWN)
            }
            _state.update {
                it.copy(catalog = it.catalog.copy(isRefreshing = false, notice = notice))
            }
        }
    }

    fun addUserEnteredModel(rawModelId: String) {
        val providerId = _state.value.selectedProviderId ?: return
        val modelId = try {
            AiModelId(rawModelId)
        } catch (error: IllegalArgumentException) {
            _state.update {
                it.copy(catalog = it.catalog.copy(notice = AiCatalogNotice.InvalidModelId))
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(catalog = it.catalog.copy(notice = null)) }
            val notice = when (
                val result = catalog.addUserEnteredModel(AiProviderId(providerId), modelId)
            ) {
                is AiModelCatalogUpdateResult.Updated -> {
                    loadCatalogAndDraft()
                    AiCatalogNotice.ModelAdded(modelId.value)
                }

                is AiModelCatalogUpdateResult.Failed ->
                    if (result.reason == AiModelCatalogUpdateFailureReason.LIMIT_REACHED) {
                        AiCatalogNotice.CatalogLimitReached
                    } else {
                        AiCatalogNotice.CatalogStorageFailed
                    }
            }
            _state.update {
                it.copy(catalog = it.catalog.copy(notice = notice))
            }
        }
    }

    fun removeUserEnteredModel(modelId: String) {
        val providerId = _state.value.selectedProviderId ?: return
        val id = try {
            AiModelId(modelId)
        } catch (error: IllegalArgumentException) {
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(catalog = it.catalog.copy(notice = null)) }
            val notice = when (
                val result = catalog.removeUserEnteredModel(AiProviderId(providerId), id)
            ) {
                is AiModelCatalogUpdateResult.Updated -> {
                    loadCatalogAndDraft()
                    AiCatalogNotice.ModelRemoved(id.value)
                }

                is AiModelCatalogUpdateResult.Failed -> AiCatalogNotice.CatalogStorageFailed
            }
            _state.update {
                it.copy(catalog = it.catalog.copy(notice = notice))
            }
        }
    }

    fun selectRouteCredential(credentialId: String) {
        val current = _state.value
        if (current.selectedProviderKeys.none { it.credentialId == credentialId }) return
        if (current.routing.draft.credentialId == credentialId) return
        _state.update {
            it.copy(
                routing = it.routing.copy(
                    draft = it.routing.draft.copy(credentialId = credentialId),
                    notice = null,
                ),
            )
        }
    }

    fun selectRouteModel(modelId: String) {
        val current = _state.value
        if (current.catalog.models.none { it.modelId == modelId }) return
        if (current.routing.draft.modelId == modelId) return
        _state.update {
            it.copy(
                routing = it.routing.copy(
                    draft = it.routing.draft.copy(modelId = modelId),
                    notice = null,
                ),
            )
        }
    }

    fun selectRouteTarget(target: AiRouteTarget) {
        val current = _state.value
        if (current.routing.draft.target == target) return
        _state.update {
            it.copy(
                routing = it.routing.copy(
                    draft = it.routing.draft.copy(target = target),
                    notice = null,
                ),
            )
        }
    }

    fun saveRoute() {
        val current = _state.value
        if (current.routing.isSaving || !current.routing.draft.isComplete) return
        val providerId = current.selectedProviderId ?: return
        val draft = current.routing.draft
        val selection = buildSelection(
            providerId = providerId,
            modelId = draft.modelId,
            credentialId = draft.credentialId,
        ) ?: return
        viewModelScope.launch {
            _state.update {
                it.copy(routing = it.routing.copy(isSaving = true, notice = null))
            }
            val result = when (val target = draft.target) {
                AiRouteTarget.GlobalDefault -> routing.setGlobalDefault(selection)
                is AiRouteTarget.Task -> routing.setTaskOverride(target.kind, selection)
            }
            val notice = when (result) {
                is AiRoutingUpdateResult.Updated -> {
                    _state.update {
                        it.copy(
                            routing = it.routing.copy(
                                globalDefault = result.configuration.globalDefault?.toUi(),
                            ),
                        )
                    }
                    when (val target = draft.target) {
                        AiRouteTarget.GlobalDefault -> AiRoutingNotice.GlobalSaved
                        is AiRouteTarget.Task -> AiRoutingNotice.TaskSaved(target.kind)
                    }
                }

                is AiRoutingUpdateResult.Failed -> AiRoutingNotice.Failed(result.reason)
            }
            _state.update {
                it.copy(routing = it.routing.copy(isSaving = false, notice = notice))
            }
            if (result is AiRoutingUpdateResult.Updated) {
                refreshTaskRoutes()
            }
        }
    }

    fun clearRoute() {
        val current = _state.value
        if (current.routing.isSaving) return
        val target = current.routing.draft.target
        viewModelScope.launch {
            _state.update {
                it.copy(routing = it.routing.copy(isSaving = true, notice = null))
            }
            val result = when (target) {
                AiRouteTarget.GlobalDefault -> routing.clearGlobalDefault()
                is AiRouteTarget.Task -> routing.clearTaskOverride(target.kind)
            }
            val notice = when (result) {
                is AiRoutingUpdateResult.Updated -> {
                    _state.update {
                        it.copy(
                            routing = it.routing.copy(
                                globalDefault = result.configuration.globalDefault?.toUi(),
                            ),
                        )
                    }
                    when (target) {
                        AiRouteTarget.GlobalDefault -> AiRoutingNotice.GlobalCleared
                        is AiRouteTarget.Task -> AiRoutingNotice.TaskCleared(target.kind)
                    }
                }

                is AiRoutingUpdateResult.Failed -> AiRoutingNotice.Failed(result.reason)
            }
            _state.update {
                it.copy(routing = it.routing.copy(isSaving = false, notice = notice))
            }
            if (result is AiRoutingUpdateResult.Updated) {
                refreshTaskRoutes()
            }
        }
    }

    fun updateMaxOutputTokens(text: String) {
        _state.update {
            it.copy(
                guardrails = it.guardrails.copy(
                    maxOutputTokensInput = text,
                    inputError = null,
                    saveFailed = false,
                    saveSucceeded = false,
                ),
            )
        }
    }

    fun updateSessionBudget(text: String) {
        _state.update {
            it.copy(
                guardrails = it.guardrails.copy(
                    sessionBudgetInput = text,
                    inputError = null,
                    saveFailed = false,
                    saveSucceeded = false,
                ),
            )
        }
    }

    fun updateDailyBudget(text: String) {
        _state.update {
            it.copy(
                guardrails = it.guardrails.copy(
                    dailyBudgetInput = text,
                    inputError = null,
                    saveFailed = false,
                    saveSucceeded = false,
                ),
            )
        }
    }

    fun saveGuardrails() {
        val current = _state.value.guardrails
        if (current.isSaving || current.isLoading || current.loadFailed) return
        val maxOutput = current.maxOutputTokensInput.trim().toIntOrNull()
        if (maxOutput == null || maxOutput !in 1..AiUsageGuardrailSettings.MAX_OUTPUT_TOKENS) {
            _state.update {
                it.copy(
                    guardrails = it.guardrails.copy(
                        inputError = AiGuardrailInputError.MAX_OUTPUT_TOKENS,
                        saveFailed = false,
                        saveSucceeded = false,
                    ),
                )
            }
            return
        }
        val sessionParsed = parseBudget(
            text = current.sessionBudgetInput,
            max = AiUsageGuardrailSettings.MAX_REQUEST_BUDGET,
        )
        if (!sessionParsed.valid) {
            _state.update {
                it.copy(
                    guardrails = it.guardrails.copy(
                        inputError = AiGuardrailInputError.SESSION_REQUEST_BUDGET,
                        saveFailed = false,
                        saveSucceeded = false,
                    ),
                )
            }
            return
        }
        val dailyParsed = parseBudget(
            text = current.dailyBudgetInput,
            max = AiUsageGuardrailSettings.MAX_REQUEST_BUDGET,
        )
        if (!dailyParsed.valid) {
            _state.update {
                it.copy(
                    guardrails = it.guardrails.copy(
                        inputError = AiGuardrailInputError.DAILY_REQUEST_BUDGET,
                        saveFailed = false,
                        saveSucceeded = false,
                    ),
                )
            }
            return
        }
        val settings = try {
            AiUsageGuardrailSettings(
                maxOutputTokens = maxOutput,
                sessionRequestBudget = sessionParsed.value,
                dailyRequestBudget = dailyParsed.value,
            )
        } catch (error: IllegalArgumentException) {
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    guardrails = it.guardrails.copy(
                        isSaving = true,
                        inputError = null,
                        saveFailed = false,
                        saveSucceeded = false,
                    ),
                )
            }
            when (val result = guardrails.updateSettings(settings)) {
                is AiUsageGuardrailUpdateResult.Updated -> {
                    _state.update {
                        it.copy(
                            guardrails = it.guardrails.copy(
                                isSaving = false,
                                saved = result.settings,
                                maxOutputTokensInput = result.settings.maxOutputTokens.toString(),
                                sessionBudgetInput =
                                    result.settings.sessionRequestBudget?.toString().orEmpty(),
                                dailyBudgetInput =
                                    result.settings.dailyRequestBudget?.toString().orEmpty(),
                                saveFailed = false,
                                saveSucceeded = true,
                            ),
                        )
                    }
                }

                is AiUsageGuardrailUpdateResult.Failed -> {
                    _state.update {
                        it.copy(
                            guardrails = it.guardrails.copy(
                                isSaving = false,
                                saveFailed = true,
                                saveSucceeded = false,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun resetGuardrails() {
        val current = _state.value.guardrails
        if (current.isSaving || current.isLoading || current.loadFailed) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    guardrails = it.guardrails.copy(
                        isSaving = true,
                        inputError = null,
                        saveFailed = false,
                        saveSucceeded = false,
                    ),
                )
            }
            when (val result = guardrails.resetSettings()) {
                is AiUsageGuardrailUpdateResult.Updated -> {
                    _state.update {
                        it.copy(
                            guardrails = it.guardrails.copy(
                                isSaving = false,
                                saved = result.settings,
                                maxOutputTokensInput = result.settings.maxOutputTokens.toString(),
                                sessionBudgetInput =
                                    result.settings.sessionRequestBudget?.toString().orEmpty(),
                                dailyBudgetInput =
                                    result.settings.dailyRequestBudget?.toString().orEmpty(),
                                saveFailed = false,
                                saveSucceeded = false,
                            ),
                        )
                    }
                }

                is AiUsageGuardrailUpdateResult.Failed -> {
                    _state.update {
                        it.copy(
                            guardrails = it.guardrails.copy(
                                isSaving = false,
                                saveFailed = true,
                                saveSucceeded = false,
                            ),
                        )
                    }
                }
            }
        }
    }

    private suspend fun onCredentials(credentials: List<ApiKeyCredential>) {
        val keys = credentials.map { credential ->
            AiKeySettingsInfo(
                credentialId = credential.credentialId.value,
                providerId = credential.providerId.value,
                label = credential.userLabel,
                selectedAsDefault = credential.selectedAsDefault,
                healthStatus = credential.healthStatus,
                lastTestedAtEpochMillis = credential.lastTestedAtEpochMillis,
            )
        }
        _state.update { state ->
            val providerId = state.selectedProviderId
            val providerKeys = keys.filter { it.providerId == providerId }
            val draft = state.routing.draft
            val credentialId = draft.credentialId
                ?.takeIf { id -> providerKeys.any { it.credentialId == id } }
                ?: providerKeys.firstOrNull { it.selectedAsDefault }?.credentialId
                ?: providerKeys.firstOrNull()?.credentialId
            state.copy(
                keys = keys,
                routing = state.routing.copy(
                    draft = draft.copy(credentialId = credentialId),
                ),
            )
        }
        val routingState = _state.value.routing
        if (!routingState.isLoading && !routingState.loadFailed) {
            refreshTaskRoutes()
        }
    }

    private suspend fun loadCatalogAndDraft() {
        val providerId = _state.value.selectedProviderId
        if (providerId == null) {
            _state.update { it.copy(catalog = AiCatalogUiState()) }
            return
        }
        val catalogState = catalog.state(AiProviderId(providerId))
        val snapshot = catalogState.snapshot
        val models = catalogState.query().map { model ->
            AiCatalogModelInfo(
                modelId = model.modelId.value,
                displayName = model.displayName,
                capabilities = model.capabilities?.sortedBy { it.name },
                isUserEntered = model.isUserEntered,
            )
        }
        val expired = snapshot?.let { catalog.isExpired(it) } ?: false
        _state.update { state ->
            val modelIds = models.mapTo(HashSet()) { it.modelId }
            val draft = state.routing.draft
            val modelId = draft.modelId?.takeIf { it in modelIds }
                ?: models.firstOrNull()?.modelId
            state.copy(
                catalog = state.catalog.copy(
                    providerId = providerId,
                    models = models,
                    fetchedAtEpochMillis = snapshot?.fetchedAtEpochMillis,
                    expiresAtEpochMillis = snapshot?.expiresAtEpochMillis,
                    expired = expired,
                ),
                routing = state.routing.copy(
                    draft = draft.copy(modelId = modelId),
                ),
            )
        }
    }

    private suspend fun loadRouting() {
        _state.update {
            it.copy(routing = it.routing.copy(isLoading = true, loadFailed = false))
        }
        when (val result = routing.configuration()) {
            is AiRoutingStateResult.Loaded -> {
                val global = result.configuration.globalDefault?.toUi()
                val routes = resolveRoutes()
                _state.update {
                    it.copy(
                        routing = it.routing.copy(
                            isLoading = false,
                            loadFailed = false,
                            globalDefault = global,
                            taskRoutes = routes,
                        ),
                    )
                }
            }

            is AiRoutingStateResult.Failed -> {
                _state.update {
                    it.copy(
                        routing = it.routing.copy(
                            isLoading = false,
                            loadFailed = true,
                            globalDefault = null,
                            taskRoutes = emptyMap(),
                        ),
                    )
                }
            }
        }
    }

    private suspend fun refreshTaskRoutes() {
        val current = _state.value.routing
        if (current.isLoading || current.loadFailed) return
        val routes = resolveRoutes()
        val configuration = (routing.configuration() as? AiRoutingStateResult.Loaded)
            ?.configuration
            ?.globalDefault
            ?.toUi()
        _state.update {
            it.copy(
                routing = it.routing.copy(
                    globalDefault = configuration,
                    taskRoutes = routes,
                ),
            )
        }
    }

    private suspend fun resolveRoutes(): Map<AiTaskKind, AiTaskRouteUiState> =
        AiTaskKind.entries.associateWith { kind ->
            when (val resolution = routing.resolve(kind)) {
                is AiRoutingResolution.Resolved -> AiTaskRouteUiState.Resolved(
                    selection = resolution.selection.toUi(),
                    source = resolution.source,
                    credentialLabel = resolution.credentialLabel,
                )

                is AiRoutingResolution.NotConfigured -> AiTaskRouteUiState.NotConfigured

                is AiRoutingResolution.Failed -> AiTaskRouteUiState.Failed(resolution.reason)
            }
        }

    private suspend fun loadGuardrails() {
        _state.update {
            it.copy(guardrails = it.guardrails.copy(isLoading = true, loadFailed = false))
        }
        when (val result = guardrails.settings()) {
            is AiUsageGuardrailStateResult.Loaded -> {
                val settings = result.settings
                _state.update {
                    it.copy(
                        guardrails = it.guardrails.copy(
                            isLoading = false,
                            loadFailed = false,
                            saved = settings,
                            maxOutputTokensInput = settings.maxOutputTokens.toString(),
                            sessionBudgetInput =
                                settings.sessionRequestBudget?.toString().orEmpty(),
                            dailyBudgetInput = settings.dailyRequestBudget?.toString().orEmpty(),
                            inputError = null,
                            saveFailed = false,
                            saveSucceeded = false,
                        ),
                    )
                }
            }

            is AiUsageGuardrailStateResult.Failed -> {
                _state.update {
                    it.copy(
                        guardrails = it.guardrails.copy(
                            isLoading = false,
                            loadFailed = true,
                        ),
                    )
                }
            }
        }
    }

    private fun buildSelection(
        providerId: String,
        modelId: String?,
        credentialId: String?,
    ): AiModelSelection? {
        if (modelId == null || credentialId == null) return null
        return try {
            AiModelSelection(
                providerId = AiProviderId(providerId),
                modelId = AiModelId(modelId),
                credentialId = ApiKeyCredentialId(credentialId),
            )
        } catch (error: IllegalArgumentException) {
            null
        }
    }

    private fun credentialIdOrNull(value: String): ApiKeyCredentialId? = try {
        ApiKeyCredentialId(value)
    } catch (error: IllegalArgumentException) {
        null
    }

    private fun mapSaveRejection(reason: ApiKeySaveRejectionReason): AiKeyFailureKind = when (reason) {
        ApiKeySaveRejectionReason.EMPTY_SECRET -> AiKeyFailureKind.EMPTY_SECRET
        ApiKeySaveRejectionReason.INVALID_SECRET -> AiKeyFailureKind.INVALID_SECRET
        ApiKeySaveRejectionReason.SECRET_TOO_LONG -> AiKeyFailureKind.SECRET_TOO_LONG
        ApiKeySaveRejectionReason.INVALID_LABEL -> AiKeyFailureKind.INVALID_LABEL
        ApiKeySaveRejectionReason.CREDENTIAL_LIMIT_REACHED -> AiKeyFailureKind.CREDENTIAL_LIMIT_REACHED
        ApiKeySaveRejectionReason.CRYPTO_UNAVAILABLE -> AiKeyFailureKind.CRYPTO_UNAVAILABLE
        ApiKeySaveRejectionReason.STORAGE_FAILURE -> AiKeyFailureKind.STORAGE_FAILURE
    }

    private fun mapVaultFailure(reason: ApiKeyVaultFailureReason): AiKeyFailureKind = when (reason) {
        ApiKeyVaultFailureReason.CRYPTO_UNAVAILABLE -> AiKeyFailureKind.CRYPTO_UNAVAILABLE
        ApiKeyVaultFailureReason.CORRUPTED_SECRET -> AiKeyFailureKind.CORRUPTED_SECRET
        ApiKeyVaultFailureReason.STORAGE_FAILURE -> AiKeyFailureKind.STORAGE_FAILURE
    }

    private fun AiModelSelection.toUi(): AiSelectionUi = AiSelectionUi(
        providerId = providerId.value,
        modelId = modelId.value,
        credentialId = credentialId.value,
    )

    private data class ParsedBudget(val valid: Boolean, val value: Int?)

    private fun parseBudget(text: String, max: Int): ParsedBudget {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ParsedBudget(valid = true, value = null)
        val value = trimmed.toIntOrNull() ?: return ParsedBudget(valid = false, value = null)
        if (value !in 1..max) return ParsedBudget(valid = false, value = null)
        return ParsedBudget(valid = true, value = value)
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val appContext = context.applicationContext
                // No concrete provider adapter is registered in this build. Provider, key and model
                // controls stay hidden behind an honest empty provider state until an adapter is
                // added; request limits work independently. AI is never required for core work.
                val registry = AiProviderRegistry(emptyList())
                val vault = FileApiKeyVault.create(appContext)
                AiProvidersSettingsViewModel(
                    registry = registry,
                    vault = vault,
                    catalog = AiModelCatalogService(
                        registry = registry,
                        store = FileAiModelCatalogStore.create(appContext),
                    ),
                    routing = AiRoutingService(
                        store = FileAiRoutingStore.create(appContext),
                        vault = vault,
                        registry = registry,
                    ),
                    guardrails = AiUsageGuardrailService(
                        store = FileAiUsageGuardrailStore.create(appContext),
                    ),
                )
            }
        }
    }
}
