package com.universaldocumentstudio.app.data.pdf

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.pdf.PdfFailureReason
import com.universaldocumentstudio.app.domain.pdf.PdfTextDocument
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractionRequest
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractionResult
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented coverage for [PlatformPdfTextExtractor] over the committed P0.5 corpus plus generated
 * cases. This is a plain `AndroidJUnitRunner` test (no Compose test host), so it runs on the physical
 * Redmi Note 13 5G even though MIUI blocks the Compose test host.
 */
@RunWith(AndroidJUnit4::class)
class PlatformPdfTextExtractorTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val assetContext = instrumentation.context
    private val workDir = File(context.cacheDir, "pdf-extraction-test").apply { mkdirs() }
    private val extractor = PlatformPdfTextExtractor()

    @Before
    fun setUp() {
        workDir.mkdirs()
    }

    @Test
    fun extractsTextAndGeometryFromTheCommittedTextCorpus() = runBlocking {
        val file = copyAsset("spike_text.pdf")

        val document = success(extractor.extract(PdfTextExtractionRequest(sourceFile = file)))

        assertEquals(2, document.pageCount)
        assertEquals(2, document.pages.size)
        assertFalse(document.truncated)

        val firstPage = document.pages.first { it.pageIndex == 0 }
        assertTrue("page 0 should contain text", firstPage.hasText)
        assertTrue(
            "expected the corpus text, got: ${firstPage.text}",
            firstPage.text.contains("Universal Document Studio", ignoreCase = true),
        )
        assertTrue("selection should yield line bounds", firstPage.runsWithBounds > 0)

        firstPage.runs.forEach { run ->
            val bounds = run.bounds ?: return@forEach
            assertEquals(0, run.mapping.pageIndex)
            assertTrue("bounds left ${bounds.left}", bounds.left >= -1f)
            assertTrue("bounds top ${bounds.top}", bounds.top >= -1f)
            assertTrue(
                "bounds right ${bounds.right} > page width ${firstPage.size.widthPoints}",
                bounds.right <= firstPage.size.widthPoints + 1f,
            )
            assertTrue(
                "bounds bottom ${bounds.bottom} > page height ${firstPage.size.heightPoints}",
                bounds.bottom <= firstPage.size.heightPoints + 1f,
            )
        }
    }

    @Test
    fun extractsTheCommittedLinksCorpus() = runBlocking {
        val file = copyAsset("spike_links.pdf")

        val document = success(extractor.extract(PdfTextExtractionRequest(sourceFile = file)))

        assertEquals(2, document.pageCount)
        assertEquals(2, document.pages.size)
    }

    @Test
    fun imageOnlyCorpusIsSuccessWithNoTextRatherThanUnsupported() = runBlocking {
        val file = copyAsset("spike_image_only.pdf")

        val document = success(extractor.extract(PdfTextExtractionRequest(sourceFile = file)))

        assertEquals(1, document.pageCount)
        assertEquals(0, document.pages[0].runs.size)
        assertFalse(document.pages[0].hasText)
        assertEquals(0, document.pagesWithText)
    }

    @Test
    fun encryptedCorpusReportsPasswordStatesAndOpensWithTheCorrectPassword() = runBlocking {
        val file = copyAsset("spike_encrypted.pdf")

        val missing = extractor.extract(PdfTextExtractionRequest(sourceFile = file))
        assertEquals(PdfFailureReason.PASSWORD_REQUIRED, failureReason(missing))

        val wrong = extractor.extract(
            PdfTextExtractionRequest(sourceFile = file, password = "wrong-password"),
        )
        assertEquals(PdfFailureReason.PASSWORD_INVALID, failureReason(wrong))

        val correct = extractor.extract(
            PdfTextExtractionRequest(sourceFile = file, password = "spike"),
        )
        val document = success(correct)
        assertEquals(1, document.pageCount)
        assertTrue(
            "expected the encrypted corpus text, got: ${document.pages[0].text}",
            document.pages[0].text.contains("Encrypted PDF spike", ignoreCase = true),
        )
    }

    @Test
    fun corruptInputsReturnTypedFailures() = runBlocking {
        val zero = File(workDir, "generated_zero_bytes.pdf").apply { writeBytes(ByteArray(0)) }
        assertEquals(
            PdfFailureReason.EMPTY_DOCUMENT,
            failureReason(extractor.extract(PdfTextExtractionRequest(sourceFile = zero))),
        )

        val random = File(workDir, "generated_random_bytes.pdf").apply {
            writeBytes(Random(7).nextBytes(4096))
        }
        assertEquals(
            PdfFailureReason.CORRUPT_OR_INVALID,
            failureReason(extractor.extract(PdfTextExtractionRequest(sourceFile = random))),
        )

        val valid = copyAsset("spike_text.pdf").readBytes()
        val truncated = File(workDir, "generated_truncated.pdf").apply {
            writeBytes(valid.copyOf(valid.size * 2 / 5))
        }
        assertEquals(
            PdfFailureReason.CORRUPT_OR_INVALID,
            failureReason(extractor.extract(PdfTextExtractionRequest(sourceFile = truncated))),
        )
    }

    @Test
    fun missingSourceReturnsIoFailure() = runBlocking {
        val missing = File(workDir, "does-not-exist.pdf")

        assertEquals(
            PdfFailureReason.IO_ERROR,
            failureReason(extractor.extract(PdfTextExtractionRequest(sourceFile = missing))),
        )
    }

    @Test
    fun pageCapProducesATruncatedDocument() = runBlocking {
        val file = createTextPdf("generated_8_pages.pdf", pageCount = 8)

        val document = success(
            extractor.extract(PdfTextExtractionRequest(sourceFile = file, maxPages = 3)),
        )

        assertEquals(8, document.pageCount)
        assertEquals(3, document.pages.size)
        assertEquals(listOf(0, 1, 2), document.pages.map { it.pageIndex })
        assertTrue(document.truncated)
    }

    @Test
    fun lineCapMarksThePageAndDocumentAsTruncated() = runBlocking {
        val file = createTextPdf("generated_line_cap.pdf", pageCount = 1)

        val document = success(
            extractor.extract(
                PdfTextExtractionRequest(
                    sourceFile = file,
                    maxLinesPerPage = 2,
                ),
            ),
        )

        assertTrue(document.truncated)
        assertTrue(document.pages.single().truncated)
        assertEquals(2, document.pages.single().runs.size)
    }

    @Test
    fun extractsEveryPageOfAGeneratedDocument() = runBlocking {
        val file = createTextPdf("generated_40_pages.pdf", pageCount = 40)

        val document = success(extractor.extract(PdfTextExtractionRequest(sourceFile = file)))

        assertEquals(40, document.pageCount)
        assertEquals(40, document.pages.size)
        assertFalse(document.truncated)
        assertTrue(document.pages.all { it.hasText })
    }

    @Test
    fun cancellationIsNotSwallowedAsTypedFailure() = runBlocking {
        val file = createTextPdf("generated_cancel.pdf", pageCount = 40)

        val outcome = runCatching {
            withTimeout(1L) {
                extractor.extract(PdfTextExtractionRequest(sourceFile = file))
            }
        }

        outcome.getOrNull()?.let { result ->
            assertTrue("timed-out extraction must not return a failure: $result", result is PdfTextExtractionResult.Success)
        }
        outcome.exceptionOrNull()?.let { error ->
            assertTrue("unexpected error: $error", error is TimeoutCancellationException)
        }
    }

    @Test
    fun recordsTimingAndMemoryForTheTextCorpus() = runBlocking {
        val file = copyAsset("spike_text.pdf")
        val pssBefore = pssKb()
        val start = SystemClock.elapsedRealtimeNanos()

        val result = extractor.extract(PdfTextExtractionRequest(sourceFile = file))

        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000L
        val pssAfter = pssKb()
        assertTrue(result is PdfTextExtractionResult.Success)
        Log.i(
            TAG,
            "P2.1 spike_text.pdf extractMs=$elapsedMs pssDeltaKb=${pssAfter - pssBefore} ${summary(result)}",
        )
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @Suppress("DEPRECATION")
    fun verifiesTextContentsBoundsAndSelectionBoundsOnDevice() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM)
        val file = copyAsset("spike_text.pdf")

        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                renderer.openPage(0).use { page ->
                    val textContents = page.textContents
                    val textBounds = textContents.sumOf { it.bounds.size }
                    val raw = textContents.joinToString(separator = "") { it.text }
                    val firstLine = raw.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                    val start = raw.indexOf(firstLine)
                    val end = start + firstLine.length

                    val selection = page.selectContent(
                        SelectionBoundary(start),
                        SelectionBoundary(end),
                    )
                    val selectionBounds = selection
                        ?.selectedTextContents
                        ?.sumOf { it.bounds.size }
                        ?: 0

                    Log.i(
                        TAG,
                        "P2.1 geometry probe textChars=${raw.length} " +
                            "textContentsBounds=$textBounds selectionBounds=$selectionBounds",
                    )
                    assertTrue("selection must yield bounds on this device", selectionBounds > 0)
                }
            }
        }
    }

    private fun copyAsset(name: String): File {
        val target = File(workDir, name)
        assetContext.assets.open("pdf/$name").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private fun createTextPdf(name: String, pageCount: Int): File {
        val document = PdfDocument()
        try {
            repeat(pageCount) { index ->
                val info = PdfDocument.PageInfo.Builder(595, 842, index + 1).create()
                val page = document.startPage(info)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                val paint = Paint().apply {
                    isAntiAlias = true
                    color = Color.BLACK
                    textSize = 18f
                }
                canvas.drawText("Hello PDF page ${index + 1}", 40f, 70f, paint)
                paint.textSize = 12f
                repeat(6) { line ->
                    canvas.drawText(
                        "Generated line ${line + 1} on page ${index + 1}.",
                        40f,
                        110f + line * 22f,
                        paint,
                    )
                }
                document.finishPage(page)
            }
            return File(workDir, name).also { target ->
                target.outputStream().use { document.writeTo(it) }
            }
        } finally {
            document.close()
        }
    }

    private fun success(result: PdfTextExtractionResult): PdfTextDocument {
        assertTrue("expected success but was $result", result is PdfTextExtractionResult.Success)
        return (result as PdfTextExtractionResult.Success).document
    }

    private fun failureReason(result: PdfTextExtractionResult): PdfFailureReason {
        assertTrue("expected failure but was $result", result is PdfTextExtractionResult.Failure)
        return (result as PdfTextExtractionResult.Failure).reason
    }

    @Suppress("DEPRECATION")
    private fun pssKb(): Int {
        val memoryInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memoryInfo)
        return memoryInfo.totalPss
    }

    private fun summary(result: PdfTextExtractionResult): String = when (result) {
        is PdfTextExtractionResult.Success ->
            "pages=${result.document.pageCount} extracted=${result.document.pages.size} " +
                "runs=${result.document.totalRuns} withBounds=${result.document.runsWithBounds}"

        is PdfTextExtractionResult.Unsupported ->
            "unsupported=${result.reason} pageCount=${result.pageCount}"

        is PdfTextExtractionResult.Failure ->
            "failure=${result.reason} detail=${result.detail}"
    }

    private companion object {
        const val TAG = "PdfExtraction"
    }
}
