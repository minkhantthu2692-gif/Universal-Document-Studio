package com.universaldocumentstudio.app.ui.settings.ai

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.ai.AiCapability
import com.universaldocumentstudio.app.domain.ai.AiProviderErrorKind
import com.universaldocumentstudio.app.domain.ai.AiRoutingFailureReason
import com.universaldocumentstudio.app.domain.ai.AiSelectionSource
import com.universaldocumentstudio.app.domain.ai.AiTaskKind
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailPolicy
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailSettings
import com.universaldocumentstudio.app.domain.ai.ApiKeyHealthStatus
import com.universaldocumentstudio.app.ui.components.StudioEmptyState
import com.universaldocumentstudio.app.ui.components.StudioErrorState
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import java.text.DateFormat
import java.util.Date

object AiProvidersSettingsTestTags {
    const val SCREEN = "ai-settings-screen"
    const val PROVIDERS_EMPTY = "ai-settings-providers-empty"
    const val PROVIDER_CHIP_PREFIX = "ai-settings-provider"
    const val KEYS_EMPTY = "ai-settings-keys-empty"
    const val ADD_KEY = "ai-settings-add-key"
    const val ADD_KEY_PANEL = "ai-settings-add-key-panel"
    const val KEY_LABEL_FIELD = "ai-settings-key-label"
    const val KEY_SECRET_FIELD = "ai-settings-key-secret"
    const val KEY_SAVE = "ai-settings-key-save"
    const val KEY_CANCEL = "ai-settings-key-cancel"
    const val KEY_NOTICE = "ai-settings-key-notice"
    const val KEY_ROW_PREFIX = "ai-settings-key"
    const val KEY_SET_DEFAULT_PREFIX = "ai-settings-key-default"
    const val KEY_CLEAR_DEFAULT_PREFIX = "ai-settings-key-clear-default"
    const val KEY_RENAME_PREFIX = "ai-settings-key-rename"
    const val KEY_DELETE_PREFIX = "ai-settings-key-delete"
    const val RENAME_DIALOG = "ai-settings-rename-dialog"
    const val RENAME_FIELD = "ai-settings-rename-field"
    const val RENAME_CONFIRM = "ai-settings-rename-confirm"
    const val DELETE_DIALOG = "ai-settings-delete-dialog"
    const val DELETE_CONFIRM = "ai-settings-delete-confirm"
    const val MODELS_REFRESH = "ai-settings-models-refresh"
    const val MODELS_EMPTY = "ai-settings-models-empty"
    const val MODEL_ROW_PREFIX = "ai-settings-model"
    const val MODEL_REMOVE_PREFIX = "ai-settings-model-remove"
    const val MODEL_ADD_FIELD = "ai-settings-model-add-field"
    const val MODEL_ADD_BUTTON = "ai-settings-model-add"
    const val CATALOG_NOTICE = "ai-settings-catalog-notice"
    const val ROUTING_LOADING = "ai-settings-routing-loading"
    const val ROUTING_ERROR = "ai-settings-routing-error"
    const val ROUTING_RETRY = "ai-settings-routing-retry"
    const val GLOBAL_DEFAULT = "ai-settings-global-default"
    const val ROUTE_CREDENTIAL_PREFIX = "ai-settings-route-credential"
    const val ROUTE_MODEL_PREFIX = "ai-settings-route-model"
    const val ROUTE_TARGET_PREFIX = "ai-settings-route-target"
    const val ROUTE_SAVE = "ai-settings-route-save"
    const val ROUTE_CLEAR = "ai-settings-route-clear"
    const val ROUTING_NOTICE = "ai-settings-routing-notice"
    const val TASK_ROUTE_PREFIX = "ai-settings-task-route"
    const val LIMITS_LOADING = "ai-settings-limits-loading"
    const val LIMITS_ERROR = "ai-settings-limits-error"
    const val LIMITS_RETRY = "ai-settings-limits-retry"
    const val LIMITS_MAX_OUTPUT = "ai-settings-limits-max-output"
    const val LIMITS_SESSION = "ai-settings-limits-session"
    const val LIMITS_DAILY = "ai-settings-limits-daily"
    const val LIMITS_SAVE = "ai-settings-limits-save"
    const val LIMITS_RESET = "ai-settings-limits-reset"
    const val LIMITS_INPUT_ERROR = "ai-settings-limits-input-error"
    const val LIMITS_SAVE_ERROR = "ai-settings-limits-save-error"
    const val LIMITS_SAVED = "ai-settings-limits-saved"

    fun providerChip(providerId: String): String = "$PROVIDER_CHIP_PREFIX-$providerId"

    fun keyRow(credentialId: String): String = "$KEY_ROW_PREFIX-$credentialId"

    fun keySetDefault(credentialId: String): String = "$KEY_SET_DEFAULT_PREFIX-$credentialId"

    fun keyClearDefault(credentialId: String): String = "$KEY_CLEAR_DEFAULT_PREFIX-$credentialId"

    fun keyRename(credentialId: String): String = "$KEY_RENAME_PREFIX-$credentialId"

    fun keyDelete(credentialId: String): String = "$KEY_DELETE_PREFIX-$credentialId"

    fun modelRow(modelId: String): String = "$MODEL_ROW_PREFIX-$modelId"

    fun modelRemove(modelId: String): String = "$MODEL_REMOVE_PREFIX-$modelId"

    fun routeCredential(credentialId: String): String = "$ROUTE_CREDENTIAL_PREFIX-$credentialId"

