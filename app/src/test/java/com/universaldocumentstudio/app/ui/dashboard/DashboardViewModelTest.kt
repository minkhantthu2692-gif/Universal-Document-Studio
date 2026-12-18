package com.universaldocumentstudio.app.ui.dashboard

import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.intake.SourceStore
import com.universaldocumentstudio.app.domain.project.Project
import com.universaldocumentstudio.app.domain.project.ProjectRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `documents start loading until refreshed and empty registry succeeds`() {
        val store = FakeSourceStore()
        val viewModel = DashboardViewModel(store, FakeProjectRepository())

        assertTrue(viewModel.state.value.isLoadingDocuments)

        viewModel.refreshDocuments()

        val state = viewModel.state.value
        assertFalse(state.isLoadingDocuments)
        assertFalse(state.documentsLoadFailed)
        assertTrue(state.recentDocuments.isEmpty())
    }

    @Test
    fun `refresh shows newest three documents using id as a stable tie-break`() {
        val store = FakeSourceStore().apply {
            documents = listOf(
                source("a", "Oldest.pdf", 1_000L),
                source("d", "Tie-D.pdf", 3_000L),
                source("b", "Tie-B.pdf", 3_000L),
                source("c", "Newest.pdf", 4_000L),
            )
        }
        val viewModel = DashboardViewModel(store, FakeProjectRepository())

        viewModel.refreshDocuments()

        val state = viewModel.state.value
        assertEquals(
            listOf("Newest.pdf", "Tie-B.pdf", "Tie-D.pdf"),
            state.recentDocuments.map { it.displayName },
        )
        assertFalse(state.isLoadingDocuments)
        assertFalse(state.documentsLoadFailed)
    }

    @Test
    fun `document load failure is reported and retry recovers`() {
        val store = FakeSourceStore().apply { failList = true }
        val viewModel = DashboardViewModel(store, FakeProjectRepository())

        viewModel.refreshDocuments()
        assertTrue(viewModel.state.value.documentsLoadFailed)
        assertFalse(viewModel.state.value.isLoadingDocuments)

        store.failList = false
        store.documents = listOf(source("p1", "Report.pdf", 2_000L))
        viewModel.refreshDocuments()

        val state = viewModel.state.value
        assertFalse(state.documentsLoadFailed)
        assertFalse(state.isLoadingDocuments)
        assertEquals(listOf("Report.pdf"), state.recentDocuments.map { it.displayName })
    }

    @Test
    fun `newer document refresh cancels the previous load and ignores its stale result`() {
        val store = ControlledSourceStore()
        val viewModel = DashboardViewModel(store, FakeProjectRepository())

        viewModel.refreshDocuments()
        val firstRequest = store.requests.removeFirst()
        viewModel.refreshDocuments()
        val secondRequest = store.requests.removeFirst()

        assertEquals(1, store.cancelledRequests)
        firstRequest.complete(listOf(source("old", "Old.pdf", 1_000L)))
        secondRequest.complete(listOf(source("new", "New.pdf", 2_000L)))

        val state = viewModel.state.value
        assertEquals(listOf("New.pdf"), state.recentDocuments.map { it.displayName })
        assertFalse(state.isLoadingDocuments)
        assertFalse(state.documentsLoadFailed)
    }

    @Test
    fun `recent document selection honors limit and tie-break edge cases`() {
        val sources = listOf(
            source("b", "B.pdf", 100L),
            source("a", "A.pdf", 100L),
        )

        assertEquals(
            listOf("A.pdf", "B.pdf"),
            selectRecentDocuments(sources, limit = 2).map { it.displayName },
        )
        assertTrue(selectRecentDocuments(sources, limit = 0).isEmpty())
        assertTrue(selectRecentDocuments(sources, limit = -1).isEmpty())
        assertTrue(selectRecentDocuments(emptyList()).isEmpty())
    }

    @Test
    fun `projects observe repository and show newest three`() {
        val repository = FakeProjectRepository().apply {
            projects.value = listOf(
                project("a", "Old", 1_000L),
                project("d", "Tie-D", 3_000L),
                project("b", "Tie-B", 3_000L),
                project("c", "Newest", 4_000L),
            )
        }
        val viewModel = DashboardViewModel(FakeSourceStore(), repository)

        val state = viewModel.state.value
        assertFalse(state.isLoadingProjects)
        assertFalse(state.projectsLoadFailed)
        assertEquals(
            listOf("Newest", "Tie-B", "Tie-D"),
            state.recentProjects.map { it.name },
        )
    }

    @Test
    fun `project load failure is reported and retry recovers`() {
        val repository = FakeProjectRepository().apply { failReads = true }
        val viewModel = DashboardViewModel(FakeSourceStore(), repository)

        assertTrue(viewModel.state.value.projectsLoadFailed)
        assertFalse(viewModel.state.value.isLoadingProjects)

        repository.failReads = false
        repository.projects.value = listOf(project("p1", "Report", 2_000L))
        viewModel.retryProjects()

        val state = viewModel.state.value
        assertFalse(state.projectsLoadFailed)
        assertFalse(state.isLoadingProjects)
        assertEquals(listOf("Report"), state.recentProjects.map { it.name })
    }

    @Test
    fun `project updates propagate and selection honors limit edge cases`() {
        val repository = FakeProjectRepository()
        val viewModel = DashboardViewModel(FakeSourceStore(), repository)

        repository.projects.value = listOf(project("p1", "Draft", 1_000L))
        assertEquals(listOf("Draft"), viewModel.state.value.recentProjects.map { it.name })

        repository.projects.value = emptyList()
        assertTrue(viewModel.state.value.recentProjects.isEmpty())
        assertFalse(viewModel.state.value.isLoadingProjects)

        val projects = listOf(project("b", "B", 100L), project("a", "A", 100L))
        assertEquals(listOf("A", "B"), selectRecentProjects(projects, limit = 2).map { it.name })
        assertTrue(selectRecentProjects(projects, limit = 0).isEmpty())
        assertTrue(selectRecentProjects(emptyList()).isEmpty())
    }

    private fun source(id: String, name: String, importedAt: Long): SourceRegistration =
        SourceRegistration(
            id = id,
            displayName = name,
            mimeType = "application/pdf",
            declaredMimeType = "application/pdf",
            declaredMimeMatched = true,
            format = SourceFormat.PDF,
            sizeBytes = 1_024L,
            sha256 = "6b86b273ff34fce19d6b804eff5a3f5747ada4eaa22f1d49c01e52ddb7875b4b",
            importedAtEpochMillis = importedAt,
            storageRelativePath = "$id/original.pdf",
        )

    private fun project(id: String, name: String, updatedAt: Long): Project = Project(
        id = id,
        name = name,
        createdAtEpochMillis = updatedAt,
        updatedAtEpochMillis = updatedAt,
    )

    private class FakeSourceStore : SourceStore {
        var documents: List<SourceRegistration> = emptyList()
        var failList = false

        override suspend fun list(): List<SourceRegistration> {
            if (failList) throw IOException("read failed")
            return documents
        }

        override suspend fun find(id: String): SourceRegistration? =
            documents.firstOrNull { it.id == id }

        override suspend fun add(registration: SourceRegistration) {
            documents = documents.filterNot { it.id == registration.id } + registration
        }
    }

    private class ControlledSourceStore : SourceStore {
        val requests = ArrayDeque<CompletableDeferred<List<SourceRegistration>>>()
        var cancelledRequests = 0

        override suspend fun list(): List<SourceRegistration> {
            val request = CompletableDeferred<List<SourceRegistration>>()
            requests.addLast(request)
            return try {
                request.await()
            } catch (error: CancellationException) {
                cancelledRequests += 1
                throw error
            }
        }

        override suspend fun find(id: String): SourceRegistration? = null

        override suspend fun add(registration: SourceRegistration) = Unit
    }

    private class FakeProjectRepository : ProjectRepository {
        val projects = MutableStateFlow<List<Project>>(emptyList())
        var failReads = false

        override fun observeProjects(): Flow<List<Project>> =
            if (failReads) {
                flow { throw IOException("read failed") }
            } else {
                projects
            }

        override fun observeProject(id: String): Flow<Project?> =
            projects.let { all -> flow { all.collect { list -> emit(list.firstOrNull { it.id == id }) } } }

        override suspend fun getProject(id: String): Project? =
            projects.value.firstOrNull { it.id == id }

        override suspend fun createProject(name: String): Project =
            throw UnsupportedOperationException("not used in DashboardViewModelTest")

        override suspend fun renameProject(id: String, name: String): Project? =
            throw UnsupportedOperationException("not used in DashboardViewModelTest")

        override suspend fun deleteProject(id: String): Boolean =
            throw UnsupportedOperationException("not used in DashboardViewModelTest")
    }
}
