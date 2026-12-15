package com.universaldocumentstudio.app.data.handwriting

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.handwriting.HandwritingRecognitionOutcome
import com.universaldocumentstudio.app.domain.handwriting.HandwritingRecognitionRequest
import com.universaldocumentstudio.app.domain.handwriting.HandwritingRect
import com.universaldocumentstudio.app.domain.handwriting.HandwritingUnsupportedReason
import com.universaldocumentstudio.app.domain.handwriting.LocalHandwritingRecognizer
import com.universaldocumentstudio.app.domain.handwriting.handwritingSha256Hex
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opt-in device check for the Android bounds decoder and unsupported handwriting engine.
 *
 * Run with `-e handwritingFixture /path/to/image`. Without that argument, or when the file is
 * absent or undecodable, the test is skipped. The fixture is only read.
 */
@RunWith(AndroidJUnit4::class)
class AndroidHandwritingRecognitionInstrumentedTest {
    @Test
    fun decodesOptInFixtureAndReturnsUnsupportedWithoutModifyingSource() = runBlocking {
        val fixturePath = InstrumentationRegistry.getArguments().getString("handwritingFixture")
        assumeTrue(
            "Pass -e handwritingFixture <path> to run this device-gated test",
            !fixturePath.isNullOrBlank(),
        )
        val file = File(fixturePath!!)
        assumeTrue("Handwriting fixture not found: $fixturePath", file.isFile)
        val before = handwritingSha256Hex(file)
        val decoder = AndroidBitmapHandwritingImageDecoder()
        val dimensions = decoder.probeDimensions(file)
        assumeTrue("Handwriting fixture is not a decodable image: $fixturePath", dimensions != null)
        assumeTrue(
            "Handwriting fixture is smaller than the crop minimum: $fixturePath",
            dimensions!!.width >= 8 && dimensions.height >= 8,
        )

        val outcome = LocalHandwritingRecognizer(
            UnsupportedHandwritingRecognitionEngine(),
            decoder,
        ).recognize(HandwritingRecognitionRequest(file, HandwritingRect(0, 0, dimensions.width, dimensions.height)))
        assertTrue(outcome is HandwritingRecognitionOutcome.Unsupported)
        assertEquals(
            HandwritingUnsupportedReason.RECOGNIZER_NOT_IMPLEMENTED,
            (outcome as HandwritingRecognitionOutcome.Unsupported).reason,
        )
        assertEquals(before, handwritingSha256Hex(file))
    }
}
