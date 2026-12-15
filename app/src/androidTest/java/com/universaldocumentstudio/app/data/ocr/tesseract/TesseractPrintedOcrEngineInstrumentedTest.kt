package com.universaldocumentstudio.app.data.ocr.tesseract

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.data.ocr.LocalOcrLanguagePackRepository
import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import com.universaldocumentstudio.app.domain.ocr.LocalPrintedOcrRecognizer
import com.universaldocumentstudio.app.domain.ocr.OcrEngineId
import com.universaldocumentstudio.app.domain.ocr.OcrLanguage
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackManifest
import com.universaldocumentstudio.app.domain.ocr.OcrPackChecksum
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import com.universaldocumentstudio.app.domain.ocr.OcrPackInstallRequest
import com.universaldocumentstudio.app.domain.ocr.OcrPackInstallResult
import com.universaldocumentstudio.app.domain.ocr.OcrPackSource
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrFailureReason
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrRequest
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrResult
import com.universaldocumentstudio.app.domain.ocr.OcrTextQuality
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device end-to-end checks for the Tesseract adapter.
 *
 * Traineddata files are intentionally not committed (they are multi-megabyte Apache-2.0 binaries).
 * Provide them when running on a device or emulator:
 *
 * ```
 * adb push tools/ocr_bench/.local/tessdata/fast/eng.traineddata \
 *   /sdcard/Android/data/com.universaldocumentstudio.app/files/eng.traineddata
 * adb push tools/ocr_bench/.local/tessdata/fast/mya.traineddata \
 *   /sdcard/Android/data/com.universaldocumentstudio.app/files/mya.traineddata
 * ./gradlew :app:connectedDebugAndroidTest \
 *   -Pandroid.testInstrumentationRunnerArguments.tessdata=/sdcard/.../eng.traineddata \
 *   -Pandroid.testInstrumentationRunnerArguments.tessdataMya=/sdcard/.../mya.traineddata \
 *   -Pandroid.testInstrumentationRunnerArguments.tessdataEng=/sdcard/.../eng.traineddata
 * ```
 *
 * Each corpus test skips when its argument is absent, so the suite stays green without models. No
 * accuracy, latency or memory claim is made by these tests; they only confirm the path runs and
 * produces text or an explicit typed outcome.
 */
@RunWith(AndroidJUnit4::class)
class TesseractPrintedOcrEngineInstrumentedTest {

