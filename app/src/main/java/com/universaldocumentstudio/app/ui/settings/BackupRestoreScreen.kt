package com.universaldocumentstudio.app.ui.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.data.storage.AndroidExportDestinationRepository
import com.universaldocumentstudio.app.domain.backup.BackupFailureReason
import com.universaldocumentstudio.app.domain.backup.BackupLimits
import com.universaldocumentstudio.app.domain.backup.BackupPreview
import com.universaldocumentstudio.app.domain.backup.BackupScope
import com.universaldocumentstudio.app.domain.backup.RestoreApplySummary
import com.universaldocumentstudio.app.domain.backup.RestoreConflictKind
import com.universaldocumentstudio.app.domain.backup.RestoreConflictPolicy
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import com.universaldocumentstudio.app.domain.storage.ExportFileWriteFailureReason
import com.universaldocumentstudio.app.domain.storage.ExportFileWriteResult
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val BACKUP_MIME_TYPE: String = "application/octet-stream"

object BackupRestoreTestTags {
    const val SCREEN = "backup-restore-screen"
    const val SCOPE_PREFIX = "backup-scope"
    const val RESTORE_SCOPE_PREFIX = "backup-restore-scope"
    const val ENCRYPT_SWITCH = "backup-encrypt-switch"
    const val PASSPHRASE = "backup-passphrase"
    const val PASSPHRASE_ERROR = "backup-passphrase-error"
    const val PASSPHRASE_VISIBILITY = "backup-passphrase-visibility"
    const val CREATE = "backup-create"
    const val CHOOSE_RESTORE = "backup-choose-restore"
    const val PREVIEW = "backup-preview"
    const val RESTORE = "backup-restore"
    const val CONFLICT_PREFIX = "backup-conflict"
    const val RETRY_PREVIEW = "backup-retry-preview"
    const val CLEAR_PREVIEW = "backup-clear-preview"
    const val ERROR = "backup-error"
    const val CREATE_SUCCESS = "backup-create-success"
    const val RESTORE_SUCCESS = "backup-restore-success"
    const val NOTICE_DISMISS = "backup-notice-dismiss"

    fun scopeOption(scope: BackupScope): String = "$SCOPE_PREFIX-${scope.name}"

    fun restoreScopeOption(scope: BackupScope): String = "$RESTORE_SCOPE_PREFIX-${scope.name}"

    fun conflictOption(policy: RestoreConflictPolicy): String = "$CONFLICT_PREFIX-${policy.name}"
}

data class BackupRestoreActions(
    val onScopeSelect: (BackupScope) -> Unit = {},
    val onEncryptChange: (Boolean) -> Unit = {},
    val onPassphraseChange: (String) -> Unit = {},
    val onTogglePassphraseVisibility: () -> Unit = {},
    val onCreateBackup: () -> Unit = {},
    val onChooseBackup: () -> Unit = {},
    val onRetryPreview: () -> Unit = {},
    val onRestoreScopeSelect: (BackupScope) -> Unit = {},
    val onConflictPolicySelect: (RestoreConflictPolicy) -> Unit = {},
    val onRestore: () -> Unit = {},
    val onClearPreview: () -> Unit = {},
    val onDismissNotice: () -> Unit = {},
)

