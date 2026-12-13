package com.universaldocumentstudio.app.spike.pptx

import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.PageOrientation
import com.universaldocumentstudio.app.domain.ir.ShapeKind
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.TextRole
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

class PptxImporterTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun corpus(name: String): File {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("pptx/$name")) {
            "Missing test resource pptx/$name"
        }
        val target = temporaryFolder.newFile(name)
        stream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        return target
    }

    @Test
    fun `presentation order size and metadata are imported`() {
        val result = PptxImporter.import(corpus("spike_basic.pptx"))
        val document = result.document

        assertEquals(emptyList<String>(), DocumentIrValidator.validate(document).map { it.message })
        assertEquals("PPTX spike basic", document.title)
        assertEquals("Universal Document Studio", document.metadata.author)
        assertEquals("P0.7 corpus", document.metadata.subject)
        assertEquals(listOf("spike", "ooxml", "pptx"), document.metadata.keywords)
        assertEquals(3, document.pages.size)
        assertEquals(listOf(0, 1, 2), document.pages.map { it.index })
        assertEquals(3, document.sourceInfo.pageCount)
        assertEquals("EMU", document.sourceInfo.originalUnits)
        assertEquals(3, result.stats.slideCount)
        document.pages.forEach { page ->
            assertEquals(960.0, page.size.width, 0.01)
            assertEquals(540.0, page.size.height, 0.01)
            assertEquals(PageOrientation.LANDSCAPE, page.size.orientation)
            assertEquals(SourceKind.PPTX, page.sourceMapping?.sourceKind)
            assertEquals("ppt/slides/slide${page.index + 1}.xml", page.sourceMapping?.packagePart)
        }
        assertEquals(960.0, document.documentSettings.pageSize?.width ?: 0.0, 0.01)

        val json = DocumentIrCodec.encode(document)
        assertEquals(document, DocumentIrCodec.decode(json))
    }

    @Test
    fun `slide text shapes and group transforms are mapped`() {
        val result = PptxImporter.import(corpus("spike_basic.pptx"))
        val slideOne = result.document.pages[0]
        val elements = slideOne.elements

        val heading = elements.first()
        assertEquals(ElementType.HEADING, heading.type)
        assertEquals("Universal Document Studio PPTX Spike", heading.text?.plainText)
        assertEquals(TextRole.TITLE, heading.text?.role)
        assertEquals(66.0, heading.bounds?.x ?: 0.0, 0.01)
        assertEquals(28.75, heading.bounds?.y ?: 0.0, 0.01)
        assertEquals(828.0, heading.bounds?.width ?: 0.0, 0.01)
        assertEquals(104.38, heading.bounds?.height ?: 0.0, 0.01)
        assertEquals(true, heading.text?.runs?.first()?.style?.bold)
        assertEquals(40.0, heading.text?.runs?.first()?.style?.fontSizePt ?: 0.0, 0.01)

        val bodyParagraphs = elements.filter {
            it.type == ElementType.PARAGRAPH && it.text?.listInfo != null
        }
        assertEquals(2, bodyParagraphs.size)
        assertEquals("First bullet paragraph", bodyParagraphs[0].text?.plainText)
        assertEquals(false, bodyParagraphs[0].text?.listInfo?.ordered)
        assertEquals("\u2022", bodyParagraphs[0].text?.listInfo?.marker)
        assertEquals(true, bodyParagraphs[1].text?.listInfo?.ordered)
        assertEquals(1, bodyParagraphs[1].text?.listInfo?.level)
        assertEquals(true, bodyParagraphs[1].text?.runs?.last()?.style?.bold)

        val decisionShape = elements.first {
            it.type == ElementType.SHAPE && it.shape?.fillColorArgb == 0xFF1F5C99L
        }
        assertEquals(0xFF1F5C99L, decisionShape.shape?.fillColorArgb)
        assertEquals("Native OOXML parsing", elements.first {
            it.parentId == decisionShape.id
        }.text?.plainText)

        val image = elements.first { it.type == ElementType.IMAGE }
        val asset = result.document.assets.single()
        assertEquals(asset.id, image.image?.assetId)
        assertEquals("pptx:ppt/media/spike.png", asset.storageRef)
        assertEquals("image/png", asset.mediaType)
        assertEquals(4, asset.widthPx)
        assertEquals(4, asset.heightPx)
        assertNotNull(asset.sha256)

        val group = elements.first { it.type == ElementType.GROUP }
        val groupedShapes = elements.filter { it.parentId == group.id && it.type == ElementType.SHAPE }
        assertEquals(2, groupedShapes.size)
        assertEquals(listOf("Grouped note", "Second grouped note"), elements.filter {
            it.parentId in groupedShapes.map { shape -> shape.id }
        }.map { it.text?.plainText })
        assertEquals(66.0, group.bounds?.x ?: 0.0, 0.01)
        assertEquals(314.96, group.bounds?.y ?: 0.0, 0.01)
        assertEquals(249.12, group.bounds?.width ?: 0.0, 0.01)
        assertEquals(66.0, groupedShapes[0].bounds?.x ?: 0.0, 0.01)
        assertEquals(118.11, groupedShapes[0].bounds?.width ?: 0.0, 0.01)
        assertEquals(196.85, groupedShapes[1].bounds?.x ?: 0.0, 0.01)

        assertEquals(13, result.stats.shapeCount)
        assertEquals(2, result.stats.imageCount)
        assertEquals(1, result.stats.chartCount)
    }

    @Test
    fun `chart part is parsed into categories series and values`() {
        val result = PptxImporter.import(corpus("spike_basic.pptx"))
        val chart = result.document.pages[0].elements.first { it.type == ElementType.CHART }
        assertEquals(ChartKind.BAR, chart.chart?.kind)
        assertEquals("Revenue", chart.chart?.title)
        assertEquals(listOf("Q1", "Q2", "Q3"), chart.chart?.categories)
        assertEquals(listOf("Current", "Previous"), chart.chart?.series?.map { it.name })
        assertEquals(listOf(10.0, 20.0, 30.0), chart.chart?.series?.get(0)?.values)
        assertEquals(listOf(5.0, 15.0, 25.0), chart.chart?.series?.get(1)?.values)
        assertEquals(472.44, chart.bounds?.width ?: 0.0, 0.01)
        assertEquals(196.85, chart.bounds?.height ?: 0.0, 0.01)
    }

    @Test
    fun `table cells and notes are handled`() {
        val result = PptxImporter.import(corpus("spike_basic.pptx"))
        val slideTwo = result.document.pages[1]
        val table = slideTwo.elements.first { it.type == ElementType.TABLE }.table
        assertEquals(3, table?.rows?.size)
        assertEquals(2, table?.columnCount)
        assertEquals(0, table?.headerRowCount)
        assertEquals(
            listOf("Header A", "Header B"),
            table?.rows?.first()?.cells?.map { it.text?.plainText },
        )
        assertEquals(
            listOf("Cell A1", "Cell B1"),
            table?.rows?.get(1)?.cells?.map { it.text?.plainText },
        )
        assertEquals(1, result.stats.tableCount)

        val codes = result.unsupportedFeatures.map { it.code }.toSet()
        assertTrue(codes.contains("NOTES_SLIDE_NOT_IMPORTED"))
        assertTrue(codes.contains("SLIDE_LAYOUT_NOT_APPLIED"))
        assertTrue(codes.contains("THEME_NOT_APPLIED"))
        assertTrue(result.unknownParts.any { it.name == "ppt/notesSlides/notesSlide1.xml" })
        assertEquals(emptyList<String>(), result.warnings.filter { it.contains("validation") })
    }

    @Test
    fun `hidden slides media clips and motion are reported without being applied`() {
        val result = PptxImporter.import(corpus("spike_basic.pptx"))
        val slideThree = result.document.pages[2]
        val codes = result.unsupportedFeatures.map { it.code }.toSet()
        assertTrue(codes.contains("HIDDEN_SLIDE"))
        assertTrue(codes.contains("MEDIA_CLIP"))
        assertTrue(codes.contains("SLIDE_TRANSITION"))
        assertTrue(codes.contains("ANIMATION"))
        assertEquals(
            listOf("\u1019\u103c\u1014\u103a\u1019\u102c \u1010\u1004\u103a\u101e\u102c\u1038"),
            slideThree.elements.filter { it.type == ElementType.HEADING }
                .map { it.text?.plainText },
        )
        assertTrue(slideThree.elements.any { it.type == ElementType.IMAGE })
        assertEquals(
            "Slide transitions are reported but not modeled.",
            result.unsupportedFeatures.first { it.code == "SLIDE_TRANSITION" }.detail,
        )
    }

    @Test
    fun `unknown parts are preserved byte for byte`() {
        val source = corpus("spike_basic.pptx")
        val target = temporaryFolder.newFolder("preserved-pptx")
        val result = PptxImporter.import(source, preserveUnknownPartsTo = target)

        val unknownNames = result.unknownParts.map { it.name }.sorted()
        assertEquals(
            listOf(
                "customXml/item1.xml",
                "ppt/notesSlides/notesSlide1.xml",
                "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
                "ppt/slideLayouts/slideLayout1.xml",
                "ppt/slideMasters/_rels/slideMaster1.xml.rels",
                "ppt/slideMasters/slideMaster1.xml",
                "ppt/theme/theme1.xml",
            ),
            unknownNames,
        )
        assertEquals(unknownNames.size, result.preservedUnknownParts.size)
        ZipFile(source).use { zip ->
            result.preservedUnknownParts.forEach { part ->
                val expected = zip.getInputStream(zip.getEntry(part.entryName)).use { it.readBytes() }
                val actual = File(target, part.relativePath).readBytes()
                assertTrue(part.entryName, expected.contentEquals(actual))
                assertEquals(expected.sha256(), part.sha256)
            }
        }
    }

    @Test
    fun `source package is not modified and assets are referenced not embedded`() {
        val source = corpus("spike_basic.pptx")
        val before = source.readBytes().sha256()
        val result = PptxImporter.import(source)
        assertEquals(before, source.readBytes().sha256())
        assertTrue(result.document.assets.all { it.storageRef.startsWith("pptx:") })
        assertTrue(result.document.assets.none { it.storageRef.contains("://") })
        assertNotNull(result.document.assets.single().byteSize)
        assertNull(result.document.assets.single().derivedFromAssetId)
    }

    private fun ByteArray.sha256(): String =
        MessageDigest.getInstance("SHA-256").digest(this).toHex()
}
