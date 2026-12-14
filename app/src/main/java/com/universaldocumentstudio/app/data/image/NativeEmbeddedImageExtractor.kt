package com.universaldocumentstudio.app.data.image

import com.universaldocumentstudio.app.domain.image.EmbeddedImageExtractor
import com.universaldocumentstudio.app.domain.image.EmbeddedImageLimits
import com.universaldocumentstudio.app.domain.image.ExtractedEmbeddedImage
import com.universaldocumentstudio.app.domain.image.MalformedEmbeddedImageException
import com.universaldocumentstudio.app.domain.image.OversizedEmbeddedImageException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * Native embedded-image writer. It streams bytes to a temporary file while hashing, reads only a
 * bounded header for metadata, and never decodes the full raster. Existing destination files are
 * reused only when their SHA-256 matches; otherwise extraction fails instead of overwriting.
 */
class NativeEmbeddedImageExtractor : EmbeddedImageExtractor {

    override fun extract(
        input: InputStream,
        destinationDirectory: File,
        baseName: String,
        declaredMediaType: String?,
        limits: EmbeddedImageLimits,
        checkCancellation: () -> Unit,
    ): ExtractedEmbeddedImage {
        checkCancellation()
        if (!destinationDirectory.exists() && !destinationDirectory.mkdirs()) {
            throw IOException("Cannot create embedded image directory")
        }
        if (!destinationDirectory.isDirectory) {
            throw IOException("Embedded image destination is not a directory")
        }

        val tempFile = File.createTempFile("image-", ".tmp", destinationDirectory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var header = ByteArray(HEADER_LIMIT)
            var headerLength = 0
            var totalBytes = 0L
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            tempFile.outputStream().use { output ->
                while (true) {
                    checkCancellation()
                    val read = input.read(buffer)
                    if (read < 0) break
                    totalBytes += read
                    if (totalBytes > limits.maxImageBytes) {
                        throw OversizedEmbeddedImageException(
                            "Embedded image exceeds the configured byte limit",
                        )
                    }
                    digest.update(buffer, 0, read)
                    if (headerLength < header.size) {
                        val copy = minOf(read, header.size - headerLength)
                        buffer.copyInto(header, headerLength, 0, copy)
                        headerLength += copy
                    }
                    output.write(buffer, 0, read)
                }
            }
            checkCancellation()
            if (headerLength == 0) {
                throw MalformedEmbeddedImageException("Embedded image is empty")
            }
            if (headerLength < header.size) {
                header = header.copyOf(headerLength)
            }

            val probe = ImageHeaderProbe.probe(header, declaredMediaType)
            validateDimensions(probe.widthPx, probe.heightPx, limits)

            val sha256 = digest.digest().toHex()
            val safeBase = baseName.replace(INVALID_FILE_CHARS, "_").ifBlank { "image" }
            val destination = File(
                destinationDirectory,
                "$safeBase-${sha256.take(16)}.${probe.extension}",
            )
            checkCancellation()
            if (destination.exists()) {
                if (destination.length() != totalBytes || sha256OfFile(destination) != sha256) {
                    throw IOException("Embedded image destination already exists")
                }
                tempFile.delete()
            } else if (!tempFile.renameTo(destination)) {
                throw IOException("Cannot move embedded image into place")
            }
            return ExtractedEmbeddedImage(
                storageRef = destination.name,
                mediaType = probe.mediaType,
                byteSize = totalBytes,
                sha256 = sha256,
                widthPx = probe.widthPx,
                heightPx = probe.heightPx,
            )
        } catch (cancelled: Throwable) {
            tempFile.delete()
            throw cancelled
        }
    }

    private fun validateDimensions(width: Int?, height: Int?, limits: EmbeddedImageLimits) {
        if (width == null || height == null) return
        if (width <= 0 || height <= 0) {
            throw MalformedEmbeddedImageException("Embedded image has invalid dimensions")
        }
        if (width > limits.maxDimensionPx || height > limits.maxDimensionPx) {
            throw OversizedEmbeddedImageException("Embedded image dimensions exceed the limit")
        }
        if (width.toLong() * height.toLong() > limits.maxPixelCount) {
            throw OversizedEmbeddedImageException("Embedded image pixel count exceeds the limit")
        }
    }

