package com.universaldocumentstudio.app.data.docx

import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.HyperlinkKind
import com.universaldocumentstudio.app.domain.ir.PageOrientation
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.TextRole
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

class NativeDocxImportEngineTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()
    private val importer by lazy { DocxImportTestSupport(temporaryFolder) }

    private fun corpus(name: String): File {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("docx/$name")) {
            "Missing test resource docx/$name"
        }
        val target = temporaryFolder.newFile(name)
        stream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        return target
    }

    @Test
    fun `basic document is imported into valid flow IR`() {
        val result = importer.success(corpus("spike_basic.docx"))
        val document = result.document

        assertEquals(emptyList<String>(), DocumentIrValidator.validate(document).map { it.message })
        assertEquals("DOCX spike basic", document.title)
        assertEquals("Universal Document Studio", document.metadata.author)
        assertEquals("P0.6 corpus", document.metadata.subject)
        assertEquals(listOf("spike", "ooxml"), document.metadata.keywords)
        assertNotNull(document.metadata.createdAtEpochMillis)
        assertEquals(1, document.sections.size)
        assertEquals(SourceKind.DOCX, document.sections.single().sourceMapping?.sourceKind)
        assertEquals(
            ExtractionMethod.NATIVE_STRUCTURE,
            document.sections.single().sourceMapping?.extractionMethod,
        )

        val elements = document.sections.single().elements
        val types = elements.map { it.type }
        assertEquals(9, elements.size)
        assertEquals(
            listOf(
                ElementType.HEADING,
                ElementType.PARAGRAPH,
                ElementType.PARAGRAPH,
                ElementType.PARAGRAPH,
                ElementType.PARAGRAPH,
                ElementType.TABLE,
                ElementType.PARAGRAPH,
                ElementType.HEADING,
                ElementType.PARAGRAPH,
            ),
            types,
        )
        assertEquals(elements.indices.toList(), elements.map { it.order })

        val firstHeading = elements[0]
        assertEquals("Universal Document Studio DOCX Spike", firstHeading.text?.plainText)
        assertEquals(TextRole.HEADING, firstHeading.text?.role)
        assertEquals("Heading1", firstHeading.style?.reference)
        assertEquals(1, firstHeading.extensions["headingLevel"]?.jsonPrimitive?.int)
        assertEquals("word/document.xml", firstHeading.sourceMapping?.packagePart)
        assertEquals("w:p#1", firstHeading.sourceMapping?.elementRef)
        assertEquals(1.0, firstHeading.confidence?.score ?: -1.0, 0.0)

        val body = elements[1].text
        assertEquals(
            "Body text with bold italic runs and a underline.",
            body?.plainText,
        )
        assertEquals(listOf("Body text with ", "bold italic", " runs and a ", "underline", "."),
            body?.runs?.map { it.text })
        assertTrue(
            body?.runs?.all {
                it.sourceMapping?.packagePart == "word/document.xml" &&
                    !it.sourceMapping.elementRef.isNullOrBlank()
            } == true,
        )
        assertEquals(true, body?.runs?.get(1)?.style?.bold)
        assertEquals(true, body?.runs?.get(1)?.style?.italic)
        assertEquals(true, body?.runs?.get(3)?.style?.underline)

        val hyperlinkParagraph = elements[2].text
        assertEquals("Visit the project site.", hyperlinkParagraph?.plainText)
        val hyperlink = hyperlinkParagraph?.runs?.firstOrNull { it.hyperlink != null }?.hyperlink
        assertEquals("https://example.org/docx-spike", hyperlink?.target)
        assertEquals(HyperlinkKind.URL, hyperlink?.kind)

        val listParagraphs = listOf(elements[3], elements[4])
        assertEquals(
            listOf("First numbered item", "Second numbered item"),
            listParagraphs.map { it.text?.plainText },
        )
        listParagraphs.forEach { element ->
            assertEquals(null, element.text?.listInfo)
        }

        val table = elements[5].table
        assertNotNull(table)
        assertEquals(2, table?.columnCount)
        assertEquals(2, table?.rows?.size)
        assertEquals(1, table?.rows?.first()?.cells?.size)
        val mergedHeader = table?.rows?.first()?.cells?.single()
        assertEquals(2, mergedHeader?.columnSpan)
        assertEquals("Merged header spanning two columns", mergedHeader?.text?.plainText)
        assertEquals(
            listOf("Cell A1", "Cell B1"),
            table?.rows?.get(1)?.cells?.map { it.text?.plainText },
        )
        assertNotNull(mergedHeader?.sourceMapping?.elementRef)
        assertTrue(document.assets.isEmpty())
        assertTrue(result.unsupportedFeatures.any { it.code == "EMBEDDED_IMAGE_NOT_EXTRACTED" })
        assertTrue(result.unsupportedFeatures.any { it.code == "NUMBERING_NOT_EXTRACTED" })
        assertTrue(result.unknownParts.any { it.name == "word/media/spike.png" })
        assertTrue(result.unknownParts.any { it.name == "word/numbering.xml" })

        val myanmarParagraph = elements.last()
        assertEquals("Myanmar sample: မြန်မာ စာသား", myanmarParagraph.text?.plainText)

        val pageSize = document.documentSettings.pageSize
        assertEquals(595.3, pageSize?.width ?: 0.0, 0.01)
        assertEquals(841.9, pageSize?.height ?: 0.0, 0.01)
        assertEquals(PageOrientation.PORTRAIT, pageSize?.orientation)
        assertEquals(11, result.stats.paragraphCount)
        assertEquals(1, result.stats.tableCount)
        assertEquals(0, result.stats.imageCount)
        assertTrue(result.stats.characterCount > 200)

        val json = DocumentIrCodec.encode(document)
        assertEquals(document, DocumentIrCodec.decode(json))
    }

    @Test
    fun `unknown package parts are reported and preserved byte for byte`() {
        val source = corpus("spike_basic.docx")
        val preservationDirectory = temporaryFolder.newFolder("preserved")
        val result = importer.success(source, preserveTo = preservationDirectory)

        assertTrue(result.unknownParts.any { it.name == "customXml/item1.xml" })
        assertTrue(result.unknownParts.any { it.name == "word/unknownExtension/sample.bin" })
        assertTrue(result.unknownParts.any { it.name == "word/media/spike.png" })
        assertEquals(result.unknownParts.size, result.preservedUnknownParts.size)
        assertTrue(result.parts.any { it.name == "word/document.xml" && it.isKnown })

        val preserved = result.preservedUnknownParts.associateBy { it.entryName }
        ZipFile(source).use { zip ->
            preserved.forEach { (entryName, part) ->
                val expected = zip.getInputStream(zip.getEntry(entryName)).use { it.readBytes() }
                val actual = File(preservationDirectory, part.relativePath).readBytes()
                assertTrue(entryName, expected.contentEquals(actual))
                assertEquals(expected.size.toLong(), part.byteSize)
                assertEquals(expected.sha256(), part.sha256)
            }
        }
        assertEquals(
            "customXml/item1.xml",
            preserved.getValue("customXml/item1.xml").relativePath,
        )
    }

    @Test
    fun `mixed script document surfaces unsupported structures`() {
        val result = importer.success(corpus("spike_mixed.docx"))
        val document = result.document
        assertEquals(emptyList<String>(), DocumentIrValidator.validate(document).map { it.message })
        assertEquals("DOCX spike mixed", document.title)

        val codes = result.unsupportedFeatures.map { it.code }.toSet()
        assertTrue(codes.containsAll(
            listOf(
                "CONTENT_CONTROL",
                "FOOTNOTE_REFERENCE",
                "OMML_EQUATION",
                "VERTICAL_MERGE",
            ),
        ))

        val text = document.sections.single().elements
            .mapNotNull { it.text?.plainText }
            .joinToString("\n")
        assertTrue(
            text.contains(
                "\u1012\u102e\u101f\u102c\u1038 \u101c\u102f\u1015\u102b\u101e\u1031\u102c " +
                    "\u1019\u103c\u1014\u103a\u1019\u102c \u1005\u102c\u1000\u102c\u1038 " +
                    "Unicode \u1005\u102c\u101c\u102f\u1036\u1038\u1019\u103b\u102c\u1038",
            ),
        )
        assertTrue(text.contains("Text inside a content control"))
        assertTrue(text.contains("x+y=z"))
        assertTrue(text.contains("Trailing paragraph."))
        assertEquals(PageOrientation.LANDSCAPE, document.documentSettings.pageSize?.orientation)

        val table = document.sections.single().elements.first { it.type == ElementType.TABLE }.table
        assertEquals(2, table?.rows?.size)
        assertEquals("Vertically merged", table?.rows?.first()?.cells?.first()?.text?.plainText)
        assertEquals(
            JsonPrimitive("restart"),
            table?.rows?.first()?.cells?.first()?.extensions?.get("vMerge"),
        )

        assertTrue(
            result.unknownParts.any { it.name == "word/footnotes.xml" },
        )
        assertTrue(result.unknownParts.any { it.name == "word/comments.xml" })
        assertTrue(result.warnings.none { it.contains("validation reported") })
    }

    @Test
    fun `source package is not modified by import`() {
        val source = corpus("spike_basic.docx")
        val before = source.readBytes().sha256()
        importer.success(source)
        assertEquals(before, source.readBytes().sha256())
    }

    private fun ByteArray.sha256(): String =
        MessageDigest.getInstance("SHA-256").digest(this).toHex()
}
