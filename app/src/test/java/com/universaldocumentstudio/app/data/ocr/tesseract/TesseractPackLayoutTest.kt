package com.universaldocumentstudio.app.data.ocr.tesseract

import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import com.universaldocumentstudio.app.domain.ocr.OcrEngineId
import com.universaldocumentstudio.app.domain.ocr.OcrLanguage
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackManifest
import com.universaldocumentstudio.app.domain.ocr.OcrPackChecksum
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import com.universaldocumentstudio.app.domain.ocr.OcrPackSource
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TesseractPackLayoutTest {

    @Test
    fun `english tags map to the eng traineddata code`() {
        assertEquals("eng", TesseractLanguage.toTessdataCode(OcrLanguage("en", "Latn")))
        assertEquals("eng", TesseractLanguage.toTessdataCode(OcrLanguage("ENG", "Latn")))
        assertEquals("eng", TesseractLanguage.toTessdataCode(OcrLanguage(" en ", "Latn")))
    }

    @Test
    fun `myanmar tags map to the mya traineddata code`() {
        assertEquals("mya", TesseractLanguage.toTessdataCode(OcrLanguage("my", "Mymr")))
        assertEquals("mya", TesseractLanguage.toTessdataCode(OcrLanguage("MY", "Mymr")))
        assertEquals("mya", TesseractLanguage.toTessdataCode(OcrLanguage(" mya ", "Mymr")))
    }

    @Test
    fun `unsupported tags return null instead of guessing`() {
        assertNull(TesseractLanguage.toTessdataCode(OcrLanguage("de", "Latn")))
        assertNull(TesseractLanguage.toTessdataCode(OcrLanguage("th", "Thai")))
        assertNull(TesseractLanguage.toTessdataCode(OcrLanguage("xx", "Latn")))
    }

    @Test
    fun `combined language spec preserves order and collapses duplicates`() {
        assertEquals(
            "mya",
            TesseractLanguage.toTessdataSpec(listOf(OcrLanguage("my", "Mymr"))),
        )
        assertEquals(
            "mya+eng",
            TesseractLanguage.toTessdataSpec(
                listOf(OcrLanguage("my", "Mymr"), OcrLanguage("en", "Latn")),
            ),
        )
        assertEquals(
            "mya+eng",
            TesseractLanguage.toTessdataSpec(
                listOf(
                    OcrLanguage("mya", "Mymr"),
                    OcrLanguage("en", "Latn"),
                    OcrLanguage("eng", "Latn"),
                ),
            ),
        )
    }

    @Test
    fun `a mixed spec with an unknown language is not reduced`() {
        assertNull(
            TesseractLanguage.toTessdataSpec(
                listOf(OcrLanguage("my", "Mymr"), OcrLanguage("de", "Latn")),
            ),
        )
        assertNull(TesseractLanguage.toTessdataSpec(emptyList()))
    }

    @Test
    fun `pack layout is keyed by pack id and checksum prefix`() {
        val pack = installedPack()
        val root = File("root")
        val dataRoot = TesseractPackLayout.dataRoot(root, pack)
        assertEquals("tesseract-eng-0123456789abcdef", dataRoot.name)

        val traineddata = TesseractPackLayout.traineddataFile(root, pack, "eng")
        assertEquals(dataRoot, traineddata.parentFile.parentFile)
        assertEquals("tessdata", traineddata.parentFile.name)
        assertEquals("eng.traineddata", traineddata.name)
        assertTrue(traineddata.path.startsWith(root.path))
    }

    @Test
    fun `mixed pack layout includes every pack key`() {
        val root = File("root")
        val english = installedPack()
        val myanmar = installedPack(
            packId = "tesseract-mya",
            languageTag = "my",
            script = "Mymr",
            checksumSeed = "ffffffffffffffff",
        )
        val dataRoot = TesseractPackLayout.dataRoot(root, listOf(myanmar, english))
        assertEquals(
            "tesseract-mya-ffffffffffffffff-tesseract-eng-0123456789abcdef",
            dataRoot.name,
        )
    }

    private fun installedPack(
        packId: String = "tesseract-eng",
        languageTag: String = "en",
        script: String = "Latn",
        checksumSeed: String = "0123456789abcdef",
    ): InstalledOcrLanguagePack {
        val manifest = OcrLanguagePackManifest(
            packId = OcrPackId(packId),
            language = OcrLanguage(languageTag, script),
            engine = OcrEngineId("tesseract"),
            versionCode = 1,
            versionLabel = "1",
            byteSize = 1,
            checksum = OcrPackChecksum(checksumSeed.repeat(4)),
            source = OcrPackSource("test", "Apache-2.0"),
            minAppVersionCode = 0,
        )
        return InstalledOcrLanguagePack(manifest, "payload.pack", 0L)
    }
}