    fun routeModel(modelId: String): String = "$ROUTE_MODEL_PREFIX-$modelId"

    fun routeTarget(target: AiRouteTarget): String = when (target) {
        AiRouteTarget.GlobalDefault -> "$ROUTE_TARGET_PREFIX-GLOBAL"
        is AiRouteTarget.Task -> "$ROUTE_TARGET_PREFIX-TASK-${target.kind.name}"
    }

    fun taskRoute(kind: AiTaskKind): String = "$TASK_ROUTE_PREFIX-${kind.name}"
}

data class AiProvidersSettingsActions(
    val onSelectProvider: (String) -> Unit = {},
    val onSaveKey: (label: String, secret: String) -> Unit = { _, _ -> },
    val onRenameKey: (String, String) -> Unit = { _, _ -> },
    val onDeleteKey: (String) -> Unit = {},
    val onSelectDefaultKey: (String) -> Unit = {},
    val onClearDefaultKey: () -> Unit = {},
    val onRefreshModels: () -> Unit = {},
    val onAddModel: (String) -> Unit = {},
    val onRemoveModel: (String) -> Unit = {},
    val onSelectRouteCredential: (String) -> Unit = {},
    val onSelectRouteModel: (String) -> Unit = {},
    val onSelectRouteTarget: (AiRouteTarget) -> Unit = {},
    val onSaveRoute: () -> Unit = {},
    val onClearRoute: () -> Unit = {},
    val onMaxOutputTokensChange: (String) -> Unit = {},
    val onSessionBudgetChange: (String) -> Unit = {},
    val onDailyBudgetChange: (String) -> Unit = {},
    val onSaveGuardrails: () -> Unit = {},
    val onResetGuardrails: () -> Unit = {},
    val onRetryRouting: () -> Unit = {},
    val onRetryGuardrails: () -> Unit = {},
)

