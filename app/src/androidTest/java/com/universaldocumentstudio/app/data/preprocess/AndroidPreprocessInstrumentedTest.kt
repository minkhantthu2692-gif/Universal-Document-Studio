package com.universaldocumentstudio.app.data.preprocess

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.preprocess.LocalDocumentQualityAssessor
import com.universaldocumentstudio.app.domain.preprocess.LocalImagePreprocessor
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingOutcome
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingRequest
import com.universaldocumentstudio.app.domain.preprocess.QualityAssessmentOutcome
import com.universaldocumentstudio.app.domain.preprocess.QualityAssessmentRequest
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opt-in device-gated test for the Android bitmap decoder, quality engine and preprocessing
 * pipeline. Run with `-e preprocessFixture /path/to/image.png`; without the argument (or when the
 * file is absent) the test is skipped. The source file is only read and its SHA-256 must match.
 */
@RunWith(AndroidJUnit4::class)
class AndroidPreprocessInstrumentedTest {
    @Test
    fun assessesAndPreprocessesOptInFixtureWithoutModifyingSource() = runBlocking {
        val fixturePath = InstrumentationRegistry.getArguments().getString("preprocessFixture")
        assumeTrue("Pass -e preprocessFixture <path> to run this device-gated test", !fixturePath.isNullOrBlank())
        val file = File(fixturePath!!)
        assumeTrue("Preprocess fixture not found: $fixturePath", file.isFile)

        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        assumeTrue(
            "Preprocess fixture is not a decodable image: $fixturePath",
            options.outWidth > 0 && options.outHeight > 0,
        )
        val before = sha256Hex(file)

        val decoder = AndroidBitmapPreprocessImageDecoder()
        val assessor = LocalDocumentQualityAssessor(SignalDocumentQualityEngine(decoder))
        val assessment = assessor.assess(QualityAssessmentRequest(file))
        assertTrue("expected quality success, was $assessment", assessment is QualityAssessmentOutcome.Success)
        val report = (assessment as QualityAssessmentOutcome.Success).report
        assertEquals(options.outWidth, report.signals.width)
        assertEquals(options.outHeight, report.signals.height)

        val plan = SignalPreprocessingPlanner().plan(report)
        val preprocessor = LocalImagePreprocessor(LumaPreprocessingEngine(decoder))
        val outcome = preprocessor.preprocess(PreprocessingRequest(file, plan))
        assertTrue("expected preprocessing success, was $outcome", outcome is PreprocessingOutcome.Success)
        val variants = (outcome as PreprocessingOutcome.Success).variants
        assertEquals(options.outWidth, variants.greyVariant.image.width)
        assertEquals(options.outHeight, variants.greyVariant.image.height)
        assertEquals(before, variants.greyVariant.sourceChecksumSha256)
        assertEquals(before, sha256Hex(file))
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
        val builder = StringBuilder()
        for (byte in digest.digest()) {
            val value = byte.toInt() and 0xFF
            builder.append("0123456789abcdef"[value ushr 4])
            builder.append("0123456789abcdef"[value and 0x0F])
        }
        return builder.toString()
    }
}
