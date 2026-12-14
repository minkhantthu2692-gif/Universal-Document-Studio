package com.universaldocumentstudio.app.data.docx

import com.universaldocumentstudio.app.domain.docx.DocxFailureReason
import com.universaldocumentstudio.app.domain.docx.DocxImportOutcome
import com.universaldocumentstudio.app.domain.docx.DocxImportProgress
import com.universaldocumentstudio.app.domain.docx.DocxImportProgressReporter
import com.universaldocumentstudio.app.domain.docx.DocxImportStage
import com.universaldocumentstudio.app.domain.docx.DocxReadLimits
import com.universaldocumentstudio.app.domain.docx.DocxUnsupportedReason
import com.universaldocumentstudio.app.domain.docx.UnsafeDocxPackageException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.ByteArrayInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocxImportSafetyTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()
    private val importer by lazy { DocxImportTestSupport(temporaryFolder) }

    @Test
    fun `empty and non-zip sources are rejected`() {
        val empty = temporaryFolder.newFile("empty.docx").apply { writeBytes(ByteArray(0)) }
        assertEquals(
            DocxFailureReason.NOT_A_READABLE_PACKAGE,
            importer.failure(empty).reason,
        )
        val random = temporaryFolder.newFile("random.docx").apply {
            writeBytes(ByteArray(4096) { index -> (index * 31).toByte() })
        }
        assertEquals(
            DocxFailureReason.NOT_A_READABLE_PACKAGE,
            importer.failure(random).reason,
        )
    }

    @Test
    fun `truncated package is rejected`() {
        val source = copyCorpus("spike_basic.docx")
        val bytes = source.readBytes()
        val truncated = temporaryFolder.newFile("truncated.docx")
            .apply { writeBytes(bytes.copyOf(bytes.size / 3)) }
        assertEquals(
            DocxFailureReason.NOT_A_READABLE_PACKAGE,
            importer.failure(truncated).reason,
        )
    }

    @Test
    fun `package without a main document part is rejected`() {
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("_rels/.rels", "<Relationships/>")
        }
        assertEquals(
            DocxUnsupportedReason.NOT_A_DOCX_PACKAGE,
            importer.unsupported(file).reason,
        )
    }

    @Test
    fun `malformed document xml is rejected with the failing part`() {
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry(
                "word/document.xml",
                "<w:document><w:body><w:p><w:t>PRIVATE-CONTENT</w:t>",
            )
        }
        val failure = importer.failure(file)
        assertEquals(DocxFailureReason.MALFORMED_PACKAGE, failure.reason)
        assertTrue(failure.detail.orEmpty().length <= 200)
        assertTrue(!failure.detail.orEmpty().contains("PRIVATE-CONTENT"))
    }

    @Test
    fun `path traversal entry names are rejected`() {
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("../evil.xml", "<evil/>")
            entry("word/document.xml", minimalDocument())
        }
        assertEquals(
            DocxFailureReason.UNSAFE_PACKAGE,
            importer.failure(file).reason,
        )
    }

    @Test
    fun `entry count and size limits are enforced before parsing`() {
        val tooManyEntries = zip {
            entry("[Content_Types].xml", "<Types/>")
            repeat(6) { index -> entry("word/part$index.xml", "<x/>") }
            entry("word/document.xml", minimalDocument())
        }
        assertEquals(
            DocxFailureReason.UNSAFE_PACKAGE,
            importer.failure(tooManyEntries, DocxReadLimits(maxEntryCount = 4)).reason,
        )

        val oversized = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("word/document.xml", minimalDocument())
            entry("word/media/big.bin", "x".repeat(4096))
        }
        assertEquals(
            DocxFailureReason.UNSAFE_PACKAGE,
            importer.failure(oversized, DocxReadLimits(maxEntryBytes = 1024)).reason,
        )
    }

    @Test
    fun `compression ratio bomb is rejected`() {
        val bomb = zip(compress = true) {
            entry("[Content_Types].xml", "<Types/>")
            entry("word/document.xml", minimalDocument())
            entry("word/media/zeros.bin", ByteArray(2 * 1024 * 1024))
        }
        assertEquals(
            DocxFailureReason.UNSAFE_PACKAGE,
            importer.failure(
                bomb,
                DocxReadLimits(
                    maxEntryBytes = 8L * 1024 * 1024,
                    maxCompressionRatio = 4.0,
                ),
            ).reason,
        )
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
        when (val result = importer.outcome(file)) {
            is DocxImportOutcome.Failure ->
                assertEquals(DocxFailureReason.MALFORMED_PACKAGE, result.reason)
            is DocxImportOutcome.Success ->
                assertTrue(!result.extraction.document.sections.joinToString()
                    .contains("TOP-SECRET"))
            is DocxImportOutcome.Unsupported ->
                error("Expected malformed/securely handled OOXML, got $result")
        }
    }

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

    @Test
    fun `oversized source is rejected before zip traversal`() {
        val source = copyCorpus("spike_basic.docx")

        assertEquals(
            DocxFailureReason.SOURCE_TOO_LARGE,
            importer.failure(source, DocxReadLimits(maxSourceBytes = 1)).reason,
        )
    }

    @Test
    fun `document text character limit is enforced`() {
        val source = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("word/document.xml", minimalDocument())
        }

        assertEquals(
            DocxFailureReason.UNSAFE_PACKAGE,
            importer.failure(source, DocxReadLimits(maxXmlCharacters = 5)).reason,
        )
    }

    @Test
    fun `actual decompressed stream bytes obey per-entry limit`() {
        val budget = DecompressionBudget(maxEntryBytes = 3, maxTotalBytes = 10)

        assertThrows(UnsafeDocxPackageException::class.java) {
            budget.limit(ByteArrayInputStream(ByteArray(4))).use { it.readBytes() }
        }
    }

    @Test
    fun `progress reports extraction stages in order`() {
        val source = copyCorpus("spike_basic.docx")
        val stages = mutableListOf<DocxImportStage>()
        val result = importer.outcome(source, request = { request ->
            request.copy(
                progressReporter = DocxImportProgressReporter { progress: DocxImportProgress ->
                    stages += progress.stage
                },
            )
        })

        assertTrue(result is DocxImportOutcome.Success)
        assertEquals(
            listOf(
                DocxImportStage.VALIDATING,
                DocxImportStage.EXTRACTING,
                DocxImportStage.COMPLETED,
            ),
            stages,
        )
    }

    @Test
    fun `cancellation from progress reporting propagates`() {
        val source = copyCorpus("spike_basic.docx")

        val thrown = org.junit.Assert.assertThrows(CancellationException::class.java) {
            importer.outcome(source, request = { request ->
                request.copy(
                    progressReporter = DocxImportProgressReporter {
                        throw CancellationException("test-cancel")
                    },
                )
            })
        }

        assertEquals("test-cancel", thrown.message)
    }

    @Test
    fun `unknown part preservation never overwrites the source`() {
        val source = temporaryFolder.newFile("source.docx")
        ZipOutputStream(source.outputStream()).use { output ->
            val entries = listOf(
                "[Content_Types].xml" to "<Types/>",
                "word/document.xml" to minimalDocument(),
                "source.docx" to "preserved part",
            )
            entries.forEach { (name, value) ->
                output.putNextEntry(ZipEntry(name))
                output.write(value.toByteArray(Charsets.UTF_8))
                output.closeEntry()
            }
        }
        val originalBytes = source.readBytes()

        assertEquals(
            DocxFailureReason.IO_ERROR,
            importer.failure(source, preserveTo = temporaryFolder.root).reason,
        )
        assertTrue(originalBytes.contentEquals(source.readBytes()))
    }
}
