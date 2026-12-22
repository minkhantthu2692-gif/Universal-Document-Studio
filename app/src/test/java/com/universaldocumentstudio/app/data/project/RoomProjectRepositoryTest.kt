package com.universaldocumentstudio.app.data.project

import com.universaldocumentstudio.app.domain.project.InvalidProjectNameException
import com.universaldocumentstudio.app.domain.project.ProjectNameRejection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomProjectRepositoryTest {
    private val dao = FakeProjectDao()
    private var now = 1_000L
    private var nextId = 0
    private val repository = RoomProjectRepository(
        projectDao = dao,
        ioDispatcher = Dispatchers.Unconfined,
        clock = { now },
        idGenerator = { "project-${++nextId}" },
    )

    @Test
    fun `create normalizes the name and stores matching timestamps`() = runTest {
        now = 1_234L

        val created = repository.createProject("  Quarterly report  ")

        assertEquals("project-1", created.id)
        assertEquals("Quarterly report", created.name)
        assertEquals(1_234L, created.createdAtEpochMillis)
        assertEquals(1_234L, created.updatedAtEpochMillis)
        assertEquals(created, repository.getProject(created.id))
        assertEquals(listOf(created), repository.observeProjects().first())
        assertEquals(created, repository.observeProject(created.id).first())
    }

    @Test
    fun `create rejects blank and oversized names without writing`() = runTest {
        val blank = runCatching { repository.createProject("   ") }.exceptionOrNull()
        assertTrue(blank is InvalidProjectNameException)
        assertEquals(ProjectNameRejection.BLANK, (blank as InvalidProjectNameException).reason)

        val tooLong = runCatching { repository.createProject("a".repeat(121)) }.exceptionOrNull()
        assertTrue(tooLong is InvalidProjectNameException)
        assertEquals(ProjectNameRejection.TOO_LONG, (tooLong as InvalidProjectNameException).reason)

        assertTrue(repository.observeProjects().first().isEmpty())
    }

    @Test
    fun `observeProjects orders by most recently updated`() = runTest {
        now = 1_000L
        val first = repository.createProject("First")
        now = 2_000L
        val second = repository.createProject("Second")
        now = 3_000L
        repository.renameProject(first.id, "First renamed")

        assertEquals(listOf("First renamed", "Second"), repository.observeProjects().first().map { it.name })
        assertEquals(first.id, repository.observeProjects().first().first().id)
        assertEquals(second.id, repository.observeProjects().first().last().id)
    }

    @Test
    fun `rename updates the name and advances updatedAt`() = runTest {
        now = 1_000L
        val created = repository.createProject("Draft")
        now = 5_000L

        val renamed = repository.renameProject(created.id, "  Final  ")

        assertEquals("Final", renamed?.name)
        assertEquals(created.createdAtEpochMillis, renamed?.createdAtEpochMillis)
        assertEquals(5_000L, renamed?.updatedAtEpochMillis)
        assertEquals(renamed, repository.getProject(created.id))
    }

    @Test
    fun `rename returns null for a missing project`() = runTest {
        assertNull(repository.renameProject("missing", "Name"))
    }

    @Test
    fun `rename validates the new name even when the project is missing`() = runTest {
        val error = runCatching { repository.renameProject("missing", " ") }.exceptionOrNull()

        assertTrue(error is InvalidProjectNameException)
    }

    @Test
    fun `delete removes the project and reports whether it existed`() = runTest {
        val created = repository.createProject("Delete me")

        assertTrue(repository.deleteProject(created.id))
        assertFalse(repository.deleteProject(created.id))
        assertNull(repository.getProject(created.id))
        assertTrue(repository.observeProjects().first().isEmpty())
    }

    @Test
    fun `observeProject emits null for a missing project`() = runTest {
        assertNull(repository.observeProject("missing").first())
    }

    private class FakeProjectDao : ProjectDao {
        private val projects = MutableStateFlow<Map<String, ProjectEntity>>(emptyMap())

        override fun observeAll(): Flow<List<ProjectEntity>> = projects.map { entries ->
            entries.values.sortedWith(
                compareByDescending<ProjectEntity> { it.updatedAtEpochMillis }.thenBy { it.id },
            )
        }

        override fun observeById(id: String): Flow<ProjectEntity?> = projects.map { it[id] }

        override suspend fun findById(id: String): ProjectEntity? = projects.value[id]

        override suspend fun insert(project: ProjectEntity) {
            check(project.id !in projects.value) { "Duplicate id ${project.id}" }
            projects.update { it + (project.id to project) }
        }

        override suspend fun getAll(): List<ProjectEntity> = projects.value.values.sortedWith(
            compareByDescending<ProjectEntity> { it.updatedAtEpochMillis }.thenBy { it.id },
        )

        override suspend fun upsertAll(projects: List<ProjectEntity>) {
            this.projects.update { current ->
                current + projects.associateBy { it.id }
            }
        }

        override suspend fun deleteAll() {
            projects.value = emptyMap()
        }

        override suspend fun rename(id: String, name: String, updatedAtEpochMillis: Long): Int {
            val existing = projects.value[id] ?: return 0
            projects.update {
                it + (id to existing.copy(name = name, updatedAtEpochMillis = updatedAtEpochMillis))
            }
            return 1
        }

        override suspend fun delete(id: String): Int {
            if (id !in projects.value) return 0
            projects.update { it - id }
            return 1
        }
    }
}
