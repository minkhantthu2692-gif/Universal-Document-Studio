package com.universaldocumentstudio.app.domain.intake

import kotlinx.serialization.Serializable

/**
 * A source document format accepted by intake.
 *
 * [canonicalMimeType] and [extension] are used for registration metadata and for resolving
 * ZIP-based OOXML containers, which cannot be distinguished by their magic bytes alone.
 */
@Serializable
enum class SourceFormat(val canonicalMimeType: String, val extension: String) {
    PDF("application/pdf", "pdf"),
    DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx"),
    PPTX("application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx"),
    PNG("image/png", "png"),
    JPEG("image/jpeg", "jpg"),
    WEBP("image/webp", "webp"),
    TIFF("image/tiff", "tiff"),
    TEXT("text/plain", "txt"),
    UNKNOWN("application/octet-stream", "bin"),
    ;

    companion object {
        fun fromMimeType(mimeType: String?): SourceFormat? {
            val normalized = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return null
            return when (normalized) {
                "application/x-pdf" -> PDF
                "image/jpg", "image/pjpeg" -> JPEG
                else -> entries.firstOrNull { it != UNKNOWN && it.canonicalMimeType == normalized }
            }
        }

        fun fromExtension(extension: String): SourceFormat? {
            val normalized = extension.trim().lowercase()
            if (normalized.isEmpty()) return null
            return entries.firstOrNull { it != UNKNOWN && it.extension == normalized }
        }
    }
}
