package com.universaldocumentstudio.app.data.backup

import com.universaldocumentstudio.app.domain.backup.BACKUP_FORMAT_VERSION
import com.universaldocumentstudio.app.domain.backup.BackupArchive
import com.universaldocumentstudio.app.domain.backup.BackupCreateResult
import com.universaldocumentstudio.app.domain.backup.BackupDataStore
import com.universaldocumentstudio.app.domain.backup.BackupEntryKind
import com.universaldocumentstudio.app.domain.backup.BackupFailureReason
import com.universaldocumentstudio.app.domain.backup.BackupLimits
import com.universaldocumentstudio.app.domain.backup.BackupManifest
import com.universaldocumentstudio.app.domain.backup.BackupManifestEntry
import com.universaldocumentstudio.app.domain.backup.BackupOperations
import com.universaldocumentstudio.app.domain.backup.BackupPreview
import com.universaldocumentstudio.app.domain.backup.BackupPreviewResult
import com.universaldocumentstudio.app.domain.backup.BackupRestoreResult
import com.universaldocumentstudio.app.domain.backup.BackupScope
import com.universaldocumentstudio.app.domain.backup.BackupSnapshot
import com.universaldocumentstudio.app.domain.backup.ProjectBackupRecord
import com.universaldocumentstudio.app.domain.backup.RestoreApplySummary
import com.universaldocumentstudio.app.domain.backup.RestoreConflict
import com.universaldocumentstudio.app.domain.backup.RestoreConflictKind
import com.universaldocumentstudio.app.domain.backup.RestoreConflictPolicy
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Default [BackupOperations] implementation.
 *
 * It snapshots the current data through [BackupDataStore], writes a checksummed archive, validates
 * archives before touching local state, and merges restores according to an explicit conflict
 * policy. A failed or cancelled apply restores the exact previous snapshot where possible.
 */
