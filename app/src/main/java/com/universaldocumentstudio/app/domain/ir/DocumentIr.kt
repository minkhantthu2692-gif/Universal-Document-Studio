package com.universaldocumentstudio.app.domain.ir

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Canonical, format-independent document model.
 *
 * The IR is owned by the domain layer and must not depend on Compose, Android UI or any concrete
 * PDF/DOCX/PPTX parser. Original asset bytes are referenced through [DocumentAsset.storageRef] and
 * are never inlined into this structure.
 */
@Serializable
data class DocumentIr(
    val schemaVersion: Int = IR_SCHEMA_VERSION,
    val documentId: String,
    val title: String = "",
    val sourceInfo: SourceInfo,
    val documentSettings: DocumentSettings = DocumentSettings(),
    val sections: List<Section> = emptyList(),
    val pages: List<Page> = emptyList(),
    val assets: List<DocumentAsset> = emptyList(),
    val uncertaintyRegions: List<UncertaintyRegion> = emptyList(),
    val metadata: DocumentMetadata = DocumentMetadata(),
    val revisionInfo: RevisionInfo,
)

@Serializable
enum class SourceType {
    PDF,
    DOCX,
    PPTX,
    IMAGE,
    TEXT,
    UNKNOWN,
}

@Serializable
data class SourceInfo(
    val sourceType: SourceType = SourceType.UNKNOWN,
    val displayName: String? = null,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    val originalUri: String? = null,
    val contentHash: String? = null,
    val importedAtEpochMillis: Long? = null,
    val pageCount: Int? = null,
    val originalUnits: String? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class DocumentSettings(
    val defaultLanguageTag: String? = null,
    val defaultLayoutMode: LayoutMode = LayoutMode.FLOW,
    val pageSize: PageSize? = null,
    val themeRef: String? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
enum class PageOrientation {
    PORTRAIT,
    LANDSCAPE,
    SQUARE,
    UNKNOWN,
}

@Serializable
data class PageSize(
    val width: Double,
    val height: Double,
    val unit: LengthUnit = LengthUnit.POINT,
    val orientation: PageOrientation = PageOrientation.PORTRAIT,
)

@Serializable
data class DocumentMetadata(
    val author: String? = null,
    val subject: String? = null,
    val keywords: List<String> = emptyList(),
    val locale: String? = null,
    val createdAtEpochMillis: Long? = null,
    val modifiedAtEpochMillis: Long? = null,
    val custom: Map<String, String> = emptyMap(),
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class RevisionInfo(
    val revisionId: String,
    val parentRevisionId: String? = null,
    val createdAtEpochMillis: Long,
    val createdBy: String = "system",
    val note: String? = null,
)

/**
 * Reflowable content group, typically produced by DOCX/HTML or reconstructed text export.
 */
@Serializable
data class Section(
    val id: String,
    val title: String? = null,
    val order: Int = 0,
    val layoutMode: LayoutMode = LayoutMode.FLOW,
    val elements: List<DocumentElement> = emptyList(),
    val sourceMapping: SourceMapping? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

/**
 * Fixed-layout page with an explicit size, typically produced by PDF/PPTX or scanned images.
 */
@Serializable
data class Page(
    val id: String,
    val index: Int,
    val size: PageSize,
    val elements: List<DocumentElement> = emptyList(),
    val backgroundColorArgb: Long? = null,
    val sourceMapping: SourceMapping? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
enum class AssetKind {
    ORIGINAL_SOURCE,
    EMBEDDED_IMAGE,
    PREVIEW,
    OCR_MODEL,
    FONT,
    OTHER,
}

/**
 * A reference to bytes stored outside the IR. [storageRef] points into app-private storage; the IR
 * never embeds raw file contents or base64 payloads.
 */
@Serializable
data class DocumentAsset(
    val id: String,
    val kind: AssetKind,
    val storageRef: String,
    val mediaType: String? = null,
    val byteSize: Long? = null,
    val sha256: String? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val derivedFromAssetId: String? = null,
    val provenance: AssetProvenance? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class AssetProvenance(
    val operation: String,
    val parameters: Map<String, String> = emptyMap(),
    val engine: String? = null,
    val engineVersion: String? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)
