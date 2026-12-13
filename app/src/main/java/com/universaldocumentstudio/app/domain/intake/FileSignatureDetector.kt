package com.universaldocumentstudio.app.domain.intake

/**
 * Detects a document container from its leading bytes.
 *
 * The detector is intentionally conservative: unknown bytes are not guessed, and ZIP output stays a
 * generic container until a declared MIME type or extension disambiguates DOCX/PPTX.
 */
object FileSignatureDetector {
    sealed interface DetectedSignature {
        data class Known(val format: SourceFormat) : DetectedSignature
        data object ZipContainer : DetectedSignature
        data object None : DetectedSignature
    }

    fun detect(header: ByteArray): DetectedSignature = when {
        header.containsAscii("%PDF-") -> DetectedSignature.Known(SourceFormat.PDF)
        header.startsWith(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) ->
            DetectedSignature.Known(SourceFormat.PNG)
        header.startsWith(0xFF, 0xD8, 0xFF) -> DetectedSignature.Known(SourceFormat.JPEG)
        header.isWebp() -> DetectedSignature.Known(SourceFormat.WEBP)
        header.isTiff() -> DetectedSignature.Known(SourceFormat.TIFF)
        header.isZip() -> DetectedSignature.ZipContainer
        else -> DetectedSignature.None
    }

    private fun ByteArray.startsWith(vararg signature: Int): Boolean {
        if (size < signature.size) return false
        return signature.indices.all { index -> this[index].toInt() and 0xFF == signature[index] }
    }

    private fun ByteArray.isZip(): Boolean =
        startsWith(0x50, 0x4B, 0x03, 0x04) ||
            startsWith(0x50, 0x4B, 0x05, 0x06) ||
            startsWith(0x50, 0x4B, 0x07, 0x08)

    private fun ByteArray.isWebp(): Boolean =
        size >= 12 &&
            startsWith(0x52, 0x49, 0x46, 0x46) &&
            asciiAt(offset = 8, length = 4) == "WEBP"

    private fun ByteArray.isTiff(): Boolean =
        startsWith(0x49, 0x49, 0x2A, 0x00) ||
            startsWith(0x4D, 0x4D, 0x00, 0x2A)

    private fun ByteArray.containsAscii(token: String): Boolean {
        if (token.isEmpty() || size < token.length) return false
        for (offset in 0..size - token.length) {
            if (asciiAt(offset, token.length) == token) return true
        }
        return false
    }

    private fun ByteArray.asciiAt(offset: Int, length: Int): String? {
        if (offset < 0 || length < 0 || offset + length > size) return null
        return buildString(length) {
            for (index in offset until offset + length) {
                val value = this@asciiAt[index].toInt() and 0xFF
                if (value < 0x20 || value > 0x7E) return null
                append(value.toChar())
            }
        }
    }
}
