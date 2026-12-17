package com.universaldocumentstudio.app.data.editor

import com.universaldocumentstudio.app.domain.editor.EditorDraft
import com.universaldocumentstudio.app.domain.editor.EditorDraftPersistenceException
import com.universaldocumentstudio.app.domain.editor.EditorDraftPersistenceReason
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileEditorDraftRepositoryTest {
    @Rule
    @JvmField
    val folder = TemporaryFolder()

    @Test
    fun `save then load round trips the draft and cleans temporary files`() = runTest {
        val repository = repository()
        val draft = draft("draft-1")

        repository.save(draft)

        assertEquals(draft, repository.load("draft-1"))
        assertTrue(File(root(), "draft-1.json").exists())
        assertEquals(listOf("draft-1.json"), root().list()?.toList())
    }

    @Test
    fun `overwrite replaces the stored draft and keeps the latest revision`() = runTest {
        val repository = repository()
        repository.save(draft("draft-1", revision = 1L, title = "First"))
        repository.save(draft("draft-1", revision = 2L, title = "Second"))

        val loaded = repository.load("draft-1")!!

        assertEquals(2L, loaded.revision)
        assertEquals("Second", loaded.document.title)
        assertEquals(listOf("draft-1.json"), root().list()?.toList())
    }

    @Test
    fun `loading a missing draft returns null`() = runTest {
        assertNull(repository().load("absent"))
    }

    @Test
    fun `rejects unsafe draft ids for load save and delete`() = runTest {
        val repository = repository()
        listOf("../escape", "a/b", "a\\b", "..", "x".repeat(101)).forEach { invalid ->
            assertReason(EditorDraftPersistenceReason.INVALID_DRAFT_ID) {
                repository.load(invalid)
            }
            assertReason(EditorDraftPersistenceReason.INVALID_DRAFT_ID) {
                repository.save(draft(invalid))
            }
            assertReason(EditorDraftPersistenceReason.INVALID_DRAFT_ID) {
                repository.delete(invalid)
            }
        }
        assertReason(EditorDraftPersistenceReason.INVALID_DRAFT_ID) { repository.load("") }
        assertFalse(File(folder.root, "escape.json").exists())
    }

    @Test
    fun `oversized drafts are rejected before writing`() = runTest {
        val repository = repository(maxBytes = 16L)

        assertReason(EditorDraftPersistenceReason.TOO_LARGE) {
            repository.save(draft("draft-1"))
        }
        assertFalse(File(root(), "draft-1.json").exists())
        assertFalse(root().exists())
    }

    @Test
    fun `loading oversized stored files is rejected`() = runTest {
        val repository = repository(maxBytes = 16L)
        File(root().apply { mkdirs() }, "draft-1.json").writeText("x".repeat(64))

        assertReason(EditorDraftPersistenceReason.TOO_LARGE) {
            repository.load("draft-1")
        }
    }

    @Test
    fun `corrupt json and invalid drafts raise corrupt errors`() = runTest {
        File(root().apply { mkdirs() }, "draft-1.json").writeText("{not json")

        assertReason(EditorDraftPersistenceReason.CORRUPT) {
            repository().load("draft-1")
        }

        val base = Json.parseToJsonElement(EditorDraftCodec.encode(draft("draft-1"))) as JsonObject
        val invalidRevision = JsonObject(base + ("revision" to JsonPrimitive(-1)))
        File(root(), "draft-1.json").writeText(invalidRevision.toString())

        assertReason(EditorDraftPersistenceReason.CORRUPT) {
            repository().load("draft-1")
        }
    }

    @Test
    fun `stored draft id must match its storage key`() = runTest {
        val repository = repository()
        File(root().apply { mkdirs() }, "other.json")
            .writeText(EditorDraftCodec.encode(draft("draft-1")))

        assertReason(EditorDraftPersistenceReason.CORRUPT) {
            repository.load("other")
        }
    }

    @Test
    fun `unsupported draft and document schema versions are typed`() = runTest {
        val repository = repository()
        val base = Json.parseToJsonElement(
            EditorDraftCodec.encode(draft("draft-1")),
        ) as JsonObject
        File(root().apply { mkdirs() }, "draft-1.json").writeText(
            JsonObject(base + ("schemaVersion" to JsonPrimitive(99))).toString(),
        )

        assertReason(EditorDraftPersistenceReason.UNSUPPORTED_VERSION) {
            repository.load("draft-1")
        }

        val document = base["document"] as JsonObject
        val newerDocument = JsonObject(document + ("schemaVersion" to JsonPrimitive(99)))
        File(root(), "draft-1.json").writeText(
            JsonObject(base + ("document" to newerDocument)).toString(),
        )

        assertReason(EditorDraftPersistenceReason.UNSUPPORTED_VERSION) {
            repository.load("draft-1")
        }
    }

    @Test
    fun `delete reports whether a draft existed`() = runTest {
        val repository = repository()
        repository.save(draft("draft-1"))

        assertTrue(repository.delete("draft-1"))
        assertFalse(repository.delete("draft-1"))
        assertNull(repository.load("draft-1"))
    }

    private suspend fun assertReason(
        expected: EditorDraftPersistenceReason,
        block: suspend () -> Unit,
    ) {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue("Expected EditorDraftPersistenceException but got $error", error is EditorDraftPersistenceException)
        assertEquals(expected, (error as EditorDraftPersistenceException).reason)
    }

    private fun repository(maxBytes: Long = FileEditorDraftRepository.DEFAULT_MAX_BYTES): FileEditorDraftRepository =
        FileEditorDraftRepository(
            rootDir = root(),
            ioDispatcher = Dispatchers.Unconfined,
            maxBytes = maxBytes,
        )

    private fun root(): File = File(folder.root, "editor_drafts")

    private fun draft(
        id: String,
        revision: Long = 1L,
        title: String = "Document",
    ): EditorDraft = EditorDraft(
        draftId = id,
        revision = revision,
        savedAtEpochMillis = 1_700_000_000_000L,
        document = DocumentIr(
            documentId = "doc-1",
            title = title,
            sourceInfo = SourceInfo(sourceType = SourceType.TEXT, displayName = "sample.txt"),
            revisionInfo = RevisionInfo(revisionId = "rev-1", createdAtEpochMillis = 1_000L),
        ),
    )
}
