package com.universaldocumentstudio.app.data.ocr.tesseract

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.data.ocr.LocalOcrLanguagePackRepository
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
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device end-to-end check for the Tesseract adapter.
 *
 * The traineddata is intentionally not committed (it is a 4 MB Apache-2.0 binary). Provide it when
 * running on a device or emulator:
 *
 * ```
 * adb push tools/ocr_bench/.local/tessdata/fast/eng.traineddata \
 *   /sdcard/Android/data/com.universaldocumentstudio.app/files/eng.traineddata
 * ./gradlew :app:connectedDebugAndroidTest \
 *   -Pandroid.testInstrumentationRunnerArguments.tessdata=/sdcard/Android/data/com.universaldocumentstudio.app/files/eng.traineddata
 * ```
 *
 * Without that argument the corpus test is skipped; the malformed-input check still runs.
 */
@RunWith(AndroidJUnit4::class)
class TesseractPrintedOcrEngineInstrumentedTest {

    @Test
    fun recognizesTheCommittedEnglishCorpusSample() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val traineddata = InstrumentationRegistry.getArguments().getString("tessdata")?.let(::File)
        assumeTrue(
            "Pass -e tessdata <path to eng.traineddata> to run the corpus recognition test",
            traineddata?.isFile == true,
        )
        val modelFile = traineddata!!
        val context = instrumentation.targetContext
        val image = File(context.cacheDir, "ocr-corpus-${System.nanoTime()}.png")
        instrumentation.context.assets.open("ocr/clean_english_control.png").use { input ->
            image.outputStream().use { output -> input.copyTo(output) }
        }

        val root = File(context.cacheDir, "ocr-pack-${System.nanoTime()}")
        val repository = LocalOcrLanguagePackRepository(
            rootDirectory = root,
            currentAppVersionCode = 1,
        )
        val bytes = modelFile.readBytes()
        val manifest = OcrLanguagePackManifest(
            packId = OcrPackId("tesseract-eng"),
            language = OcrLanguage("en", "Latn"),
            engine = OcrEngineId("tesseract"),
            versionCode = 1,
            versionLabel = "test",
            byteSize = bytes.size.toLong(),
            checksum = OcrPackChecksum.of(bytes.sha256()),
            source = OcrPackSource("P0.8 tessdata_fast", "Apache-2.0"),
            minAppVersionCode = 0,
        )
        val installResult = repository.install(OcrPackInstallRequest(manifest, modelFile))
        assertTrue("Install failed: $installResult", installResult is OcrPackInstallResult.Installed)
        val pack = (installResult as OcrPackInstallResult.Installed).pack

        val engine = TesseractPrintedOcrEngine(File(context.cacheDir, "ocr-engine-${System.nanoTime()}"))
        val result = LocalPrintedOcrRecognizer(engine, repository)
            .recognize(PrintedOcrRequest(image, pack.manifest.packId))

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
    fun emptyInputIsReportedAsATypedFailure() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val empty = File(context.cacheDir, "ocr-empty-${System.nanoTime()}.png").apply { createNewFile() }
        val engine = TesseractPrintedOcrEngine(File(context.cacheDir, "ocr-engine-${System.nanoTime()}"))
        val repository = LocalOcrLanguagePackRepository(
            rootDirectory = File(context.cacheDir, "ocr-pack-${System.nanoTime()}"),
            currentAppVersionCode = 1,
        )

        val result = LocalPrintedOcrRecognizer(engine, repository)
            .recognize(PrintedOcrRequest(empty, OcrPackId("tesseract-eng")))

        assertEquals(PrintedOcrResult.Failure(PrintedOcrFailureReason.IMAGE_EMPTY), result)
    }
}

private fun ByteArray.sha256(): String =
    MessageDigest.getInstance("SHA-256").digest(this)
        .joinToString(separator = "") { "%02x".format(it) }
