package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.backup.BackupFailureReason
import com.universaldocumentstudio.app.domain.backup.BackupLimits
import com.universaldocumentstudio.app.domain.backup.BackupPreview
import com.universaldocumentstudio.app.domain.backup.BackupScope
import com.universaldocumentstudio.app.domain.backup.RestoreApplySummary
import com.universaldocumentstudio.app.domain.backup.RestoreConflictPolicy

enum class BackupPassphraseError {
    REQUIRED,
    TOO_SHORT,
    TOO_LONG,
}

fun validateBackupPassphrase(passphrase: String): BackupPassphraseError? = when {
    passphrase.isEmpty() -> BackupPassphraseError.REQUIRED
    passphrase.length < BackupLimits.MIN_PASSPHRASE_LENGTH -> BackupPassphraseError.TOO_SHORT
    passphrase.length > BackupLimits.MAX_PASSPHRASE_LENGTH -> BackupPassphraseError.TOO_LONG
    else -> null
}

/**
 * State for creating and restoring local backups.
 *
 * The passphrase stays in memory only for the lifetime of the screen and is never logged or
 * persisted. Archive bytes are kept by the ViewModel rather than this state object.
 */
data class BackupRestoreUiState(
    val scope: BackupScope = BackupScope.FULL,
    val encryptBackup: Boolean = false,
    val passphrase: String = "",
    val passphraseVisible: Boolean = false,
    val passphraseError: BackupPassphraseError? = null,
    val isCreating: Boolean = false,
    val isPreviewing: Boolean = false,
    val isRestoring: Boolean = false,
    val preview: BackupPreview? = null,
    val restoreScope: BackupScope? = null,
    val selectedPolicy: RestoreConflictPolicy? = null,
    val error: BackupFailureReason? = null,
    val createSucceeded: Boolean = false,
    val restoreSummary: RestoreApplySummary? = null,
    val hasPendingArchive: Boolean = false,
    val exportFolderName: String? = null,
) {
    val isBusy: Boolean
        get() = isCreating || isPreviewing || isRestoring

    val requiresConflictDecision: Boolean
        get() = preview?.conflicts?.isNotEmpty() == true

    val canCreate: Boolean
        get() = !isBusy

    val canRestore: Boolean
        get() = preview != null &&
            hasPendingArchive &&
            !isBusy &&
            (!requiresConflictDecision || selectedPolicy != null)

    val canRetryPreview: Boolean
        get() = hasPendingArchive && preview == null && error != null && !isBusy
}