@Composable
fun BackupRestoreRoute(
    modifier: Modifier = Modifier,
    viewModel: BackupRestoreViewModel = viewModel(
        factory = BackupRestoreViewModel.factory(LocalContext.current.applicationContext),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resolver = context.contentResolver
    val coroutineScope = rememberCoroutineScope()
    val exportDestinationRepository = remember(context.applicationContext) {
        AndroidExportDestinationRepository.create(context.applicationContext)
    }

    LaunchedEffect(Unit) {
        viewModel.refreshExportDestination()
    }

    val pendingWrite = remember { mutableStateOf<ByteArray?>(null) }
    val createLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE),
    ) { uri: Uri? ->
        val bytes = pendingWrite.value
        pendingWrite.value = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val written = withContext(Dispatchers.IO) {
                try {
                    resolver.openOutputStream(uri)?.use { output ->
                        output.write(bytes)
                        true
                    } ?: false
                } catch (error: Exception) {
                    false
                }
            }
            if (!written) viewModel.onArchiveWriteFailed()
        }
    }
    val openLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            when (val result = readArchive(resolver, uri)) {
                is ArchiveReadResult.Success -> viewModel.previewArchive(result.bytes)
                ArchiveReadResult.TooLarge ->
                    viewModel.onArchiveReadFailed(BackupFailureReason.TOO_LARGE)

                ArchiveReadResult.Failed ->
                    viewModel.onArchiveReadFailed(BackupFailureReason.IO)
            }
        }
    }

    BackupRestoreScreen(
        state = state,
        actions = BackupRestoreActions(
            onScopeSelect = viewModel::selectScope,
            onEncryptChange = viewModel::setEncryptBackup,
            onPassphraseChange = viewModel::setPassphrase,
            onTogglePassphraseVisibility = viewModel::togglePassphraseVisibility,
            onCreateBackup = {
                viewModel.createBackup { bytes ->
                    val fileName = suggestedBackupFileName()
                    coroutineScope.launch {
                        val destination = try {
                            exportDestinationRepository.current()
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            null
                        }
                        when (destination) {
                            is ExportDestinationState.Available -> {
                                when (
                                    val result = exportDestinationRepository.writeFile(
                                        fileName = fileName,
                                        mimeType = BACKUP_MIME_TYPE,
                                        bytes = bytes,
                                    )
                                ) {
                                    ExportFileWriteResult.Success -> Unit
                                    is ExportFileWriteResult.Failure -> {
                                        if (
                                            result.reason ==
                                            ExportFileWriteFailureReason.IO
                                        ) {
                                            viewModel.onArchiveWriteFailed()
                                        } else {
                                            viewModel.refreshExportDestination()
                                            pendingWrite.value = bytes
                                            createLauncher.launch(fileName)
                                        }
                                    }
                                }
                            }

                            ExportDestinationState.NotSet, null -> {
                                pendingWrite.value = bytes
                                createLauncher.launch(fileName)
                            }

                            is ExportDestinationState.PermissionRevoked -> {
                                viewModel.refreshExportDestination()
                                pendingWrite.value = bytes
                                createLauncher.launch(fileName)
                            }
                        }
                    }
                }
            },
            onChooseBackup = { openLauncher.launch(arrayOf("*/*")) },
            onRetryPreview = viewModel::retryPreview,
            onRestoreScopeSelect = viewModel::selectRestoreScope,
            onConflictPolicySelect = viewModel::selectConflictPolicy,
            onRestore = viewModel::restore,
            onClearPreview = viewModel::clearPreview,
            onDismissNotice = viewModel::clearNotice,
        ),
        modifier = modifier,
    )
}

