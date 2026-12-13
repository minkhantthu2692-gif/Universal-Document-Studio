package com.universaldocumentstudio.app.spike.docx

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocxPackageGuardTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `empty and non-zip sources are rejected`() {
        val empty = temporaryFolder.newFile("empty.docx").apply { writeBytes(ByteArray(0)) }
        assertThrows(NotADocxPackageException::class.java) {
            DocxSpikeImporter.import(empty)
        }
        val random = temporaryFolder.newFile("random.docx").apply {
            writeBytes(ByteArray(4096) { index -> (index * 31).toByte() })
        }
        assertThrows(NotADocxPackageException::class.java) {
            DocxSpikeImporter.import(random)
        }
    }

    @Test
    fun `truncated package is rejected`() {
        val source = copyCorpus("spike_basic.docx")
        val bytes = source.readBytes()
        val truncated = temporaryFolder.newFile("truncated.docx")
            .apply { writeBytes(bytes.copyOf(bytes.size / 3)) }
        assertThrows(NotADocxPackageException::class.java) {
            DocxSpikeImporter.import(truncated)
        }
    }

    @Test
    fun `package without a main document part is rejected`() {
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("_rels/.rels", "<Relationships/>")
        }
        val error = assertThrows(MalformedDocxPackageException::class.java) {
            DocxSpikeImporter.import(file)
        }
        assertTrue(error.message.orEmpty().contains("word/document.xml"))
    }

    @Test
    fun `malformed document xml is rejected with the failing part`() {
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("word/document.xml", "<w:document><w:body><w:p>")
        }
        val error = assertThrows(MalformedDocxPackageException::class.java) {
            DocxSpikeImporter.import(file)
        }
        assertTrue(error.message.orEmpty().contains("word/document.xml"))
    }

    @Test
    fun `path traversal entry names are rejected`() {
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("../evil.xml", "<evil/>")
            entry("word/document.xml", minimalDocument())
        }
        assertThrows(UnsafeDocxPackageException::class.java) {
            DocxSpikeImporter.import(file)
        }
    }

    @Test
    fun `entry count and size limits are enforced before parsing`() {
        val tooManyEntries = zip {
            repeat(6) { index -> entry("word/part$index.xml", "<x/>") }
            entry("word/document.xml", minimalDocument())
        }
        assertThrows(UnsafeDocxPackageException::class.java) {
            DocxSpikeImporter.import(tooManyEntries, DocxReadLimits(maxEntryCount = 4))
        }

        val oversized = zip {
            entry("word/document.xml", minimalDocument())
            entry("word/media/big.bin", "x".repeat(4096))
        }
        assertThrows(UnsafeDocxPackageException::class.java) {
            DocxSpikeImporter.import(oversized, DocxReadLimits(maxEntryBytes = 1024))
        }
    }

    @Test
    fun `compression ratio bomb is rejected`() {
        val bomb = zip(compress = true) {
            entry("word/document.xml", minimalDocument())
            entry("word/media/zeros.bin", ByteArray(2 * 1024 * 1024))
        }
        assertThrows(UnsafeDocxPackageException::class.java) {
            DocxSpikeImporter.import(
                bomb,
                DocxReadLimits(
                    maxEntryBytes = 8L * 1024 * 1024,
                    maxCompressionRatio = 4.0,
                ),
            )
        }
    }

    @Test
    fun `external entities and doctype declarations are not resolved`() {
        val secret = temporaryFolder.newFile("secret.txt").apply { writeText("TOP-SECRET") }
        val document = """
            <?xml version="1.0"?>
            <!DOCTYPE w:document [
              <!ENTITY xxe SYSTEM "${secret.toURI()}">
            ]>
            <w:document xmlns:w="$WORD_NS"><w:body>
              <w:p><w:r><w:t>&xxe;</w:t></w:r></w:p>
            </w:body></w:document>
        """.trimIndent()
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("word/document.xml", document)
        }
        val result = kotlin.runCatching { DocxSpikeImporter.import(file) }
        val error = result.exceptionOrNull()
        assertTrue(
            "DOCTYPE must be rejected or produce no external text, but got " +
                "error=$error document=${result.getOrNull()?.document?.sections}",
            error is MalformedDocxPackageException ||
                !result.getOrNull().orEmptyText().contains("TOP-SECRET"),
        )
    }

    private fun DocxImportResult?.orEmptyText(): String =
        this?.document?.sections?.joinToString("\n") { section ->
            section.elements.joinToString("\n") { it.text?.plainText.orEmpty() }
        }.orEmpty()

    private fun copyCorpus(name: String): File {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("docx/$name"))
        val target = temporaryFolder.newFile(name)
        stream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        return target
    }

    private data class PendingEntry(val name: String, val bytes: ByteArray)

    private fun zip(
        compress: Boolean = false,
        block: ZipBuilder.() -> Unit,
    ): File {
        val target = temporaryFolder.newFile("guarded-${System.nanoTime()}.docx")
        val builder = ZipBuilder().apply(block)
        ZipOutputStream(target.outputStream()).use { output ->
            builder.entries.forEach { entry ->
                val zipEntry = ZipEntry(entry.name)
                if (!compress) zipEntry.method = ZipEntry.STORED
                if (!compress) {
                    zipEntry.size = entry.bytes.size.toLong()
                    zipEntry.compressedSize = entry.bytes.size.toLong()
                    val crc = java.util.zip.CRC32()
                    crc.update(entry.bytes)
                    zipEntry.crc = crc.value
                }
                output.putNextEntry(zipEntry)
                output.write(entry.bytes)
                output.closeEntry()
            }
        }
        return target
    }

    private class ZipBuilder {
        val entries = mutableListOf<PendingEntry>()

        fun entry(name: String, content: String) =
            entry(name, content.toByteArray(Charsets.UTF_8))

        fun entry(name: String, content: ByteArray) {
            entries += PendingEntry(name, content)
        }
    }

    private fun minimalDocument(): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <w:document xmlns:w="$WORD_NS"><w:body>
          <w:p><w:r><w:t>Guard sample</w:t></w:r></w:p>
        </w:body></w:document>
    """.trimIndent()
}
