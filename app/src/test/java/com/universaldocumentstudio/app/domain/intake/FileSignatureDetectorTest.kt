package com.universaldocumentstudio.app.domain.intake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileSignatureDetectorTest {
    @Test
    fun `detects pdf`() {
        val detected = FileSignatureDetector.detect("%PDF-1.7\n".toByteArray())

        assertEquals(
            SourceFormat.PDF,
            (detected as FileSignatureDetector.DetectedSignature.Known).format,
        )
    }

    @Test
    fun `detects png`() {
        val detected = FileSignatureDetector.detect(
            bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
        )

        assertEquals(
            SourceFormat.PNG,
            (detected as FileSignatureDetector.DetectedSignature.Known).format,
        )
    }

    @Test
    fun `detects jpeg`() {
        val detected = FileSignatureDetector.detect(bytes(0xFF, 0xD8, 0xFF, 0xE0))

        assertEquals(
            SourceFormat.JPEG,
            (detected as FileSignatureDetector.DetectedSignature.Known).format,
        )
    }

    @Test
    fun `detects webp`() {
        val detected = FileSignatureDetector.detect(
            "RIFF".toByteArray() + bytes(0, 0, 0, 0) + "WEBP".toByteArray(),
        )

        assertEquals(
            SourceFormat.WEBP,
            (detected as FileSignatureDetector.DetectedSignature.Known).format,
        )
    }

    @Test
    fun `detects tiff`() {
        val detected = FileSignatureDetector.detect(bytes(0x49, 0x49, 0x2A, 0x00))

        assertEquals(
            SourceFormat.TIFF,
            (detected as FileSignatureDetector.DetectedSignature.Known).format,
        )
    }

    @Test
    fun `detects zip container`() {
        val detected = FileSignatureDetector.detect(bytes(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00))

        assertEquals(FileSignatureDetector.DetectedSignature.ZipContainer, detected)
    }

    @Test
    fun `unknown content is not guessed`() {
        val detected = FileSignatureDetector.detect("hello world".toByteArray())

        assertEquals(FileSignatureDetector.DetectedSignature.None, detected)
    }

    @Test
    fun `empty header is not guessed`() {
        val detected = FileSignatureDetector.detect(ByteArray(0))

        assertEquals(FileSignatureDetector.DetectedSignature.None, detected)
    }

    private fun bytes(vararg values: Int): ByteArray =
        ByteArray(values.size) { values[it].toByte() }
}