@Composable
fun BackupRestoreScreen(
    state: BackupRestoreUiState,
    actions: BackupRestoreActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large)
            .testTag(BackupRestoreTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraLarge),
    ) {
        Text(
            text = stringResource(R.string.backup_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        CreateBackupSection(state = state, actions = actions)
        RestoreBackupSection(state = state, actions = actions)

        if (state.isBusy) {
            val label = when {
                state.isCreating -> stringResource(R.string.backup_creating)
                state.isPreviewing -> stringResource(R.string.backup_reading)
                else -> stringResource(R.string.backup_restoring)
            }
            StudioLoadingState(label = label)
        }
    }
}

@Composable
private fun CreateBackupSection(
    state: BackupRestoreUiState,
    actions: BackupRestoreActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(
            title = stringResource(R.string.backup_create_heading),
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = state.exportFolderName?.let { folderName ->
                stringResource(R.string.backup_export_folder_supporting, folderName)
            } ?: stringResource(R.string.backup_export_picker_supporting),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.backup_scope_label),
            style = MaterialTheme.typography.labelLarge,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
        ) {
            BackupScope.entries.forEach { scope ->
                SelectableRadioRow(
                    label = stringResource(scope.labelRes()),
                    selected = state.scope == scope,
                    enabled = !state.isBusy,
                    onClick = { actions.onScopeSelect(scope) },
                    modifier = Modifier.testTag(BackupRestoreTestTags.scopeOption(scope)),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.backup_encrypt_switch),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = stringResource(
                        R.string.backup_passphrase_supporting,
                        BackupLimits.MIN_PASSPHRASE_LENGTH,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = state.encryptBackup,
                onCheckedChange = actions.onEncryptChange,
                enabled = !state.isBusy,
                modifier = Modifier.testTag(BackupRestoreTestTags.ENCRYPT_SWITCH),
            )
        }

        val errorText = when (state.passphraseError) {
            BackupPassphraseError.REQUIRED ->
                stringResource(R.string.backup_passphrase_required)

            BackupPassphraseError.TOO_SHORT -> stringResource(
                R.string.backup_passphrase_too_short,
                BackupLimits.MIN_PASSPHRASE_LENGTH,
            )

            BackupPassphraseError.TOO_LONG -> stringResource(R.string.backup_passphrase_too_long)
            null -> null
        }
        OutlinedTextField(
            value = state.passphrase,
            onValueChange = actions.onPassphraseChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(BackupRestoreTestTags.PASSPHRASE),
            enabled = !state.isBusy,
            label = { Text(stringResource(R.string.backup_passphrase_label)) },
            supportingText = errorText?.let { message ->
                {
                    Text(
                        text = message,
                        modifier = Modifier.testTag(BackupRestoreTestTags.PASSPHRASE_ERROR),
                    )
                }
            },
            isError = state.passphraseError != null,
            singleLine = true,
            visualTransformation = if (state.passphraseVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            trailingIcon = {
                TextButton(
                    onClick = actions.onTogglePassphraseVisibility,
                    enabled = !state.isBusy,
                    modifier = Modifier.testTag(BackupRestoreTestTags.PASSPHRASE_VISIBILITY),
                ) {
                    Text(
                        stringResource(
                            if (state.passphraseVisible) {
                                R.string.backup_hide_passphrase
                            } else {
                                R.string.backup_show_passphrase
                            },
                        ),
                    )
                }
            },
        )

        Button(
            onClick = actions.onCreateBackup,
            enabled = state.canCreate,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(BackupRestoreTestTags.CREATE),
        ) {
            Text(
                stringResource(
                    if (state.isCreating) R.string.backup_creating else R.string.backup_create_action,
                ),
            )
        }

        if (state.createSucceeded) {
            NoticeCard(
                text = stringResource(R.string.backup_created),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testTag(BackupRestoreTestTags.CREATE_SUCCESS),
                onDismiss = actions.onDismissNotice,
            )
        }
    }
}

@Composable
private fun RestoreBackupSection(
    state: BackupRestoreUiState,
    actions: BackupRestoreActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(
            title = stringResource(R.string.backup_restore_heading),
            modifier = Modifier.semantics { heading() },
        )
        OutlinedButton(
            onClick = actions.onChooseBackup,
            enabled = !state.isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(BackupRestoreTestTags.CHOOSE_RESTORE),
        ) {
            Text(
                stringResource(
                    if (state.isPreviewing) R.string.backup_reading else R.string.backup_choose_action,
                ),
            )
        }

        val preview = state.preview
        if (preview != null) {
            BackupPreviewCard(
                preview = preview,
                state = state,
                actions = actions,
            )
        }

        if (state.canRetryPreview && state.error != null && preview == null) {
            OutlinedButton(
                onClick = actions.onRetryPreview,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(BackupRestoreTestTags.RETRY_PREVIEW),
            ) {
                Text(stringResource(R.string.backup_retry_preview))
            }
        }

        val summary = state.restoreSummary
        if (summary != null) {
            RestoreSummaryCard(summary = summary)
        }

        val error = state.error
        if (error != null) {
            NoticeCard(
                text = stringResource(error.messageRes()),
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.testTag(BackupRestoreTestTags.ERROR),
                onDismiss = actions.onDismissNotice,
            )
        }
    }
}

