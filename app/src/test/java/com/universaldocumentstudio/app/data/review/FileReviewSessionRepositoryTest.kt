package com.universaldocumentstudio.app.data.review

import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.review.ReviewField
import com.universaldocumentstudio.app.domain.review.ReviewItem
import com.universaldocumentstudio.app.domain.review.ReviewPersistenceException
import com.universaldocumentstudio.app.domain.review.ReviewPersistenceReason
import com.universaldocumentstudio.app.domain.review.ReviewSession
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileReviewSessionRepositoryTest {
    @Rule
    @JvmField
    val folder = TemporaryFolder()

    @Test
    fun `save then load round trips the session`() = runTest {
        val repository = repository()
        val session = session("session-1")

        repository.save(session)

        assertEquals(session, repository.load("session-1"))
    }

    @Test
    fun `loading a missing session returns null`() = runTest {
        assertNull(repository().load("absent"))
    }

    @Test
    fun `loading rejects unsafe session ids`() = runTest {
        val repository = repository()

        listOf("../escape", "a/b", "..", "", "x".repeat(101)).forEach { invalid ->
            val error = runCatching { repository.load(invalid) }.exceptionOrNull()
            assertTrue("Expected rejection for '$invalid'", error is ReviewPersistenceException)
            assertEquals(
                ReviewPersistenceReason.INVALID_SESSION_ID,
                (error as ReviewPersistenceException).reason,
            )
        }
    }

    @Test
    fun `oversized sessions are rejected before writing`() = runTest {
        val repository = repository(maxBytes = 16L)

        val error = runCatching { repository.save(session("session-1")) }.exceptionOrNull()

        assertTrue(error is ReviewPersistenceException)
        assertEquals(ReviewPersistenceReason.TOO_LARGE, (error as ReviewPersistenceException).reason)
        assertFalse(File(root(), "session-1.json").exists())
    }

    @Test
    fun `corrupt json raises a typed error`() = runTest {
        File(root().apply { mkdirs() }, "session-1.json").writeText("{not json")

        val error = runCatching { repository().load("session-1") }.exceptionOrNull()

        assertTrue(error is ReviewPersistenceException)
        assertEquals(ReviewPersistenceReason.CORRUPT, (error as ReviewPersistenceException).reason)
    }

    @Test
    fun `stored session id must match its storage key`() = runTest {
        val repository = repository()
        File(root().apply { mkdirs() }, "other.json")
            .writeText(ReviewSessionCodec.encode(session("session-1")))

        val error = runCatching { repository.load("other") }.exceptionOrNull()

        assertTrue(error is ReviewPersistenceException)
        assertEquals(ReviewPersistenceReason.CORRUPT, (error as ReviewPersistenceException).reason)
    }

    @Test
    fun `delete reports whether a session existed`() = runTest {
        val repository = repository()
        repository.save(session("session-1"))

        assertTrue(repository.delete("session-1"))
        assertFalse(repository.delete("session-1"))
        assertNull(repository.load("session-1"))
    }

    private fun repository(maxBytes: Long = FileReviewSessionRepository.DEFAULT_MAX_BYTES): FileReviewSessionRepository =
        FileReviewSessionRepository(
            rootDir = root(),
            ioDispatcher = Dispatchers.Unconfined,
            maxBytes = maxBytes,
        )

    private fun root(): File = File(folder.root, "review_sessions")

    private fun session(id: String): ReviewSession = ReviewSession(
        sessionId = id,
        documentId = "document",
        documentTitle = "Document",
        createdAtEpochMillis = 1L,
        items = listOf(
            ReviewItem(
                id = "element-1",
                containerId = "section-1",
                pageIndex = 0,
                elementType = ElementType.PARAGRAPH,
                label = "paragraph: hello",
                provenance = ProvenanceState.RECOGNIZED,
                elementConfidence = Confidence.Reported(0.9, ConfidenceScale.PROBABILITY_0_1),
                fields = listOf(
                    ReviewField(
                        fieldId = "text",
                        originalValue = "hello",
                        provenance = ProvenanceState.RECOGNIZED,
                        confidence = Confidence.Reported(0.9, ConfidenceScale.PROBABILITY_0_1),
                    ),
                ),
            ),
        ),
    )
}
