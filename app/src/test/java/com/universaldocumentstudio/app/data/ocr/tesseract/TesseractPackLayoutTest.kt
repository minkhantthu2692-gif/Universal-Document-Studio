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
    fun `unsupported tags return null instead of guessing`() {
        assertNull(TesseractLanguage.toTessdataCode(OcrLanguage("my", "Mymr")))
        assertNull(TesseractLanguage.toTessdataCode(OcrLanguage("de", "Latn")))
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

    private fun installedPack(): InstalledOcrLanguagePack {
        val manifest = OcrLanguagePackManifest(
            packId = OcrPackId("tesseract-eng"),
            language = OcrLanguage("en", "Latn"),
            engine = OcrEngineId("tesseract"),
            versionCode = 1,
            versionLabel = "1",
            byteSize = 1,
            checksum = OcrPackChecksum("0123456789abcdef".repeat(4)),
            source = OcrPackSource("test", "Apache-2.0"),
            minAppVersionCode = 0,
        )
        return InstalledOcrLanguagePack(manifest, "payload.pack", 0L)
    }
}