@Composable
private fun BackupPreviewCard(
    preview: BackupPreview,
    state: BackupRestoreUiState,
    actions: BackupRestoreActions,
) {
    StudioListCard(
        title = stringResource(R.string.backup_preview_title),
        modifier = Modifier.testTag(BackupRestoreTestTags.PREVIEW),
    ) {
        Text(
            text = stringResource(
                R.string.backup_preview_created,
                formatBackupTimestamp(preview.manifest.createdAtEpochMillis),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (preview.settingsIncluded) {
            Text(
                text = stringResource(R.string.backup_preview_settings),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (preview.restoreScope.includesProjects) {
            Text(
                text = stringResource(R.string.backup_preview_projects, preview.projectCount),
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        if (preview.manifest.scope == BackupScope.FULL) {
            Text(
                text = stringResource(R.string.backup_restore_scope_label),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
            ) {
                RestoreScopeOption.entries.forEach { option ->
                    SelectableRadioRow(
                        label = stringResource(option.labelRes()),
                        selected = preview.restoreScope == option.scope,
                        enabled = !state.isBusy,
                        onClick = { actions.onRestoreScopeSelect(option.scope) },
                        modifier = Modifier.testTag(
                            BackupRestoreTestTags.restoreScopeOption(option.scope),
                        ),
                    )
                }
            }
        }

        if (preview.conflicts.isNotEmpty()) {
            Text(
                text = stringResource(R.string.backup_conflicts_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.backup_conflicts_body, preview.conflicts.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall)) {
                preview.conflicts.forEach { conflict ->
                    val label = when (conflict.kind) {
                        RestoreConflictKind.SETTINGS_EXISTING ->
                            stringResource(R.string.backup_conflict_settings)

                        RestoreConflictKind.PROJECT_ID_EXISTS -> stringResource(
                            R.string.backup_conflict_project,
                            conflict.displayName ?: conflict.projectId.orEmpty(),
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
            ) {
                RestoreConflictPolicy.entries.forEach { policy ->
                    SelectableRadioRow(
                        label = stringResource(policy.labelRes()),
                        selected = state.selectedPolicy == policy,
                        enabled = !state.isBusy,
                        onClick = { actions.onConflictPolicySelect(policy) },
                        modifier = Modifier.testTag(BackupRestoreTestTags.conflictOption(policy)),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
        ) {
            Button(
                onClick = actions.onRestore,
                enabled = state.canRestore,
                modifier = Modifier
                    .weight(1f)
                    .testTag(BackupRestoreTestTags.RESTORE),
            ) {
                Text(
                    stringResource(
                        if (state.isRestoring) {
                            R.string.backup_restoring
                        } else {
                            R.string.backup_restore_action
                        },
                    ),
                )
            }
            OutlinedButton(
                onClick = actions.onClearPreview,
                enabled = !state.isBusy,
                modifier = Modifier.testTag(BackupRestoreTestTags.CLEAR_PREVIEW),
            ) {
                Text(stringResource(R.string.backup_clear))
            }
        }
    }
}

@Composable
private fun RestoreSummaryCard(summary: RestoreApplySummary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(BackupRestoreTestTags.RESTORE_SUCCESS)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
    ) {
        if (summary.projectsIncluded) {
            Text(
                text = stringResource(
                    R.string.backup_restore_done,
                    summary.appliedProjects,
                    summary.skippedProjects,
                ),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (summary.settingsApplied) {
            Text(
                text = stringResource(R.string.backup_restore_settings_applied),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (summary.settingsSkipped) {
            Text(
                text = stringResource(R.string.backup_restore_settings_skipped),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun NoticeCard(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(
                start = StudioSpacing.large,
                top = StudioSpacing.small,
                bottom = StudioSpacing.small,
                end = StudioSpacing.small,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(BackupRestoreTestTags.NOTICE_DISMISS),
            ) {
                Text(stringResource(R.string.backup_dismiss))
            }
        }
    }
}

@Composable
private fun SelectableRadioRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = StudioSpacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

private fun BackupScope.labelRes(): Int = when (this) {
    BackupScope.SETTINGS -> R.string.backup_scope_settings
    BackupScope.PROJECTS -> R.string.backup_scope_projects
    BackupScope.FULL -> R.string.backup_scope_full
}

private fun RestoreConflictPolicy.labelRes(): Int = when (this) {
    RestoreConflictPolicy.SKIP_EXISTING -> R.string.backup_conflict_skip
    RestoreConflictPolicy.REPLACE_EXISTING -> R.string.backup_conflict_replace
}

private enum class RestoreScopeOption(val scope: BackupScope) {
    FULL(BackupScope.FULL),
    SETTINGS(BackupScope.SETTINGS),
    PROJECTS(BackupScope.PROJECTS),
    ;

    fun labelRes(): Int = when (this) {
        FULL -> R.string.backup_restore_scope_full
        SETTINGS -> R.string.backup_restore_scope_settings
        PROJECTS -> R.string.backup_restore_scope_projects
    }
}

private fun BackupFailureReason.messageRes(): Int = when (this) {
    BackupFailureReason.NOT_ARCHIVE -> R.string.backup_error_not_archive
    BackupFailureReason.UNSUPPORTED_VERSION -> R.string.backup_error_unsupported
    BackupFailureReason.CORRUPT_MANIFEST -> R.string.backup_error_corrupt
    BackupFailureReason.CHECKSUM_MISMATCH -> R.string.backup_error_checksum
    BackupFailureReason.UNSAFE_PATH -> R.string.backup_error_unsafe
    BackupFailureReason.TOO_LARGE -> R.string.backup_error_too_large
    BackupFailureReason.TOO_MANY_ENTRIES -> R.string.backup_error_too_many
    BackupFailureReason.INVALID_PASSPHRASE -> R.string.backup_error_invalid_passphrase
    BackupFailureReason.ENCRYPTION_REQUIRED -> R.string.backup_error_encrypted
    BackupFailureReason.DECRYPTION_FAILED -> R.string.backup_error_decryption
    BackupFailureReason.MALFORMED_PAYLOAD -> R.string.backup_error_payload
    BackupFailureReason.INVALID_SCOPE -> R.string.backup_error_invalid_scope
    BackupFailureReason.IO -> R.string.backup_error_io
    BackupFailureReason.UNKNOWN -> R.string.backup_error_unknown
}

private fun formatBackupTimestamp(epochMillis: Long): String {
    val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    return Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(formatter)
}

private fun suggestedBackupFileName(): String {
    val formatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    val timestamp = LocalDateTime.now().format(formatter)
    return "universal-document-studio-backup-$timestamp.udsbak"
}

private sealed interface ArchiveReadResult {
    data class Success(val bytes: ByteArray) : ArchiveReadResult
    data object TooLarge : ArchiveReadResult
    data object Failed : ArchiveReadResult
}

private fun readArchive(resolver: ContentResolver, uri: Uri): ArchiveReadResult = try {
    val input = resolver.openInputStream(uri) ?: return ArchiveReadResult.Failed
    input.use { stream ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read.toLong()
            if (total > BackupLimits.MAX_ARCHIVE_BYTES) return ArchiveReadResult.TooLarge
            output.write(buffer, 0, read)
        }
        ArchiveReadResult.Success(output.toByteArray())
    }
} catch (error: Exception) {
    ArchiveReadResult.Failed
}
