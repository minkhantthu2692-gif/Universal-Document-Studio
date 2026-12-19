package com.universaldocumentstudio.app.ui.projects

import com.universaldocumentstudio.app.domain.project.Project
import com.universaldocumentstudio.app.domain.project.ProjectNameRejection
import com.universaldocumentstudio.app.domain.project.ProjectNames
import com.universaldocumentstudio.app.domain.project.ProjectRepository
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakeProjectRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `observes existing projects and stops loading`() {
        repository.projects.value = listOf(project("p1", "Report"))

        val viewModel = ProjectsViewModel(repository)

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertEquals(listOf("Report"), state.projects.map { it.name })
    }

    @Test
    fun `create normalizes the name and closes the dialog`() = runTest(dispatcher) {
        val viewModel = ProjectsViewModel(repository)

        viewModel.openCreateDialog()
        assertTrue(viewModel.state.value.dialog is ProjectDialog.Create)

        viewModel.onNameChange("  Quarterly report  ")
        viewModel.confirmName()

        val state = viewModel.state.value
        assertEquals(ProjectDialog.None, state.dialog)
        assertEquals("Quarterly report", repository.projects.value.single().name)
        assertEquals(listOf("Quarterly report"), state.projects.map { it.name })
        assertFalse(state.actionFailed)
    }

    @Test
    fun `blank name shows a validation error and never writes`() = runTest(dispatcher) {
        val viewModel = ProjectsViewModel(repository)

        viewModel.openCreateDialog()
        viewModel.onNameChange("   ")
        viewModel.confirmName()

        val state = viewModel.state.value
        assertEquals(ProjectNameRejection.BLANK, state.nameError)
        assertTrue(state.dialog is ProjectDialog.Create)
        assertTrue(repository.projects.value.isEmpty())
    }

    @Test
    fun `oversized name is rejected before persistence`() = runTest(dispatcher) {
        val viewModel = ProjectsViewModel(repository)

        viewModel.openCreateDialog()
        viewModel.onNameChange("a".repeat(ProjectNames.MAX_LENGTH + 1))
        viewModel.confirmName()

        assertEquals(ProjectNameRejection.TOO_LONG, viewModel.state.value.nameError)
        assertTrue(repository.projects.value.isEmpty())
    }

    @Test
    fun `rename dialog prefills the current name and saves changes`() = runTest(dispatcher) {
        repository.projects.value = listOf(project("p1", "Draft"))
        val viewModel = ProjectsViewModel(repository)

        viewModel.openRenameDialog("p1")
        assertEquals("Draft", viewModel.state.value.nameInput)

        viewModel.onNameChange("Final")
        viewModel.confirmName()

        val state = viewModel.state.value
        assertEquals(ProjectDialog.None, state.dialog)
        assertEquals("Final", repository.projects.value.single().name)
    }

    @Test
    fun `delete requires confirmation and removes the project`() = runTest(dispatcher) {
        repository.projects.value = listOf(project("p1", "Draft"))
        val viewModel = ProjectsViewModel(repository)

        viewModel.openDeleteDialog("p1")
        assertTrue(viewModel.state.value.dialog is ProjectDialog.Delete)

        viewModel.confirmDelete()

        assertEquals(ProjectDialog.None, viewModel.state.value.dialog)
        assertTrue(repository.projects.value.isEmpty())
    }

    @Test
    fun `dismissing a dialog clears input without writing`() = runTest(dispatcher) {
        val viewModel = ProjectsViewModel(repository)

        viewModel.openCreateDialog()
        viewModel.onNameChange("Ignored")
        viewModel.dismissDialog()

        val state = viewModel.state.value
        assertEquals(ProjectDialog.None, state.dialog)
        assertEquals("", state.nameInput)
        assertTrue(repository.projects.value.isEmpty())
    }

    @Test
    fun `load failure is reported and retry recovers`() = runTest(dispatcher) {
        repository.failReads = true
        val viewModel = ProjectsViewModel(repository)

        assertTrue(viewModel.state.value.loadFailed)
        assertFalse(viewModel.state.value.isLoading)

        repository.failReads = false
        repository.projects.value = listOf(project("p1", "Report"))
        viewModel.retry()

        val state = viewModel.state.value
        assertFalse(state.loadFailed)
        assertEquals(listOf("Report"), state.projects.map { it.name })
    }

    @Test
    fun `live name validation matches domain rules and tracks edits`() = runTest(dispatcher) {
        assertNull(projectNameRejection("Quarterly report"))
        assertNull(projectNameRejection("  နှစ်စဉ်အစီရင်ခံစာ  "))
        assertEquals(ProjectNameRejection.BLANK, projectNameRejection("   "))
        assertEquals(
            ProjectNameRejection.TOO_LONG,
            projectNameRejection("a".repeat(ProjectNames.MAX_LENGTH + 1)),
        )

        val viewModel = ProjectsViewModel(repository)
        viewModel.openCreateDialog()
        assertFalse(viewModel.state.value.nameTouched)

        viewModel.onNameChange("   ")
        assertTrue(viewModel.state.value.nameTouched)
        viewModel.confirmName()

        assertEquals(ProjectNameRejection.BLANK, viewModel.state.value.nameError)
        assertEquals("   ", viewModel.state.value.nameInput)
        assertTrue(repository.projects.value.isEmpty())
    }

    @Test
    fun `delete failure keeps the dialog open and reports it`() = runTest(dispatcher) {
        repository.projects.value = listOf(project("p1", "Draft"))
        repository.failWrites = true
        val viewModel = ProjectsViewModel(repository)

        viewModel.openDeleteDialog("p1")
        viewModel.confirmDelete()

        val state = viewModel.state.value
        assertTrue(state.dialog is ProjectDialog.Delete)
        assertTrue(state.actionFailed)
        assertFalse(state.isSaving)
        assertEquals(1, repository.projects.value.size)
    }

    @Test
    fun `write failure keeps the dialog open and reports it`() = runTest(dispatcher) {
        repository.failWrites = true
        val viewModel = ProjectsViewModel(repository)

        viewModel.openCreateDialog()
        viewModel.onNameChange("Report")
        viewModel.confirmName()

        val state = viewModel.state.value
        assertTrue(state.dialog is ProjectDialog.Create)
        assertTrue(state.actionFailed)
        assertFalse(state.isSaving)
        assertEquals("Report", state.nameInput)
        assertTrue(repository.projects.value.isEmpty())
    }

    @Test
    fun `unknown project ids do not open rename or delete dialogs`() {
        val viewModel = ProjectsViewModel(repository)

        viewModel.openRenameDialog("missing")
        viewModel.openDeleteDialog("missing")

        assertEquals(ProjectDialog.None, viewModel.state.value.dialog)
        assertNull(viewModel.state.value.nameError)
    }

    private fun project(id: String, name: String): Project = Project(
        id = id,
        name = name,
        createdAtEpochMillis = 1_000L,
        updatedAtEpochMillis = 1_000L,
    )

    private class FakeProjectRepository : ProjectRepository {
        val projects = MutableStateFlow<List<Project>>(emptyList())
        var failReads = false
        var failWrites = false
        private var sequence = 0
        private var now = 1_000L

        override fun observeProjects(): Flow<List<Project>> =
            if (failReads) {
                flow { throw IOException("read failed") }
            } else {
                projects.map { it.sortedByDescending(Project::updatedAtEpochMillis) }
            }

        override fun observeProject(id: String): Flow<Project?> =
            projects.map { all -> all.firstOrNull { it.id == id } }

        override suspend fun getProject(id: String): Project? =
            projects.value.firstOrNull { it.id == id }

        override suspend fun createProject(name: String): Project {
            if (failWrites) throw IOException("write failed")
            val normalized = ProjectNames.normalize(name)
            now += 1_000L
            val created = Project(
                id = "p${++sequence}",
                name = normalized,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
            )
            projects.update { it + created }
            return created
        }

        override suspend fun renameProject(id: String, name: String): Project? {
            if (failWrites) throw IOException("write failed")
            val existing = projects.value.firstOrNull { it.id == id } ?: return null
            val normalized = ProjectNames.normalize(name)
            now += 1_000L
            val renamed = existing.copy(name = normalized, updatedAtEpochMillis = now)
            projects.update { all -> all.map { if (it.id == id) renamed else it } }
            return renamed
        }

        override suspend fun deleteProject(id: String): Boolean {
            if (failWrites) throw IOException("write failed")
            if (projects.value.none { it.id == id }) return false
            projects.update { all -> all.filterNot { it.id == id } }
            return true
        }
    }
}
