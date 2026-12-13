package com.universaldocumentstudio.app.spike.pdf

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.RenderParams
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.os.ext.SdkExtensions
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * P0.5 feasibility probe. This is a test-only harness, not production PDF code.
 *
 * It measures platform PDF rendering, text/geometry, link and image metadata
 * availability against a synthetic corpus on the connected device. Results are
 * written to external app storage and logcat.
 */
@RunWith(AndroidJUnit4::class)
class PdfFeasibilityProbeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val assetContext = instrumentation.context
    private val workDir = File(context.cacheDir, "pdf-spike").apply { mkdirs() }
    private val results = mutableListOf<ProbeResult>()

    private val sdkInt = Build.VERSION.SDK_INT
    private val extensionVersion =
        if (sdkInt >= Build.VERSION_CODES.R) {
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S)
        } else {
            0
        }
    private val textApiAvailable = sdkInt >= Build.VERSION_CODES.VANILLA_ICE_CREAM ||
        (sdkInt >= Build.VERSION_CODES.R && extensionVersion >= 13)

    @Test
    fun probePdfCorpus() {
        logEnvironment()
        val samples = buildCorpus() + externalSamples()
        samples.forEach { sample ->
            val result = probe(sample)
            results += result
            Log.i(TAG, result.toJson().toString())
        }
        val repeatSample = externalSamples()
            .firstOrNull { it.name.contains("arxiv", ignoreCase = true) }
            ?: samples.first { it.name == "generated_text_3pages.pdf" }
        val repeatPssKb = repeatProbe(repeatSample, iterations = 6)
        writeReport(repeatPssKb)

        val text = result("spike_text.pdf")
        assertTrue("spike_text.pdf should open", text.opened)
        assertEquals("spike_text.pdf page count", 2, text.pageCount)
        if (textApiAvailable) {
            assertTrue("spike_text.pdf should expose text", (text.textChars ?: 0) > 0)
            assertTrue(
                "spike_text.pdf text mismatch: ${text.textPreview}",
                text.textPreview.orEmpty().contains("Universal Document Studio", ignoreCase = true),
            )
            assertTrue(
                "spike_text.pdf should expose line-level selection bounds",
                (text.lineSelectionBounds ?: 0) > 0,
            )
        }

        val links = result("spike_links.pdf")
        assertTrue("spike_links.pdf should open", links.opened)
        if (textApiAvailable) {
            assertTrue("spike_links.pdf should expose a link", (links.linkCount ?: 0) >= 1)
        }

        val imageOnly = result("spike_image_only.pdf")
        assertTrue("spike_image_only.pdf should open", imageOnly.opened)
        if (textApiAvailable) {
            assertEquals("spike_image_only.pdf should have no text", 0, imageOnly.textChars)
        }
        assertNotNull("spike_image_only.pdf should render", imageOnly.renderMs)

        val generated = result("generated_text_3pages.pdf")
        assertTrue("generated text PDF should open", generated.opened)
        assertEquals(3, generated.pageCount)
        if (textApiAvailable) {
            assertTrue(
                "generated text PDF text mismatch: ${generated.textPreview}",
                generated.textPreview.orEmpty().contains("Hello PDF page 1"),
            )
        }

        val manyPages = result("generated_many_pages_40.pdf")
        assertTrue("many-page PDF should open", manyPages.opened)
        assertEquals(40, manyPages.pageCount)

        val largePage = result("generated_large_page.pdf")
        assertTrue("large-page PDF should open", largePage.opened)
        assertNotNull("large-page PDF should render", largePage.renderMs)
        assertEquals(1080, largePage.renderedWidth)
        assertTrue("large-page render must be bounded", (largePage.renderedHeight ?: 0) <= 1620)

        val encrypted = result("spike_encrypted.pdf")
        assertTrue("encrypted PDF should open with the correct password", encrypted.opened)
        assertEquals(1, encrypted.pageCount)
        if (textApiAvailable) {
            assertTrue(
                "encrypted PDF should expose text",
                encrypted.textPreview.orEmpty().contains("Encrypted PDF spike"),
            )
        }

        val wrongPassword = result("spike_encrypted_wrong_password.pdf")
        assertFalse("encrypted PDF must reject a wrong password", wrongPassword.opened)
        assertNotNull("wrong password must report an error", wrongPassword.error)

        listOf("generated_zero_bytes.pdf", "generated_random_bytes.pdf", "generated_truncated.pdf")
            .forEach { name ->
                val corrupt = result(name)
                assertFalse("$name must not open", corrupt.opened)
                assertNotNull("$name must report an error", corrupt.error)
            }
    }

    private fun buildCorpus(): List<Sample> {
        workDir.mkdirs()
        val samples = mutableListOf<Sample>()

        samples += Sample("spike_text.pdf", copyAsset("spike_text.pdf"))
        samples += Sample("spike_links.pdf", copyAsset("spike_links.pdf"))
        samples += Sample("spike_image_only.pdf", copyAsset("spike_image_only.pdf"))
        samples += Sample("generated_text_3pages.pdf", createTextPdf("generated_text_3pages.pdf", pageCount = 3))
        samples += Sample("generated_many_pages_40.pdf", createTextPdf("generated_many_pages_40.pdf", pageCount = 40))
        samples += Sample("generated_image_only.pdf", createImageOnlyPdf("generated_image_only.pdf"))
        samples += Sample("generated_large_page.pdf", createLargePagePdf("generated_large_page.pdf"))

        val encrypted = copyAsset("spike_encrypted.pdf")
        samples += Sample("spike_encrypted.pdf", encrypted, password = "spike")
        samples += Sample(
            "spike_encrypted_wrong_password.pdf",
            File(workDir, "spike_encrypted_wrong_password.pdf").also {
                encrypted.copyTo(it, overwrite = true)
            },
            password = "wrong-password",
        )

        val textBytes = encryptedBytes("spike_text.pdf")
        samples += Sample(
            "generated_zero_bytes.pdf",
            File(workDir, "generated_zero_bytes.pdf").apply { writeBytes(ByteArray(0)) },
        )
        samples += Sample(
            "generated_random_bytes.pdf",
            File(workDir, "generated_random_bytes.pdf").apply {
                writeBytes(Random(42).nextBytes(4096))
            },
        )
        samples += Sample(
            "generated_truncated.pdf",
            File(workDir, "generated_truncated.pdf").apply {
                writeBytes(textBytes.copyOf(max(1, textBytes.size * 2 / 5)))
            },
        )
        return samples
    }

    private fun externalSamples(): List<Sample> {
        val root = context.getExternalFilesDir(null) ?: return emptyList()
        val directory = File(root, "pdf-spike/external")
        if (!directory.isDirectory) {
            return emptyList()
        }
        return directory
            .listFiles { file -> file.isFile && file.extension.equals("pdf", ignoreCase = true) }
            ?.sortedBy { it.name }
            ?.map { file ->
                Sample("external/${file.name}", file)
            }
            ?: emptyList()
    }

    private fun copyAsset(name: String): File {
        val target = File(workDir, name)
        assetContext.assets.open("pdf/$name").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private fun encryptedBytes(name: String): ByteArray =
        assetContext.assets.open("pdf/$name").use { it.readBytes() }

    private fun createTextPdf(name: String, pageCount: Int): File {
        val document = PdfDocument()
        try {
            repeat(pageCount) { index ->
                val info = PdfDocument.PageInfo.Builder(595, 842, index + 1).create()
                val page = document.startPage(info)
                drawTextPage(page.canvas, index)
                document.finishPage(page)
            }
            return File(workDir, name).also { target ->
                target.outputStream().use { document.writeTo(it) }
            }
        } finally {
            document.close()
        }
    }

    private fun createImageOnlyPdf(name: String): File {
        val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(32, 96, 160)
        }
        canvas.drawRect(40f, 40f, 760f, 200f, paint)
        paint.color = Color.rgb(220, 120, 32)
        canvas.drawCircle(400f, 360f, 120f, paint)
        paint.color = Color.BLACK
        paint.textSize = 36f
        canvas.drawText("Synthetic scan-like raster", 120f, 540f, paint)

        val document = PdfDocument()
        try {
            val info = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = document.startPage(info)
            page.canvas.drawBitmap(
                bitmap,
                null,
                android.graphics.Rect(24, 24, 571, 818),
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
            document.finishPage(page)
            return File(workDir, name).also { target ->
                target.outputStream().use { document.writeTo(it) }
            }
        } finally {
            document.close()
            bitmap.recycle()
        }
    }

    private fun createLargePagePdf(name: String): File {
        val document = PdfDocument()
        try {
            val info = PdfDocument.PageInfo.Builder(2000, 3000, 1).create()
            val page = document.startPage(info)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            val paint = Paint().apply {
                isAntiAlias = true
                color = Color.BLACK
                textSize = 64f
            }
            canvas.drawText("Large page PDF spike", 100f, 160f, paint)
            paint.textSize = 32f
            repeat(30) { line ->
                canvas.drawText(
                    "Large-page line ${line + 1}: bounded render memory probe",
                    100f,
                    240f + line * 48f,
                    paint,
                )
            }
            document.finishPage(page)
            return File(workDir, name).also { target ->
                target.outputStream().use { document.writeTo(it) }
            }
        } finally {
            document.close()
        }
    }

    private fun drawTextPage(canvas: Canvas, index: Int) {
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            isAntiAlias = true
            color = Color.BLACK
        }
        paint.textSize = 22f
        canvas.drawText("Hello PDF page ${index + 1}", 40f, 70f, paint)
        paint.textSize = 14f
        repeat(8) { line ->
            canvas.drawText(
                "Generated line ${line + 1} on page ${index + 1}.",
                40f,
                120f + line * 26f,
                paint,
            )
        }
        paint.color = Color.rgb(40, 90, 160)
        canvas.drawRect(40f, 360f, 520f, 520f, paint)
        paint.color = Color.BLACK
        paint.textSize = 18f
        canvas.drawText("Vector rectangle above", 60f, 580f, paint)
    }

    private fun probe(sample: Sample): ProbeResult {
        val result = ProbeResult(
            name = sample.name,
            sizeBytes = sample.file.length(),
            passwordSupplied = sample.password != null,
        )
        val before = memorySnapshot()
        result.pssBeforeKb = before.pssKb
        result.javaHeapBeforeKb = before.javaHeapKb

        var pfd: ParcelFileDescriptor? = null
        val start = SystemClock.elapsedRealtimeNanos()
        try {
            pfd = ParcelFileDescriptor.open(sample.file, ParcelFileDescriptor.MODE_READ_ONLY)
            when {
                sdkInt >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> {
                    probeModern(pfd, sample.password, result)
                }

                sdkInt >= Build.VERSION_CODES.R && extensionVersion >= 13 -> {
                    probePreV(pfd, sample.password, result)
                }

                else -> {
                    probeLegacy(pfd, result)
                }
            }
        } catch (throwable: Throwable) {
            result.opened = false
            result.error = throwable.describe()
        } finally {
            runCatching { pfd?.close() }
        }
        result.totalProbeMs = elapsedMs(start)
        val after = memorySnapshot()
        result.pssAfterProbeKb = after.pssKb
        result.javaHeapAfterKb = after.javaHeapKb
        result.javaHeapDeltaKb = after.javaHeapKb - before.javaHeapKb
        return result
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun probeModern(
        pfd: ParcelFileDescriptor,
        password: String?,
        result: ProbeResult,
    ) {
        val loadParams = LoadParams.Builder()
            .apply { password?.let(::setPassword) }
            .build()
        val openStart = SystemClock.elapsedRealtimeNanos()
        PdfRenderer(pfd, loadParams).use { renderer ->
            result.opened = true
            result.pageCount = renderer.pageCount
            result.openMs = elapsedMs(openStart)
            result.pssAfterOpenKb = memorySnapshot().pssKb

            val pageSizes = mutableListOf<Pair<Int, Int>>()
            val textStart = SystemClock.elapsedRealtimeNanos()
            repeat(renderer.pageCount) { index ->
                renderer.openPage(index).use { page ->
                    pageSizes += page.width to page.height
                    val textContents = page.textContents
                    result.textRuns = (result.textRuns ?: 0) + textContents.size
                    result.textChars = (result.textChars ?: 0) + textContents.sumOf { it.text.length }
                    result.textBounds = (result.textBounds ?: 0) + textContents.sumOf { it.bounds.size }
                    if (index == 0) {
                        result.textPreview = textContents
                            .joinToString(" | ") { it.text }
                            .take(PREVIEW_LIMIT)
                        result.linkCount = page.linkContents.size
                        result.imageContentCount = page.imageContents.size
                        result.imageAltTexts = page.imageContents.map { it.altText }
                        result.formWidgetCount = page.formWidgetInfos.size
                        recordGeometry(
                            pageText = textContents.joinToString("") { it.text },
                            result = result,
                            search = page::searchText,
                            select = page::selectContent,
                        )
                    }
                }
            }
            result.textExtractMs = elapsedMs(textStart)
            result.pssAfterTextKb = memorySnapshot().pssKb
            result.pageSizes = pageSizes.map { "${it.first}x${it.second}" }
            renderModernPage(renderer, pageSizes, result)
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun renderModernPage(
        renderer: PdfRenderer,
        pageSizes: List<Pair<Int, Int>>,
        result: ProbeResult,
    ) {
        val index = largestPageIndex(pageSizes)
        val pageWidth = pageSizes[index].first
        val renderWidth = renderWidth(pageWidth)
        renderer.openPage(index).use { page ->
            val renderHeight = renderHeight(page.height, page.width, renderWidth)
            val bitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
            result.renderedWidth = renderWidth
            result.renderedHeight = renderHeight
            result.renderBitmapBytes = bitmap.byteCount
            val renderStart = SystemClock.elapsedRealtimeNanos()
            val params = RenderParams.Builder(RenderParams.RENDER_MODE_FOR_DISPLAY).build()
            page.render(bitmap, null, null, params)
            result.renderMs = elapsedMs(renderStart)
            result.bitmapClosedByRender = bitmap.isRecycled
            result.pssDuringRenderKb = memorySnapshot().pssKb
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun probePreV(
        pfd: ParcelFileDescriptor,
        password: String?,
        result: ProbeResult,
    ) {
        val loadParams = LoadParams.Builder()
            .apply { password?.let(::setPassword) }
            .build()
        val openStart = SystemClock.elapsedRealtimeNanos()
        PdfRendererPreV(pfd, loadParams).use { renderer ->
            result.opened = true
            result.pageCount = renderer.pageCount
            result.openMs = elapsedMs(openStart)
            result.pssAfterOpenKb = memorySnapshot().pssKb

            val pageSizes = mutableListOf<Pair<Int, Int>>()
            val textStart = SystemClock.elapsedRealtimeNanos()
            repeat(renderer.pageCount) { index ->
                renderer.openPage(index).use { page ->
                    pageSizes += page.width to page.height
                    val textContents = page.textContents
                    result.textRuns = (result.textRuns ?: 0) + textContents.size
                    result.textChars = (result.textChars ?: 0) + textContents.sumOf { it.text.length }
                    result.textBounds = (result.textBounds ?: 0) + textContents.sumOf { it.bounds.size }
                    if (index == 0) {
                        result.textPreview = textContents
                            .joinToString(" | ") { it.text }
                            .take(PREVIEW_LIMIT)
                        result.linkCount = page.linkContents.size
                        result.imageContentCount = page.imageContents.size
                        result.imageAltTexts = page.imageContents.map { it.altText }
                        result.formWidgetCount = page.formWidgetInfos.size
                        recordGeometry(
                            pageText = textContents.joinToString("") { it.text },
                            result = result,
                            search = page::searchText,
                            select = page::selectContent,
                        )
                    }
                }
            }
            result.textExtractMs = elapsedMs(textStart)
            result.pssAfterTextKb = memorySnapshot().pssKb
            result.pageSizes = pageSizes.map { "${it.first}x${it.second}" }
            renderPreVPage(renderer, pageSizes, result)
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun renderPreVPage(
        renderer: PdfRendererPreV,
        pageSizes: List<Pair<Int, Int>>,
        result: ProbeResult,
    ) {
        val index = largestPageIndex(pageSizes)
        val pageWidth = pageSizes[index].first
        val renderWidth = renderWidth(pageWidth)
        renderer.openPage(index).use { page ->
            val renderHeight = renderHeight(page.height, page.width, renderWidth)
            val bitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
            result.renderedWidth = renderWidth
            result.renderedHeight = renderHeight
            result.renderBitmapBytes = bitmap.byteCount
            val renderStart = SystemClock.elapsedRealtimeNanos()
            val params = RenderParams.Builder(RenderParams.RENDER_MODE_FOR_DISPLAY).build()
            page.render(bitmap, null, null, params)
            result.renderMs = elapsedMs(renderStart)
            result.bitmapClosedByRender = bitmap.isRecycled
            result.pssDuringRenderKb = memorySnapshot().pssKb
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun probeLegacy(pfd: ParcelFileDescriptor, result: ProbeResult) {
        val openStart = SystemClock.elapsedRealtimeNanos()
        PdfRenderer(pfd).use { renderer ->
            result.opened = true
            result.pageCount = renderer.pageCount
            result.openMs = elapsedMs(openStart)
            result.pssAfterOpenKb = memorySnapshot().pssKb

            val pageSizes = mutableListOf<Pair<Int, Int>>()
            repeat(renderer.pageCount) { index ->
                renderer.openPage(index).use { page ->
                    pageSizes += page.width to page.height
                }
            }
            result.pageSizes = pageSizes.map { "${it.first}x${it.second}" }
            result.textApiUnavailable = true

            val index = largestPageIndex(pageSizes)
            renderer.openPage(index).use { page ->
                val renderWidth = renderWidth(page.width)
                val renderHeight = renderHeight(page.height, page.width, renderWidth)
                val bitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
                result.renderedWidth = renderWidth
                result.renderedHeight = renderHeight
                result.renderBitmapBytes = bitmap.byteCount
                val renderStart = SystemClock.elapsedRealtimeNanos()
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                result.renderMs = elapsedMs(renderStart)
                result.bitmapClosedByRender = bitmap.isRecycled
                result.pssDuringRenderKb = memorySnapshot().pssKb
                bitmap.recycle()
            }
        }
    }

    private fun recordGeometry(
        pageText: String,
        result: ProbeResult,
        search: (String) -> List<android.graphics.pdf.models.PageMatchBounds>,
        select: (
            SelectionBoundary,
            SelectionBoundary,
        ) -> android.graphics.pdf.models.selection.PageSelection?,
    ) {
        if (pageText.isEmpty()) {
            return
        }
        val query = pageText
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.length >= 3 }
            ?.take(10)
            ?.trim()
            ?: return
        result.searchQuery = query
        runCatching {
            val matches = search(query)
            result.searchMatches = matches.size
            result.searchBounds = matches.sumOf { it.bounds.size }
            result.searchFirstBounds = matches.firstOrNull()
                ?.bounds
                ?.firstOrNull()
                ?.toString()
        }.onFailure { result.geometryError = it.describe() }

        val end = minOf(12, pageText.length)
        if (end > 1) {
            runCatching {
                val selection = select(SelectionBoundary(0), SelectionBoundary(end))
                result.selectionText = selection
                    ?.selectedTextContents
                    ?.joinToString("") { it.text }
                    ?.take(80)
                result.selectionBounds = selection
                    ?.selectedTextContents
                    ?.sumOf { it.bounds.size }
            }.onFailure { result.geometryError = it.describe() }
        }
        recordLineGeometry(pageText, result, select)
    }

    private fun recordLineGeometry(
        pageText: String,
        result: ProbeResult,
        select: (
            SelectionBoundary,
            SelectionBoundary,
        ) -> android.graphics.pdf.models.selection.PageSelection?,
    ) {
        val lineRanges = mutableListOf<IntRange>()
        var lineStart = 0
        var index = 0
        while (index <= pageText.length) {
            if (index == pageText.length || pageText[index] == '\n') {
                var lineEnd = index
                if (lineEnd > lineStart && pageText[lineEnd - 1] == '\r') {
                    lineEnd -= 1
                }
                if (lineEnd > lineStart) {
                    lineRanges += lineStart until lineEnd
                }
                lineStart = index + 1
            }
            index += 1
        }

        val start = SystemClock.elapsedRealtimeNanos()
        var matchedLines = 0
        var bounds = 0
        lineRanges.take(MAX_LINE_SELECTIONS).forEach { range ->
            runCatching {
                val selection = select(
                    SelectionBoundary(range.first),
                    SelectionBoundary(range.last + 1),
                )
                val lineBounds = selection?.selectedTextContents?.sumOf { it.bounds.size } ?: 0
                if (lineBounds > 0) {
                    matchedLines += 1
                }
                bounds += lineBounds
            }.onFailure { result.geometryError = it.describe() }
        }
        result.lineSelectionCount = lineRanges.size
        result.lineSelectionMatched = matchedLines
        result.lineSelectionBounds = bounds
        result.lineSelectionMs = elapsedMs(start)
    }

    private fun largestPageIndex(pageSizes: List<Pair<Int, Int>>): Int {
        var best = 0
        var bestArea = -1L
        pageSizes.forEachIndexed { index, size ->
            val area = size.first.toLong() * size.second.toLong()
            if (area > bestArea) {
                bestArea = area
                best = index
            }
        }
        return best
    }

    private fun renderWidth(pageWidth: Int): Int =
        if (pageWidth <= MAX_RENDER_WIDTH) pageWidth else MAX_RENDER_WIDTH

    private fun renderHeight(pageHeight: Int, pageWidth: Int, renderWidth: Int): Int =
        max(1, (pageHeight.toFloat() * renderWidth.toFloat() / pageWidth.toFloat()).roundToInt())

    private fun repeatProbe(sample: Sample, iterations: Int): List<Int> {
        val pssPoints = mutableListOf<Int>()
        repeat(iterations) { index ->
            val result = probe(sample)
            pssPoints += memorySnapshot().pssKb
            Log.i(
                TAG,
                "REPEAT index=$index pssKb=${pssPoints.last()} opened=${result.opened} " +
                    "textExtractMs=${result.textExtractMs} renderMs=${result.renderMs} " +
                    "error=${result.error}",
            )
            assertTrue("repeat iteration $index must open ${sample.name}", result.opened)
        }
        return pssPoints
    }

    private fun memorySnapshot(): MemorySnapshot {
        val memoryInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memoryInfo)
        val runtime = Runtime.getRuntime()
        return MemorySnapshot(
            pssKb = memoryInfo.totalPss,
            javaHeapKb = (runtime.totalMemory() - runtime.freeMemory()) / 1024,
        )
    }

    private fun logEnvironment() {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val environment = JSONObject()
            .put("sdkInt", sdkInt)
            .put("release", Build.VERSION.RELEASE)
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("buildFingerprint", Build.FINGERPRINT)
            .put("sExtensionVersion", extensionVersion)
            .put("textApiAvailable", textApiAvailable)
            .put("memoryClassMb", activityManager.memoryClass)
            .put("largeMemoryClassMb", activityManager.largeMemoryClass)
            .put("maxRenderWidthPx", MAX_RENDER_WIDTH)
        Log.i(TAG, "ENV $environment")
    }

    private fun writeReport(repeatPssKb: List<Int>) {
        val environment = JSONObject()
            .put("sdkInt", sdkInt)
            .put("release", Build.VERSION.RELEASE)
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("buildFingerprint", Build.FINGERPRINT)
            .put("sExtensionVersion", extensionVersion)
            .put("textApiAvailable", textApiAvailable)
            .put("maxRenderWidthPx", MAX_RENDER_WIDTH)
        val payload = JSONObject()
            .put("generatedAtEpochMs", System.currentTimeMillis())
            .put("environment", environment)
            .put("repeatPssKb", JSONArray(repeatPssKb))
            .put("samples", JSONArray().also { array ->
                results.forEach { array.put(it.toJson()) }
            })
        val reportText = payload.toString(2)
        val directories = listOfNotNull(
            context.getExternalFilesDir(null),
            context.filesDir,
        )
        directories.forEach { root ->
            val directory = File(root, "pdf-spike").apply { mkdirs() }
            File(directory, "p0-5-report.json").writeText(reportText)
        }
        Log.i(TAG, "REPORT $reportText")
    }

    private fun result(name: String): ProbeResult =
        requireNotNull(results.firstOrNull { it.name == name }) { "Missing result for $name" }

    private fun elapsedMs(startNanos: Long): Long =
        (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000L

    private fun Throwable.describe(): String =
        "${javaClass.name}: ${message.orEmpty()}".take(300)

    private data class Sample(
        val name: String,
        val file: File,
        val password: String? = null,
    )

    private data class MemorySnapshot(val pssKb: Int, val javaHeapKb: Long)

    private data class ProbeResult(
        val name: String,
        val sizeBytes: Long,
        val passwordSupplied: Boolean,
        var opened: Boolean = false,
        var error: String? = null,
        var openMs: Long? = null,
        var totalProbeMs: Long? = null,
        var pageCount: Int? = null,
        var textExtractMs: Long? = null,
        var textRuns: Int? = null,
        var textChars: Int? = null,
        var textBounds: Int? = null,
        var textPreview: String? = null,
        var searchQuery: String? = null,
        var searchMatches: Int? = null,
        var searchBounds: Int? = null,
        var searchFirstBounds: String? = null,
        var selectionText: String? = null,
        var selectionBounds: Int? = null,
        var lineSelectionCount: Int? = null,
        var lineSelectionMatched: Int? = null,
        var lineSelectionBounds: Int? = null,
        var lineSelectionMs: Long? = null,
        var geometryError: String? = null,
        var linkCount: Int? = null,
        var imageContentCount: Int? = null,
        var imageAltTexts: List<String> = emptyList(),
        var formWidgetCount: Int? = null,
        var renderedWidth: Int? = null,
        var renderedHeight: Int? = null,
        var renderMs: Long? = null,
        var renderBitmapBytes: Int? = null,
        var bitmapClosedByRender: Boolean? = null,
        var pageSizes: List<String> = emptyList(),
        var textApiUnavailable: Boolean = false,
        var pssBeforeKb: Int? = null,
        var pssAfterOpenKb: Int? = null,
        var pssAfterTextKb: Int? = null,
        var pssDuringRenderKb: Int? = null,
        var pssAfterProbeKb: Int? = null,
        var javaHeapBeforeKb: Long? = null,
        var javaHeapAfterKb: Long? = null,
        var javaHeapDeltaKb: Long? = null,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("name", name)
            .put("sizeBytes", sizeBytes)
            .put("passwordSupplied", passwordSupplied)
            .put("opened", opened)
            .put("error", error)
            .put("openMs", openMs)
            .put("totalProbeMs", totalProbeMs)
            .put("pageCount", pageCount)
            .put("textApiUnavailable", textApiUnavailable)
            .put("textExtractMs", textExtractMs)
            .put("textRuns", textRuns)
            .put("textChars", textChars)
            .put("textBounds", textBounds)
            .put("textPreview", textPreview)
            .put("searchQuery", searchQuery)
            .put("searchMatches", searchMatches)
            .put("searchBounds", searchBounds)
            .put("searchFirstBounds", searchFirstBounds)
            .put("selectionText", selectionText)
            .put("selectionBounds", selectionBounds)
            .put("lineSelectionCount", lineSelectionCount)
            .put("lineSelectionMatched", lineSelectionMatched)
            .put("lineSelectionBounds", lineSelectionBounds)
            .put("lineSelectionMs", lineSelectionMs)
            .put("geometryError", geometryError)
            .put("linkCount", linkCount)
            .put("imageContentCount", imageContentCount)
            .put("imageAltTexts", JSONArray(imageAltTexts))
            .put("formWidgetCount", formWidgetCount)
            .put("renderedWidth", renderedWidth)
            .put("renderedHeight", renderedHeight)
            .put("renderMs", renderMs)
            .put("renderBitmapBytes", renderBitmapBytes)
            .put("bitmapClosedByRender", bitmapClosedByRender)
            .put("pageSizes", JSONArray(pageSizes))
            .put("pssBeforeKb", pssBeforeKb)
            .put("pssAfterOpenKb", pssAfterOpenKb)
            .put("pssAfterTextKb", pssAfterTextKb)
            .put("pssDuringRenderKb", pssDuringRenderKb)
            .put("pssAfterProbeKb", pssAfterProbeKb)
            .put("javaHeapBeforeKb", javaHeapBeforeKb)
            .put("javaHeapAfterKb", javaHeapAfterKb)
            .put("javaHeapDeltaKb", javaHeapDeltaKb)
    }

    private companion object {
        const val TAG = "PdfSpike"
        const val PREVIEW_LIMIT = 400
        const val MAX_RENDER_WIDTH = 1080
        const val MAX_LINE_SELECTIONS = 64
    }
}
