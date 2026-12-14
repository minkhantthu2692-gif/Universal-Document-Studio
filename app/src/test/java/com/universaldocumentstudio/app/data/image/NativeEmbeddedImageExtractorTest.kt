package com.universaldocumentstudio.app.data.image

import com.universaldocumentstudio.app.domain.image.EmbeddedImageLimits
import com.universaldocumentstudio.app.domain.image.MalformedEmbeddedImageException
import com.universaldocumentstudio.app.domain.image.OversizedEmbeddedImageException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class NativeEmbeddedImageExtractorTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()
    private val extractor = NativeEmbeddedImageExtractor()

    private fun extract(
        bytes: ByteArray,
        directory: File = temporaryFolder.newFolder(),
        baseName: String = "img",
        declaredMediaType: String? = null,
        limits: EmbeddedImageLimits = EmbeddedImageLimits(),
        checkCancellation: () -> Unit = {},
    ) = extractor.extract(
        input = ByteArrayInputStream(bytes),
        destinationDirectory = directory,
        baseName = baseName,
        declaredMediaType = declaredMediaType,
        limits = limits,
        checkCancellation = checkCancellation,
    )

    @Test
    fun `png metadata and stored bytes are reported`() {
        val bytes = png(4, 4)
        val directory = temporaryFolder.newFolder()
        val image = extract(bytes, directory)

        assertEquals("image/png", image.mediaType)
        assertEquals(4, image.widthPx)
        assertEquals(4, image.heightPx)
        assertEquals(bytes.size.toLong(), image.byteSize)
        assertEquals(bytes.sha256(), image.sha256)
        assertTrue(image.storageRef.endsWith(".png"))
        val stored = File(directory, image.storageRef)
        assertTrue(stored.isFile)
        assertTrue(bytes.contentEquals(stored.readBytes()))
        assertEquals(listOf(image.storageRef), directory.list()?.toList())
    }

    @Test
    fun `jpeg gif bmp and webp headers expose dimensions`() {
        val jpeg = extract(jpeg(32, 16))
        assertEquals("image/jpeg", jpeg.mediaType)
        assertEquals(32, jpeg.widthPx)
        assertEquals(16, jpeg.heightPx)
        assertTrue(jpeg.storageRef.endsWith(".jpg"))

        val gif = extract(gif(10, 20))
        assertEquals("image/gif", gif.mediaType)
        assertEquals(10, gif.widthPx)
        assertEquals(20, gif.heightPx)

        val bmp = extract(bmp(12, 8))
        assertEquals("image/bmp", bmp.mediaType)
        assertEquals(12, bmp.widthPx)
        assertEquals(8, bmp.heightPx)

        val webp = extract(webp(10, 20))
        assertEquals("image/webp", webp.mediaType)
        assertEquals(10, webp.widthPx)
        assertEquals(20, webp.heightPx)
    }

    @Test
    fun `declared image type is used for unknown signatures`() {
        val bytes = "not-a-known-header".toByteArray()
        val image = extract(bytes, declaredMediaType = "image/x-emf")

        assertEquals("image/x-emf", image.mediaType)
        assertEquals(null, image.widthPx)
        assertEquals(null, image.heightPx)
        assertTrue(image.storageRef.endsWith(".emf"))
    }

    @Test
    fun `malformed and empty images are rejected without leaving files`() {
        val directory = temporaryFolder.newFolder()
        assertThrows(MalformedEmbeddedImageException::class.java) {
            extract(ByteArray(0), directory)
        }
        assertThrows(MalformedEmbeddedImageException::class.java) {
            extract(PNG_SIGNATURE, directory, declaredMediaType = "image/png")
        }
        assertThrows(MalformedEmbeddedImageException::class.java) {
            extract("unknown".toByteArray(), directory)
        }
        assertEquals(emptyList<String>(), directory.list()?.toList())
    }

    @Test
    fun `byte dimension and pixel limits are enforced`() {
        val directory = temporaryFolder.newFolder()
        assertThrows(OversizedEmbeddedImageException::class.java) {
            extract(png(4, 4), directory, limits = EmbeddedImageLimits(maxImageBytes = 8))
        }
        assertThrows(OversizedEmbeddedImageException::class.java) {
            extract(png(4, 4), directory, limits = EmbeddedImageLimits(maxDimensionPx = 2))
        }
        assertThrows(OversizedEmbeddedImageException::class.java) {
            extract(png(4, 4), directory, limits = EmbeddedImageLimits(maxPixelCount = 8))
        }
        assertEquals(emptyList<String>(), directory.list()?.toList())
    }

    @Test
    fun `repeated extraction reuses identical file and never overwrites different bytes`() {
        val directory = temporaryFolder.newFolder()
        val bytes = png(4, 4)
        val first = extract(bytes, directory, baseName = "docx-image-1")
        val second = extract(bytes, directory, baseName = "docx-image-1")
        assertEquals(first, second)
        assertEquals(1, directory.list()?.size)

        val destination = File(directory, first.storageRef)
        val tampered = "tampered".toByteArray()
        destination.writeBytes(tampered)
        assertThrows(IOException::class.java) {
            extract(bytes, directory, baseName = "docx-image-1")
        }
        assertTrue(tampered.contentEquals(destination.readBytes()))
        assertEquals(1, directory.list()?.size)
    }

    @Test
    fun `cancellation removes temporary output`() {
        val directory = temporaryFolder.newFolder()
        var checks = 0
        assertThrows(IllegalStateException::class.java) {
            extract(
                png(4, 4),
                directory,
                checkCancellation = {
                    checks += 1
                    if (checks >= 3) error("cancelled")
                },
            )
        }
        assertEquals(3, checks)
        assertEquals(emptyList<String>(), directory.list()?.toList())
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bytes = ByteArray(24)
        PNG_SIGNATURE.copyInto(bytes)
        bytes[8] = 0
        bytes[9] = 0
        bytes[10] = 0
        bytes[11] = 13
        "IHDR".toByteArray(Charsets.US_ASCII).copyInto(bytes, 12)
        writeIntBig(bytes, 16, width)
        writeIntBig(bytes, 20, height)
        return bytes
    }

    private fun jpeg(width: Int, height: Int): ByteArray {
        val bytes = ByteArray(21)
        bytes[0] = 0xFF.toByte()
        bytes[1] = 0xD8.toByte()
        bytes[2] = 0xFF.toByte()
        bytes[3] = 0xC0.toByte()
        bytes[4] = 0x00
        bytes[5] = 0x11
        bytes[6] = 0x08
        writeShortBig(bytes, 7, height)
        writeShortBig(bytes, 9, width)
        bytes[11] = 0x03
        return bytes
    }

    private fun gif(width: Int, height: Int): ByteArray {
        val bytes = ByteArray(10)
        "GIF89a".toByteArray(Charsets.US_ASCII).copyInto(bytes)
        writeShortLittle(bytes, 6, width)
        writeShortLittle(bytes, 8, height)
        return bytes
    }

    private fun bmp(width: Int, height: Int): ByteArray {
        val bytes = ByteArray(26)
        bytes[0] = 'B'.code.toByte()
        bytes[1] = 'M'.code.toByte()
        writeIntLittle(bytes, 14, 40)
        writeIntLittle(bytes, 18, width)
        writeIntLittle(bytes, 22, height)
        return bytes
    }

    private fun webp(width: Int, height: Int): ByteArray {
        val bytes = ByteArray(30)
        "RIFF".toByteArray(Charsets.US_ASCII).copyInto(bytes)
        writeIntLittle(bytes, 4, 22)
        "WEBP".toByteArray(Charsets.US_ASCII).copyInto(bytes, 8)
        "VP8X".toByteArray(Charsets.US_ASCII).copyInto(bytes, 12)
        writeIntLittle(bytes, 16, 10)
        writeInt24Little(bytes, 24, width - 1)
        writeInt24Little(bytes, 27, height - 1)
        return bytes
    }

    private fun writeIntBig(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }

    private fun writeShortBig(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }

    private fun writeShortLittle(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = value.toByte()
        bytes[offset + 1] = (value ushr 8).toByte()
    }

    private fun writeIntLittle(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = value.toByte()
        bytes[offset + 1] = (value ushr 8).toByte()
        bytes[offset + 2] = (value ushr 16).toByte()
        bytes[offset + 3] = (value ushr 24).toByte()
    }

    private fun writeInt24Little(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = value.toByte()
        bytes[offset + 1] = (value ushr 8).toByte()
        bytes[offset + 2] = (value ushr 16).toByte()
    }

    private fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256")
        .digest(this)
        .joinToString("") { "%02x".format(it) }

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
    }
}
