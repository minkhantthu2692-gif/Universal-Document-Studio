package com.universaldocumentstudio.app.domain.review

/**
 * Persistence boundary for review state.
 *
 * Implementations must save atomically so a process death during autosave cannot leave a partially
 * written session. Loading a missing session is not an error; corrupt or oversized data is.
 */
interface ReviewSessionRepository {
    suspend fun load(sessionId: String): ReviewSession?

    suspend fun save(session: ReviewSession)

    /** @return true when a session was deleted, false when it did not exist. */
    suspend fun delete(sessionId: String): Boolean
}

enum class ReviewPersistenceReason {
    INVALID_SESSION_ID,
    TOO_LARGE,
    CORRUPT,
    IO,
}

class ReviewPersistenceException(
    val reason: ReviewPersistenceReason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