    @Test
    fun recognizesTheCommittedEnglishCorpusSample() = runBlocking {
        val traineddata = argumentFile("tessdata")
        assumeTrue(
            "Pass -e tessdata <path to eng.traineddata> to run the corpus recognition test",
            traineddata != null,
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = repository(context)
        val pack = install(repository, traineddata!!, "tesseract-eng", "en", "Latn")

        val result = recognize(context, repository, "ocr/clean_english_control.png", pack.manifest.packId)

        assertTrue("Unexpected result: $result", result is PrintedOcrResult.Success)
        val page = (result as PrintedOcrResult.Success).page
        assertTrue(
            "Expected English corpus text, got: ${page.normalizedText}",
            page.normalizedText.contains("Universal Document Studio"),
        )
        assertTrue("Expected at least one word box", page.words.isNotEmpty())
        assertEquals(OcrEngineId("tesseract"), page.engine)
    }

    @Test
    fun recognizesTheCommittedMyanmarCorpusSample() = runBlocking {
        val myanmarData = argumentFile("tessdataMya")
        assumeTrue(
            "Pass -e tessdataMya <path to mya.traineddata> to run the Myanmar corpus test",
            myanmarData != null,
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = repository(context)
        val pack = install(repository, myanmarData!!, "tesseract-mya", "my", "Mymr")

        val result = recognize(context, repository, "ocr/clean_mm_large.png", pack.manifest.packId)

        assertTrue("Unexpected result: $result", result is PrintedOcrResult.Success)
        val page = (result as PrintedOcrResult.Success).page
        assertTrue("Expected Myanmar text, got: ${page.normalizedText}", page.normalizedText.isNotBlank())
        assertEquals(pack.manifest.packId, page.packId)
        assertTrue("Expected structured output", page.words.isNotEmpty() || page.blocks.isNotEmpty())
    }

    @Test
    fun recognizesMixedBurmeseEnglishWithACompanionPack() = runBlocking {
        val myanmarData = argumentFile("tessdataMya")
        val englishData = argumentFile("tessdataEng")
        assumeTrue(
            "Pass -e tessdataMya and -e tessdataEng to run the mixed-script test",
            myanmarData != null && englishData != null,
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = repository(context)
        val myanmar = install(repository, myanmarData!!, "tesseract-mya", "my", "Mymr")
        val english = install(repository, englishData!!, "tesseract-eng", "en", "Latn")

        val result = recognize(
            context = context,
            repository = repository,
            assetName = "ocr/clean_mixed.png",
            packId = myanmar.manifest.packId,
            companions = listOf(english.manifest.packId),
        )

        assertTrue("Unexpected result: $result", result is PrintedOcrResult.Success)
        val page = (result as PrintedOcrResult.Success).page
        assertTrue("Expected recognized text", page.normalizedText.isNotBlank())
        assertEquals(listOf(english.manifest.packId), page.companionPacks.map { it.packId })
        assertFalse("A successful page should not read as unreadable", OcrTextQuality.isUnreadable(page))
    }

    @Test
    fun emptyInputIsReportedAsATypedFailure() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val empty = File(context.cacheDir, "ocr-empty-${System.nanoTime()}.png").apply { createNewFile() }
        val engine = TesseractPrintedOcrEngine(File(context.cacheDir, "ocr-engine-${System.nanoTime()}"))
        val repository = repository(context)

        val result = LocalPrintedOcrRecognizer(engine, repository)
            .recognize(PrintedOcrRequest(empty, OcrPackId("tesseract-eng")))

        assertEquals(PrintedOcrResult.Failure(PrintedOcrFailureReason.IMAGE_EMPTY), result)
    }

    private fun argumentFile(name: String): File? =
        InstrumentationRegistry.getArguments().getString(name)?.let(::File)?.takeIf { it.isFile }

    private fun repository(context: android.content.Context) = LocalOcrLanguagePackRepository(
        rootDirectory = File(context.cacheDir, "ocr-pack-${System.nanoTime()}"),
        currentAppVersionCode = 1,
    )

    private suspend fun install(
        repository: LocalOcrLanguagePackRepository,
        modelFile: File,
        packId: String,
        languageTag: String,
        script: String,
    ): InstalledOcrLanguagePack {
        val bytes = modelFile.readBytes()
        val manifest = OcrLanguagePackManifest(
            packId = OcrPackId(packId),
            language = OcrLanguage(languageTag, script),
            engine = OcrEngineId("tesseract"),
            versionCode = 1,
            versionLabel = "test",
            byteSize = bytes.size.toLong(),
            checksum = OcrPackChecksum.of(bytes.sha256()),
            source = OcrPackSource("P0.8 tessdata_fast", "Apache-2.0"),
            minAppVersionCode = 0,
        )
        val result = repository.install(OcrPackInstallRequest(manifest, modelFile))
        assertTrue("Install failed: $result", result is OcrPackInstallResult.Installed)
        return (result as OcrPackInstallResult.Installed).pack
    }

    private suspend fun recognize(
        context: android.content.Context,
        repository: LocalOcrLanguagePackRepository,
        assetName: String,
        packId: OcrPackId,
        companions: List<OcrPackId> = emptyList(),
    ): PrintedOcrResult {
        val image = File(context.cacheDir, "ocr-corpus-${System.nanoTime()}.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open(assetName).use { input ->
            image.outputStream().use { output -> input.copyTo(output) }
        }
        val engine = TesseractPrintedOcrEngine(File(context.cacheDir, "ocr-engine-${System.nanoTime()}"))
        return LocalPrintedOcrRecognizer(engine, repository).recognize(
            PrintedOcrRequest(image, packId, companionPackIds = companions),
        )
    }
}

private fun ByteArray.sha256(): String =
    MessageDigest.getInstance("SHA-256").digest(this)
        .joinToString(separator = "") { "%02x".format(it) }
