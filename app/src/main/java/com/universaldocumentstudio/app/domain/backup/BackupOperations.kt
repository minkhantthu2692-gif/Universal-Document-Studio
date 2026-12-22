package com.universaldocumentstudio.app.domain.backup

/**
 * Compose-free backup and restore boundary.
 *
 * Implementations must validate archives before touching local data, must never include API keys
 * or credentials, and must never overwrite existing projects or settings without an explicit
 * [RestoreConflictPolicy] from the caller.
 */
interface BackupOperations {
    /**
     * Creates a versioned archive for [scope].
     *
     * A null or empty [passphrase] creates an unencrypted archive. A non-empty passphrase must be
     * within [BackupLimits.MIN_PASSPHRASE_LENGTH] and [BackupLimits.MAX_PASSPHRASE_LENGTH] and
     * produces an authenticated AES-256-GCM archive.
     */
    suspend fun create(scope: BackupScope, passphrase: String?): BackupCreateResult

    /**
     * Validates an archive and reports its contents and conflicts without changing local data.
     *
     * [restoreScope] selects a subset of the archive scope to restore. A null value means the
     * archive's full scope. Requesting a component that the archive does not contain fails with
     * [BackupFailureReason.INVALID_SCOPE].
     */
    suspend fun preview(
        archive: ByteArray,
        passphrase: String?,
        restoreScope: BackupScope? = null,
    ): BackupPreviewResult

    /**
     * Restores a validated archive, optionally restricted to [restoreScope] within the archive
     * scope.
     *
     * When [conflictPolicy] is null and the selected restore conflicts with existing local data,
     * returns [BackupRestoreResult.ConflictsRequireDecision] without mutating anything. A failed
     * apply is rolled back to the previous snapshot when possible.
     */
    suspend fun restore(
        archive: ByteArray,
        passphrase: String?,
        conflictPolicy: RestoreConflictPolicy?,
        restoreScope: BackupScope? = null,
    ): BackupRestoreResult
}

/** Reads and replaces the local components owned by a backup scope. */
interface BackupDataStore {
    /** Reads the components included by [scope] as a consistent snapshot. */
    suspend fun snapshot(scope: BackupScope): BackupSnapshot

    /**
     * Makes the local components included by [snapshot.scope] exactly match [snapshot].
     *
     * Components outside the snapshot scope are left untouched. Implementations must apply the
     * replacement as atomically as their storage allows so a rollback snapshot can restore the
     * previous state.
     */
    suspend fun replaceAll(snapshot: BackupSnapshot)
}
