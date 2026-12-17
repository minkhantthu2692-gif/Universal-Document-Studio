package com.universaldocumentstudio.app.data.editor

import com.universaldocumentstudio.app.domain.editor.EditorDraft
import com.universaldocumentstudio.app.domain.editor.EditorDraftPersistenceException
import com.universaldocumentstudio.app.domain.editor.EditorDraftPersistenceReason
import com.universaldocumentstudio.app.domain.editor.EditorDraftRepository
import com.universaldocumentstudio.app.domain.ir.IrException
import com.universaldocumentstudio.app.domain.ir.UnsupportedSchemaVersionException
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
 * Atomic, app-private JSON storage for editor autosave drafts.
 *
 * Each save writes a unique temporary sibling, syncs it, then replaces the target. A failed write
 * leaves the previous draft intact. Draft ids are restricted to a safe file-name alphabet, input is
 * bounded and corrupt, oversized or unsupported data raises a typed error instead of being silently
 * discarded.
 */
class FileEditorDraftRepository(
    private val rootDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) : EditorDraftRepository {
    override suspend fun load(draftId: String): EditorDraft? = withContext(ioDispatcher) {
        val file = fileFor(draftId)
        if (!file.exists()) return@withContext null
        if (file.length() > maxBytes) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.TOO_LARGE,
                "Editor draft exceeds $maxBytes bytes",
            )
        }
        val text = try {
            file.readText(Charsets.UTF_8)
        } catch (error: IOException) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.IO,
                "Could not read editor draft",
                error,
            )
        }
        val draft = try {
            EditorDraftCodec.decode(text)
        } catch (error: UnsupportedEditorDraftVersionException) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.UNSUPPORTED_VERSION,
                "Editor draft schema version is not supported",
                error,
            )
        } catch (error: UnsupportedSchemaVersionException) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.UNSUPPORTED_VERSION,
                "Document IR schema version is not supported",
                error,
            )
        } catch (error: SerializationException) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.CORRUPT,
                "Editor draft is not valid JSON",
                error,
            )
        } catch (error: IrException) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.CORRUPT,
                "Editor draft document is not valid Document IR",
                error,
            )
        } catch (error: IllegalArgumentException) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.CORRUPT,
                "Editor draft is structurally invalid",
                error,
            )
        }
        if (draft.draftId != draftId) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.CORRUPT,
                "Editor draft id does not match its storage key",
            )
        }
        draft
    }

    override suspend fun save(draft: EditorDraft): Unit = withContext(ioDispatcher) {
        val target = fileFor(draft.draftId)
        val bytes = try {
            EditorDraftCodec.encode(draft).toByteArray(Charsets.UTF_8)
        } catch (error: SerializationException) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.CORRUPT,
                "Editor draft could not be encoded",
                error,
            )
        } catch (error: IrException) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.CORRUPT,
                "Editor draft document could not be encoded",
                error,
            )
        }
        if (bytes.size > maxBytes) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.TOO_LARGE,
                "Editor draft exceeds $maxBytes bytes",
            )
        }
        if (!rootDir.exists() && !rootDir.mkdirs()) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.IO,
                "Could not create editor draft directory",
            )
        }
        val temp = try {
            File.createTempFile("${target.name}.", ".tmp", rootDir)
        } catch (error: IOException) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.IO,
                "Could not create temporary editor draft file",
                error,
            )
        }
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
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.IO,
                "Could not save editor draft",
                error,
            )
        }
    }

    override suspend fun delete(draftId: String): Boolean = withContext(ioDispatcher) {
        val file = fileFor(draftId)
        if (!file.exists()) return@withContext false
        if (!file.delete()) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.IO,
                "Could not delete editor draft",
            )
        }
        true
    }

    private fun fileFor(draftId: String): File {
        val valid = draftId.length in 1..MAX_ID_LENGTH &&
            DRAFT_ID.matches(draftId) &&
            draftId != "." &&
            draftId != ".."
        if (!valid) {
            throw EditorDraftPersistenceException(
                EditorDraftPersistenceReason.INVALID_DRAFT_ID,
                "Invalid editor draft id",
            )
        }
        return File(rootDir, "$draftId.json")
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 16L * 1024L * 1024L
        private const val MAX_ID_LENGTH = 100
        private val DRAFT_ID = Regex("[A-Za-z0-9._-]+")
    }
}
