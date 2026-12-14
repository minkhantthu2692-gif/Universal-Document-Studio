package com.universaldocumentstudio.app.data.pptx

import com.universaldocumentstudio.app.domain.image.EmbeddedImageLimits
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.PageOrientation
import com.universaldocumentstudio.app.domain.ir.ShapeKind
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.ir.TextRole
import com.universaldocumentstudio.app.domain.pptx.PptxReadLimits
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativePptxImportEngineTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()
    private val importer by lazy { PptxImportTestSupport(temporaryFolder) }

    @Test
    fun `presentation order size and metadata are imported`() {
        val source = importer.corpus("spike_basic.pptx")
        val result = importer.success(source)
        val document = result.document

        assertEquals(emptyList<String>(), DocumentIrValidator.validate(document).map { it.message })
        assertTrue(document.documentId.startsWith("pptx-"))
        assertEquals("PPTX spike basic", document.title)
        assertEquals("Universal Document Studio", document.metadata.author)
        assertEquals("P0.7 corpus", document.metadata.subject)
        assertEquals(listOf("spike", "ooxml", "pptx"), document.metadata.keywords)
        assertNotNull(document.metadata.createdAtEpochMillis)
        assertEquals(document.metadata.createdAtEpochMillis, document.metadata.modifiedAtEpochMillis)
        assertEquals("pptx-native", document.revisionInfo.createdBy)
        assertEquals(3, document.pages.size)
        assertEquals(listOf(0, 1, 2), document.pages.map { it.index })
        assertEquals(3, document.sourceInfo.pageCount)
        assertEquals("EMU", document.sourceInfo.originalUnits)
        assertEquals(SourceType.PPTX, document.sourceInfo.sourceType)
        assertEquals(3, result.stats.slideCount)
        assertEquals(1, result.stats.imageCount)
        val asset = document.assets.single()
        assertEquals(com.universaldocumentstudio.app.domain.ir.AssetKind.EMBEDDED_IMAGE, asset.kind)
        assertEquals("image/png", asset.mediaType)
        assertEquals(4, asset.widthPx)
        assertEquals(4, asset.heightPx)
        assertEquals("ppt/media/spike.png",
            asset.provenance?.parameters?.get("packagePart"))
        assertTrue(asset.storageRef.endsWith(".png"))
        document.pages.forEach { page ->
            assertEquals(960.0, page.size.width, 0.01)
            assertEquals(540.0, page.size.height, 0.01)
            assertEquals(LengthUnit.POINT, page.size.unit)
            assertEquals(PageOrientation.LANDSCAPE, page.size.orientation)
            assertEquals(SourceKind.PPTX, page.sourceMapping?.sourceKind)
            assertEquals(ExtractionMethod.NATIVE_STRUCTURE, page.sourceMapping?.extractionMethod)
            assertEquals("ppt/slides/slide${page.index + 1}.xml", page.sourceMapping?.packagePart)
        }
        assertEquals(LayoutMode.FIXED, document.documentSettings.defaultLayoutMode)
        assertEquals(960.0, document.documentSettings.pageSize?.width ?: 0.0, 0.01)
        assertEquals(540.0, document.documentSettings.pageSize?.height ?: 0.0, 0.01)
        assertTrue(document.sections.isEmpty())

        val json = DocumentIrCodec.encode(document)
        assertEquals(document, DocumentIrCodec.decode(json))
    }

    @Test
    fun `slide text shapes and group transforms are mapped`() {
        val result = importer.success(importer.corpus("spike_basic.pptx"))
        val slideOne = result.document.pages[0]
        val elements = slideOne.elements

        val heading = elements.first()
        assertEquals(ElementType.HEADING, heading.type)
        assertEquals("Universal Document Studio PPTX Spike", heading.text?.plainText)
        assertEquals(TextRole.TITLE, heading.text?.role)
        assertEquals(LayoutMode.FIXED, heading.layoutMode)
        assertEquals(66.0, heading.bounds?.x ?: 0.0, 0.01)
        assertEquals(28.75, heading.bounds?.y ?: 0.0, 0.01)
        assertEquals(828.0, heading.bounds?.width ?: 0.0, 0.01)
        assertEquals(104.38, heading.bounds?.height ?: 0.0, 0.01)
        assertEquals(true, heading.text?.runs?.first()?.style?.bold)
        assertEquals(40.0, heading.text?.runs?.first()?.style?.fontSizePt ?: 0.0, 0.01)
        assertEquals("p:sp#2/a:p[1]", heading.sourceMapping?.elementRef)
        assertEquals("ppt/slides/slide1.xml", heading.sourceMapping?.packagePart)

        val bodyParagraphs = elements.filter {
            it.type == ElementType.PARAGRAPH && it.text?.listInfo != null
        }
        assertEquals(2, bodyParagraphs.size)
        assertEquals("First bullet paragraph", bodyParagraphs[0].text?.plainText)
        assertEquals(false, bodyParagraphs[0].text?.listInfo?.ordered)
        assertEquals("\u2022", bodyParagraphs[0].text?.listInfo?.marker)
        assertEquals(0, bodyParagraphs[0].text?.listInfo?.level)
        assertEquals("p:sp#3/a:p[1]", bodyParagraphs[0].sourceMapping?.elementRef)
        assertEquals(true, bodyParagraphs[1].text?.listInfo?.ordered)
        assertEquals(1, bodyParagraphs[1].text?.listInfo?.level)
        assertEquals("Second bullet paragraph with bold", bodyParagraphs[1].text?.plainText)
        assertEquals(true, bodyParagraphs[1].text?.runs?.last()?.style?.bold)
        assertEquals(
            "p:sp#3/a:p[2]/a:r[2]",
            bodyParagraphs[1].text?.runs?.last()?.sourceMapping?.elementRef,
        )

        val decisionShape = elements.first {
            it.type == ElementType.SHAPE && it.shape?.fillColorArgb == 0xFF1F5C99L
        }
        assertEquals(ShapeKind.RECTANGLE, decisionShape.shape?.kind)
        assertEquals("roundRect", decisionShape.extensions["presetGeometry"]?.jsonPrimitive?.content)
        assertEquals(511.81, decisionShape.bounds?.x ?: 0.0, 0.01)
        assertEquals(141.73, decisionShape.bounds?.y ?: 0.0, 0.01)
        assertEquals(188.98, decisionShape.bounds?.width ?: 0.0, 0.01)
        assertEquals("p:sp#4", decisionShape.sourceMapping?.elementRef)
        val decisionText = elements.first { it.parentId == decisionShape.id }
        assertEquals(ElementType.PARAGRAPH, decisionText.type)
        assertEquals("Native OOXML parsing", decisionText.text?.plainText)
        assertEquals(true, decisionText.text?.runs?.first()?.style?.bold)

        val group = elements.first { it.type == ElementType.GROUP }
        assertEquals("p:grpSp#slide1-grp-1", group.sourceMapping?.elementRef)
        assertEquals(66.0, group.bounds?.x ?: 0.0, 0.01)
        assertEquals(314.96, group.bounds?.y ?: 0.0, 0.01)
        assertEquals(249.12, group.bounds?.width ?: 0.0, 0.01)
        assertEquals(39.37, group.bounds?.height ?: 0.0, 0.01)
        val groupedShapes = elements.filter {
            it.parentId == group.id && it.type == ElementType.SHAPE
        }
        assertEquals(2, groupedShapes.size)
        assertEquals(listOf(ShapeKind.RECTANGLE, ShapeKind.ELLIPSE), groupedShapes.map { it.shape?.kind })
        assertEquals(0xFF2E8B57L, groupedShapes[0].shape?.fillColorArgb)
        assertEquals(0xFF8B2E57L, groupedShapes[1].shape?.fillColorArgb)
        assertEquals(66.0, groupedShapes[0].bounds?.x ?: 0.0, 0.01)
        assertEquals(118.11, groupedShapes[0].bounds?.width ?: 0.0, 0.01)
        assertEquals(196.85, groupedShapes[1].bounds?.x ?: 0.0, 0.01)
        assertEquals(39.37, groupedShapes[0].bounds?.height ?: 0.0, 0.01)
        val groupedTexts = elements.filter { it.parentId in groupedShapes.map { shape -> shape.id } }
        assertEquals(
            listOf("Grouped note", "Second grouped note"),
            groupedTexts.map { it.text?.plainText },
        )
        assertEquals(
            setOf(groupedShapes[0].id, groupedShapes[1].id, groupedTexts[0].id, groupedTexts[1].id),
            group.group?.childElementIds?.toSet(),
        )
        assertEquals(
            "p:sp#20",
            groupedShapes[0].sourceMapping?.elementRef,
        )

        elements.forEach { element ->
            assertEquals(LayoutMode.FIXED, element.layoutMode)
            assertEquals(SourceKind.PPTX, element.sourceMapping?.sourceKind)
            assertEquals(ExtractionMethod.NATIVE_STRUCTURE, element.sourceMapping?.extractionMethod)
        }

        assertEquals(5, result.stats.shapeCount)
        assertEquals(9, result.stats.textElementCount)
        assertEquals(1, result.stats.imageCount)
        val image = elements.single { it.type == ElementType.IMAGE }
        assertEquals(66.0, image.bounds?.x ?: 0.0, 0.01)
        assertEquals(410.0, image.bounds?.y ?: 0.0, 0.01)
        assertEquals(72.0, image.bounds?.width ?: 0.0, 0.01)
        assertEquals(72.0, image.bounds?.height ?: 0.0, 0.01)
        assertEquals("p:pic#8", image.sourceMapping?.elementRef)
        assertEquals("Spike red square", image.image?.altText)
        assertEquals("spike.png", image.image?.title)
        assertEquals(result.document.assets.single().id, image.image?.assetId)
        assertTrue(elements.none { it.type == ElementType.CHART })
        assertTrue(elements.none { it.type == ElementType.TABLE })
    }

    @Test
    fun `hidden slides media connectors and motion are reported without lossy invention`() {
        val result = importer.success(importer.corpus("spike_basic.pptx"))
        val slideThree = result.document.pages[2]
        val codes = result.unsupportedFeatures.map { it.code }
        assertEquals(codes.size, codes.toSet().size)
        val expectedCodes = setOf(
            "THEME_NOT_APPLIED",
            "SLIDE_LAYOUT_NOT_APPLIED",
            "NOTES_SLIDE_NOT_IMPORTED",
            "HIDDEN_SLIDE",
            "MEDIA_CLIP",
            "SLIDE_TRANSITION",
            "ANIMATION",
            "CHART_NOT_EXTRACTED",
            "TABLE_NOT_EXTRACTED",
        )
        assertEquals(expectedCodes, codes.toSet())
        assertEquals(
            "Slide transitions are reported but not modeled.",
            result.unsupportedFeatures.first { it.code == "SLIDE_TRANSITION" }.detail,
        )
        assertEquals(
            "ppt/slides/slide3.xml",
            result.unsupportedFeatures.first { it.code == "HIDDEN_SLIDE" }.packagePart,
        )

        assertEquals(
            listOf("\u1019\u103c\u1014\u103a\u1019\u102c \u1010\u1004\u103a\u101e\u102c\u1038"),
            slideThree.elements.filter { it.type == ElementType.HEADING }
                .map { it.text?.plainText },
        )
        assertTrue(slideThree.elements.any { it.text?.plainText == "ဒီကော်တွဲမှာ စာကားများ" })
        assertTrue(slideThree.elements.none { it.type == ElementType.IMAGE })

        val connector = slideThree.elements.first {
            it.type == ElementType.SHAPE && it.shape?.kind == ShapeKind.LINE
        }
        assertEquals(0xFF1F5C99L, connector.shape?.strokeColorArgb)
        assertEquals(2.0, connector.shape?.strokeWidthPt ?: 0.0, 0.01)
        assertEquals(66.0, connector.bounds?.x ?: 0.0, 0.01)
        assertEquals(362.2, connector.bounds?.y ?: 0.0, 0.01)
        assertEquals(236.22, connector.bounds?.width ?: 0.0, 0.01)
        assertEquals(0.0, connector.bounds?.height ?: 0.0, 0.01)
        assertEquals("p:cxnSp#30", connector.sourceMapping?.elementRef)

        val expectedCharacters = result.document.pages
            .flatMap { page -> page.elements }
            .mapNotNull { element -> element.text?.plainText }
            .sumOf { it.length }
        assertEquals(expectedCharacters, result.stats.characterCount)
        assertFalse(result.warnings.any { it.contains("validation") })
    }

    @Test
    fun `unknown parts are preserved byte for byte`() {
        val source = importer.corpus("spike_basic.pptx")
        val target = temporaryFolder.newFolder("preserved-pptx")
        val result = importer.success(source, preserveTo = target)

        val unknownNames = result.unknownParts.map { it.name }.sorted()
        assertEquals(
            listOf(
                "customXml/item1.xml",
                "docProps/app.xml",
                "ppt/charts/chart1.xml",
                "ppt/media/clip.mp4",
                "ppt/media/spike.png",
                "ppt/notesSlides/notesSlide1.xml",
                "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
                "ppt/slideLayouts/slideLayout1.xml",
                "ppt/slideMasters/_rels/slideMaster1.xml.rels",
                "ppt/slideMasters/slideMaster1.xml",
                "ppt/theme/theme1.xml",
            ),
            unknownNames,
        )
        assertEquals(22, result.stats.partCount)
        assertEquals(11, result.stats.unknownPartCount)
        assertEquals(unknownNames.size, result.preservedUnknownParts.size)
        assertEquals(
            listOf(
                "[Content_Types].xml",
                "_rels/.rels",
                "docProps/core.xml",
                "ppt/_rels/presentation.xml.rels",
                "ppt/presentation.xml",
                "ppt/slides/_rels/slide1.xml.rels",
                "ppt/slides/_rels/slide2.xml.rels",
                "ppt/slides/_rels/slide3.xml.rels",
                "ppt/slides/slide1.xml",
                "ppt/slides/slide2.xml",
                "ppt/slides/slide3.xml",
            ),
            result.parts.filter { it.isKnown }.map { it.name }.sorted(),
        )
        ZipFile(source).use { zip ->
            result.preservedUnknownParts.forEach { part ->
                val expected = zip.getInputStream(zip.getEntry(part.entryName)).use { it.readBytes() }
                val actual = File(target, part.relativePath).readBytes()
                assertTrue(part.entryName, expected.contentEquals(actual))
                assertEquals(expected.sha256(), part.sha256)
                assertEquals(expected.size.toLong(), part.byteSize)
            }
        }
    }

    @Test
    fun `source package is never modified`() {
        val source = importer.corpus("spike_basic.pptx")
        val before = source.readBytes().sha256()

        val result = importer.success(source)

        assertEquals(before, source.readBytes().sha256())
        assertEquals(1, result.document.assets.size)
        assertTrue(result.stats.elapsedMs >= 0)
    }

    @Test
    fun `malformed embedded image is reported without an asset`() {
        val source = corpusWithReplacedEntry(
            "ppt/media/spike.png",
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
        )
        val assets = temporaryFolder.newFolder("assets")
        val result = importer.success(source, assetsTo = assets)

        assertEquals(0, result.stats.imageCount)
        assertTrue(result.document.assets.isEmpty())
        assertTrue(result.unsupportedFeatures.any { it.code == "EMBEDDED_IMAGE_MALFORMED" })
        assertEquals(emptyList<String>(), assets.list()?.toList())
    }

    @Test
    fun `oversized embedded image is rejected without an asset`() {
        val assets = temporaryFolder.newFolder("assets")
        val result = importer.success(
            importer.corpus("spike_basic.pptx"),
            limits = PptxReadLimits(
                imageLimits = EmbeddedImageLimits(maxImageBytes = 10),
            ),
            assetsTo = assets,
        )

        assertEquals(0, result.stats.imageCount)
        assertTrue(result.document.assets.isEmpty())
        assertTrue(result.unsupportedFeatures.any { it.code == "EMBEDDED_IMAGE_TOO_LARGE" })
        assertEquals(emptyList<String>(), assets.list()?.toList())
    }

    @Test
    fun `repeated import into the same asset directory reuses the stored image`() {
        val source = importer.corpus("spike_basic.pptx")
        val assets = temporaryFolder.newFolder("assets")
        val first = importer.success(source, assetsTo = assets)
        val second = importer.success(source, assetsTo = assets)

        assertEquals(first.document.assets.single().storageRef, second.document.assets.single().storageRef)
        assertEquals(1, assets.list()?.size)
        assertTrue(first.document.assets.single().sha256 == second.document.assets.single().sha256)
    }

    private fun corpusWithReplacedEntry(name: String, replacement: ByteArray): File {
        val target = temporaryFolder.newFile("replaced-${System.nanoTime()}.pptx")
        ZipFile(importer.corpus("spike_basic.pptx")).use { zip ->
            ZipOutputStream(target.outputStream()).use { output ->
                for (entry in zip.entries()) {
                    output.putNextEntry(ZipEntry(entry.name))
                    if (entry.name == name) {
                        output.write(replacement)
                    } else {
                        zip.getInputStream(entry).use { input -> input.copyTo(output) }
                    }
                    output.closeEntry()
                }
            }
        }
        return target
    }

    private fun ByteArray.sha256(): String =
        MessageDigest.getInstance("SHA-256").digest(this).toHex()
}
