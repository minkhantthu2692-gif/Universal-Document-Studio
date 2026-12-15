package com.universaldocumentstudio.app.domain.ocr

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OcrLanguagePackModelsTest {

    private fun manifest(
        versionCode: Long = 1,
        byteSize: Long = 1_024,
        minAppVersionCode: Long = 0,
    ): OcrLanguagePackManifest = OcrLanguagePackManifest(
        packId = OcrPackId("tesseract-mya"),
        language = OcrLanguage("my", "Mymr"),
        engine = OcrEngineId("tesseract"),
        versionCode = versionCode,
        versionLabel = "v$versionCode",
        byteSize = byteSize,
        checksum = OcrPackChecksum("a".repeat(64)),
        source = OcrPackSource("https://example.invalid/mya.traineddata", "Apache-2.0"),
        minAppVersionCode = minAppVersionCode,
    )

    @Test
    fun `a valid manifest retains its metadata`() {
        val manifest = manifest()

        assertEquals("tesseract-mya", manifest.packId.value)
        assertEquals(OcrLanguage("my", "Mymr"), manifest.language)
        assertEquals(OcrEngineId("tesseract"), manifest.engine)
    }

    @Test
    fun `checksum normalizes case and rejects malformed values`() {
        val normalized = OcrPackChecksum.of("A".repeat(64))

        assertEquals("a".repeat(64), normalized.sha256)
        assertThrows(IllegalArgumentException::class.java) { OcrPackChecksum("ABC") }
        assertThrows(IllegalArgumentException::class.java) { OcrPackChecksum("g".repeat(64)) }
    }

    @Test
    fun `pack ids reject path separators and blank values`() {
        assertEquals("tesseract-mya", OcrPackId("tesseract-mya").value)
        assertThrows(IllegalArgumentException::class.java) { OcrPackId("") }
        assertThrows(IllegalArgumentException::class.java) { OcrPackId("a/b") }
        assertThrows(IllegalArgumentException::class.java) { OcrPackId("a\\b") }
    }

    @Test
    fun `manifest rejects non-positive size version and negative minimum app version`() {
        assertThrows(IllegalArgumentException::class.java) { manifest(versionCode = 0) }
        assertThrows(IllegalArgumentException::class.java) { manifest(byteSize = 0) }
        assertThrows(IllegalArgumentException::class.java) { manifest(minAppVersionCode = -1) }
    }

    @Test
    fun `language requires non-blank tag and script`() {
        assertThrows(IllegalArgumentException::class.java) { OcrLanguage("", "Mymr") }
        assertThrows(IllegalArgumentException::class.java) { OcrLanguage("my", " ") }
    }

    @Test
    fun `progress fraction is bounded`() {
        assertEquals(0f, OcrPackInstallProgress(0, 0).fraction)
        assertEquals(0.5f, OcrPackInstallProgress(50, 100).fraction)
        assertEquals(1f, OcrPackInstallProgress(150, 100).fraction)
    }

    @Test
    fun `the default dependency checker reports nothing`() = runTest {
        assertEquals(emptyList<OcrPackDependency>(), OcrPackDependencyChecker.None.dependentsOf(OcrPackId("p")))
    }
}
