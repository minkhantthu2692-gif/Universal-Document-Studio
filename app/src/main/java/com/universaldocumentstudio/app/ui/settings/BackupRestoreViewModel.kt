package com.universaldocumentstudio.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.universaldocumentstudio.app.data.backup.BackupCoordinator
import com.universaldocumentstudio.app.data.backup.RepositoryBackupDataStore
import com.universaldocumentstudio.app.data.project.StudioDatabase
import com.universaldocumentstudio.app.data.settings.DataStoreSettingsRepository
import com.universaldocumentstudio.app.data.storage.AndroidExportDestinationRepository
import com.universaldocumentstudio.app.domain.backup.BackupCreateResult
import com.universaldocumentstudio.app.domain.backup.BackupFailureReason
import com.universaldocumentstudio.app.domain.backup.BackupLimits
import com.universaldocumentstudio.app.domain.backup.BackupOperations
import com.universaldocumentstudio.app.domain.backup.BackupPreviewResult
import com.universaldocumentstudio.app.domain.backup.BackupRestoreResult
import com.universaldocumentstudio.app.domain.backup.BackupScope
import com.universaldocumentstudio.app.domain.backup.RestoreConflictPolicy
import com.universaldocumentstudio.app.domain.storage.ExportDestinationRepository
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State holder for local backup creation and restore preview/commit.
 *
 * Archive input/output stays in the UI layer (SAF); this ViewModel owns validation, orchestration
 * through [BackupOperations] and typed outcomes. Passphrases are never logged or persisted.
 */