class BackupCoordinator(
    private val dataStore: BackupDataStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val appVersionName: String = "0.1.0",
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BackupOperations {

    override suspend fun create(scope: BackupScope, passphrase: String?): BackupCreateResult =
        withContext(ioDispatcher) { createArchive(scope, passphrase) }

    private suspend fun createArchive(
        scope: BackupScope,
        passphrase: String?,
    ): BackupCreateResult {
        val normalizedPassphrase = passphrase?.takeIf { it.isNotEmpty() }
        if (normalizedPassphrase != null && !isValidPassphrase(normalizedPassphrase)) {
            return BackupCreateResult.Failure(BackupFailureReason.INVALID_PASSPHRASE)
        }
        return try {
            val snapshot = dataStore.snapshot(scope)
            val payloads = encodeSnapshot(snapshot)
            val manifest = BackupManifest(
                formatVersion = BACKUP_FORMAT_VERSION,
                scope = scope,
                createdAtEpochMillis = clock(),
                appVersionName = appVersionName,
                entries = payloads.map { (kind, bytes) ->
                    BackupManifestEntry(
                        path = kind.expectedPath,
                        kind = kind,
                        sizeBytes = bytes.size.toLong(),
                        sha256 = sha256(bytes),
                    )
                },
            )
            val archive = BackupArchiveFormat.write(manifest, payloads, normalizedPassphrase)
            BackupCreateResult.Success(archive = archive, manifest = manifest)
        } catch (error: CancellationException) {
            throw error
        } catch (error: BackupArchiveException) {
            BackupCreateResult.Failure(error.reason)
        } catch (error: IOException) {
            BackupCreateResult.Failure(BackupFailureReason.IO)
        } catch (error: Exception) {
            BackupCreateResult.Failure(BackupFailureReason.UNKNOWN)
        }
    }

    override suspend fun preview(
        archive: ByteArray,
        passphrase: String?,
        restoreScope: BackupScope?,
    ): BackupPreviewResult = withContext(ioDispatcher) {
        previewArchive(archive, passphrase, restoreScope)
    }

    private suspend fun previewArchive(
        archive: ByteArray,
        passphrase: String?,
        restoreScope: BackupScope?,
    ): BackupPreviewResult =
        try {
            val parsed = BackupArchiveFormat.read(archive, normalizePassphrase(passphrase))
            val effectiveScope = resolveRestoreScope(parsed.manifest.scope, restoreScope)
            val restored = decodeSnapshot(parsed).restrictedTo(effectiveScope)
            val current = dataStore.snapshot(BackupScope.FULL)
            BackupPreviewResult.Success(
                buildPreview(parsed, effectiveScope, restored, current),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: BackupArchiveException) {
            BackupPreviewResult.Failure(error.reason)
        } catch (error: IOException) {
            BackupPreviewResult.Failure(BackupFailureReason.IO)
        } catch (error: Exception) {
            BackupPreviewResult.Failure(BackupFailureReason.UNKNOWN)
        }

    override suspend fun restore(
        archive: ByteArray,
        passphrase: String?,
        conflictPolicy: RestoreConflictPolicy?,
        restoreScope: BackupScope?,
    ): BackupRestoreResult = withContext(ioDispatcher) {
        restoreArchive(archive, passphrase, conflictPolicy, restoreScope)
    }

    private suspend fun restoreArchive(
        archive: ByteArray,
        passphrase: String?,
        conflictPolicy: RestoreConflictPolicy?,
        restoreScope: BackupScope?,
    ): BackupRestoreResult {
        val parsed: BackupArchive
        val restored: BackupSnapshot
        val current: BackupSnapshot
        val preview: BackupPreview
        try {
            parsed = BackupArchiveFormat.read(archive, normalizePassphrase(passphrase))
            val effectiveScope = resolveRestoreScope(parsed.manifest.scope, restoreScope)
            restored = decodeSnapshot(parsed).restrictedTo(effectiveScope)
            current = dataStore.snapshot(BackupScope.FULL)
            preview = buildPreview(parsed, effectiveScope, restored, current)
        } catch (error: CancellationException) {
            throw error
        } catch (error: BackupArchiveException) {
            return BackupRestoreResult.Failure(error.reason, rolledBack = false)
        } catch (error: IOException) {
            return BackupRestoreResult.Failure(BackupFailureReason.IO, rolledBack = false)
        } catch (error: Exception) {
            return BackupRestoreResult.Failure(BackupFailureReason.UNKNOWN, rolledBack = false)
        }

        if (preview.conflicts.isNotEmpty() && conflictPolicy == null) {
            return BackupRestoreResult.ConflictsRequireDecision(preview)
        }
        val policy = conflictPolicy ?: RestoreConflictPolicy.SKIP_EXISTING
        val merged = merge(current, restored, policy)
        return try {
            dataStore.replaceAll(merged.snapshot)
            BackupRestoreResult.Success(preview = preview, summary = merged.summary)
        } catch (error: CancellationException) {
            rollback(current)
            throw error
        } catch (error: Exception) {
            val rolledBack = rollback(current)
            BackupRestoreResult.Failure(
                reason = if (error is IOException) {
                    BackupFailureReason.IO
                } else {
                    BackupFailureReason.UNKNOWN
                },
                rolledBack = rolledBack,
            )
        }
    }

    private suspend fun rollback(previous: BackupSnapshot): Boolean =
        withContext(NonCancellable) {
            try {
                dataStore.replaceAll(previous)
                true
            } catch (error: Exception) {
                false
            }
        }

    private fun encodeSnapshot(snapshot: BackupSnapshot): Map<BackupEntryKind, ByteArray> = buildMap {
        if (snapshot.scope.includesSettings) {
            val settings = snapshot.settings
                ?: throw BackupArchiveException(
                    BackupFailureReason.MALFORMED_PAYLOAD,
                    "Settings snapshot is missing",
                )
            put(BackupEntryKind.SETTINGS, BackupPayloadCodec.encodeSettings(settings))
        }
        if (snapshot.scope.includesProjects) {
            put(BackupEntryKind.PROJECTS, BackupPayloadCodec.encodeProjects(snapshot.projects))
        }
    }

    private fun decodeSnapshot(archive: BackupArchive): BackupSnapshot {
        val scope = archive.manifest.scope
        val settings = if (scope.includesSettings) {
            BackupPayloadCodec.decodeSettings(archive.payloads.getValue(BackupEntryKind.SETTINGS))
        } else {
            null
        }
        val projects = if (scope.includesProjects) {
            BackupPayloadCodec.decodeProjects(archive.payloads.getValue(BackupEntryKind.PROJECTS))
        } else {
            emptyList()
        }
        return BackupSnapshot(scope = scope, settings = settings, projects = projects)
    }

    private fun resolveRestoreScope(
        archiveScope: BackupScope,
        requestedScope: BackupScope?,
    ): BackupScope {
        val scope = requestedScope ?: archiveScope
        val isAvailable = when (scope) {
            BackupScope.SETTINGS -> archiveScope.includesSettings
            BackupScope.PROJECTS -> archiveScope.includesProjects
            BackupScope.FULL -> archiveScope.includesSettings && archiveScope.includesProjects
        }
        if (!isAvailable) {
            throw BackupArchiveException(
                BackupFailureReason.INVALID_SCOPE,
                "Restore scope is not contained in the archive",
            )
        }
        return scope
    }

    private fun BackupSnapshot.restrictedTo(scope: BackupScope): BackupSnapshot =
        BackupSnapshot(
            scope = scope,
            settings = if (scope.includesSettings) settings else null,
            projects = if (scope.includesProjects) projects else emptyList(),
        )

    private fun buildPreview(
        archive: BackupArchive,
        restoreScope: BackupScope,
        restored: BackupSnapshot,
        current: BackupSnapshot,
    ): BackupPreview {
        val conflicts = buildList {
            if (restored.settings != null &&
                current.settings != null &&
                restored.settings != current.settings
            ) {
                add(RestoreConflict(RestoreConflictKind.SETTINGS_EXISTING))
            }
            val currentById = current.projects.associateBy { it.id }
            for (project in restored.projects) {
                val existing = currentById[project.id]
                if (existing != null && existing != project) {
                    add(
                        RestoreConflict(
                            kind = RestoreConflictKind.PROJECT_ID_EXISTS,
                            projectId = project.id,
                            displayName = project.name,
                        ),
                    )
                }
            }
        }
        return BackupPreview(
            manifest = archive.manifest,
            restoreScope = restoreScope,
            settingsIncluded = restored.settings != null,
            projectCount = restored.projects.size,
            conflicts = conflicts,
        )
    }

    private fun merge(
        current: BackupSnapshot,
        restored: BackupSnapshot,
        policy: RestoreConflictPolicy,
    ): MergeResult {
        var settingsApplied = false
        var settingsSkipped = false
        val settings = if (restored.scope.includesSettings) {
            val incoming = restored.settings
                ?: throw BackupArchiveException(
                    BackupFailureReason.MALFORMED_PAYLOAD,
                    "Settings snapshot is missing",
                )
            val existing = current.settings
            when {
                existing == incoming -> {
                    settingsSkipped = true
                    existing
                }

                existing != null && policy == RestoreConflictPolicy.SKIP_EXISTING -> {
                    settingsSkipped = true
                    existing
                }

                else -> {
                    settingsApplied = true
                    incoming
                }
            }
        } else {
            null
        }

        var appliedProjects = 0
        var skippedProjects = 0
        val projects = if (restored.scope.includesProjects) {
            val merged = LinkedHashMap<String, ProjectBackupRecord>()
            current.projects.forEach { merged[it.id] = it }
            for (incoming in restored.projects) {
                val existing = merged[incoming.id]
                when {
                    existing == incoming -> skippedProjects += 1
                    existing != null && policy == RestoreConflictPolicy.SKIP_EXISTING ->
                        skippedProjects += 1

                    else -> {
                        merged[incoming.id] = incoming
                        appliedProjects += 1
                    }
                }
            }
            merged.values.toList()
        } else {
            emptyList()
        }

        return MergeResult(
            snapshot = BackupSnapshot(
                scope = restored.scope,
                settings = settings,
                projects = projects,
            ),
            summary = RestoreApplySummary(
                projectsIncluded = restored.scope.includesProjects,
                appliedProjects = appliedProjects,
                skippedProjects = skippedProjects,
                settingsApplied = settingsApplied,
                settingsSkipped = settingsSkipped,
            ),
        )
    }

    private fun normalizePassphrase(passphrase: String?): String? {
        val normalized = passphrase?.takeIf { it.isNotEmpty() } ?: return null
        if (normalized.length > BackupLimits.MAX_PASSPHRASE_LENGTH) {
            throw BackupArchiveException(
                BackupFailureReason.INVALID_PASSPHRASE,
                "Passphrase is too long",
            )
        }
        return normalized
    }

    private fun isValidPassphrase(passphrase: String): Boolean =
        passphrase.length in
            BackupLimits.MIN_PASSPHRASE_LENGTH..BackupLimits.MAX_PASSPHRASE_LENGTH

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val result = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val value = byte.toInt() and 0xff
            result.append(HEX[value ushr 4])
            result.append(HEX[value and 0x0f])
        }
        return result.toString()
    }

    private data class MergeResult(
        val snapshot: BackupSnapshot,
        val summary: RestoreApplySummary,
    )

    private companion object {
        const val HEX = "0123456789abcdef"
    }
}
