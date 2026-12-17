package com.universaldocumentstudio.app.data.editor

import com.universaldocumentstudio.app.domain.editor.EDITOR_DRAFT_SCHEMA_VERSION
import com.universaldocumentstudio.app.domain.editor.EditorDraft
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.DocumentIrJson
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** Raised when an editor draft was written by a newer or unsupported draft schema version. */
class UnsupportedEditorDraftVersionException(
    val foundVersion: Int,
) : IllegalArgumentException("Unsupported editor draft schemaVersion $foundVersion")

/**
 * Versioned JSON codec for editor autosave drafts.
 *
 * The Document IR inside the draft is encoded and decoded with [DocumentIrCodec], so IR schema
 * checks and migrations apply. The draft envelope has its own schema version.
 */
object EditorDraftCodec {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(draft: EditorDraft): String {
        val documentElement = json.parseToJsonElement(
            DocumentIrCodec.encode(draft.document, DocumentIrJson),
        )
        val root = buildJsonObject {
            put("schemaVersion", JsonPrimitive(draft.schemaVersion))
            put("draftId", JsonPrimitive(draft.draftId))
            put("revision", JsonPrimitive(draft.revision))
            put("savedAtEpochMillis", JsonPrimitive(draft.savedAtEpochMillis))
            put("document", documentElement)
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    fun decode(text: String): EditorDraft {
        val parsed = try {
            json.parseToJsonElement(text)
        } catch (error: SerializationException) {
            throw IllegalArgumentException("Editor draft is not valid JSON", error)
        }
        val root = parsed as? JsonObject
            ?: throw IllegalArgumentException("Editor draft root must be a JSON object")
        val version = (root["schemaVersion"] as? JsonPrimitive)?.intOrNull
            ?: throw IllegalArgumentException("Editor draft is missing schemaVersion")
        if (version != EDITOR_DRAFT_SCHEMA_VERSION) {
            throw UnsupportedEditorDraftVersionException(version)
        }
        val draftId = (root["draftId"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Editor draft is missing draftId")
        val revision = (root["revision"] as? JsonPrimitive)?.longOrNull
            ?: throw IllegalArgumentException("Editor draft is missing revision")
        val savedAt = (root["savedAtEpochMillis"] as? JsonPrimitive)?.longOrNull
            ?: throw IllegalArgumentException("Editor draft is missing savedAtEpochMillis")
        val documentObject = root["document"] as? JsonObject
            ?: throw IllegalArgumentException("Editor draft is missing document")
        val document = DocumentIrCodec.decode(documentObject, DocumentIrJson)
        return EditorDraft(
            draftId = draftId,
            revision = revision,
            savedAtEpochMillis = savedAt,
            document = document,
            schemaVersion = version,
        )
    }
}
