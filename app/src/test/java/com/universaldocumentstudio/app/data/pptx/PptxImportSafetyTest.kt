package com.universaldocumentstudio.app.data.pptx

import com.universaldocumentstudio.app.domain.pptx.PptxFailureReason
import com.universaldocumentstudio.app.domain.pptx.PptxImportOutcome
import com.universaldocumentstudio.app.domain.pptx.PptxImportProgress
import com.universaldocumentstudio.app.domain.pptx.PptxImportProgressReporter
import com.universaldocumentstudio.app.domain.pptx.PptxImportStage
import com.universaldocumentstudio.app.domain.pptx.PptxReadLimits
import com.universaldocumentstudio.app.domain.pptx.PptxUnsupportedReason
import com.universaldocumentstudio.app.domain.pptx.UnsafePptxPackageException
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PptxImportSafetyTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()
    private val importer by lazy { PptxImportTestSupport(temporaryFolder) }

    @Test
    fun `empty and non-zip sources are rejected`() {
        val empty = temporaryFolder.newFile("empty.pptx").apply { writeBytes(ByteArray(0)) }
        assertEquals(
            PptxFailureReason.NOT_A_READABLE_PACKAGE,
            importer.failure(empty).reason,
        )
        val random = temporaryFolder.newFile("random.pptx").apply {
            writeBytes(ByteArray(4096) { index -> (index * 31).toByte() })
        }
        assertEquals(
            PptxFailureReason.NOT_A_READABLE_PACKAGE,
            importer.failure(random).reason,
        )
    }

    @Test
    fun `missing source is reported as not found`() {
        val missing = File(temporaryFolder.root, "missing.pptx")
        assertEquals(
            PptxFailureReason.SOURCE_NOT_FOUND,
            importer.failure(missing).reason,
        )
    }

    @Test
    fun `truncated package is rejected`() {
        val source = importer.corpus("spike_basic.pptx")
        val bytes = source.readBytes()
        val truncated = temporaryFolder.newFile("truncated.pptx")
            .apply { writeBytes(bytes.copyOf(bytes.size / 3)) }
        assertEquals(
            PptxFailureReason.NOT_A_READABLE_PACKAGE,
            importer.failure(truncated).reason,
        )
    }

    @Test
    fun `oversized source is rejected before zip traversal`() {
        val source = importer.corpus("spike_basic.pptx")
        assertEquals(
            PptxFailureReason.SOURCE_TOO_LARGE,
            importer.failure(source, PptxReadLimits(maxSourceBytes = 1)).reason,
        )
    }

    @Test
    fun `package without a presentation main part is rejected`() {
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("_rels/.rels", "<Relationships/>")
        }
        assertEquals(
            PptxUnsupportedReason.NOT_A_PPTX_PACKAGE,
            importer.unsupported(file).reason,
        )
    }

    @Test
    fun `missing referenced slide part is rejected`() {
        val broken = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("ppt/presentation.xml", minimalPresentation())
            entry("ppt/_rels/presentation.xml.rels", minimalRels())
        }
        assertEquals(
            PptxFailureReason.MALFORMED_PACKAGE,
            importer.failure(broken).reason,
        )
    }

    @Test
    fun `malformed slide xml is rejected without leaking content`() {
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("ppt/presentation.xml", minimalPresentation())
            entry("ppt/_rels/presentation.xml.rels", minimalRels())
            entry("ppt/slides/slide1.xml", "<p:sld><p:cSld>PRIVATE-CONTENT")
        }
        val failure = importer.failure(file)
        assertEquals(PptxFailureReason.MALFORMED_PACKAGE, failure.reason)
        assertTrue(failure.detail.orEmpty().length <= PptxImportOutcome.MAX_DETAIL_LENGTH)
        assertTrue(!failure.detail.orEmpty().contains("PRIVATE-CONTENT"))
    }

    @Test
    fun `slide count limit is enforced before parsing slides`() {
        val twoSlides = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry(
                "ppt/presentation.xml",
                minimalPresentation(slideCount = 2),
            )
            entry("ppt/_rels/presentation.xml.rels", minimalRels(slideCount = 2))
            entry("ppt/slides/slide1.xml", minimalSlide())
            entry("ppt/slides/slide2.xml", minimalSlide())
        }
        assertEquals(
            PptxFailureReason.MALFORMED_PACKAGE,
            importer.failure(twoSlides, PptxReadLimits(maxSlideCount = 1)).reason,
        )
    }

    @Test
    fun `path traversal entry names are rejected`() {
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("../evil.xml", "<evil/>")
            entry("ppt/presentation.xml", minimalPresentation())
            entry("ppt/_rels/presentation.xml.rels", minimalRels())
            entry("ppt/slides/slide1.xml", minimalSlide())
        }
        assertEquals(
            PptxFailureReason.UNSAFE_PACKAGE,
            importer.failure(file).reason,
        )
    }

    @Test
    fun `entry count and size limits are enforced before parsing`() {
        val tooManyEntries = zip {
            entry("[Content_Types].xml", "<Types/>")
            repeat(6) { index -> entry("ppt/media/part$index.xml", "<x/>") }
            entry("ppt/presentation.xml", minimalPresentation())
            entry("ppt/_rels/presentation.xml.rels", minimalRels())
            entry("ppt/slides/slide1.xml", minimalSlide())
        }
        assertEquals(
            PptxFailureReason.UNSAFE_PACKAGE,
            importer.failure(tooManyEntries, PptxReadLimits(maxEntryCount = 4)).reason,
        )

        val oversized = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("ppt/presentation.xml", minimalPresentation())
            entry("ppt/_rels/presentation.xml.rels", minimalRels())
            entry("ppt/slides/slide1.xml", minimalSlide())
            entry("ppt/media/big.bin", "x".repeat(4096))
        }
        assertEquals(
            PptxFailureReason.UNSAFE_PACKAGE,
            importer.failure(oversized, PptxReadLimits(maxEntryBytes = 1024)).reason,
        )
    }

    @Test
    fun `compression ratio bomb is rejected`() {
        val bomb = zip(compress = true) {
            entry("[Content_Types].xml", "<Types/>")
            entry("ppt/presentation.xml", minimalPresentation())
            entry("ppt/_rels/presentation.xml.rels", minimalRels())
            entry("ppt/slides/slide1.xml", minimalSlide())
            entry("ppt/media/zeros.bin", ByteArray(2 * 1024 * 1024))
        }
        assertEquals(
            PptxFailureReason.UNSAFE_PACKAGE,
            importer.failure(
                bomb,
                PptxReadLimits(
                    maxEntryBytes = 8L * 1024 * 1024,
                    maxCompressionRatio = 4.0,
                ),
            ).reason,
        )
    }

    @Test
    fun `external entities and doctype declarations are not resolved`() {
        val secret = temporaryFolder.newFile("secret.txt").apply { writeText("TOP-SECRET") }
        val slide = """
            <?xml version="1.0"?>
            <!DOCTYPE p:sld [
              <!ENTITY xxe SYSTEM "${secret.toURI()}">
            ]>
            <p:sld xmlns:p="$PRESENTATION_NS" xmlns:a="$DRAWING_NS">
              <p:cSld><p:spTree>
                <p:sp><p:nvSpPr><p:cNvPr id="2" name="Body"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
                  <p:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="1000000" cy="1000000"/>
                  </a:xfrm><a:prstGeom prst="rect"/></p:spPr>
                  <p:txBody><a:p><a:r><a:t>&xxe;</a:t></a:r></a:p></p:txBody>
                </p:sp>
              </p:spTree></p:cSld>
            </p:sld>
        """.trimIndent()
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("ppt/presentation.xml", minimalPresentation())
            entry("ppt/_rels/presentation.xml.rels", minimalRels())
            entry("ppt/slides/slide1.xml", slide)
        }
        when (val result = importer.outcome(file)) {
            is PptxImportOutcome.Failure ->
                assertEquals(PptxFailureReason.MALFORMED_PACKAGE, result.reason)
            is PptxImportOutcome.Success ->
                assertTrue(
                    !result.extraction.document.pages.flatMap { it.elements }
                        .joinToString { element -> element.text?.plainText.orEmpty() }
                        .contains("TOP-SECRET"),
                )
            is PptxImportOutcome.Unsupported ->
                error("Expected malformed/securely handled OOXML, got $result")
        }
    }

    @Test
    fun `slide text character limit is enforced`() {
        val source = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("ppt/presentation.xml", minimalPresentation())
            entry("ppt/_rels/presentation.xml.rels", minimalRels())
            entry("ppt/slides/slide1.xml", minimalSlide(text = "ABCDEFGHIJ"))
        }
        assertEquals(
            PptxFailureReason.UNSAFE_PACKAGE,
            importer.failure(source, PptxReadLimits(maxXmlCharacters = 5)).reason,
        )
    }

    @Test
    fun `missing slide size defaults safely and is reported`() {
        val file = zip {
            entry("[Content_Types].xml", "<Types/>")
            entry("ppt/presentation.xml", minimalPresentation(includeSize = false))
            entry("ppt/_rels/presentation.xml.rels", minimalRels())
            entry("ppt/slides/slide1.xml", minimalSlide())
        }
        val result = importer.success(file)
        assertEquals(720.0, result.document.pages.single().size.width, 0.01)
        assertEquals(540.0, result.document.pages.single().size.height, 0.01)
        assertTrue(result.unsupportedFeatures.any { it.code == "SLIDE_SIZE_DEFAULTED" })
    }

    @Test
    fun `decompressed stream bytes obey per-entry limit`() {
        val budget = PptxDecompressionBudget(maxEntryBytes = 3, maxTotalBytes = 10)
        assertThrows(UnsafePptxPackageException::class.java) {
            budget.limit(ByteArrayInputStream(ByteArray(4))).use { it.readBytes() }
        }
    }

    @Test
    fun `progress reports extraction stages in order`() {
        val source = importer.corpus("spike_basic.pptx")
        val stages = mutableListOf<PptxImportStage>()
        val result = importer.outcome(source, request = { request ->
            request.copy(
                progressReporter = PptxImportProgressReporter { progress: PptxImportProgress ->
                    stages += progress.stage
                },
            )
        })
        assertTrue(result is PptxImportOutcome.Success)
        assertEquals(
            listOf(
                PptxImportStage.VALIDATING,
                PptxImportStage.EXTRACTING,
                PptxImportStage.COMPLETED,
            ),
            stages,
        )
    }

    @Test
    fun `cancellation from progress reporting propagates`() {
        val source = importer.corpus("spike_basic.pptx")
        val thrown = assertThrows(CancellationException::class.java) {
            importer.outcome(source, request = { request ->
                request.copy(
                    progressReporter = PptxImportProgressReporter {
                        throw CancellationException("test-cancel")
                    },
                )
            })
        }
        assertEquals("test-cancel", thrown.message)
    }

    @Test
    fun `unknown part preservation never overwrites the source`() {
        val source = temporaryFolder.newFile("source.pptx")
        ZipOutputStream(source.outputStream()).use { output ->
            val entries = listOf(
                "[Content_Types].xml" to "<Types/>",
                "ppt/presentation.xml" to minimalPresentation(),
                "ppt/_rels/presentation.xml.rels" to minimalRels(),
                "ppt/slides/slide1.xml" to minimalSlide(),
                "source.pptx" to "preserved part",
            )
            entries.forEach { (name, value) ->
                output.putNextEntry(ZipEntry(name))
                output.write(value.toByteArray(Charsets.UTF_8))
                output.closeEntry()
            }
        }
        val originalBytes = source.readBytes()
        assertEquals(
            PptxFailureReason.IO_ERROR,
            importer.failure(source, preserveTo = temporaryFolder.root).reason,
        )
        assertTrue(originalBytes.contentEquals(source.readBytes()))
    }

    private data class PendingEntry(val name: String, val bytes: ByteArray)

    private fun zip(
        compress: Boolean = false,
        block: ZipBuilder.() -> Unit,
    ): File {
        val target = temporaryFolder.newFile("guarded-${System.nanoTime()}.pptx")
        val builder = ZipBuilder().apply(block)
        ZipOutputStream(target.outputStream()).use { output ->
            builder.entries.forEach { entry ->
                val zipEntry = ZipEntry(entry.name)
                if (!compress) zipEntry.method = ZipEntry.STORED
                if (!compress) {
                    zipEntry.size = entry.bytes.size.toLong()
                    zipEntry.compressedSize = entry.bytes.size.toLong()
                    val crc = CRC32()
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

    private fun minimalPresentation(
        slideCount: Int = 1,
        includeSize: Boolean = true,
    ): String {
        val slideIds = buildString {
            for (index in 1..slideCount) {
                append("""<p:sldId id="${255 + index}" r:id="rId$index"/>""")
            }
        }
        val size = if (includeSize) """<p:sldSz cx="12192000" cy="6858000"/>""" else ""
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <p:presentation xmlns:p="$PRESENTATION_NS" xmlns:r="$OFFICE_REL_NS">
              <p:sldIdLst>$slideIds</p:sldIdLst>
              $size
            </p:presentation>
        """.trimIndent()
    }

    private fun minimalRels(slideCount: Int = 1): String {
        val relationships = buildString {
            for (index in 1..slideCount) {
                append(
                    """<Relationship Id="rId$index" Type="$OFFICE_REL_NS/slide" """ +
                        """Target="slides/slide$index.xml"/>""",
                )
            }
        }
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <Relationships xmlns="$PACKAGE_REL_NS">$relationships</Relationships>
        """.trimIndent()
    }

    private fun minimalSlide(text: String = "Guard sample"): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <p:sld xmlns:p="$PRESENTATION_NS" xmlns:a="$DRAWING_NS">
          <p:cSld><p:spTree>
            <p:sp><p:nvSpPr><p:cNvPr id="2" name="Body"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
              <p:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="1000000" cy="1000000"/>
              </a:xfrm><a:prstGeom prst="rect"/></p:spPr>
              <p:txBody><a:p><a:r><a:t>$text</a:t></a:r></a:p></p:txBody>
            </p:sp>
          </p:spTree></p:cSld>
        </p:sld>
    """.trimIndent()

    private companion object {
        const val PRESENTATION_NS =
            "http://schemas.openxmlformats.org/presentationml/2006/main"
        const val DRAWING_NS = "http://schemas.openxmlformats.org/drawingml/2006/main"
        const val OFFICE_REL_NS =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        const val PACKAGE_REL_NS =
            "http://schemas.openxmlformats.org/package/2006/relationships"
    }
}
