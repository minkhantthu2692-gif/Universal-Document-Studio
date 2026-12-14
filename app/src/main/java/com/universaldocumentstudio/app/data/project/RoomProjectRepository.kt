package com.universaldocumentstudio.app.data.project

import com.universaldocumentstudio.app.domain.project.Project
import com.universaldocumentstudio.app.domain.project.ProjectNames
import com.universaldocumentstudio.app.domain.project.ProjectRepository
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Room-backed [ProjectRepository].
 *
 * Writes run on [ioDispatcher]. Flow queries are ordered by SQL and only mapped here. The clock and
 * id generator are injectable so tests are deterministic and timestamps stay monotonic in tests.
 */
class RoomProjectRepository(
    private val projectDao: ProjectDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : ProjectRepository {
    override fun observeProjects(): Flow<List<Project>> =
        projectDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override fun observeProject(id: String): Flow<Project?> =
        projectDao.observeById(id).map { it?.toDomain() }

    override suspend fun getProject(id: String): Project? = withContext(ioDispatcher) {
        projectDao.findById(id)?.toDomain()
    }

    override suspend fun createProject(name: String): Project = withContext(ioDispatcher) {
        val normalized = ProjectNames.normalize(name)
        val now = clock()
        val project = Project(
            id = idGenerator(),
            name = normalized,
            createdAtEpochMillis = now,
            updatedAtEpochMillis = now,
        )
        projectDao.insert(project.toEntity())
        project
    }

    override suspend fun renameProject(id: String, name: String): Project? = withContext(ioDispatcher) {
        val normalized = ProjectNames.normalize(name)
        val existing = projectDao.findById(id) ?: return@withContext null
        val now = clock()
        if (projectDao.rename(id, normalized, now) == 0) return@withContext null
        existing.copy(name = normalized, updatedAtEpochMillis = now).toDomain()
    }

    override suspend fun deleteProject(id: String): Boolean = withContext(ioDispatcher) {
        projectDao.delete(id) > 0
    }
}