class BackupRestoreViewModel(
    private val operations: BackupOperations,
    private val exportDestinationRepository: ExportDestinationRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(BackupRestoreUiState())
    val state: StateFlow<BackupRestoreUiState> = _state.asStateFlow()

    private var pendingArchive: ByteArray? = null

    init {
        loadExportDestination()
    }

    fun refreshExportDestination() {
        loadExportDestination()
    }

    private fun loadExportDestination() {
        val repository = exportDestinationRepository ?: return
        viewModelScope.launch {
            val folderName = try {
                (repository.current() as? ExportDestinationState.Available)?.folderName
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                null
            }
            _state.update { it.copy(exportFolderName = folderName) }
        }
    }

    fun selectScope(scope: BackupScope) {
        if (_state.value.isBusy) return
        _state.update { it.copy(scope = scope, createSucceeded = false, error = null) }
    }

    fun setEncryptBackup(enabled: Boolean) {
        if (_state.value.isBusy) return
        _state.update {
            it.copy(
                encryptBackup = enabled,
                passphraseError = null,
                createSucceeded = false,
                error = null,
            )
        }
    }

    fun setPassphrase(value: String) {
        if (_state.value.isBusy) return
        val bounded = value.take(BackupLimits.MAX_PASSPHRASE_LENGTH)
        _state.update {
            it.copy(
                passphrase = bounded,
                passphraseError = null,
                createSucceeded = false,
            )
        }
    }

    fun togglePassphraseVisibility() {
        _state.update { it.copy(passphraseVisible = !it.passphraseVisible) }
    }

    fun createBackup(onReady: (ByteArray) -> Unit) {
        val current = _state.value
        if (current.isBusy) return
        if (current.encryptBackup) {
            val error = validateBackupPassphrase(current.passphrase)
            if (error != null) {
                _state.update {
                    it.copy(passphraseError = error, createSucceeded = false, error = null)
                }
                return
            }
        }
        _state.update {
            it.copy(
                isCreating = true,
                createSucceeded = false,
                restoreSummary = null,
                error = null,
                passphraseError = null,
            )
        }
        viewModelScope.launch {
            val result = try {
                operations.create(current.scope, current.passphraseOrNull())
            } catch (error: CancellationException) {
                _state.update { it.copy(isCreating = false) }
                throw error
            } catch (error: Exception) {
                BackupCreateResult.Failure(BackupFailureReason.UNKNOWN)
            }
            when (result) {
                is BackupCreateResult.Success -> {
                    _state.update {
                        it.copy(isCreating = false, createSucceeded = true, error = null)
                    }
                    onReady(result.archive)
                }

                is BackupCreateResult.Failure -> {
                    _state.update {
                        it.copy(
                            isCreating = false,
                            createSucceeded = false,
                            error = result.reason,
                        )
                    }
                }
            }
        }
    }

    fun onArchiveWriteFailed() {
        _state.update {
            it.copy(
                isCreating = false,
                createSucceeded = false,
                error = BackupFailureReason.IO,
            )
        }
    }

    fun onArchiveReadFailed(reason: BackupFailureReason = BackupFailureReason.IO) {
        pendingArchive = null
        _state.update {
            it.copy(
                isPreviewing = false,
                preview = null,
                restoreScope = null,
                selectedPolicy = null,
                restoreSummary = null,
                hasPendingArchive = false,
                error = reason,
            )
        }
    }

    fun previewArchive(bytes: ByteArray) {
        val current = _state.value
        if (current.isBusy) return
        if (bytes.size.toLong() > BackupLimits.MAX_ARCHIVE_BYTES) {
            pendingArchive = null
            _state.update {
                it.copy(
                    preview = null,
                    restoreScope = null,
                    selectedPolicy = null,
                    restoreSummary = null,
                    hasPendingArchive = false,
                    error = BackupFailureReason.TOO_LARGE,
                )
            }
            return
        }
        pendingArchive = bytes
        _state.update { it.copy(restoreScope = null) }
        startPreview(bytes, restoreScope = null)
    }

    fun retryPreview() {
        val current = _state.value
        if (current.isBusy) return
        val bytes = pendingArchive ?: return
        startPreview(bytes, current.restoreScope)
    }

    fun selectRestoreScope(scope: BackupScope) {
        val current = _state.value
        if (current.isBusy || current.preview == null) return
        val bytes = pendingArchive ?: return
        if (current.restoreScope == scope) return
        _state.update { it.copy(restoreScope = scope) }
        startPreview(bytes, scope)
    }

    fun selectConflictPolicy(policy: RestoreConflictPolicy) {
        if (_state.value.isBusy || _state.value.preview == null) return
        _state.update { it.copy(selectedPolicy = policy, error = null) }
    }

    fun restore() {
        val current = _state.value
        if (!current.canRestore) return
        val archive = pendingArchive ?: return
        _state.update {
            it.copy(isRestoring = true, error = null, restoreSummary = null)
        }
        viewModelScope.launch {
            val result = try {
                operations.restore(
                    archive = archive,
                    passphrase = current.passphraseOrNull(),
                    conflictPolicy = current.selectedPolicy,
                    restoreScope = current.restoreScope,
                )
            } catch (error: CancellationException) {
                _state.update { it.copy(isRestoring = false) }
                throw error
            } catch (error: Exception) {
                BackupRestoreResult.Failure(BackupFailureReason.UNKNOWN, rolledBack = false)
            }
            when (result) {
                is BackupRestoreResult.Success -> {
                    pendingArchive = null
                    _state.update {
                        it.copy(
                            isRestoring = false,
                            preview = null,
                            restoreScope = null,
                            selectedPolicy = null,
                            restoreSummary = result.summary,
                            hasPendingArchive = false,
                            error = null,
                        )
                    }
                }

                is BackupRestoreResult.ConflictsRequireDecision -> {
                    _state.update {
                        it.copy(
                            isRestoring = false,
                            preview = result.preview,
                            restoreScope = result.preview.restoreScope,
                            selectedPolicy = null,
                            restoreSummary = null,
                            error = null,
                        )
                    }
                }

                is BackupRestoreResult.Failure -> {
                    _state.update {
                        it.copy(
                            isRestoring = false,
                            restoreSummary = null,
                            error = result.reason,
                        )
                    }
                }
            }
        }
    }

    fun clearPreview() {
        if (_state.value.isBusy) return
        pendingArchive = null
        _state.update {
            it.copy(
                preview = null,
                restoreScope = null,
                selectedPolicy = null,
                restoreSummary = null,
                hasPendingArchive = false,
                error = null,
            )
        }
    }

    fun clearNotice() {
        _state.update {
            it.copy(
                error = null,
                createSucceeded = false,
                restoreSummary = null,
            )
        }
    }

    private fun startPreview(bytes: ByteArray, restoreScope: BackupScope?) {
        val current = _state.value
        _state.update {
            it.copy(
                isPreviewing = true,
                preview = null,
                selectedPolicy = null,
                restoreSummary = null,
                hasPendingArchive = true,
                error = null,
            )
        }
        viewModelScope.launch {
            val result = try {
                operations.preview(bytes, current.passphraseOrNull(), restoreScope)
            } catch (error: CancellationException) {
                _state.update { it.copy(isPreviewing = false) }
                throw error
            } catch (error: Exception) {
                BackupPreviewResult.Failure(BackupFailureReason.UNKNOWN)
            }
            when (result) {
                is BackupPreviewResult.Success -> {
                    _state.update {
                        it.copy(
                            isPreviewing = false,
                            preview = result.preview,
                            restoreScope = result.preview.restoreScope,
                            selectedPolicy = null,
                            error = null,
                        )
                    }
                }

                is BackupPreviewResult.Failure -> {
                    _state.update {
                        it.copy(
                            isPreviewing = false,
                            preview = null,
                            selectedPolicy = null,
                            error = result.reason,
                        )
                    }
                }
            }
        }
    }

    private fun BackupRestoreUiState.passphraseOrNull(): String? =
        passphrase.takeIf { it.isNotEmpty() }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val appContext = context.applicationContext
                val database = StudioDatabase.getInstance(appContext)
                BackupRestoreViewModel(
                    operations = BackupCoordinator(
                        dataStore = RepositoryBackupDataStore(
                            settingsRepository = DataStoreSettingsRepository.create(appContext),
                            projectDao = database.projectDao(),
                            database = database,
                        ),
                        appVersionName = appVersionName(appContext),
                    ),
                    exportDestinationRepository =
                        AndroidExportDestinationRepository.create(appContext),
                )
            }
        }

        @Suppress("DEPRECATION")
        private fun appVersionName(context: Context): String = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "0.1.0"
    }
}
