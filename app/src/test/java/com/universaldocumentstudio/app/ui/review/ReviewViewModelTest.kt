package com.universaldocumentstudio.app.ui.review

import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.review.ReviewField
import com.universaldocumentstudio.app.domain.review.ReviewFilter
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.review.ReviewItem
import com.universaldocumentstudio.app.domain.review.ReviewSession
import com.universaldocumentstudio.app.domain.review.ReviewSessionRepository
import com.universaldocumentstudio.app.domain.review.ReviewSessionSeed
import com.universaldocumentstudio.app.domain.review.ReviewSessionSource
import com.universaldocumentstudio.app.domain.review.ReviewSourcePreview
import com.universaldocumentstudio.app.domain.review.ReviewStatus
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class ReviewViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakeReviewSessionRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads an existing session and clears loading`() {
        repository.stored = session()

        val viewModel = viewModel()

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertEquals("session-1", state.session!!.sessionId)
    }

    @Test
    fun `missing session resolves to the empty state`() {
        val viewModel = viewModel()

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertNull(state.session)
    }

    @Test
    fun `load failure is reported and retry recovers`() {
        repository.failLoad = true
        val viewModel = viewModel()
        assertTrue(viewModel.state.value.loadFailed)
        assertFalse(viewModel.state.value.isLoading)

        repository.failLoad = false
        repository.stored = session()
        viewModel.retryLoad()

        val state = viewModel.state.value
        assertFalse(state.loadFailed)
        assertEquals("session-1", state.session!!.sessionId)
    }

    @Test
    fun `a correction updates state and autosaves immediately`() = runTest(dispatcher) {
        repository.stored = session()
        val viewModel = viewModel()

        viewModel.correctText("e1", "text", "world")

        val state = viewModel.state.value
        val field = state.session!!.find("e1")!!.fields.single()
        assertEquals("hello", field.originalValue)
        assertEquals("world", field.currentValue)
        assertEquals(ReviewStatus.CORRECTED, state.session.find("e1")!!.status)
        assertEquals(ReviewSaveStatus.SAVED, state.saveStatus)
        assertEquals("world", repository.stored!!.find("e1")!!.fields.single().currentValue)
    }

    @Test
    fun `a save failure keeps the correction and can be retried`() = runTest(dispatcher) {
        repository.stored = session()
        repository.failSave = true
        val viewModel = viewModel()

        viewModel.confirm("e1")

        assertEquals(ReviewStatus.CONFIRMED, viewModel.state.value.session!!.find("e1")!!.status)
        assertEquals(ReviewSaveStatus.FAILED, viewModel.state.value.saveStatus)

        repository.failSave = false
        viewModel.retrySave()

        assertEquals(ReviewSaveStatus.SAVED, viewModel.state.value.saveStatus)
        assertEquals(ReviewStatus.CONFIRMED, repository.stored!!.find("e1")!!.status)
    }

    @Test
    fun `no-op corrections never write`() = runTest(dispatcher) {
        repository.stored = session()
        val viewModel = viewModel()

        viewModel.correctText("e1", "text", "hello")
        viewModel.confirm("missing")

        assertEquals(0, repository.saveCount)
        assertEquals(ReviewSaveStatus.IDLE, viewModel.state.value.saveStatus)
    }

    @Test
    fun `filters and undo redo are reflected in state`() = runTest(dispatcher) {
        repository.stored = session()
        val viewModel = viewModel()

        viewModel.setFilter(ReviewFilter.NEEDS_REVIEW)
        assertEquals(ReviewFilter.NEEDS_REVIEW, viewModel.state.value.filter)

        viewModel.confirm("e1")
        assertTrue(viewModel.state.value.session!!.canUndo)

        viewModel.undo()
        assertEquals(ReviewStatus.UNREVIEWED, viewModel.state.value.session!!.find("e1")!!.status)
        assertTrue(viewModel.state.value.session!!.canRedo)

        viewModel.redo()
        assertEquals(ReviewStatus.CONFIRMED, viewModel.state.value.session!!.find("e1")!!.status)
        assertEquals(ReviewSaveStatus.SAVED, viewModel.state.value.saveStatus)
    }

    @Test
    fun `bootstraps a review session from stored extraction when no session is saved`() {
        val preview = preview()
        val source = FakeReviewSessionSource(
            seed = ReviewSessionSeed(session = session().copy(sessionId = "session-1"), sourcePreview = preview),
        )

        val viewModel = viewModel(source = source)

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertEquals("session-1", state.session!!.sessionId)
        assertEquals(preview, state.sourcePreview)
        assertEquals(ReviewSaveStatus.IDLE, state.saveStatus)
        assertEquals(0, repository.saveCount)
    }

    @Test
    fun `saved session wins over the stored seed but preview is still exposed`() {
        val saved = session().copy(sessionId = "session-1", documentTitle = "Saved review")
        repository.stored = saved
        val preview = preview()
        val source = FakeReviewSessionSource(
            seed = ReviewSessionSeed(
                session = session().copy(sessionId = "session-1", documentTitle = "Fresh seed"),
                sourcePreview = preview,
            ),
        )

        val viewModel = viewModel(source = source)

        assertEquals("Saved review", viewModel.state.value.session!!.documentTitle)
        assertEquals(preview, viewModel.state.value.sourcePreview)
    }

    @Test
    fun `seed failure reports load failure when no session is saved but keeps a saved session`() {
        val source = FakeReviewSessionSource(fail = true)
        val failing = viewModel(source = source)
        assertTrue(failing.state.value.loadFailed)
        assertFalse(failing.state.value.isLoading)
        assertNull(failing.state.value.session)

        repository.stored = session().copy(sessionId = "session-1")
        val recovered = viewModel(source = source)
        assertFalse(recovered.state.value.loadFailed)
        assertEquals("session-1", recovered.state.value.session!!.sessionId)
        assertNull(recovered.state.value.sourcePreview)
    }

    private fun preview(): ReviewSourcePreview = ReviewSourcePreview(
        sourceFile = null,
        sourceType = SourceType.PDF,
        pageSizes = listOf(PageSize(612.0, 792.0)),
        processedVariantAvailable = false,
    )

    private fun viewModel(source: ReviewSessionSource? = null): ReviewViewModel = ReviewViewModel(
        sessionId = "session-1",
        repository = repository,
        clock = { 1_000L },
        sessionSource = source,
    )

    private class FakeReviewSessionSource(
        private val seed: ReviewSessionSeed? = null,
        private val fail: Boolean = false,
    ) : ReviewSessionSource {
        override suspend fun loadSeed(sessionId: String): ReviewSessionSeed? {
            if (fail) throw IOException("seed failed")
            return seed
        }
    }

    private fun session(): ReviewSession = ReviewSession(
        sessionId = "session-1",
        documentId = "document",
        createdAtEpochMillis = 1L,
        items = listOf(
            ReviewItem(
                id = "e1",
                containerId = "section-1",
                pageIndex = 0,
                elementType = ElementType.PARAGRAPH,
                label = "paragraph: hello",
                provenance = ProvenanceState.RECOGNIZED,
                elementConfidence = reported(0.9),
                fields = listOf(
                    ReviewField(
                        fieldId = "text",
                        originalValue = "hello",
                        provenance = ProvenanceState.RECOGNIZED,
                        confidence = reported(0.9),
                    ),
                ),
            ),
        ),
    )

    private fun reported(value: Double): Confidence =
        Confidence.Reported(value, ConfidenceScale.PROBABILITY_0_1)

    private class FakeReviewSessionRepository : ReviewSessionRepository {
        var stored: ReviewSession? = null
        var failLoad = false
        var failSave = false
        var saveCount = 0

        override suspend fun load(sessionId: String): ReviewSession? {
            if (failLoad) throw IOException("read failed")
            return stored
        }

        override suspend fun save(session: ReviewSession) {
            saveCount += 1
            if (failSave) throw IOException("write failed")
            stored = session
        }

        override suspend fun delete(sessionId: String): Boolean {
            val existed = stored?.sessionId == sessionId
            if (existed) stored = null
            return existed
        }
    }
}
