package com.universaldocumentstudio.app.data.layout

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisOutcome
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisRequest
import com.universaldocumentstudio.app.domain.layout.LocalLayoutAnalyzer
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opt-in device-gated test for the Android bitmap decoder and production layout engine.
 *
 * Run with `-e layoutFixture /path/to/image.png`; without that argument (or when the file is
 * absent) the test is skipped. The fixture is only read; its SHA-256 must be unchanged.
 */
@RunWith(AndroidJUnit4::class)
class AndroidLayoutAnalysisInstrumentedTest {
    @Test
    fun decodesOptInFixtureAndAnalyzesWithoutModifyingSource() = runBlocking {
        val fixturePath = InstrumentationRegistry.getArguments().getString("layoutFixture")
        assumeTrue("Pass -e layoutFixture <path> to run this device-gated test", !fixturePath.isNullOrBlank())
        val file = File(fixturePath!!)
        assumeTrue("Layout fixture not found: $fixturePath", file.isFile)

        val before = sha256Hex(file)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        assumeTrue("Layout fixture is not a decodable image: $fixturePath", options.outWidth > 0 && options.outHeight > 0)

        val analyzer = LocalLayoutAnalyzer(
            ProjectionLayoutAnalysisEngine(AndroidBitmapLayoutImageDecoder()),
        )
        val outcome = analyzer.analyze(LayoutAnalysisRequest(file))
        assertTrue("expected layout success, was $outcome", outcome is LayoutAnalysisOutcome.Success)
        val page = (outcome as LayoutAnalysisOutcome.Success).page
        assertEquals(options.outWidth, page.imageWidthPx)
        assertEquals(options.outHeight, page.imageHeightPx)
        assertEquals(ProjectionLayoutAnalysisEngine.ENGINE_VERSION, page.engineVersion)
        assertEquals("source image must stay immutable", before, sha256Hex(file))
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