    private fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private companion object {
        const val HEADER_LIMIT = 1024 * 1024
        val INVALID_FILE_CHARS = Regex("[^A-Za-z0-9._-]")
    }
}

private data class ImageHeaderProbe(
    val mediaType: String,
    val extension: String,
    val widthPx: Int?,
    val heightPx: Int?,
) {
    companion object {
        fun probe(header: ByteArray, declaredMediaType: String?): ImageHeaderProbe {
            val normalizedDeclared = declaredMediaType
                ?.substringBefore(';')
                ?.trim()
                ?.lowercase()
                ?.takeIf { it.isNotEmpty() }
            png(header)?.let { return it }
            jpeg(header)?.let { return it }
            gif(header)?.let { return it }
            bmp(header)?.let { return it }
            webp(header)?.let { return it }
            if (header.startsWith("II".toByteArray()) || header.startsWith("MM".toByteArray())) {
                return ImageHeaderProbe("image/tiff", "tiff", null, null)
            }
            if (normalizedDeclared != null && normalizedDeclared.startsWith("image/")) {
                val extension = extensionFor(normalizedDeclared)
                    ?: throw MalformedEmbeddedImageException(
                        "Unsupported embedded image type '$normalizedDeclared'",
                    )
                return ImageHeaderProbe(normalizedDeclared, extension, null, null)
            }
            throw MalformedEmbeddedImageException("Unrecognized embedded image header")
        }

        private fun png(header: ByteArray): ImageHeaderProbe? {
            val signature = byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            )
            if (!header.startsWith(signature)) return null
            if (header.size < 24) throw MalformedEmbeddedImageException("Truncated PNG header")
            if (header[12] != 'I'.code.toByte() || header[13] != 'H'.code.toByte() ||
                header[14] != 'D'.code.toByte() || header[15] != 'R'.code.toByte()
            ) {
                throw MalformedEmbeddedImageException("PNG is missing its IHDR header")
            }
            return ImageHeaderProbe(
                "image/png",
                "png",
                readIntBigEndian(header, 16),
                readIntBigEndian(header, 20),
            )
        }

        private fun jpeg(header: ByteArray): ImageHeaderProbe? {
            if (header.size < 2 || header[0] != 0xFF.toByte() || header[1] != 0xD8.toByte()) {
                return null
            }
            var offset = 2
            while (offset + 3 < header.size) {
                if (header[offset] != 0xFF.toByte()) {
                    offset += 1
                    continue
                }
                var marker = header[offset + 1].toInt() and 0xFF
                offset += 2
                while (marker == 0xFF && offset < header.size) {
                    marker = header[offset].toInt() and 0xFF
                    offset += 1
                }
                if (marker == 0xD8 || marker == 0xD9 || marker == 0x01 ||
                    marker in 0xD0..0xD7
                ) {
                    continue
                }
                if (offset + 1 >= header.size) break
                val length = ((header[offset].toInt() and 0xFF) shl 8) or
                    (header[offset + 1].toInt() and 0xFF)
                if (length < 2 || offset + length > header.size) break
                if (marker in JPEG_SOF_MARKERS) {
                    if (length < 7) {
                        throw MalformedEmbeddedImageException("Truncated JPEG frame header")
                    }
                    val height = ((header[offset + 3].toInt() and 0xFF) shl 8) or
                        (header[offset + 4].toInt() and 0xFF)
                    val width = ((header[offset + 5].toInt() and 0xFF) shl 8) or
                        (header[offset + 6].toInt() and 0xFF)
                    return ImageHeaderProbe("image/jpeg", "jpg", width, height)
                }
                offset += length
            }
            throw MalformedEmbeddedImageException("JPEG is missing its frame header")
        }

        private fun gif(header: ByteArray): ImageHeaderProbe? {
            if (header.size < 6) return null
            val signature = String(header, 0, 6, Charsets.US_ASCII)
            if (signature != "GIF87a" && signature != "GIF89a") return null
            if (header.size < 10) throw MalformedEmbeddedImageException("Truncated GIF header")
            return ImageHeaderProbe(
                "image/gif",
                "gif",
                readShortLittleEndian(header, 6),
                readShortLittleEndian(header, 8),
            )
        }

        private fun bmp(header: ByteArray): ImageHeaderProbe? {
            if (header.size < 2 || header[0] != 'B'.code.toByte() ||
                header[1] != 'M'.code.toByte()
            ) {
                return null
            }
            if (header.size < 26) throw MalformedEmbeddedImageException("Truncated BMP header")
            val dibSize = readIntLittleEndian(header, 14)
            val width: Int
            val height: Int
            if (dibSize == 12) {
                width = readShortLittleEndian(header, 18)
                height = readShortLittleEndian(header, 20)
            } else {
                width = readIntLittleEndian(header, 18)
                height = kotlin.math.abs(readIntLittleEndian(header, 22))
            }
            return ImageHeaderProbe("image/bmp", "bmp", width, height)
        }

        private fun webp(header: ByteArray): ImageHeaderProbe? {
            if (header.size < 16) return null
            if (String(header, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                String(header, 8, 4, Charsets.US_ASCII) != "WEBP"
            ) {
                return null
            }
            val chunk = String(header, 12, 4, Charsets.US_ASCII)
            return when (chunk) {
                "VP8X" -> {
                    if (header.size < 30) {
                        throw MalformedEmbeddedImageException("Truncated WebP header")
                    }
                    ImageHeaderProbe(
                        "image/webp",
                        "webp",
                        1 + readInt24LittleEndian(header, 24),
                        1 + readInt24LittleEndian(header, 27),
                    )
                }

                "VP8 " -> {
                    if (header.size < 30) {
                        throw MalformedEmbeddedImageException("Truncated WebP header")
                    }
                    if (header[23] != 0x9D.toByte() || header[24] != 0x01.toByte() ||
                        header[25] != 0x2A.toByte()
                    ) {
                        throw MalformedEmbeddedImageException("Invalid WebP frame header")
                    }
                    val width = readShortLittleEndian(header, 26) and 0x3FFF
                    val height = readShortLittleEndian(header, 28) and 0x3FFF
                    ImageHeaderProbe("image/webp", "webp", width, height)
                }

                "VP8L" -> {
                    if (header.size < 25 || header[20] != 0x2F.toByte()) {
                        throw MalformedEmbeddedImageException("Invalid WebP lossless header")
                    }
                    val bits = readIntLittleEndian(header, 21)
                    val width = (bits and 0x3FFF) + 1
                    val height = ((bits ushr 14) and 0x3FFF) + 1
                    ImageHeaderProbe("image/webp", "webp", width, height)
                }

                else -> throw MalformedEmbeddedImageException("Unsupported WebP chunk")
            }
        }

        private fun extensionFor(mediaType: String): String? = when (mediaType) {
            "image/png" -> "png"
            "image/jpeg", "image/jpg" -> "jpg"
            "image/gif" -> "gif"
            "image/bmp", "image/x-ms-bmp" -> "bmp"
            "image/webp" -> "webp"
            "image/tiff" -> "tiff"
            "image/x-emf", "image/emf" -> "emf"
            "image/x-wmf", "image/wmf" -> "wmf"
            "image/svg+xml" -> "svg"
            "image/x-icon", "image/vnd.microsoft.icon" -> "ico"
            else -> null
        }

        private fun readIntBigEndian(bytes: ByteArray, offset: Int): Int =
            ((bytes[offset].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)

        private fun readIntLittleEndian(bytes: ByteArray, offset: Int): Int =
            (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)

        private fun readInt24LittleEndian(bytes: ByteArray, offset: Int): Int =
            (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16)

        private fun readShortLittleEndian(bytes: ByteArray, offset: Int): Int =
            (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8)

        private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
            if (size < prefix.size) return false
            for (index in prefix.indices) {
                if (this[index] != prefix[index]) return false
            }
            return true
        }

        private val JPEG_SOF_MARKERS = setOf(
            0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF,
        )
    }
}

private fun ByteArray.toHex(): String {
    val chars = CharArray(size * 2)
    for (index in indices) {
        val value = this[index].toInt() and 0xFF
        chars[index * 2] = HEX_DIGITS[value ushr 4]
        chars[index * 2 + 1] = HEX_DIGITS[value and 0x0F]
    }
    return String(chars)
}

private const val HEX_DIGITS = "0123456789abcdef"
