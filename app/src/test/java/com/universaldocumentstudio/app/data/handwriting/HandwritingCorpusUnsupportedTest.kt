package com.universaldocumentstudio.app.data.handwriting

import com.universaldocumentstudio.app.domain.handwriting.HandwritingFailureReason
import com.universaldocumentstudio.app.domain.handwriting.HandwritingImageDecoder
import com.universaldocumentstudio.app.domain.handwriting.HandwritingImageDimensions
import com.universaldocumentstudio.app.domain.handwriting.HandwritingRect
import com.universaldocumentstudio.app.domain.handwriting.HandwritingRecognitionOutcome
import com.universaldocumentstudio.app.domain.handwriting.HandwritingRecognitionRequest
import com.universaldocumentstudio.app.domain.handwriting.HandwritingScript
import com.universaldocumentstudio.app.domain.handwriting.HandwritingUnsupportedReason
import com.universaldocumentstudio.app.domain.handwriting.LocalHandwritingRecognizer
import com.universaldocumentstudio.app.domain.handwriting.handwritingSha256Hex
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

class HandwritingCorpusUnsupportedTest {
    private class JvmHandwritingDecoder : HandwritingImageDecoder {
        override fun probeDimensions(file: File): HandwritingImageDimensions? =
            try {
                ImageIO.read(file)?.let { HandwritingImageDimensions(it.width, it.height) }
            } catch (_: Exception) {
                null
            }
    }

    private fun corpusDirectory(): File? {
        var directory = File("tools/handwriting_spike/corpus")
        if (!directory.exists()) directory = File("../tools/handwriting_spike/corpus")
        return if (directory.exists()) directory.canonicalFile else null
    }

    @Test
    fun provenanceFixturesStayMetadataAndProduceNoRecognizedText() {
        runBlocking {
            val corpus = corpusDirectory()
            assumeTrue("P0.13 handwriting corpus not found", corpus != null)
            val iam = Json.parseToJsonElement(File(corpus, "provenance.json").readText()).jsonObject
            val bhsd = Json.parseToJsonElement(File(corpus, "provenance_bhsd.json").readText()).jsonObject
            val recognizer = LocalHandwritingRecognizer(
                UnsupportedHandwritingRecognitionEngine(),
                JvmHandwritingDecoder(),
                ioDispatcher = Dispatchers.Unconfined,
            )
            val iamCount = assertFixture(iam, "Teklia/IAM-line", HandwritingScript.LATIN)
            val bhsdCount = assertFixture(
                bhsd,
                "DatarrX/Burmese-Handwritten-Sentence-Dataset",
                HandwritingScript.MYANMAR,
            )
            assertEquals(20, iamCount)
            assertEquals(20, bhsdCount)

            val exercised = recognizeLocalImages(corpus!!, iam, recognizer, File(corpus.parentFile, ".local/iam")) +
                recognizeLocalImages(
                    corpus,
                    bhsd,
                    recognizer,
                    File(corpus.parentFile, ".local/bhsd/img"),
                )
            val synthetic = kotlin.io.path.createTempFile("handwriting", ".png").toFile()
            assertTrue(ImageIO.write(BufferedImage(64, 24, BufferedImage.TYPE_BYTE_GRAY), "png", synthetic))
            val before = handwritingSha256Hex(synthetic)
            val outcome = recognizer.recognize(
                HandwritingRecognitionRequest(synthetic, HandwritingRect(0, 0, 64, 24), 0, "synthetic"),
            )
            assertTrue(outcome is HandwritingRecognitionOutcome.Unsupported)
            assertEquals(
                HandwritingUnsupportedReason.RECOGNIZER_NOT_IMPLEMENTED,
                (outcome as HandwritingRecognitionOutcome.Unsupported).reason,
            )
            assertFalse(outcome.detail.orEmpty().contains("hello"))
            assertEquals(before, handwritingSha256Hex(synthetic))
            synthetic.delete()
            assertTrue(exercised >= 0)
        }
    }

    @Test
    fun malformedBytesAreTypedDecodeFailures() {
        runBlocking {
            val malformed = kotlin.io.path.createTempFile("handwriting", ".png").toFile()
            malformed.writeBytes(byteArrayOf(1, 2, 3))
            val recognizer = LocalHandwritingRecognizer(
                UnsupportedHandwritingRecognitionEngine(),
                JvmHandwritingDecoder(),
                ioDispatcher = Dispatchers.Unconfined,
            )
            val outcome = recognizer.recognize(
                HandwritingRecognitionRequest(malformed, HandwritingRect(0, 0, 16, 16)),
            )
            assertEquals(
                HandwritingFailureReason.IMAGE_DECODE_FAILED,
                (outcome as HandwritingRecognitionOutcome.Failure).reason,
            )
            malformed.delete()
        }
    }

    private fun assertFixture(metadata: JsonObject, dataset: String, script: HandwritingScript): Int {
        assertEquals(dataset, metadata.getValue("dataset").jsonPrimitive.content)
        assertFalse(metadata.containsKey("text"))
        assertFalse(metadata.containsKey("transcription"))
        val samples = metadata.getValue("samples").jsonArray
        assertEquals(metadata.getValue("count").jsonPrimitive.int, samples.size)
        for (sampleElement in samples) {
            val sample = sampleElement.jsonObject
            assertFalse(sample.containsKey("text"))
            assertFalse(sample.containsKey("transcription"))
            val checksum = sample.getValue("sha256").jsonPrimitive.content
            assertTrue(checksum.matches(Regex("[0-9a-f]{64}")))
            assertTrue(sample.getValue("width").jsonPrimitive.int >= 8)
            assertTrue(sample.getValue("height").jsonPrimitive.int >= 8)
            assertTrue(sample.getValue("id").jsonPrimitive.content.isNotBlank())
        }
        assertTrue(script == HandwritingScript.LATIN || script == HandwritingScript.MYANMAR)
        return samples.size
    }

    private suspend fun recognizeLocalImages(
        corpus: File,
        metadata: JsonObject,
        recognizer: LocalHandwritingRecognizer,
        directory: File,
    ): Int {
        if (!directory.isDirectory) return 0
        var exercised = 0
        for (sampleElement in metadata.getValue("samples").jsonArray) {
            val sample = sampleElement.jsonObject
            val id = sample.getValue("id").jsonPrimitive.content
            val image = directory.listFiles()?.firstOrNull { file ->
                file.isFile && file.nameWithoutExtension == id
            } ?: continue
            val checksum = sample.getValue("sha256").jsonPrimitive.content
            assertEquals(checksum, handwritingSha256Hex(image))
            val width = sample.getValue("width").jsonPrimitive.int
            val height = sample.getValue("height").jsonPrimitive.int
            val before = handwritingSha256Hex(image)
            val outcome = recognizer.recognize(
                HandwritingRecognitionRequest(
                    image,
                    HandwritingRect(0, 0, width, height),
                    0,
                    id,
                ),
            )
            assertTrue(
                "P0.13 sample $id must remain unsupported, got $outcome",
                outcome is HandwritingRecognitionOutcome.Unsupported,
            )
            assertEquals(before, handwritingSha256Hex(image))
            exercised++
        }
        assertTrue(corpus.isDirectory)
        return exercised
    }
}
