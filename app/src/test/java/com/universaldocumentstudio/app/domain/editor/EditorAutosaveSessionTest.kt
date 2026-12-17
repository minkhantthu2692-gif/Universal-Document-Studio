package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.data.editor.FileEditorDraftRepository
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private data class TestEditorState(val label: String)

@OptIn(ExperimentalCoroutinesApi::class)
class EditorAutosaveSessionTest {
    @Rule
    @JvmField
    val folder = TemporaryFolder()

    @Test
    fun `missing draft keeps the initial state and stays clean`() = runTest {
        val repository = FakeDraftRepository()
        val session = session(repo = repository, initial = "initial")
        testScheduler.runCurrent()

        val state = session.state.value
        assertEquals("initial", state.state.label)
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertNull(state.loadFailure)
        assertEquals(EditorSaveStatus.IDLE, state.saveStatus)
        assertFalse(state.isDirty)
        assertNull(state.savedRevision)
        assertNull(state.savedAtEpochMillis)
        assertEquals(0, repository.saveCount)
        assertFalse(session.undo())
        assertFalse(session.redo())
    }

    @Test
    fun `stored draft is recovered with its revision and save time`() = runTest {
        val repository = FakeDraftRepository()
        repository.stored = draft("draft-1", revision = 3L, savedAt = 1234L, title = "Recovered")
        val session = session(repo = repository, initial = "initial")
        testScheduler.runCurrent()

        val state = session.state.value
        assertEquals("Recovered", state.state.label)
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertEquals(EditorSaveStatus.SAVED, state.saveStatus)
        assertEquals(3L, state.savedRevision)
        assertEquals(1234L, state.savedAtEpochMillis)
        assertFalse(state.isDirty)
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)
        assertFalse(session.undo())
    }

    @Test
    fun `load failures keep the initial state and retry recovers`() = runTest {
        val repository = FakeDraftRepository()
        repository.failLoad = true
        repository.failLoadReason = EditorDraftPersistenceReason.CORRUPT
        val session = session(repo = repository, initial = "initial")
        testScheduler.runCurrent()

        assertTrue(session.state.value.loadFailed)
        assertEquals(EditorDraftPersistenceReason.CORRUPT, session.state.value.loadFailure)
        assertEquals("initial", session.state.value.state.label)
        assertEquals(1, repository.loadCount)

        repository.failLoadReason = EditorDraftPersistenceReason.TOO_LARGE
        session.retryRecovery()
        testScheduler.runCurrent()
        assertTrue(session.state.value.loadFailed)
        assertEquals(EditorDraftPersistenceReason.TOO_LARGE, session.state.value.loadFailure)

        repository.failLoad = false
        repository.stored = draft("draft-1", revision = 2L, title = "After retry")
        session.retryRecovery()
        testScheduler.runCurrent()
        assertFalse(session.state.value.loadFailed)
        assertEquals("After retry", session.state.value.state.label)
        assertEquals(EditorSaveStatus.SAVED, session.state.value.saveStatus)
    }

    @Test
    fun `decode failures map to corrupt and availability races are rejected`() = runTest {
        val repository = FakeDraftRepository()
        repository.stored = draft("draft-1", revision = 1L, title = "Stored")
        val failing = EditorAutosaveSession(
            draftId = "draft-1",
            initialState = TestEditorState("initial"),
            repository = repository,
            scope = this,
            encode = ::testDocument,
            decode = { error("cannot decode this draft") },
            clock = { 1_000L },
            saveDelayMillis = 500L,
            workDispatcher = Dispatchers.Unconfined,
        )
        testScheduler.runCurrent()
        assertTrue(failing.state.value.loadFailed)
        assertEquals(EditorDraftPersistenceReason.CORRUPT, failing.state.value.loadFailure)
        assertEquals("initial", failing.state.value.state.label)

        val loadingRepository = FakeDraftRepository().apply { loadGate = CompletableDeferred() }
        val loading = session(repo = loadingRepository, initial = "initial")
        testScheduler.runCurrent()
        assertTrue(loading.state.value.isLoading)
        assertFalse(loading.update(TestEditorState("blocked")))
        assertEquals("initial", loading.state.value.state.label)
        loadingRepository.loadGate?.complete(Unit)
        testScheduler.runCurrent()
        assertFalse(loading.state.value.isLoading)
    }

    @Test
    fun `rapid edits debounce into one save with the latest state`() = runTest {
        val repository = FakeDraftRepository()
        var now = 1_000L
        val session = session(repo = repository, initial = "initial", clock = { now })
        testScheduler.runCurrent()

        assertTrue(session.update(TestEditorState("A")))
        assertEquals(EditorSaveStatus.PENDING, session.state.value.saveStatus)
        assertTrue(session.state.value.isDirty)

        testScheduler.advanceTimeBy(300L)
        testScheduler.runCurrent()
        now = 1_300L
        assertTrue(session.update(TestEditorState("B")))
        testScheduler.advanceTimeBy(300L)
        testScheduler.runCurrent()
        assertEquals(0, repository.saveCount)

        testScheduler.advanceTimeBy(201L)
        testScheduler.runCurrent()
        assertEquals(1, repository.saveCount)
        assertEquals("B", repository.stored?.document?.title)
        assertEquals(1L, repository.stored?.revision)
        assertEquals(1_300L, repository.stored?.savedAtEpochMillis)
        assertEquals(EditorSaveStatus.SAVED, session.state.value.saveStatus)
        assertEquals(1L, session.state.value.savedRevision)
        assertEquals(1_300L, session.state.value.savedAtEpochMillis)
        assertFalse(session.state.value.isDirty)

        testScheduler.advanceTimeBy(1_000L)
        testScheduler.runCurrent()
        assertEquals(1, repository.saveCount)
    }

    @Test
    fun `typing coalescing merges steps and undo redo still work`() = runTest {
        val repository = FakeDraftRepository()
        val session = session(repo = repository, initial = "")
        testScheduler.runCurrent()

        assertTrue(session.update(TestEditorState("a"), coalesceKey = "typing", timestampMillis = 10L))
        assertTrue(session.update(TestEditorState("ab"), coalesceKey = "typing", timestampMillis = 20L))
        assertTrue(session.update(TestEditorState("abc"), coalesceKey = "typing", timestampMillis = 30L))
        assertEquals("abc", session.state.value.state.label)

        assertTrue(session.undo())
        assertEquals("", session.state.value.state.label)
        assertTrue(session.state.value.canRedo)
        assertTrue(session.redo())
        assertEquals("abc", session.state.value.state.label)

        assertTrue(session.update(TestEditorState("abcd"), coalesceKey = "typing", timestampMillis = 781L))
        assertTrue(session.undo())
        assertEquals("abc", session.state.value.state.label)
        assertTrue(session.redo())
        assertEquals("abcd", session.state.value.state.label)
        testScheduler.advanceUntilIdle()
    }

    @Test
    fun `undo back to the saved state cancels the pending save and clears dirty`() = runTest {
        val repository = FakeDraftRepository()
        val session = session(repo = repository, initial = "base")
        testScheduler.runCurrent()

        assertTrue(session.update(TestEditorState("one")))
        testScheduler.advanceTimeBy(501L)
        testScheduler.runCurrent()
        assertEquals(1, repository.saveCount)
        assertEquals(EditorSaveStatus.SAVED, session.state.value.saveStatus)

        assertTrue(session.update(TestEditorState("two")))
        assertEquals(EditorSaveStatus.PENDING, session.state.value.saveStatus)
        assertTrue(session.undo())
        assertEquals("one", session.state.value.state.label)
        assertEquals(EditorSaveStatus.SAVED, session.state.value.saveStatus)
        assertFalse(session.state.value.isDirty)

        testScheduler.advanceTimeBy(1_000L)
        testScheduler.runCurrent()
        assertEquals(1, repository.saveCount)

        assertTrue(session.redo())
        assertEquals("two", session.state.value.state.label)
        testScheduler.advanceTimeBy(501L)
        testScheduler.runCurrent()
        assertEquals(2, repository.saveCount)
        assertEquals(2L, repository.stored?.revision)
        assertEquals("two", repository.stored?.document?.title)
    }

    @Test
    fun `a failed save keeps the edit and retry saves it`() = runTest {
        val repository = FakeDraftRepository()
        val session = session(repo = repository, initial = "initial")
        testScheduler.runCurrent()
        repository.failSave = true

        assertTrue(session.update(TestEditorState("edited")))
        testScheduler.advanceTimeBy(501L)
        testScheduler.runCurrent()

        assertEquals(EditorSaveStatus.FAILED, session.state.value.saveStatus)
        assertTrue(session.state.value.isDirty)
        assertEquals("edited", session.state.value.state.label)
        assertNull(repository.stored)

        repository.failSave = false
        session.retrySave()
        testScheduler.runCurrent()

        assertEquals(EditorSaveStatus.SAVED, session.state.value.saveStatus)
        assertFalse(session.state.value.isDirty)
        assertEquals(1L, session.state.value.savedRevision)
        assertEquals("edited", repository.stored?.document?.title)
        assertEquals(2, repository.saveCount)
    }

    @Test
    fun `reset clears history and autosaves the replacement`() = runTest {
        val repository = FakeDraftRepository()
        val session = session(repo = repository, initial = "")
        testScheduler.runCurrent()

        assertTrue(session.update(TestEditorState("a")))
        assertTrue(session.update(TestEditorState("b")))
        assertTrue(session.reset(TestEditorState("fresh")))
        assertFalse(session.state.value.canUndo)
        assertFalse(session.state.value.canRedo)
        assertEquals("fresh", session.state.value.state.label)

        session.flush()
        assertEquals(EditorSaveStatus.SAVED, session.state.value.saveStatus)
        assertEquals("fresh", repository.stored?.document?.title)
        assertEquals(1, repository.saveCount)
    }

    @Test
    fun `flush saves before the debounce and later debounce does not save again`() = runTest {
        val repository = FakeDraftRepository()
        val session = session(repo = repository, initial = "initial")
        testScheduler.runCurrent()

        assertTrue(session.update(TestEditorState("edited")))
        session.flush()
        assertEquals(1, repository.saveCount)
        assertEquals(EditorSaveStatus.SAVED, session.state.value.saveStatus)

        testScheduler.advanceTimeBy(1_000L)
        testScheduler.runCurrent()
        assertEquals(1, repository.saveCount)

        session.flush()
        assertEquals(1, repository.saveCount)
    }

    @Test
    fun `cancelling the scope stops a debounced save without a failure`() = runTest {
        val repository = FakeDraftRepository()
        val separateScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val session = EditorAutosaveSession(
            draftId = "draft-1",
            initialState = TestEditorState("initial"),
            repository = repository,
            scope = separateScope,
            encode = ::testDocument,
            decode = { TestEditorState(it.title) },
            clock = { 1_000L },
            saveDelayMillis = 500L,
            workDispatcher = Dispatchers.Unconfined,
        )
        testScheduler.runCurrent()
        assertTrue(session.update(TestEditorState("pending")))

        separateScope.cancel()
        testScheduler.advanceTimeBy(1_000L)

        assertEquals(0, repository.saveCount)
        assertNull(repository.stored)
        assertEquals(EditorSaveStatus.PENDING, session.state.value.saveStatus)
    }

    @Test
    fun `a stale save completion cannot mark newer state saved`() = runTest {
        val repository = FakeDraftRepository()
        val firstGate = CompletableDeferred<Unit>()
        repository.saveGate = firstGate
        repository.nonCancellableSaveGate = true
        val session = session(repo = repository, initial = "initial")
        testScheduler.runCurrent()

        assertTrue(session.update(TestEditorState("A")))
        testScheduler.advanceTimeBy(501L)
        testScheduler.runCurrent()
        assertEquals(EditorSaveStatus.SAVING, session.state.value.saveStatus)
        assertEquals(1, repository.saveCount)

        assertTrue(session.update(TestEditorState("B")))
        assertEquals(EditorSaveStatus.PENDING, session.state.value.saveStatus)
        repository.saveGate = null
        firstGate.complete(Unit)
        testScheduler.runCurrent()

        assertEquals("B", session.state.value.state.label)
        assertEquals(EditorSaveStatus.PENDING, session.state.value.saveStatus)
        assertTrue(session.state.value.isDirty)

        testScheduler.advanceTimeBy(501L)
        testScheduler.runCurrent()

        assertEquals(EditorSaveStatus.SAVED, session.state.value.saveStatus)
        assertFalse(session.state.value.isDirty)
        assertEquals("B", repository.stored?.document?.title)
        assertEquals("B", session.state.value.state.label)
    }

    @Test
    fun `file-backed session recovers after a simulated process restart`() = runTest {
        val rootDir = File(folder.root, "editor_drafts")
        val firstRepository = FileEditorDraftRepository(rootDir, ioDispatcher = Dispatchers.Unconfined)
        val first = EditorAutosaveSession(
            draftId = "draft-1",
            initialState = TestEditorState("initial"),
            repository = firstRepository,
            scope = this,
            encode = ::testDocument,
            decode = { TestEditorState(it.title) },
            clock = { 2_000L },
            saveDelayMillis = 500L,
            workDispatcher = Dispatchers.Unconfined,
        )
        testScheduler.runCurrent()
        assertTrue(first.update(TestEditorState("First")))
        first.flush()
        assertTrue(File(rootDir, "draft-1.json").exists())

        val secondRepository = FileEditorDraftRepository(rootDir, ioDispatcher = Dispatchers.Unconfined)
        val second = EditorAutosaveSession(
            draftId = "draft-1",
            initialState = TestEditorState("fresh"),
            repository = secondRepository,
            scope = this,
            encode = ::testDocument,
            decode = { TestEditorState(it.title) },
            clock = { 3_000L },
            saveDelayMillis = 500L,
            workDispatcher = Dispatchers.Unconfined,
        )
        testScheduler.runCurrent()

        assertEquals("First", second.state.value.state.label)
        assertEquals(EditorSaveStatus.SAVED, second.state.value.saveStatus)
        assertEquals(1L, second.state.value.savedRevision)
        assertEquals(2_000L, second.state.value.savedAtEpochMillis)
        assertFalse(second.state.value.canUndo)

        assertTrue(second.update(TestEditorState("Second")))
        second.flush()
        assertEquals(2L, second.state.value.savedRevision)
        assertEquals(3_000L, second.state.value.savedAtEpochMillis)
        assertEquals(listOf("draft-1.json"), rootDir.list()?.toList())

        val thirdRepository = FileEditorDraftRepository(rootDir, ioDispatcher = Dispatchers.Unconfined)
        val third = EditorAutosaveSession(
            draftId = "draft-1",
            initialState = TestEditorState("fresh"),
            repository = thirdRepository,
            scope = this,
            encode = ::testDocument,
            decode = { TestEditorState(it.title) },
            clock = { 4_000L },
            saveDelayMillis = 500L,
            workDispatcher = Dispatchers.Unconfined,
        )
        testScheduler.runCurrent()
        assertEquals("Second", third.state.value.state.label)
        assertEquals(2L, third.state.value.savedRevision)
        assertEquals(3_000L, third.state.value.savedAtEpochMillis)
    }

    private fun TestScope.session(
        repo: FakeDraftRepository,
        initial: String,
        clock: () -> Long = { 1_000L },
    ): EditorAutosaveSession<TestEditorState> = EditorAutosaveSession(
        draftId = "draft-1",
        initialState = TestEditorState(initial),
        repository = repo,
        scope = this,
        encode = ::testDocument,
        decode = { TestEditorState(it.title) },
        clock = clock,
        saveDelayMillis = 500L,
        workDispatcher = Dispatchers.Unconfined,
    )

    private fun draft(
        id: String,
        revision: Long,
        title: String,
        savedAt: Long = 1_000L,
    ): EditorDraft = EditorDraft(
        draftId = id,
        revision = revision,
        savedAtEpochMillis = savedAt,
        document = testDocument(TestEditorState(title)),
    )

    private class FakeDraftRepository : EditorDraftRepository {
        var stored: EditorDraft? = null
        var failLoad = false
        var failLoadReason = EditorDraftPersistenceReason.CORRUPT
        var failSave = false
        var saveCount = 0
        var loadCount = 0
        var loadGate: CompletableDeferred<Unit>? = null
        var saveGate: CompletableDeferred<Unit>? = null
        var nonCancellableSaveGate = false

        override suspend fun load(draftId: String): EditorDraft? {
            loadCount += 1
            loadGate?.let { gate -> gate.await() }
            if (failLoad) {
                throw EditorDraftPersistenceException(failLoadReason, "load failed")
            }
            return stored
        }

        override suspend fun save(draft: EditorDraft) {
            saveCount += 1
            val gate = saveGate
            if (gate != null) {
                if (nonCancellableSaveGate) {
                    withContext(NonCancellable) { gate.await() }
                } else {
                    gate.await()
                }
            }
            if (failSave) {
                throw EditorDraftPersistenceException(EditorDraftPersistenceReason.IO, "save failed")
            }
            stored = draft
        }

        override suspend fun delete(draftId: String): Boolean {
            val existed = stored?.draftId == draftId
            if (existed) stored = null
            return existed
        }
    }
}

private fun testDocument(state: TestEditorState): DocumentIr = DocumentIr(
    documentId = "doc-1",
    title = state.label,
    sourceInfo = SourceInfo(sourceType = SourceType.TEXT, displayName = "sample.txt"),
    revisionInfo = RevisionInfo(revisionId = "rev-1", createdAtEpochMillis = 1_000L),
)
