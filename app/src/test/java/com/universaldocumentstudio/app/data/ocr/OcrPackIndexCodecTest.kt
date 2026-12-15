package com.universaldocumentstudio.app.data.ocr

import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import com.universaldocumentstudio.app.domain.ocr.OcrEngineId
import com.universaldocumentstudio.app.domain.ocr.OcrLanguage
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackManifest
import com.universaldocumentstudio.app.domain.ocr.OcrPackChecksum
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import com.universaldocumentstudio.app.domain.ocr.OcrPackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrPackIndexCodecTest {

    private fun installed(packId: String, versionCode: Long): InstalledOcrLanguagePack =
        InstalledOcrLanguagePack(
            manifest = OcrLanguagePackManifest(
                packId = OcrPackId(packId),
                language = OcrLanguage("my", "Mymr"),
                engine = OcrEngineId("tesseract"),
                versionCode = versionCode,
                versionLabel = "v$versionCode",
                byteSize = 1_024,
                checksum = OcrPackChecksum("a".repeat(64)),
                source = OcrPackSource("https://example.invalid/mya.traineddata", "Apache-2.0"),
                minAppVersionCode = 0,
            ),
            fileName = "$packId-${"a".repeat(16)}.pack",
            installedAtEpochMillis = 1_000L,
        )

    @Test
    fun `round trip preserves every pack and sorts by id`() {
        val packs = listOf(installed("zeta", 2), installed("alpha", 1))

        val decoded = OcrPackIndexCodec.decode(OcrPackIndexCodec.encode(packs))

        assertEquals(listOf("alpha", "zeta"), decoded.map { it.manifest.packId.value })
        assertEquals(packs.first { it.manifest.packId.value == "zeta" }, decoded.last())
    }

    @Test
    fun `blank and null input decode to an empty index`() {
        assertTrue(OcrPackIndexCodec.decode(null).isEmpty())
        assertTrue(OcrPackIndexCodec.decode("").isEmpty())
        assertTrue(OcrPackIndexCodec.decode("   ").isEmpty())
    }

    @Test
    fun `malformed json decodes to an empty index`() {
        assertTrue(OcrPackIndexCodec.decode("{not json").isEmpty())
    }

    @Test
    fun `unsupported version decodes to an empty index`() {
        val raw = """{"version":99,"packs":[]}"""

        assertTrue(OcrPackIndexCodec.decode(raw).isEmpty())
    }

    @Test
    fun `unknown fields are tolerated`() {
        val raw = OcrPackIndexCodec.encode(listOf(installed("alpha", 1)))
            .replaceFirst("{", """{"futureField":true,""")

        assertEquals(listOf("alpha"), OcrPackIndexCodec.decode(raw).map { it.manifest.packId.value })
    }
}
