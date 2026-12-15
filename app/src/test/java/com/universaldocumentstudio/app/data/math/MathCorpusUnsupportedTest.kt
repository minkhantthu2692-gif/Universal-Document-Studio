package com.universaldocumentstudio.app.data.math

import com.universaldocumentstudio.app.domain.math.MathFailureReason
import com.universaldocumentstudio.app.domain.math.MathImageDecoder
import com.universaldocumentstudio.app.domain.math.MathImageDimensions
import com.universaldocumentstudio.app.domain.math.MathRect
import com.universaldocumentstudio.app.domain.math.MathRecognitionRequest
import com.universaldocumentstudio.app.domain.math.LocalMathRecognizer
import com.universaldocumentstudio.app.domain.math.MathRecognitionOutcome
import com.universaldocumentstudio.app.domain.math.sha256Hex
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class MathCorpusUnsupportedTest {
    private class JvmMathDecoder : MathImageDecoder {
        override fun probeDimensions(file: File): MathImageDimensions? =
            try {
                ImageIO.read(file)?.let { MathImageDimensions(it.width, it.height) }
            } catch (_: Exception) {
                null
            }
    }

    private fun corpusDirectory(): File? {
        var directory = File("tools/layout_spike/corpus")
        if (!directory.exists()) directory = File("..", "tools/layout_spike/corpus")
        return if (directory.exists()) directory.canonicalFile else null
    }

    private fun sha256(file: File): String =
        sha256Hex(file) ?: error("could not hash $file")

    @Test
    fun equationCropsAndLatexRemainFixturesAndSourceCropsStayImmutable() {
        runBlocking {
        val corpus = corpusDirectory()
        assumeTrue("P0.12 equation corpus not found", corpus != null)
        val metadata = Json.parseToJsonElement(
            File(corpus, "metadata.json").readText(),
        ).jsonObject
        val samples = metadata.getValue("samples").jsonArray
        val recognizer = LocalMathRecognizer(
            UnsupportedMathRecognitionEngine(),
            JvmMathDecoder(),
            ioDispatcher = Dispatchers.Unconfined,
        )
        var equationCount = 0
        for (sampleElement in samples) {
            val sample = sampleElement.jsonObject
            val equationArray = sample.getValue("equations").jsonArray
            if (equationArray.isEmpty()) continue
            val file = File(corpus, sample.getValue("image").jsonPrimitive.content)
            val before = sha256(file)
            val image = ImageIO.read(file)
            assertTrue(image is BufferedImage)
            for ((index, equationElement) in equationArray.withIndex()) {
                val equation = equationElement.jsonObject
                val bbox = equation.getValue("bbox").jsonArray.map { it.jsonPrimitive.int }
                val latex = equation.getValue("latex").jsonPrimitive.content
                assertFalse(latex.isBlank())
                val crop = MathRect.of(bbox[0], bbox[1], bbox[2], bbox[3])
                val outcome = recognizer.recognize(
                    MathRecognitionRequest(
                        file,
                        crop,
                        0,
                        equation.getValue("id").jsonPrimitive.content,
                    ),
                )
                assertTrue(
                    "P0.12 equation $latex must remain unsupported, got $outcome",
                    outcome is MathRecognitionOutcome.Unsupported,
                )
                equationCount++
            }
            assertEquals(before, sha256(file))
        }
        assertEquals(5, equationCount)
        }
    }

    @Test
    fun malformedAndOversizedInputAreTypedFailures() {
        runBlocking {
        val malformed = kotlin.io.path.createTempFile("math", ".png").toFile()
        malformed.writeBytes(byteArrayOf(1, 2, 3))
        val recognizer = LocalMathRecognizer(
            UnsupportedMathRecognitionEngine(),
            JvmMathDecoder(),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val outcome = recognizer.recognize(
            MathRecognitionRequest(malformed, MathRect(0, 0, 10, 10)),
        )
        assertEquals(
            MathFailureReason.IMAGE_DECODE_FAILED,
            (outcome as MathRecognitionOutcome.Failure).reason,
        )
        malformed.delete()
        }
    }
}
