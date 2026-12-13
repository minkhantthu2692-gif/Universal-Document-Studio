package com.universaldocumentstudio.app.spike.pptx

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class PptxPackageGuardTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun corpus(name: String = "spike_basic.pptx"): File {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("pptx/$name"))
        val target = File(temporaryFolder.newFolder(), name)
        stream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        return target
    }

    private fun rewritten(
        source: File,
        name: String,
        transform: (Map<String, ByteArray>) -> Map<String, ByteArray>,
    ): File {
        val entries = linkedMapOf<String, ByteArray>()
        ZipFile(source).use { zip ->
            zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
                entries[entry.name] = zip.getInputStream(entry).use { it.readBytes() }
            }
        }
        val target = File(temporaryFolder.newFolder(), name)
        ZipOutputStream(target.outputStream()).use { zip ->
            transform(entries).forEach { (entryName, bytes) ->
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return target
    }

    @Test
    fun `non zip input is rejected`() {
        val file = temporaryFolder.newFile("not-a-pptx.pptx")
        file.writeText("this is not a package")
        assertThrows(NotAPptxPackageException::class.java) { PptxImporter.import(file) }
    }

    @Test
    fun `truncated package is rejected`() {
        val source = corpus()
        val bytes = source.readBytes()
        val truncated = temporaryFolder.newFile("truncated.pptx")
        truncated.writeBytes(bytes.copyOf(bytes.size / 2))
        assertThrows(NotAPptxPackageException::class.java) { PptxImporter.import(truncated) }
    }

    @Test
    fun `missing presentation part is rejected`() {
        val file = rewritten(corpus(), "missing-presentation.pptx") { entries ->
            entries.filterKeys { it != "ppt/presentation.xml" }
        }
        assertThrows(MalformedPptxPackageException::class.java) { PptxImporter.import(file) }
    }

    @Test
    fun `missing slide part is rejected`() {
        val file = rewritten(corpus(), "missing-slide.pptx") { entries ->
            entries.filterKeys { it != "ppt/slides/slide2.xml" }
        }
        assertThrows(MalformedPptxPackageException::class.java) { PptxImporter.import(file) }
    }

    @Test
    fun `path traversal entry is rejected`() {
        val file = rewritten(corpus(), "traversal.pptx") { entries ->
            entries + ("../escape.xml" to "<x/>".toByteArray())
        }
        assertThrows(UnsafePptxPackageException::class.java) { PptxImporter.import(file) }
    }

    @Test
    fun `absolute and backslash entry names are rejected`() {
        val absolute = rewritten(corpus(), "absolute.pptx") { entries ->
            entries + ("/ppt/evil.xml" to "<x/>".toByteArray())
        }
        assertThrows(UnsafePptxPackageException::class.java) { PptxImporter.import(absolute) }

        val backslash = rewritten(corpus(), "backslash.pptx") { entries ->
            entries + ("ppt\\evil.xml" to "<x/>".toByteArray())
        }
        assertThrows(UnsafePptxPackageException::class.java) { PptxImporter.import(backslash) }
    }

    @Test
    fun `entry and total size limits are enforced`() {
        val file = rewritten(corpus(), "large-entry.pptx") { entries ->
            entries + ("ppt/media/oversized.bin" to ByteArray(8_192))
        }
        assertThrows(UnsafePptxPackageException::class.java) {
            PptxImporter.import(file, PptxReadLimits(maxEntryBytes = 4_096))
        }
        assertThrows(UnsafePptxPackageException::class.java) {
            PptxImporter.import(file, PptxReadLimits(maxTotalUncompressedBytes = 16_384))
        }
    }

    @Test
    fun `compression ratio bomb is rejected before inflation`() {
        val file = rewritten(corpus(), "bomb.pptx") { entries ->
            entries + ("ppt/media/bomb.bin" to ByteArray(4 * 1024 * 1024))
        }
        assertThrows(UnsafePptxPackageException::class.java) {
            PptxImporter.import(
                file,
                PptxReadLimits(
                    compressionRatioCheckThresholdBytes = 1_024,
                    maxCompressionRatio = 20.0,
                ),
            )
        }
    }

    @Test
    fun `doctype and external entities are rejected`() {
        val file = rewritten(corpus(), "xxe.pptx") { entries ->
            val slide = String(entries.getValue("ppt/slides/slide1.xml"), Charsets.UTF_8)
            val injected = slide.replaceFirst(
                "?>",
                "?>\n<!DOCTYPE p:sld [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>",
            ).replace("Universal Document Studio PPTX Spike", "&xxe;")
            entries + ("ppt/slides/slide1.xml" to injected.toByteArray())
        }
        assertThrows(MalformedPptxPackageException::class.java) { PptxImporter.import(file) }
    }

    @Test
    fun `slide count limit is enforced`() {
        val exception = assertThrows(MalformedPptxPackageException::class.java) {
            PptxImporter.import(corpus(), PptxReadLimits(maxSlideCount = 2))
        }
        assertTrue(exception.message?.contains("limit") == true)
    }
}
