package com.universaldocumentstudio.app.data.editor

import com.universaldocumentstudio.app.domain.editor.EditorDraft
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorDraftCodecTest {
    @Test
    fun `encode then decode round trips the draft and document`() {
        val draft = EditorDraft(
            draftId = "draft-1",
            revision = 4L,
            savedAtEpochMillis = 1_700_000_000_000L,
            document = document("Recovered title"),
        )

        val decoded = EditorDraftCodec.decode(EditorDraftCodec.encode(draft))

        assertEquals(draft, decoded)
        assertEquals("Recovered title", decoded.document.title)
    }

    @Test
    fun `decode rejects invalid and incomplete drafts`() {
        val draft = EditorDraft("draft-1", 1L, 1000L, document())
        val root = Json.parseToJsonElement(EditorDraftCodec.encode(draft)) as JsonObject

        assertCorrupt("not json")
        assertCorrupt("[]")
        assertCorrupt("{}")
        assertCorrupt(JsonObject(root - "draftId").toString())
        assertCorrupt(JsonObject(root - "revision").toString())
        assertCorrupt(JsonObject(root - "savedAtEpochMillis").toString())
        assertCorrupt(JsonObject(root - "document").toString())
        assertCorrupt(JsonObject(root + ("revision" to JsonPrimitive(-1))).toString())
    }

    @Test
    fun `decode rejects a newer draft schema version`() {
        val draft = EditorDraft("draft-1", 1L, 1000L, document())
        val root = Json.parseToJsonElement(EditorDraftCodec.encode(draft)) as JsonObject
        val newer = JsonObject(root + ("schemaVersion" to JsonPrimitive(99)))

        val error = runCatching { EditorDraftCodec.decode(newer.toString()) }.exceptionOrNull()

        assertTrue(error is UnsupportedEditorDraftVersionException)
        assertEquals(99, (error as UnsupportedEditorDraftVersionException).foundVersion)
    }

    private fun assertCorrupt(text: String) {
        val error = runCatching { EditorDraftCodec.decode(text) }.exceptionOrNull()
        assertTrue("Expected corrupt draft rejection for $text", error is IllegalArgumentException)
    }

    private fun document(title: String = "Document"): DocumentIr = DocumentIr(
        documentId = "doc-1",
        title = title,
        sourceInfo = SourceInfo(sourceType = SourceType.TEXT, displayName = "sample.txt"),
        revisionInfo = RevisionInfo(revisionId = "rev-1", createdAtEpochMillis = 1_000L),
    )
}