@Composable
fun AiProvidersSettingsRoute(
    modifier: Modifier = Modifier,
    viewModel: AiProvidersSettingsViewModel = viewModel(
        factory = AiProvidersSettingsViewModel.factory(LocalContext.current.applicationContext),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    AiProvidersSettingsScreen(
        state = state,
        actions = AiProvidersSettingsActions(
            onSelectProvider = viewModel::selectProvider,
            onSaveKey = viewModel::saveKey,
            onRenameKey = viewModel::renameKey,
            onDeleteKey = viewModel::deleteKey,
            onSelectDefaultKey = viewModel::selectDefaultKey,
            onClearDefaultKey = viewModel::clearDefaultKey,
            onRefreshModels = viewModel::refreshModels,
            onAddModel = viewModel::addUserEnteredModel,
            onRemoveModel = viewModel::removeUserEnteredModel,
            onSelectRouteCredential = viewModel::selectRouteCredential,
            onSelectRouteModel = viewModel::selectRouteModel,
            onSelectRouteTarget = viewModel::selectRouteTarget,
            onSaveRoute = viewModel::saveRoute,
            onClearRoute = viewModel::clearRoute,
            onMaxOutputTokensChange = viewModel::updateMaxOutputTokens,
            onSessionBudgetChange = viewModel::updateSessionBudget,
            onDailyBudgetChange = viewModel::updateDailyBudget,
            onSaveGuardrails = viewModel::saveGuardrails,
            onResetGuardrails = viewModel::resetGuardrails,
            onRetryRouting = viewModel::retryRouting,
            onRetryGuardrails = viewModel::retryGuardrails,
        ),
        modifier = modifier,
    )
}

/**
 * Content-only AI & Providers settings screen.
 *
 * Everything here is optional and backed by the Phase 5 vault, catalog, routing and guardrail
 * contracts. When no provider adapter is registered the provider controls are replaced by an
 * honest empty state while request limits remain available. No placeholder health checks, usage
 * counters or secret values are shown.
 */
@Composable
fun AiProvidersSettingsScreen(
    state: AiProvidersSettingsUiState,
    actions: AiProvidersSettingsActions,
    modifier: Modifier = Modifier,
) {
    var showAddKey by rememberSaveable { mutableStateOf(false) }
    var keyLabel by rememberSaveable { mutableStateOf("") }
    // Secret input stays in composition memory only; it is never saved or put into UI state.
    var keySecret by remember { mutableStateOf("") }
    var manualModelId by rememberSaveable { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<AiKeySettingsInfo?>(null) }
    var deleteTarget by remember { mutableStateOf<AiKeySettingsInfo?>(null) }

    LaunchedEffect(state.keyNotice) {
        if (state.keyNotice is AiKeyNotice.Saved) {
            keyLabel = ""
            keySecret = ""
            showAddKey = false
        }
    }
    LaunchedEffect(state.catalog.notice) {
        if (state.catalog.notice is AiCatalogNotice.ModelAdded) {
            manualModelId = ""
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large)
            .testTag(AiProvidersSettingsTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.large),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
            Text(
                text = stringResource(R.string.ai_settings_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.ai_settings_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        ProvidersSection(
            state = state,
            actions = actions,
        )

        val provider = state.selectedProvider
        if (provider != null) {
            KeysSection(
                state = state,
                actions = actions,
                showAddKey = showAddKey,
                keyLabel = keyLabel,
                keySecret = keySecret,
                onToggleAddKey = { showAddKey = !showAddKey },
                onLabelChange = { keyLabel = it },
                onSecretChange = { keySecret = it },
                onCancelAddKey = {
                    showAddKey = false
                    keyLabel = ""
                    keySecret = ""
                },
                onRename = { renameTarget = it },
                onDelete = { deleteTarget = it },
            )
            ModelsSection(
                state = state,
                provider = provider,
                actions = actions,
                manualModelId = manualModelId,
                onManualModelChange = { manualModelId = it },
            )
            RoutingSection(
                state = state,
                actions = actions,
            )
        }

        GuardrailsSection(state = state, actions = actions)
        ScopePolicySection(state = state)
    }

    renameTarget?.let { key ->
        RenameKeyDialog(
            key = key,
            onDismiss = { renameTarget = null },
            onConfirm = { newLabel ->
                actions.onRenameKey(key.credentialId, newLabel)
                renameTarget = null
            },
        )
    }
    deleteTarget?.let { key ->
        DeleteKeyDialog(
            key = key,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                actions.onDeleteKey(key.credentialId)
                deleteTarget = null
            },
        )
    }
}

@Composable
private fun ProvidersSection(
    state: AiProvidersSettingsUiState,
    actions: AiProvidersSettingsActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(title = stringResource(R.string.ai_providers_heading))
        if (state.providers.isEmpty()) {
            StudioEmptyState(
                message = stringResource(R.string.ai_providers_empty_title),
                supportingText = stringResource(R.string.ai_providers_empty_body),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(AiProvidersSettingsTestTags.PROVIDERS_EMPTY),
            )
            return@Column
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            state.providers.forEach { provider ->
                FilterChip(
                    selected = state.selectedProviderId == provider.providerId,
                    onClick = { actions.onSelectProvider(provider.providerId) },
                    label = { Text(provider.displayName) },
                    modifier = Modifier.testTag(
                        AiProvidersSettingsTestTags.providerChip(provider.providerId),
                    ),
                )
            }
        }
        state.selectedProvider?.let { provider ->
            Text(
                text = stringResource(
                    R.string.ai_provider_capabilities,
                    capabilitiesText(provider.capabilities),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(
                    if (provider.supportsModelDiscovery) {
                        R.string.ai_provider_discovery_supported
                    } else {
                        R.string.ai_provider_discovery_unsupported
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun KeysSection(
    state: AiProvidersSettingsUiState,
    actions: AiProvidersSettingsActions,
    showAddKey: Boolean,
    keyLabel: String,
    keySecret: String,
    onToggleAddKey: () -> Unit,
    onLabelChange: (String) -> Unit,
    onSecretChange: (String) -> Unit,
    onCancelAddKey: () -> Unit,
    onRename: (AiKeySettingsInfo) -> Unit,
    onDelete: (AiKeySettingsInfo) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(
            title = stringResource(R.string.ai_keys_heading),
            action = {
                TextButton(
                    onClick = onToggleAddKey,
                    modifier = Modifier.testTag(AiProvidersSettingsTestTags.ADD_KEY),
                ) {
                    Text(
                        stringResource(
                            if (showAddKey) R.string.ai_keys_cancel else R.string.ai_keys_add,
                        ),
                    )
                }
            },
        )
        if (showAddKey) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(AiProvidersSettingsTestTags.ADD_KEY_PANEL),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(StudioSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
                ) {
                    OutlinedTextField(
                        value = keyLabel,
                        onValueChange = onLabelChange,
                        label = { Text(stringResource(R.string.ai_keys_label_field)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(AiProvidersSettingsTestTags.KEY_LABEL_FIELD),
                    )
                    OutlinedTextField(
                        value = keySecret,
                        onValueChange = onSecretChange,
                        label = { Text(stringResource(R.string.ai_keys_secret_field)) },
                        supportingText = {
                            Text(stringResource(R.string.ai_keys_secret_supporting))
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(AiProvidersSettingsTestTags.KEY_SECRET_FIELD),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
                    ) {
                        OutlinedButton(
                            onClick = onCancelAddKey,
                            modifier = Modifier
                                .weight(1f)
                                .testTag(AiProvidersSettingsTestTags.KEY_CANCEL),
                        ) {
                            Text(stringResource(R.string.ai_keys_cancel))
                        }
                        Button(
                            onClick = { actions.onSaveKey(keyLabel, keySecret) },
                            enabled = keyLabel.isNotBlank() && keySecret.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag(AiProvidersSettingsTestTags.KEY_SAVE),
                        ) {
                            Text(stringResource(R.string.ai_keys_save))
                        }
                    }
                }
            }
        }
        val keys = state.selectedProviderKeys
        if (keys.isEmpty()) {
            StudioEmptyState(
                message = stringResource(R.string.ai_keys_empty),
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.KEYS_EMPTY),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                keys.forEach { key ->
                    KeyCard(
                        key = key,
                        actions = actions,
                        onRename = { onRename(key) },
                        onDelete = { onDelete(key) },
                    )
                }
            }
        }
        state.keyNotice?.let { notice ->
            NoticeText(
                text = keyNoticeText(notice),
                isError = notice is AiKeyNotice.Failed,
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.KEY_NOTICE),
            )
        }
        Text(
            text = stringResource(R.string.ai_keys_health_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun KeyCard(
    key: AiKeySettingsInfo,
    actions: AiProvidersSettingsActions,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val healthLabel = healthStatusText(key.healthStatus)
    val healthText = key.lastTestedAtEpochMillis?.let { testedAt ->
        stringResource(
            R.string.ai_key_health_tested,
            healthLabel,
            formatTimestamp(testedAt),
        )
    } ?: stringResource(R.string.ai_key_health, healthLabel)
    StudioListCard(
        title = if (key.selectedAsDefault) {
            stringResource(
                R.string.ai_keys_title_with_default,
                key.label,
                stringResource(R.string.ai_keys_default_badge),
            )
        } else {
            key.label
        },
        supportingText = healthText,
        modifier = Modifier.testTag(AiProvidersSettingsTestTags.keyRow(key.credentialId)),
        content = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
            ) {
                if (key.selectedAsDefault) {
                    TextButton(
                        onClick = actions.onClearDefaultKey,
                        modifier = Modifier.testTag(
                            AiProvidersSettingsTestTags.keyClearDefault(key.credentialId),
                        ),
                    ) {
                        Text(stringResource(R.string.ai_keys_clear_default))
                    }
                } else {
                    TextButton(
                        onClick = { actions.onSelectDefaultKey(key.credentialId) },
                        modifier = Modifier.testTag(
                            AiProvidersSettingsTestTags.keySetDefault(key.credentialId),
                        ),
                    ) {
                        Text(stringResource(R.string.ai_keys_set_default))
                    }
                }
                TextButton(
                    onClick = onRename,
                    modifier = Modifier.testTag(
                        AiProvidersSettingsTestTags.keyRename(key.credentialId),
                    ),
                ) {
                    Text(stringResource(R.string.ai_keys_rename))
                }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag(
                        AiProvidersSettingsTestTags.keyDelete(key.credentialId),
                    ),
                ) {
                    Text(stringResource(R.string.ai_keys_delete))
                }
            }
        },
    )
}

@Composable
private fun ModelsSection(
    state: AiProvidersSettingsUiState,
    provider: AiProviderSettingsInfo,
    actions: AiProvidersSettingsActions,
    manualModelId: String,
    onManualModelChange: (String) -> Unit,
) {
    val catalog = state.catalog
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(title = stringResource(R.string.ai_models_heading))
        if (provider.supportsModelDiscovery) {
            Button(
                onClick = actions.onRefreshModels,
                enabled = !catalog.isRefreshing && state.hasDefaultKeyForSelectedProvider,
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.MODELS_REFRESH),
            ) {
                if (catalog.isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current,
                    )
                    Spacer(modifier = Modifier.width(StudioSpacing.small))
                    Text(stringResource(R.string.ai_models_refreshing))
                } else {
                    Text(stringResource(R.string.ai_models_refresh))
                }
            }
            if (!state.hasDefaultKeyForSelectedProvider) {
                Text(
                    text = stringResource(R.string.ai_models_default_key_required),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        catalog.fetchedAtEpochMillis?.let { fetchedAt ->
            Text(
                text = stringResource(R.string.ai_models_fetched, formatTimestamp(fetchedAt)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        catalog.expiresAtEpochMillis?.let { expiresAt ->
            Text(
                text = stringResource(R.string.ai_models_expires, formatTimestamp(expiresAt)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (catalog.expired) {
            Text(
                text = stringResource(R.string.ai_models_expired),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        catalog.notice?.let { notice ->
            NoticeText(
                text = catalogNoticeText(notice),
                isError = catalogNoticeIsError(notice),
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.CATALOG_NOTICE),
            )
        }
        if (catalog.models.isEmpty()) {
            StudioEmptyState(
                message = stringResource(R.string.ai_models_none),
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.MODELS_EMPTY),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                catalog.models.forEach { model ->
                    ModelCard(
                        model = model,
                        onRemove = { actions.onRemoveModel(model.modelId) },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            OutlinedTextField(
                value = manualModelId,
                onValueChange = onManualModelChange,
                label = { Text(stringResource(R.string.ai_models_add_field)) },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag(AiProvidersSettingsTestTags.MODEL_ADD_FIELD),
            )
            Button(
                onClick = { actions.onAddModel(manualModelId) },
                enabled = manualModelId.isNotEmpty(),
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.MODEL_ADD_BUTTON),
            ) {
                Text(stringResource(R.string.ai_models_add_button))
            }
        }
        Text(
            text = stringResource(R.string.ai_models_manual_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.ai_models_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ModelCard(
    model: AiCatalogModelInfo,
    onRemove: () -> Unit,
) {
    val capabilityText = capabilitiesText(model.capabilities)
    val parts = mutableListOf<String>()
    if (model.displayName != null && model.displayName != model.modelId) {
        parts += model.modelId
    }
    parts += capabilityText
    if (model.isUserEntered) {
        parts += stringResource(R.string.ai_models_manual_badge)
    }
    StudioListCard(
        title = model.displayName ?: model.modelId,
        supportingText = parts.joinToString(stringResource(R.string.list_separator)),
        modifier = Modifier.testTag(AiProvidersSettingsTestTags.modelRow(model.modelId)),
        content = if (model.isUserEntered) {
            {
                TextButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag(
                        AiProvidersSettingsTestTags.modelRemove(model.modelId),
                    ),
                ) {
                    Text(stringResource(R.string.ai_models_remove))
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun RoutingSection(
    state: AiProvidersSettingsUiState,
    actions: AiProvidersSettingsActions,
) {
    val routing = state.routing
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(title = stringResource(R.string.ai_routing_heading))
        Text(
            text = stringResource(R.string.ai_routing_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            routing.isLoading -> StudioLoadingState(
                label = stringResource(R.string.ai_routing_loading),
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.ROUTING_LOADING),
            )

            routing.loadFailed -> StudioErrorState(
                message = stringResource(R.string.ai_routing_load_error),
                retryLabel = stringResource(R.string.appearance_retry),
                onRetry = actions.onRetryRouting,
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.ROUTING_ERROR),
                retryModifier = Modifier.testTag(AiProvidersSettingsTestTags.ROUTING_RETRY),
            )

            else -> {
                Text(
                    text = stringResource(R.string.ai_routing_global_default_label),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = routing.globalDefault?.let { selection ->
                        routeSelectionText(
                            selection = selection,
                            providerLabel = providerLabel(state.providers, selection.providerId),
                            credentialLabel = keyLabel(state.keys, selection.credentialId),
                        )
                    } ?: stringResource(R.string.ai_routing_global_default_none),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(AiProvidersSettingsTestTags.GLOBAL_DEFAULT),
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.padding(StudioSpacing.medium),
                        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
                    ) {
                        Text(
                            text = stringResource(R.string.ai_routing_selection_heading),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(R.string.ai_routing_credential_label),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        val providerKeys = state.selectedProviderKeys
                        if (providerKeys.isEmpty()) {
                            Text(
                                text = stringResource(R.string.ai_routing_credential_none),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                            ) {
                                providerKeys.forEach { key ->
                                    FilterChip(
                                        selected = routing.draft.credentialId == key.credentialId,
                                        onClick = {
                                            actions.onSelectRouteCredential(key.credentialId)
                                        },
                                        label = { Text(key.label) },
                                        modifier = Modifier.testTag(
                                            AiProvidersSettingsTestTags.routeCredential(
                                                key.credentialId,
                                            ),
                                        ),
                                    )
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.ai_routing_model_label),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        if (state.catalog.models.isEmpty()) {
                            Text(
                                text = stringResource(R.string.ai_routing_model_none),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                            ) {
                                items(state.catalog.models, key = { it.modelId }) { model ->
                                    FilterChip(
                                        selected = routing.draft.modelId == model.modelId,
                                        onClick = {
                                            actions.onSelectRouteModel(model.modelId)
                                        },
                                        label = { Text(model.displayName ?: model.modelId) },
                                        modifier = Modifier.testTag(
                                            AiProvidersSettingsTestTags.routeModel(model.modelId),
                                        ),
                                    )
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.ai_routing_target_label),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                        ) {
                            FilterChip(
                                selected = routing.draft.target == AiRouteTarget.GlobalDefault,
                                onClick = {
                                    actions.onSelectRouteTarget(AiRouteTarget.GlobalDefault)
                                },
                                label = { Text(stringResource(R.string.ai_routing_target_global)) },
                                modifier = Modifier.testTag(
                                    AiProvidersSettingsTestTags.routeTarget(
                                        AiRouteTarget.GlobalDefault,
                                    ),
                                ),
                            )
                            AiTaskKind.entries.forEach { kind ->
                                val target = AiRouteTarget.Task(kind)
                                FilterChip(
                                    selected = routing.draft.target == target,
                                    onClick = { actions.onSelectRouteTarget(target) },
                                    label = { Text(taskLabel(kind)) },
                                    modifier = Modifier.testTag(
                                        AiProvidersSettingsTestTags.routeTarget(target),
                                    ),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
                        ) {
                            Button(
                                onClick = actions.onSaveRoute,
                                enabled = routing.draft.isComplete && !routing.isSaving,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(AiProvidersSettingsTestTags.ROUTE_SAVE),
                            ) {
                                Text(stringResource(R.string.ai_routing_save))
                            }
                            OutlinedButton(
                                onClick = actions.onClearRoute,
                                enabled = !routing.isSaving,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(AiProvidersSettingsTestTags.ROUTE_CLEAR),
                            ) {
                                Text(stringResource(R.string.ai_routing_clear))
                            }
                        }
                    }
                }
                routing.notice?.let { notice ->
                    NoticeText(
                        text = routingNoticeText(notice),
                        isError = notice is AiRoutingNotice.Failed,
                        modifier = Modifier.testTag(AiProvidersSettingsTestTags.ROUTING_NOTICE),
                    )
                }
                Text(
                    text = stringResource(R.string.ai_routing_effective_heading),
                    style = MaterialTheme.typography.titleSmall,
                )
                AiTaskKind.entries.forEach { kind ->
                    val route = routing.taskRoutes[kind] ?: AiTaskRouteUiState.NotConfigured
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(AiProvidersSettingsTestTags.taskRoute(kind)),
                        verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
                    ) {
                        Text(
                            text = taskLabel(kind),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(
                            text = taskRouteText(route, state.providers),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (route is AiTaskRouteUiState.Failed) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuardrailsSection(
    state: AiProvidersSettingsUiState,
    actions: AiProvidersSettingsActions,
) {
    val guardrails = state.guardrails
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(title = stringResource(R.string.ai_limits_heading))
        when {
            guardrails.isLoading -> StudioLoadingState(
                label = stringResource(R.string.ai_limits_loading),
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.LIMITS_LOADING),
            )

            guardrails.loadFailed -> StudioErrorState(
                message = stringResource(R.string.ai_limits_load_error),
                retryLabel = stringResource(R.string.appearance_retry),
                onRetry = actions.onRetryGuardrails,
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.LIMITS_ERROR),
                retryModifier = Modifier.testTag(AiProvidersSettingsTestTags.LIMITS_RETRY),
            )

            else -> {
                Text(
                    text = stringResource(R.string.ai_limits_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = guardrails.maxOutputTokensInput,
                    onValueChange = actions.onMaxOutputTokensChange,
                    label = { Text(stringResource(R.string.ai_limits_max_output)) },
                    supportingText = {
                        Text(
                            stringResource(
                                R.string.ai_limits_max_output_supporting,
                                AiUsageGuardrailSettings.MAX_OUTPUT_TOKENS,
                                AiUsageGuardrailSettings.DEFAULT_MAX_OUTPUT_TOKENS,
                            ),
                        )
                    },
                    singleLine = true,
                    isError = guardrails.inputError ==
                        AiGuardrailInputError.MAX_OUTPUT_TOKENS,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(AiProvidersSettingsTestTags.LIMITS_MAX_OUTPUT),
                )
                OutlinedTextField(
                    value = guardrails.sessionBudgetInput,
                    onValueChange = actions.onSessionBudgetChange,
                    label = { Text(stringResource(R.string.ai_limits_session_budget)) },
                    supportingText = {
                        Text(
                            stringResource(
                                R.string.ai_limits_budget_supporting,
                                AiUsageGuardrailSettings.MAX_REQUEST_BUDGET,
                            ),
                        )
                    },
                    singleLine = true,
                    isError = guardrails.inputError ==
                        AiGuardrailInputError.SESSION_REQUEST_BUDGET,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(AiProvidersSettingsTestTags.LIMITS_SESSION),
                )
                OutlinedTextField(
                    value = guardrails.dailyBudgetInput,
                    onValueChange = actions.onDailyBudgetChange,
                    label = { Text(stringResource(R.string.ai_limits_daily_budget)) },
                    singleLine = true,
                    isError = guardrails.inputError ==
                        AiGuardrailInputError.DAILY_REQUEST_BUDGET,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(AiProvidersSettingsTestTags.LIMITS_DAILY),
                )
                guardrails.inputError?.let { error ->
                    val message = when (error) {
                        AiGuardrailInputError.MAX_OUTPUT_TOKENS -> stringResource(
                            R.string.ai_limits_error_max_output,
                            AiUsageGuardrailSettings.MAX_OUTPUT_TOKENS,
                        )

                        AiGuardrailInputError.SESSION_REQUEST_BUDGET,
                        AiGuardrailInputError.DAILY_REQUEST_BUDGET,
                        -> stringResource(
                            R.string.ai_limits_error_budget,
                            AiUsageGuardrailSettings.MAX_REQUEST_BUDGET,
                        )
                    }
                    NoticeText(
                        text = message,
                        isError = true,
                        modifier = Modifier.testTag(
                            AiProvidersSettingsTestTags.LIMITS_INPUT_ERROR,
                        ),
                    )
                }
                if (guardrails.saveFailed) {
                    NoticeText(
                        text = stringResource(R.string.ai_limits_save_failed),
                        isError = true,
                        modifier = Modifier.testTag(
                            AiProvidersSettingsTestTags.LIMITS_SAVE_ERROR,
                        ),
                    )
                }
                if (guardrails.saveSucceeded) {
                    NoticeText(
                        text = stringResource(R.string.ai_limits_saved),
                        isError = false,
                        modifier = Modifier.testTag(AiProvidersSettingsTestTags.LIMITS_SAVED),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
                ) {
                    OutlinedButton(
                        onClick = actions.onResetGuardrails,
                        enabled = !guardrails.isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(AiProvidersSettingsTestTags.LIMITS_RESET),
                    ) {
                        Text(stringResource(R.string.ai_limits_reset))
                    }
                    Button(
                        onClick = actions.onSaveGuardrails,
                        enabled = !guardrails.isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(AiProvidersSettingsTestTags.LIMITS_SAVE),
                    ) {
                        if (guardrails.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = LocalContentColor.current,
                            )
                            Spacer(modifier = Modifier.width(StudioSpacing.small))
                            Text(stringResource(R.string.ai_limits_saving))
                        } else {
                            Text(stringResource(R.string.ai_limits_save))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopePolicySection(state: AiProvidersSettingsUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
        StudioSectionHeader(title = stringResource(R.string.ai_policy_heading))
        Text(
            text = stringResource(
                R.string.ai_policy_body,
                AiUsageGuardrailPolicy.LARGE_CONTEXT_ESTIMATED_TOKENS,
                AiUsageGuardrailPolicy.LARGE_CONTEXT_CHARACTERS,
                AiUsageGuardrailPolicy.LARGE_OUTPUT_TOKENS,
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (!state.guardrails.isLoading && !state.guardrails.loadFailed) {
            val settings = state.guardrails.saved
            Text(
                text = stringResource(
                    R.string.ai_limits_max_output_supporting,
                    AiUsageGuardrailSettings.MAX_OUTPUT_TOKENS,
                    settings.maxOutputTokens,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(R.string.ai_policy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RenameKeyDialog(
    key: AiKeySettingsInfo,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var label by remember(key.credentialId) { mutableStateOf(key.label) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(AiProvidersSettingsTestTags.RENAME_DIALOG),
        title = { Text(stringResource(R.string.ai_keys_rename_title)) },
        text = {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text(stringResource(R.string.ai_keys_label_field)) },
                singleLine = true,
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.RENAME_FIELD),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(label) },
                enabled = label.isNotBlank(),
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.RENAME_CONFIRM),
            ) {
                Text(stringResource(R.string.ai_keys_rename_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ai_keys_cancel))
            }
        },
    )
}

@Composable
private fun DeleteKeyDialog(
    key: AiKeySettingsInfo,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(AiProvidersSettingsTestTags.DELETE_DIALOG),
        title = { Text(stringResource(R.string.ai_keys_delete_title)) },
        text = { Text(stringResource(R.string.ai_keys_delete_body, key.label)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag(AiProvidersSettingsTestTags.DELETE_CONFIRM),
            ) {
                Text(stringResource(R.string.ai_keys_delete_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ai_keys_cancel))
            }
        },
    )
}

@Composable
private fun NoticeText(
    text: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isError) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.primary
        },
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun capabilitiesText(capabilities: List<AiCapability>?): String {
    if (capabilities == null) {
        return stringResource(R.string.ai_models_capabilities_unknown)
    }
    val labels = mutableListOf<String>()
    for (capability in capabilities) {
        labels += stringResource(capability.labelRes())
    }
    return stringResource(
        R.string.ai_provider_capabilities,
        labels.joinToString(stringResource(R.string.list_separator_comma)),
    )
}

@Composable
private fun healthStatusText(status: ApiKeyHealthStatus): String = stringResource(
    when (status) {
        ApiKeyHealthStatus.UNKNOWN -> R.string.ai_health_unknown
        ApiKeyHealthStatus.VALID -> R.string.ai_health_valid
        ApiKeyHealthStatus.INVALID -> R.string.ai_health_invalid
        ApiKeyHealthStatus.RATE_LIMITED -> R.string.ai_health_rate_limited
        ApiKeyHealthStatus.UNAVAILABLE -> R.string.ai_health_unavailable
    },
)

@Composable
private fun keyNoticeText(notice: AiKeyNotice): String = when (notice) {
    is AiKeyNotice.Saved -> stringResource(R.string.ai_key_notice_saved, notice.label)
    is AiKeyNotice.Renamed -> stringResource(R.string.ai_key_notice_renamed, notice.label)
    is AiKeyNotice.Deleted -> stringResource(R.string.ai_key_notice_deleted, notice.label)
    is AiKeyNotice.DefaultChanged ->
        stringResource(R.string.ai_key_notice_default_changed)

    is AiKeyNotice.Failed -> stringResource(notice.reason.labelRes())
}

@Composable
private fun catalogNoticeText(notice: AiCatalogNotice): String = when (notice) {
    is AiCatalogNotice.Refreshed -> if (notice.cached) {
        pluralStringResource(
            R.plurals.ai_catalog_notice_refreshed,
            notice.modelCount,
            notice.modelCount,
        )
    } else {
        pluralStringResource(
            R.plurals.ai_catalog_notice_refreshed_uncached,
            notice.modelCount,
            notice.modelCount,
        )
    }

    AiCatalogNotice.DiscoveryUnsupported ->
        stringResource(R.string.ai_catalog_notice_unsupported)

    is AiCatalogNotice.RefreshFailed -> stringResource(
        R.string.ai_catalog_refresh_failed,
        stringResource(notice.kind.reasonRes()),
    )

    AiCatalogNotice.DefaultKeyRequired ->
        stringResource(R.string.ai_catalog_notice_default_key_required)

    AiCatalogNotice.KeyUnavailable ->
        stringResource(R.string.ai_catalog_notice_key_unavailable)

    AiCatalogNotice.InvalidModelId ->
        stringResource(R.string.ai_catalog_notice_invalid_model)

    is AiCatalogNotice.ModelAdded ->
        stringResource(R.string.ai_catalog_notice_model_added, notice.modelId)

    is AiCatalogNotice.ModelRemoved ->
        stringResource(R.string.ai_catalog_notice_model_removed, notice.modelId)

    AiCatalogNotice.CatalogLimitReached ->
        stringResource(R.string.ai_catalog_notice_limit)

    AiCatalogNotice.CatalogStorageFailed ->
        stringResource(R.string.ai_catalog_notice_storage)
}

private fun catalogNoticeIsError(notice: AiCatalogNotice): Boolean = when (notice) {
    is AiCatalogNotice.Refreshed,
    is AiCatalogNotice.ModelAdded,
    is AiCatalogNotice.ModelRemoved,
    -> false

    AiCatalogNotice.DiscoveryUnsupported,
    is AiCatalogNotice.RefreshFailed,
    AiCatalogNotice.DefaultKeyRequired,
    AiCatalogNotice.KeyUnavailable,
    AiCatalogNotice.InvalidModelId,
    AiCatalogNotice.CatalogLimitReached,
    AiCatalogNotice.CatalogStorageFailed,
    -> true
}

@Composable
private fun routingNoticeText(notice: AiRoutingNotice): String = when (notice) {
    AiRoutingNotice.GlobalSaved -> stringResource(R.string.ai_routing_notice_global_saved)
    AiRoutingNotice.GlobalCleared -> stringResource(R.string.ai_routing_notice_global_cleared)
    is AiRoutingNotice.TaskSaved -> stringResource(
        R.string.ai_routing_notice_task_saved,
        taskLabel(notice.kind),
    )

    is AiRoutingNotice.TaskCleared -> stringResource(
        R.string.ai_routing_notice_task_cleared,
        taskLabel(notice.kind),
    )

    is AiRoutingNotice.Failed -> stringResource(notice.reason.labelRes())
}

@Composable
private fun taskRouteText(
    route: AiTaskRouteUiState,
    providers: List<AiProviderSettingsInfo>,
): String = when (route) {
    AiTaskRouteUiState.NotConfigured -> stringResource(R.string.ai_routing_not_configured)
    is AiTaskRouteUiState.Resolved -> {
        val sourceLabel = stringResource(
            when (route.source) {
                AiSelectionSource.TASK_OVERRIDE -> R.string.ai_routing_source_override
                AiSelectionSource.GLOBAL_DEFAULT -> R.string.ai_routing_source_global
            },
        )
        val routeText = routeSelectionText(
            selection = route.selection,
            providerLabel = providerLabel(providers, route.selection.providerId),
            credentialLabel = route.credentialLabel,
        )
        stringResource(R.string.ai_routing_source_value, sourceLabel, routeText)
    }

    is AiTaskRouteUiState.Failed -> stringResource(route.reason.labelRes())
}

@Composable
private fun routeSelectionText(
    selection: AiSelectionUi,
    providerLabel: String,
    credentialLabel: String,
): String = stringResource(
    R.string.ai_routing_route_value,
    providerLabel,
    selection.modelId,
    credentialLabel,
)

@Composable
private fun providerLabel(
    providers: List<AiProviderSettingsInfo>,
    providerId: String,
): String = providers.firstOrNull { it.providerId == providerId }?.displayName
    ?: stringResource(R.string.ai_routing_unknown_provider)

@Composable
private fun keyLabel(
    keys: List<AiKeySettingsInfo>,
    credentialId: String,
): String = keys.firstOrNull { it.credentialId == credentialId }?.label
    ?: stringResource(R.string.ai_routing_unknown_credential)

@Composable
private fun taskLabel(kind: AiTaskKind): String = stringResource(kind.labelRes())

private fun formatTimestamp(epochMillis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        .format(Date(epochMillis))

@StringRes
private fun AiCapability.labelRes(): Int = when (this) {
    AiCapability.TEXT -> R.string.ai_capability_text
    AiCapability.VISION -> R.string.ai_capability_vision
    AiCapability.STRUCTURED_OUTPUT -> R.string.ai_capability_structured_output
    AiCapability.STREAMING -> R.string.ai_capability_streaming
}

@StringRes
private fun AiKeyFailureKind.labelRes(): Int = when (this) {
    AiKeyFailureKind.EMPTY_SECRET -> R.string.ai_key_error_empty_secret
    AiKeyFailureKind.INVALID_SECRET -> R.string.ai_key_error_invalid_secret
    AiKeyFailureKind.SECRET_TOO_LONG -> R.string.ai_key_error_secret_too_long
    AiKeyFailureKind.INVALID_LABEL -> R.string.ai_key_error_invalid_label
    AiKeyFailureKind.CREDENTIAL_LIMIT_REACHED -> R.string.ai_key_error_limit
    AiKeyFailureKind.CRYPTO_UNAVAILABLE -> R.string.ai_key_error_crypto
    AiKeyFailureKind.CORRUPTED_SECRET -> R.string.ai_key_error_corrupted
    AiKeyFailureKind.NOT_FOUND -> R.string.ai_key_error_not_found
    AiKeyFailureKind.STORAGE_FAILURE -> R.string.ai_key_error_storage
}

@StringRes
private fun AiProviderErrorKind.reasonRes(): Int = when (this) {
    AiProviderErrorKind.AUTHENTICATION -> R.string.ai_provider_reason_authentication
    AiProviderErrorKind.RATE_LIMITED,
    AiProviderErrorKind.QUOTA_EXCEEDED,
    -> R.string.ai_provider_reason_rate_limited

    AiProviderErrorKind.MODEL_UNAVAILABLE -> R.string.ai_provider_reason_model_unavailable
    AiProviderErrorKind.NETWORK,
    AiProviderErrorKind.TIMEOUT,
    -> R.string.ai_provider_reason_network

    AiProviderErrorKind.OUTAGE -> R.string.ai_provider_reason_outage
    AiProviderErrorKind.INVALID_RESPONSE -> R.string.ai_provider_reason_invalid_response
    AiProviderErrorKind.INVALID_REQUEST,
    AiProviderErrorKind.CAPABILITY_UNSUPPORTED,
    AiProviderErrorKind.CONTEXT_LIMIT_EXCEEDED,
    AiProviderErrorKind.CONTENT_FILTERED,
    -> R.string.ai_provider_reason_rejected

    AiProviderErrorKind.UNKNOWN -> R.string.ai_provider_reason_unknown
}

@StringRes
private fun AiRoutingFailureReason.labelRes(): Int = when (this) {
    AiRoutingFailureReason.PROVIDER_NOT_REGISTERED ->
        R.string.ai_routing_failed_provider_not_registered

    AiRoutingFailureReason.CREDENTIAL_NOT_FOUND ->
        R.string.ai_routing_failed_credential_not_found

    AiRoutingFailureReason.CREDENTIAL_PROVIDER_MISMATCH ->
        R.string.ai_routing_failed_credential_mismatch

    AiRoutingFailureReason.CAPABILITY_UNSUPPORTED ->
        R.string.ai_routing_failed_capability

    AiRoutingFailureReason.STORAGE_FAILURE ->
        R.string.ai_routing_failed_storage
}

@StringRes
private fun AiTaskKind.labelRes(): Int = when (this) {
    AiTaskKind.REWRITE -> R.string.ai_task_rewrite
    AiTaskKind.GRAMMAR -> R.string.ai_task_grammar
    AiTaskKind.TRANSLATION -> R.string.ai_task_translation
    AiTaskKind.DOCUMENT_QA -> R.string.ai_task_document_qa
    AiTaskKind.VISION -> R.string.ai_task_vision
    AiTaskKind.FIGURE_ASSISTANCE -> R.string.ai_task_figure_assistance
    AiTaskKind.TABLE_ASSISTANCE -> R.string.ai_task_table_assistance
    AiTaskKind.CHART_ASSISTANCE -> R.string.ai_task_chart_assistance
}
