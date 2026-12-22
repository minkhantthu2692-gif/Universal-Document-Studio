package com.universaldocumentstudio.app.domain.backup

import com.universaldocumentstudio.app.domain.settings.AppSettings
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The current backup archive format. Older or newer versions are rejected. */
const val BACKUP_FORMAT_VERSION: Int = 1

/** Hard bounds applied while reading or writing a backup archive. */
object BackupLimits {
    const val MAX_ENTRIES: Int = 16
    const val MAX_MANIFEST_BYTES: Long = 256L * 1024L
    const val MAX_ENTRY_BYTES: Long = 16L * 1024L * 1024L
    const val MAX_TOTAL_BYTES: Long = 64L * 1024L * 1024L
    const val MAX_ARCHIVE_BYTES: Long = 72L * 1024L * 1024L
    const val MIN_PASSPHRASE_LENGTH: Int = 8
    const val MAX_PASSPHRASE_LENGTH: Int = 256
}

/** What a backup archive contains. */
@Serializable
enum class BackupScope {
    @SerialName("settings")
    SETTINGS,

    @SerialName("projects")
    PROJECTS,

    @SerialName("full")
    FULL,
    ;

    val includesSettings: Boolean
        get() = this == SETTINGS || this == FULL

    val includesProjects: Boolean
        get() = this == PROJECTS || this == FULL
}

/** The logical payload stored in one archive entry. */
@Serializable
enum class BackupEntryKind {
    @SerialName("settings")
    SETTINGS,

    @SerialName("projects")
    PROJECTS,
    ;

    val expectedPath: String
        get() = when (this) {
            SETTINGS -> "settings.json"
            PROJECTS -> "projects.json"
        }

    companion object {
        fun fromScope(scope: BackupScope): List<BackupEntryKind> = buildList {
            if (scope.includesSettings) add(SETTINGS)
            if (scope.includesProjects) add(PROJECTS)
        }
    }
}

/** Manifest entry describing one payload. Checksums are lowercase hex SHA-256 values. */
@Serializable
data class BackupManifestEntry(
    val path: String,
    val kind: BackupEntryKind,
    val sizeBytes: Long,
    val sha256: String,
)

/** Versioned, human-readable description of a backup archive. */
@Serializable
data class BackupManifest(
    val formatVersion: Int = BACKUP_FORMAT_VERSION,
    val scope: BackupScope,
    val createdAtEpochMillis: Long,
    val appVersionName: String,
    val entries: List<BackupManifestEntry>,
)

/** Serializable project record used by a backup instead of a Room entity. */
@Serializable
data class ProjectBackupRecord(
    val id: String,
    val name: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
)

/**
 * In-memory representation of everything included by [scope].
 *
 * A component that is not included by the scope is represented by `null` for settings and an empty
 * list for projects. Implementations must not treat an empty project list in a projects scope as
 * "not included".
 */
data class BackupSnapshot(
    val scope: BackupScope,
    val settings: AppSettings? = null,
    val projects: List<ProjectBackupRecord> = emptyList(),
) {
    init {
        require(scope.includesSettings == (settings != null)) {
            "Settings presence must match the backup scope"
        }
        require(scope != BackupScope.SETTINGS || projects.isEmpty()) {
            "Settings-only snapshots must not carry projects"
        }
    }
}

/** A parsed archive: the manifest plus the exact payload bytes for each entry. */
data class BackupArchive(
    val manifest: BackupManifest,
    val payloads: Map<BackupEntryKind, ByteArray>,
)

/** A single item that already exists in local storage and would be changed by a restore. */
data class RestoreConflict(
    val kind: RestoreConflictKind,
    val projectId: String? = null,
    val displayName: String? = null,
)

enum class RestoreConflictKind {
    SETTINGS_EXISTING,
    PROJECT_ID_EXISTS,
}

/** How a restore treats existing settings or projects. The caller must choose explicitly. */
enum class RestoreConflictPolicy {
    SKIP_EXISTING,
    REPLACE_EXISTING,
}

/**
 * What a validated archive contains and how it relates to current local data for [restoreScope].
 *
 * [settingsIncluded], [projectCount] and [conflicts] describe the selected [restoreScope], which
 * may be a subset of [manifest.scope].
 */
data class BackupPreview(
    val manifest: BackupManifest,
    val restoreScope: BackupScope,
    val settingsIncluded: Boolean,
    val projectCount: Int,
    val conflicts: List<RestoreConflict>,
)

/** What a completed restore changed. */
data class RestoreApplySummary(
    val projectsIncluded: Boolean,
    val appliedProjects: Int,
    val skippedProjects: Int,
    val settingsApplied: Boolean,
    val settingsSkipped: Boolean,
)

/** Stable failure categories surfaced to the UI; details never contain user content. */
enum class BackupFailureReason {
    NOT_ARCHIVE,
    UNSUPPORTED_VERSION,
    CORRUPT_MANIFEST,
    CHECKSUM_MISMATCH,
    UNSAFE_PATH,
    TOO_LARGE,
    TOO_MANY_ENTRIES,
    INVALID_PASSPHRASE,
    ENCRYPTION_REQUIRED,
    DECRYPTION_FAILED,
    MALFORMED_PAYLOAD,
    INVALID_SCOPE,
    IO,
    UNKNOWN,
}

sealed interface BackupCreateResult {
    data class Success(
        val archive: ByteArray,
        val manifest: BackupManifest,
    ) : BackupCreateResult

    data class Failure(
        val reason: BackupFailureReason,
    ) : BackupCreateResult
}

sealed interface BackupPreviewResult {
    data class Success(val preview: BackupPreview) : BackupPreviewResult

    data class Failure(val reason: BackupFailureReason) : BackupPreviewResult
}

sealed interface BackupRestoreResult {
    data class Success(
        val preview: BackupPreview,
        val summary: RestoreApplySummary,
    ) : BackupRestoreResult

    data class ConflictsRequireDecision(
        val preview: BackupPreview,
    ) : BackupRestoreResult

    data class Failure(
        val reason: BackupFailureReason,
        val rolledBack: Boolean,
    ) : BackupRestoreResult
}
