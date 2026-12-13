package com.universaldocumentstudio.app.domain.intake

import com.universaldocumentstudio.app.domain.intake.IntakeValidation.Accepted
import com.universaldocumentstudio.app.domain.intake.IntakeValidation.Rejected

/**
 * Validates a selected document using declared metadata and its leading bytes.
 *
 * Strong signatures (PDF, PNG, JPEG, WEBP, TIFF) are authoritative. ZIP containers are only accepted
 * as DOCX/PPTX when the declared MIME type or extension disambiguates them; generic ZIP files are
 * rejected to avoid ambiguous or archive-bomb-prone input.
 */
class SourceValidator(private val policy: IntakePolicy = IntakePolicy()) {
    fun validate(
        displayName: String,
        declaredMimeType: String?,
        declaredSizeBytes: Long?,
        header: ByteArray,
    ): IntakeValidation {
        if (displayName.trim().isEmpty()) return Rejected(IntakeRejection.INVALID_NAME)

        declaredSizeBytes?.let { size ->
            if (size <= 0) return Rejected(IntakeRejection.EMPTY_FILE)
            if (size > policy.maxBytes) return Rejected(IntakeRejection.TOO_LARGE)
        }
        if (header.isEmpty()) return Rejected(IntakeRejection.EMPTY_FILE)

        val mime = normalizeMimeType(declaredMimeType)
        val extension = extensionOf(displayName)
        return when (val detected = FileSignatureDetector.detect(header)) {
            is FileSignatureDetector.DetectedSignature.Known -> acceptKnown(detected.format, mime)
            FileSignatureDetector.DetectedSignature.ZipContainer -> resolveOoxml(mime, extension)
            FileSignatureDetector.DetectedSignature.None -> resolveTextOrReject(mime, extension, header)
        }
    }

    private fun acceptKnown(format: SourceFormat, mime: String?): IntakeValidation {
        if (!policy.allows(format)) return Rejected(IntakeRejection.UNSUPPORTED_FORMAT)
        val matched = mime == null || mime == format.canonicalMimeType || isMimeAlias(format, mime)
        return Accepted(
            format = format,
            mimeType = format.canonicalMimeType,
            extension = format.extension,
            declaredMimeMatched = matched,
        )
    }

    private fun resolveOoxml(mime: String?, extension: String): IntakeValidation {
        val declaredFromMime = SourceFormat.fromMimeType(mime)
        val declaredFromExtension = SourceFormat.fromExtension(extension)
        if (declaredFromMime != null && declaredFromMime != SourceFormat.DOCX && declaredFromMime != SourceFormat.PPTX) {
            return Rejected(IntakeRejection.SIGNATURE_MISMATCH)
        }
        if (declaredFromExtension != null &&
            declaredFromExtension != SourceFormat.DOCX &&
            declaredFromExtension != SourceFormat.PPTX &&
            declaredFromMime == null
        ) {
            return Rejected(IntakeRejection.SIGNATURE_MISMATCH)
        }

        val format = when {
            declaredFromMime == SourceFormat.DOCX || extension == SourceFormat.DOCX.extension -> SourceFormat.DOCX
            declaredFromMime == SourceFormat.PPTX || extension == SourceFormat.PPTX.extension -> SourceFormat.PPTX
            else -> null
        } ?: return Rejected(IntakeRejection.UNSUPPORTED_FORMAT)

        if (!policy.allows(format)) return Rejected(IntakeRejection.UNSUPPORTED_FORMAT)
        return Accepted(
            format = format,
            mimeType = format.canonicalMimeType,
            extension = format.extension,
            declaredMimeMatched = mime == null || mime == format.canonicalMimeType,
        )
    }

    private fun resolveTextOrReject(
        mime: String?,
        extension: String,
        header: ByteArray,
    ): IntakeValidation {
        val declaredText = mime == SourceFormat.TEXT.canonicalMimeType ||
            extension == SourceFormat.TEXT.extension
        val containsNull = header.any { it == 0.toByte() }
        if (!declaredText || containsNull) return Rejected(IntakeRejection.UNSUPPORTED_FORMAT)
        if (!policy.allows(SourceFormat.TEXT)) return Rejected(IntakeRejection.UNSUPPORTED_FORMAT)
        return Accepted(
            format = SourceFormat.TEXT,
            mimeType = SourceFormat.TEXT.canonicalMimeType,
            extension = SourceFormat.TEXT.extension,
            declaredMimeMatched = mime == null || mime == SourceFormat.TEXT.canonicalMimeType,
        )
    }

    private fun isMimeAlias(format: SourceFormat, mime: String): Boolean = when (format) {
        SourceFormat.JPEG -> mime == "image/jpg" || mime == "image/pjpeg"
        SourceFormat.PDF -> mime == "application/x-pdf"
        else -> false
    }

    private fun normalizeMimeType(mimeType: String?): String? =
        mimeType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun extensionOf(displayName: String): String {
        val name = displayName.substringAfterLast('/').substringAfterLast('\\')
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return ""
        return name.substring(dot + 1).lowercase().filter { it.isLetterOrDigit() }.take(10)
    }
}
