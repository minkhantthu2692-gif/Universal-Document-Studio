package com.universaldocumentstudio.app.data.export

import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.Deflater

/**
 * Minimal PDF 1.4 object writer with Flate-compressed streams and a classic cross-reference table.
 *
 * It writes only what [PdfExportEngine] needs: base-14 fonts, raster image XObjects, page content
 * streams, an Info dictionary and the page tree. All bytes are assembled deterministically so host
 * tests can validate offsets and structure without an Android runtime.
 */
internal class PdfDocumentWriter {
    private val objects = mutableListOf<ByteArray?>()

    init {
        objects += null // object 0 is the free head of the xref table
    }

    /** Reserves an object number whose body is filled later with [setObject]. */
    fun reserveObject(): Int {
        objects += null
        return objects.size - 1
    }

    fun setObject(id: Int, body: ByteArray) {
        check(id in 1 until objects.size) { "invalid object id $id" }
        objects[id] = body
    }

    fun addObject(body: String): Int {
        objects += body.toByteArray(Charsets.ISO_8859_1)
        return objects.size - 1
    }

    fun addObjectBytes(body: ByteArray): Int {
        objects += body
        return objects.size - 1
    }

    fun build(rootId: Int, infoId: Int? = null): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("%PDF-1.4\n".toByteArray(Charsets.ISO_8859_1))
        out.write(byteArrayOf(0x25, 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), 0x0A))
        val offsets = IntArray(objects.size)
        for (id in 1 until objects.size) {
            val body = objects[id] ?: error("PDF object $id was not filled")
            offsets[id] = out.size()
            out.write("$id 0 obj\n".toByteArray(Charsets.ISO_8859_1))
            out.write(body)
            out.write("\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        }
        val xrefOffset = out.size()
        out.write("xref\n".toByteArray(Charsets.ISO_8859_1))
        out.write("0 ${objects.size}\n".toByteArray(Charsets.ISO_8859_1))
        out.write("0000000000 65535 f \n".toByteArray(Charsets.ISO_8859_1))
        for (id in 1 until objects.size) {
            val entry = String.format(Locale.ROOT, "%010d 00000 n \n", offsets[id])
            out.write(entry.toByteArray(Charsets.ISO_8859_1))
        }
        val infoEntry = if (infoId != null) " /Info $infoId 0 R" else ""
        out.write(
            "trailer\n<< /Size ${objects.size} /Root $rootId 0 R$infoEntry >>\nstartxref\n$xrefOffset\n%%EOF\n"
                .toByteArray(Charsets.ISO_8859_1),
        )
        return out.toByteArray()
    }

    companion object {
        fun deflate(data: ByteArray): ByteArray {
            val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, false)
            return try {
                deflater.setInput(data)
                deflater.finish()
                val out = ByteArrayOutputStream(data.size.coerceAtLeast(64))
                val buffer = ByteArray(4096)
                while (!deflater.finished()) {
                    val count = deflater.deflate(buffer)
                    if (count > 0) out.write(buffer, 0, count)
                }
                out.toByteArray()
            } finally {
                deflater.end()
            }
        }

        fun streamObject(dictionaryEntries: String, data: ByteArray, compress: Boolean): ByteArray {
            val payload = if (compress) deflate(data) else data
            val filter = if (compress) " /Filter /FlateDecode" else ""
            val out = ByteArrayOutputStream(payload.size + 128)
            out.write(
                "<< $dictionaryEntries /Length ${payload.size}$filter >>\nstream\n"
                    .toByteArray(Charsets.ISO_8859_1),
            )
            out.write(payload)
            out.write("\nendstream".toByteArray(Charsets.ISO_8859_1))
            return out.toByteArray()
        }

        fun contentStream(content: String): ByteArray =
            streamObject("", content.toByteArray(Charsets.ISO_8859_1), compress = true)

        fun imageStream(widthPx: Int, heightPx: Int, rgb: ByteArray): ByteArray =
            streamObject(
                dictionaryEntries = "/Type /XObject /Subtype /Image /Width $widthPx /Height $heightPx " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8",
                data = rgb,
                compress = true,
            )

        fun pdfNumber(value: Double): String {
            val rounded = Math.round(value * 1000.0) / 1000.0
            val normalized = if (rounded == -0.0) 0.0 else rounded
            val text = String.format(Locale.ROOT, "%.3f", normalized).trimEnd('0').trimEnd('.')
            return if (text == "-0" || text.isEmpty()) "0" else text
        }

        fun pdfRgb(argb: Long): Triple<String, String, String> {
            val red = ((argb shr 16) and 0xFF) / 255.0
            val green = ((argb shr 8) and 0xFF) / 255.0
            val blue = (argb and 0xFF) / 255.0
            return Triple(pdfNumber(red), pdfNumber(green), pdfNumber(blue))
        }

        fun pdfTextString(text: String): String {
            val ascii = text.all { it.code in 0x20..0x7E }
            if (ascii) return "(" + PdfText.escape(text) + ")"
            val hex = StringBuilder("FEFF")
            text.forEach { char ->
                hex.append(String.format(Locale.ROOT, "%04X", char.code))
            }
            return "<$hex>"
        }
    }
}
