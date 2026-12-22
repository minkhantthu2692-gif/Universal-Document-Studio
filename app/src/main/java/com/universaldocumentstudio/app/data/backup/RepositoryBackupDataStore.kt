package com.universaldocumentstudio.app.data.backup

import androidx.room.withTransaction
import com.universaldocumentstudio.app.data.project.ProjectDao
import com.universaldocumentstudio.app.data.project.ProjectEntity
import com.universaldocumentstudio.app.data.project.StudioDatabase
import com.universaldocumentstudio.app.domain.backup.BackupDataStore
import com.universaldocumentstudio.app.domain.backup.BackupScope
import com.universaldocumentstudio.app.domain.backup.BackupSnapshot
import com.universaldocumentstudio.app.domain.backup.ProjectBackupRecord
import com.universaldocumentstudio.app.domain.settings.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * [BackupDataStore] over the existing settings repository and Room project table.
 *
 * Only project records and settings are read or replaced. Source files, extracted results, review
 * sessions, model catalogs and the encrypted API key vault are deliberately outside this store, so
 * backups never contain credentials or document content.
 */
class RepositoryBackupDataStore(
    private val settingsRepository: SettingsRepository,
    private val projectDao: ProjectDao,
    private val database: StudioDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BackupDataStore {
    override suspend fun snapshot(scope: BackupScope): BackupSnapshot = withContext(ioDispatcher) {
        val settings = if (scope.includesSettings) {
            settingsRepository.settings.first()
        } else {
            null
        }
        val projects = if (scope.includesProjects) {
            projectDao.getAll().map { it.toBackupRecord() }
        } else {
            emptyList()
        }
        BackupSnapshot(scope = scope, settings = settings, projects = projects)
    }

    override suspend fun replaceAll(snapshot: BackupSnapshot) {
        withContext(ioDispatcher) {
            if (snapshot.scope.includesProjects) {
                database.withTransaction {
                    projectDao.deleteAll()
                    if (snapshot.projects.isNotEmpty()) {
                        projectDao.upsertAll(snapshot.projects.map { it.toEntity() })
                    }
                }
            }
            if (snapshot.scope.includesSettings) {
                val settings = snapshot.settings
                    ?: error("Settings snapshot is missing")
                settingsRepository.update { settings }
            }
        }
    }
}

internal fun ProjectEntity.toBackupRecord(): ProjectBackupRecord = ProjectBackupRecord(
    id = id,
    name = name,
    createdAtEpochMillis = createdAtEpochMillis,
    updatedAtEpochMillis = updatedAtEpochMillis,
)

internal fun ProjectBackupRecord.toEntity(): ProjectEntity = ProjectEntity(
    id = id,
    name = name,
    createdAtEpochMillis = createdAtEpochMillis,
    updatedAtEpochMillis = updatedAtEpochMillis,
)
