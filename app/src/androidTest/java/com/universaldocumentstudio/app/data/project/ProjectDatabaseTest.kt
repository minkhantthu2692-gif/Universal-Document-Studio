package com.universaldocumentstudio.app.data.project

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.project.InvalidProjectNameException
import com.universaldocumentstudio.app.domain.project.ProjectNameRejection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectDatabaseTest {
    private lateinit var database: StudioDatabase
    private lateinit var repository: RoomProjectRepository
    private var now = 1_000L
    private var nextId = 0

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            StudioDatabase::class.java,
        ).build()
        repository = RoomProjectRepository(
            projectDao = database.projectDao(),
            ioDispatcher = Dispatchers.Unconfined,
            clock = { now },
            idGenerator = { "project-${++nextId}" },
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun createPersistsProjectAcrossQueries() = runBlocking {
        val created = repository.createProject("Report")

        assertEquals(created, repository.getProject(created.id))
        assertEquals(listOf(created), repository.observeProjects().first())
        assertEquals(created, repository.observeProject(created.id).first())
    }

    @Test
    fun projectsAreOrderedByMostRecentUpdate() = runBlocking {
        now = 1_000L
        val first = repository.createProject("First")
        now = 2_000L
        repository.createProject("Second")
        now = 3_000L
        repository.renameProject(first.id, "First renamed")

        assertEquals(
            listOf("First renamed", "Second"),
            repository.observeProjects().first().map { it.name },
        )
    }

    @Test
    fun renamePersistsAndDeleteRemoves() = runBlocking {
        val created = repository.createProject("Draft")
        now = 4_000L

        val renamed = repository.renameProject(created.id, "Final")

        assertEquals("Final", renamed?.name)
        assertEquals(4_000L, repository.getProject(created.id)?.updatedAtEpochMillis)
        assertTrue(repository.deleteProject(created.id))
        assertFalse(repository.deleteProject(created.id))
        assertNull(repository.getProject(created.id))
    }

    @Test
    fun invalidNameIsRejectedBeforeWriting() = runBlocking {
        val error = runCatching { repository.createProject("   ") }.exceptionOrNull()

        assertTrue(error is InvalidProjectNameException)
        assertEquals(ProjectNameRejection.BLANK, (error as InvalidProjectNameException).reason)
        assertTrue(repository.observeProjects().first().isEmpty())
    }
}
