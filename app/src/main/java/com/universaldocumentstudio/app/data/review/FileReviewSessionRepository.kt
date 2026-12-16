package com.universaldocumentstudio.app.data.review

import com.universaldocumentstudio.app.domain.review.ReviewPersistenceException
import com.universaldocumentstudio.app.domain.review.ReviewPersistenceReason
import com.universaldocumentstudio.app.domain.review.ReviewSession
import com.universaldocumentstudio.app.domain.review.ReviewSessionRepository
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/**
 * Atomic, app-private JSON storage for review sessions.
 *
 * Each save writes a temporary sibling, syncs it, then replaces the target. A failed write leaves the
 * previous session intact. Session ids are restricted to a safe file-name alphabet, input is bounded
 * and corrupt data raises a typed error instead of being silently discarded.
 */
class FileReviewSessionRepository(
    private val rootDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) : ReviewSessionRepository {
    override suspend fun load(sessionId: String): ReviewSession? = withContext(ioDispatcher) {
        val file = fileFor(sessionId)
        if (!file.exists()) return@withContext null
        if (file.length() > maxBytes) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.TOO_LARGE,
                "Review session exceeds $maxBytes bytes",
            )
        }
        val text = try {
            file.readText(Charsets.UTF_8)
        } catch (error: IOException) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.IO,
                "Could not read review session",
                error,
            )
        }
        val session = try {
            ReviewSessionCodec.decode(text)
        } catch (error: SerializationException) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.CORRUPT,
                "Review session is not valid JSON",
                error,
            )
        } catch (error: IllegalArgumentException) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.CORRUPT,
                "Review session is structurally invalid",
                error,
            )
        }
        if (session.sessionId != sessionId) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.CORRUPT,
                "Review session id does not match its storage key",
            )
        }
        session
    }

    override suspend fun save(session: ReviewSession): Unit = withContext(ioDispatcher) {
        val target = fileFor(session.sessionId)
        val bytes = ReviewSessionCodec.encode(session).toByteArray(Charsets.UTF_8)
        if (bytes.size > maxBytes) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.TOO_LARGE,
                "Review session exceeds $maxBytes bytes",
            )
        }
        if (!rootDir.exists() && !rootDir.mkdirs()) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.IO,
                "Could not create review session directory",
            )
        }
        val temp = File(rootDir, "${target.name}.tmp")
        try {
            FileOutputStream(temp).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (error: AtomicMoveNotSupportedException) {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } catch (error: IOException) {
            temp.delete()
            throw ReviewPersistenceException(
                ReviewPersistenceReason.IO,
                "Could not save review session",
                error,
            )
        }
    }

    override suspend fun delete(sessionId: String): Boolean = withContext(ioDispatcher) {
        val file = fileFor(sessionId)
        if (!file.exists()) return@withContext false
        file.delete()
    }

    private fun fileFor(sessionId: String): File {
        val valid = sessionId.length in 1..MAX_ID_LENGTH &&
            SESSION_ID.matches(sessionId) &&
            sessionId != "." &&
            sessionId != ".."
        if (!valid) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.INVALID_SESSION_ID,
                "Invalid review session id",
            )
        }
        return File(rootDir, "$sessionId.json")
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 8L * 1024L * 1024L
        private const val MAX_ID_LENGTH = 100
        private val SESSION_ID = Regex("[A-Za-z0-9._-]+")
    }
}
