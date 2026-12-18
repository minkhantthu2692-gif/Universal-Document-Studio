package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.ExportedImage
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/** Bounded, dependency-free RGBA PNG encoder shared by OOXML exporters. */
internal object ExportPngEncoder {
    fun encode(image: ExportedImage): ByteArray {
        val width = image.widthPx
        val height = image.heightPx
        val scanlines = ByteArray((width * 4 + 1) * height)
        var offset = 0
        for (y in 0 until height) {
            scanlines[offset++] = 0
            for (x in 0 until width) {
                val argb = image.argbPixels[y * width + x]
                scanlines[offset++] = ((argb ushr 16) and 0xff).toByte()
                scanlines[offset++] = ((argb ushr 8) and 0xff).toByte()
                scanlines[offset++] = (argb and 0xff).toByte()
                scanlines[offset++] = ((argb ushr 24) and 0xff).toByte()
            }
        }
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        deflater.setInput(scanlines)
        deflater.finish()
        val compressed = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            if (count > 0) compressed.write(buffer, 0, count)
        }
        deflater.end()

        val output = ByteArrayOutputStream()
        output.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunk(output, "IHDR", 13) { data ->
            putInt(data, 0, width)
            putInt(data, 4, height)
            data[8] = 8
            data[9] = 6
            data[10] = 0
            data[11] = 0
            data[12] = 0
        }
        chunk(output, "IDAT", compressed.toByteArray())
        chunk(output, "IEND", 0)
        return output.toByteArray()
    }

    private fun chunk(output: ByteArrayOutputStream, type: String, dataSize: Int, fill: ((ByteArray) -> Unit)? = null) {
        val data = if (fill == null) ByteArray(dataSize) else ByteArray(dataSize).also(fill)
        chunk(output, type, data)
    }

    private fun chunk(output: ByteArrayOutputStream, type: String, data: ByteArray) {
        val length = ByteArray(4)
        putInt(length, 0, data.size)
        output.write(length)
        output.write(type.toByteArray(Charsets.US_ASCII))
        output.write(data)
        val crc = CRC32()
        crc.update(type.toByteArray(Charsets.US_ASCII))
        crc.update(data)
        val crcBytes = ByteArray(4)
        putInt(crcBytes, 0, crc.value.toInt())
        output.write(crcBytes)
    }

    private fun putInt(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value ushr 24).toByte()
        buffer[offset + 1] = (value ushr 16).toByte()
        buffer[offset + 2] = (value ushr 8).toByte()
        buffer[offset + 3] = value.toByte()
    }
}
