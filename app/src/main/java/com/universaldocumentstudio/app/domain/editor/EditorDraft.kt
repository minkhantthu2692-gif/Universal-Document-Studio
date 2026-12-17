package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.DocumentIr

const val EDITOR_DRAFT_SCHEMA_VERSION: Int = 1

/**
 * Persisted autosave draft of an editor workspace.
 *
 * The [document] is the canonical Document IR working copy. [revision] increases with each
 * successful save so a recovered draft stays auditable, and [savedAtEpochMillis] is the real time of
 * the save, never a fabricated timestamp. [draftId] must match the repository storage key.
 */
data class EditorDraft(
    val draftId: String,
    val revision: Long,
    val savedAtEpochMillis: Long,
    val document: DocumentIr,
    val schemaVersion: Int = EDITOR_DRAFT_SCHEMA_VERSION,
) {
    init {
        require(draftId.isNotBlank()) { "draftId must not be blank" }
        require(revision >= 0L) { "revision must not be negative" }
        require(savedAtEpochMillis >= 0L) { "savedAtEpochMillis must not be negative" }
        require(schemaVersion == EDITOR_DRAFT_SCHEMA_VERSION) {
            "schemaVersion must be $EDITOR_DRAFT_SCHEMA_VERSION"
        }
    }
}

/**
 * Persistence boundary for editor autosave drafts.
 *
 * Implementations must save atomically so process death during autosave cannot leave a partially
 * written draft. Loading a missing draft is not an error; corrupt, oversized or unsupported data is.
 */
interface EditorDraftRepository {
    suspend fun load(draftId: String): EditorDraft?

    suspend fun save(draft: EditorDraft)

    /** @return true when a draft was deleted, false when it did not exist. */
    suspend fun delete(draftId: String): Boolean
}

enum class EditorDraftPersistenceReason {
    INVALID_DRAFT_ID,
    TOO_LARGE,
    CORRUPT,
    UNSUPPORTED_VERSION,
    IO,
}

class EditorDraftPersistenceException(
    val reason: EditorDraftPersistenceReason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
