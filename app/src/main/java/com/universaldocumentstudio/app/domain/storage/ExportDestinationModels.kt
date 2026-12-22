package com.universaldocumentstudio.app.domain.storage

/**
 * User-visible state of the default export destination.
 *
 * Only a provider-derived display name is exposed; the persisted SAF tree URI stays inside the data
 * layer. A null [Available.folderName] or [PermissionRevoked.folderName] means the provider could
 * not derive a readable name and the UI should use a generic label.
 */
sealed interface ExportDestinationState {
    data object NotSet : ExportDestinationState

    data class Available(val folderName: String?) : ExportDestinationState

    data class PermissionRevoked(val folderName: String?) : ExportDestinationState
}

sealed interface ExportDestinationResult {
    data class Success(val state: ExportDestinationState) : ExportDestinationResult

    data class Failure(val reason: ExportDestinationFailureReason) : ExportDestinationResult
}

enum class ExportDestinationFailureReason {
    PERMISSION_DENIED,
    STORAGE_ERROR,
}

sealed interface ExportFileWriteResult {
    data object Success : ExportFileWriteResult

    data class Failure(val reason: ExportFileWriteFailureReason) : ExportFileWriteResult
}

enum class ExportFileWriteFailureReason {
    NOT_CONFIGURED,
    PERMISSION_REVOKED,
    IO,
}

/**
 * Stores an optional SAF folder for default exports and writes files into it.
 *
 * Implementations must request only persistable read/write access granted by a system folder
 * picker, must never surface raw filesystem paths, and must report revoked access instead of
 * silently writing somewhere else.
 */
interface ExportDestinationRepository {
    suspend fun current(): ExportDestinationState

    suspend fun select(treeUri: String): ExportDestinationResult

    suspend fun clear(): ExportDestinationResult

    suspend fun writeFile(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): ExportFileWriteResult
}
