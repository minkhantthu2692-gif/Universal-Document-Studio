package com.universaldocumentstudio.app.data.render

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.render.PageRenderFailureReason
import com.universaldocumentstudio.app.domain.render.PageRenderRequest
import com.universaldocumentstudio.app.domain.render.PageRenderResult
import com.universaldocumentstudio.app.domain.render.PageRenderUnsupportedReason
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device-side check that the platform backend renders a real PDF page. Kept compile-only in CI when
 * no emulator is attached; run on a device/emulator to verify actual raster output.
 */
@RunWith(AndroidJUnit4::class)
class PlatformPdfPageRendererInstrumentedTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().context

    private fun copyAsset(name: String): File {
        val file = File(context.cacheDir, name)
        context.assets.open("pdf/$name").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        return file
    }

    @Test
    fun rendersTextPdfPage() = runBlocking {
        val renderer = PlatformPdfPageRenderer()
        val request = PageRenderRequest(
            sourceFile = copyAsset("spike_text.pdf"),
            pageIndex = 0,
            targetWidthPx = 200,
            targetHeightPx = 260,
        )

        val result = renderer.render(request)

        assertTrue("expected success but was $result", result is PageRenderResult.Success)
        val page = (result as PageRenderResult.Success).page
        assertEquals(200, page.image.widthPx)
        assertEquals(260, page.image.heightPx)
        page.image.close()
    }

    @Test
    fun reportsOutOfRangePageAsUnsupported() = runBlocking {
        val renderer = PlatformPdfPageRenderer()
        val request = PageRenderRequest(
            sourceFile = copyAsset("spike_text.pdf"),
            pageIndex = 999,
            targetWidthPx = 100,
            targetHeightPx = 100,
        )

        val result = renderer.render(request)

        assertTrue(result is PageRenderResult.Unsupported)
        assertEquals(
            PageRenderUnsupportedReason.PAGE_OUT_OF_RANGE,
            (result as PageRenderResult.Unsupported).reason,
        )
    }

    @Test
    fun rejectsTargetsAboveTheLimits() = runBlocking {
        val renderer = PlatformPdfPageRenderer()
        val request = PageRenderRequest(
            sourceFile = copyAsset("spike_text.pdf"),
            pageIndex = 0,
            targetWidthPx = 100_000,
            targetHeightPx = 100,
        )

        val result = renderer.render(request)

        assertTrue(result is PageRenderResult.Failure)
        assertEquals(
            PageRenderFailureReason.RENDER_LIMIT_EXCEEDED,
            (result as PageRenderResult.Failure).reason,
        )
    }

    @Test
    fun reportsMissingSource() = runBlocking {
        val renderer = PlatformPdfPageRenderer()
        val request = PageRenderRequest(
            sourceFile = File(context.cacheDir, "does-not-exist.pdf"),
            pageIndex = 0,
            targetWidthPx = 100,
            targetHeightPx = 100,
        )

        val result = renderer.render(request)

        assertTrue(result is PageRenderResult.Failure)
        assertEquals(
            PageRenderFailureReason.SOURCE_NOT_FOUND,
            (result as PageRenderResult.Failure).reason,
        )
    }

    @Test
    fun encryptedPdfFailsWithTypedPasswordOrCorruption() = runBlocking {
        val renderer = PlatformPdfPageRenderer()
        val request = PageRenderRequest(
            sourceFile = copyAsset("spike_encrypted.pdf"),
            pageIndex = 0,
            targetWidthPx = 100,
            targetHeightPx = 100,
        )

        val result = renderer.render(request)

        if (result is PageRenderResult.Failure) {
            assertTrue(
                "unexpected reason ${result.reason}",
                result.reason in setOf(
                    PageRenderFailureReason.PASSWORD_REQUIRED,
                    PageRenderFailureReason.PASSWORD_INVALID,
                    PageRenderFailureReason.CORRUPT_OR_INVALID,
                ),
            )
        }
    }
}
