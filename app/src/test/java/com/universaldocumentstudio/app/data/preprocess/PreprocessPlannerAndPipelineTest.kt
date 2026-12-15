package com.universaldocumentstudio.app.data.preprocess

import com.universaldocumentstudio.app.domain.preprocess.BinarizationParameters
import com.universaldocumentstudio.app.domain.preprocess.DocumentQualityThresholds
import com.universaldocumentstudio.app.domain.preprocess.GrayscaleImage
import com.universaldocumentstudio.app.domain.preprocess.LocalDocumentQualityAssessor
import com.universaldocumentstudio.app.domain.preprocess.LocalImagePreprocessor
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingEngineRequest
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingFailureReason
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingOperation
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingOutcome
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingRequest
import com.universaldocumentstudio.app.domain.preprocess.PreprocessLimits
import com.universaldocumentstudio.app.domain.preprocess.QualityAssessmentOutcome
import com.universaldocumentstudio.app.domain.preprocess.QualityAssessmentRequest
import com.universaldocumentstudio.app.domain.preprocess.VariantColorSpace
import com.universaldocumentstudio.app.domain.preprocess.VariantRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PreprocessPlannerAndPipelineTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val smallImageThresholds = DocumentQualityThresholds(minimumShortSidePx = 0)

    @Test
    fun plannerFollowsP011CorpusOperations() = runBlocking {
        val samples = loadPreprocessCorpus()
        assumeTrue("P0.11 preprocessing corpus not found", samples != null)
        val expectedOperations = mapOf(
            "clean" to emptyList(),
            "glare" to listOf(PreprocessingOperation.CONTRAST_STRETCH),
            "blur_motion" to listOf(PreprocessingOperation.CONTRAST_STRETCH),
            "lowres" to emptyList(),
            "perspective" to listOf(PreprocessingOperation.DESKEW),
            "rotated_4deg" to listOf(
                PreprocessingOperation.DESKEW,
                PreprocessingOperation.CONTRAST_STRETCH,
            ),
            "blur_gauss" to listOf(
                PreprocessingOperation.CONTRAST_STRETCH,
                PreprocessingOperation.UNSHARP_MASK,
            ),
            "low_contrast" to listOf(PreprocessingOperation.CONTRAST_STRETCH),
            "noise_jpeg" to listOf(PreprocessingOperation.MEDIAN_DENOISE),
            "shadow" to listOf(
                PreprocessingOperation.ILLUMINATION_NORMALIZATION,
                PreprocessingOperation.CONTRAST_STRETCH,
            ),
        )
        val assessor = LocalDocumentQualityAssessor(
            SignalDocumentQualityEngine(JvmPreprocessImageDecoder()),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val planner = SignalPreprocessingPlanner()
        for (sample in samples!!) {
            val report = (assessor.assess(QualityAssessmentRequest(sample.imageFile))
                as QualityAssessmentOutcome.Success).report
            val plan = planner.plan(report)
            assertEquals(
                "operations for ${sample.id}",
                expectedOperations.getValue(sample.id),
                plan.operations.map { it.operation },
            )
            assertEquals(report.signals.grade, plan.sourceGrade)
            assertEquals(report.signals.reasons, plan.sourceReasons)
            assertEquals(planner.plannerId, plan.plannerId)
            assertEquals(planner.plannerVersion, plan.plannerVersion)
            assertTrue(plan.skipped.isNotEmpty())
            assertTrue(plan.operations.all { it.reason.isNotBlank() })
            assertTrue(plan.skipped.all { it.reason.isNotBlank() })
            if (report.signals.contrast < 55.0) {
                assertNotNull("expected binarization recommendation for ${sample.id}", plan.recognitionBinarization)
            } else {
                assertEquals("no binarization for ${sample.id}", null, plan.recognitionBinarization)
            }
        }
    }

    @Test
    fun largeSkewIsSkippedInsteadOfRotated() = runBlocking {
        val samples = loadPreprocessCorpus()
        assumeTrue("P0.11 preprocessing corpus not found", samples != null)
        val clean = samples!!.first { it.id == "clean" }
        val assessor = LocalDocumentQualityAssessor(
            SignalDocumentQualityEngine(JvmPreprocessImageDecoder()),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val report = (assessor.assess(QualityAssessmentRequest(clean.imageFile))
            as QualityAssessmentOutcome.Success).report
        val skewed = report.copy(signals = report.signals.copy(skewDegrees = 14.0))
        val plan = SignalPreprocessingPlanner().plan(skewed)
        assertFalse(plan.operations.any { it.operation == PreprocessingOperation.DESKEW })
        assertTrue(plan.skipped.any { it.operation == PreprocessingOperation.DESKEW })
    }

    @Test
    fun pipelineGeneratesDeterministicProvenanceVariantsForCorpus() = runBlocking {
        val samples = loadPreprocessCorpus()
        assumeTrue("P0.11 preprocessing corpus not found", samples != null)
        val decoder = JvmPreprocessImageDecoder()
        val fixedTimestamp = 42_424L
        val assessor = LocalDocumentQualityAssessor(
            SignalDocumentQualityEngine(decoder, clock = { fixedTimestamp }),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val planner = SignalPreprocessingPlanner()
        val preprocessor = LocalImagePreprocessor(
            LumaPreprocessingEngine(decoder, clock = { fixedTimestamp }),
            ioDispatcher = Dispatchers.Unconfined,
        )
        for (sample in samples!!) {
            val before = preprocessSha256Hex(sample.imageFile)
            val report = (assessor.assess(QualityAssessmentRequest(sample.imageFile))
                as QualityAssessmentOutcome.Success).report
            val plan = planner.plan(report)
            val outcome = preprocessor.preprocess(PreprocessingRequest(sample.imageFile, plan))
            assertTrue("expected success for ${sample.id}: $outcome", outcome is PreprocessingOutcome.Success)
            val variants = (outcome as PreprocessingOutcome.Success).variants
            val grey = variants.greyVariant

            assertEquals(plan, variants.plan)
            assertEquals(VariantRole.GREY, grey.role)
            assertEquals(VariantColorSpace.LUMA_8, grey.colorSpace)
            assertEquals(sample.width, grey.image.width)
            assertEquals(sample.height, grey.image.height)
            assertEquals(plan.operations, grey.operations)
            assertEquals(fixedTimestamp, grey.createdAtEpochMillis)
            assertEquals(preprocessSha256Hex(sample.imageFile), grey.sourceChecksumSha256)
            assertEquals(sha256HexBytes(grey.image.copyPixels()), grey.checksumSha256)
            assertEquals(LumaPreprocessingEngine.UNSUPPORTED_FEATURES, variants.unsupportedFeatures)
            assertEquals(planner.plannerId, grey.plannerId)
            assertEquals(LumaPreprocessingEngine.ENGINE_VERSION, grey.processorVersion)

            val binary = variants.recognitionBinaryVariant
            assertEquals(plan.recognitionBinarization != null, binary != null)
            if (binary != null) {
                assertEquals(VariantRole.RECOGNITION_BINARY, binary.role)
                assertEquals(VariantColorSpace.BINARY_8, binary.colorSpace)
                assertEquals(plan.recognitionBinarization, binary.binarization)
                assertEquals(plan.operations, binary.operations)
                assertEquals(sha256HexBytes(binary.image.copyPixels()), binary.checksumSha256)
                assertTrue(
                    binary.image.copyPixels().all {
                        val value = it.toInt() and 0xFF
                        value == 0 || value == 255
                    },
                )
            }

            if (sample.id == "clean") {
                val decoded = decoder.decodeLuma(sample.imageFile) { }
                assertNotNull(decoded)
                assertTrue("clean plan must leave pixels untouched", grey.image.contentEquals(decoded!!))
            }

            assertEquals("source image must stay immutable", before, preprocessSha256Hex(sample.imageFile))
            val second = preprocessor.preprocess(PreprocessingRequest(sample.imageFile, plan))
                as PreprocessingOutcome.Success
            assertEquals(grey.variantId, second.variants.greyVariant.variantId)
            assertEquals(grey.checksumSha256, second.variants.greyVariant.checksumSha256)
            assertEquals(binary?.variantId, second.variants.recognitionBinaryVariant?.variantId)
        }
    }

    @Test
    fun engineRejectsOversizedAndCorruptImagesAndHonorsCancellation() = runBlocking {
        val samples = loadPreprocessCorpus()
        assumeTrue("P0.11 preprocessing corpus not found", samples != null)
        val clean = samples!!.first { it.id == "clean" }
        val decoder = JvmPreprocessImageDecoder()
        val report = (LocalDocumentQualityAssessor(
            SignalDocumentQualityEngine(decoder),
            ioDispatcher = Dispatchers.Unconfined,
        ).assess(QualityAssessmentRequest(clean.imageFile)) as QualityAssessmentOutcome.Success).report
        val plan = SignalPreprocessingPlanner().plan(report)

        val limited = LocalImagePreprocessor(
            LumaPreprocessingEngine(decoder),
            limits = PreprocessLimits(maxPixelCount = 100),
            ioDispatcher = Dispatchers.Unconfined,
        ).preprocess(PreprocessingRequest(clean.imageFile, plan))
        assertEquals(PreprocessingFailureReason.IMAGE_TOO_LARGE, (limited as PreprocessingOutcome.Failure).reason)

        val corrupt = temp.newFile("corrupt.png").apply { writeBytes("not an image".toByteArray()) }
        val decodeFailure = LocalImagePreprocessor(
            LumaPreprocessingEngine(decoder),
            ioDispatcher = Dispatchers.Unconfined,
        ).preprocess(PreprocessingRequest(corrupt, plan))
        assertEquals(
            PreprocessingFailureReason.IMAGE_DECODE_FAILED,
            (decodeFailure as PreprocessingOutcome.Failure).reason,
        )

        val engine = LumaPreprocessingEngine(decoder)
        assertThrows(CancellationException::class.java) {
            engine.generate(
                PreprocessingEngineRequest(clean.imageFile, plan, PreprocessLimits()),
            ) { throw CancellationException("test cancel") }
        }
        Unit
    }

    @Test
    fun percentileStretchExpandsRangeWithoutMutatingSource() {
        val source = GrayscaleImage.ofLuma(20, 1, IntArray(20) { 100 + it })
        val snapshot = source.copyPixels()
        val stretched = PreprocessOps.percentileStretch(source, 2.0, 98.0) { }
        assertEquals(100, source.pixelAt(0, 0))
        assertEquals(119, source.pixelAt(19, 0))
        assertTrue(source.copyPixels().contentEquals(snapshot))
        assertTrue(stretched.pixelAt(0, 0) < 30)
        assertTrue(stretched.pixelAt(19, 0) > 225)
    }

    @Test
    fun illuminationNormalizationReducesSpreadAndKeepsSource() {
        val shadowed = shadowPage()
        val snapshot = shadowed.copyPixels()
        val before = SignalQualityAssessor.assess(shadowed, smallImageThresholds) { }
        val normalized = PreprocessOps.normalizeIllumination(shadowed, 32, 235) { }
        val after = SignalQualityAssessor.assess(normalized, smallImageThresholds) { }
        assertTrue(after.illuminationSpread < before.illuminationSpread)
        assertEquals(shadowed.width, normalized.width)
        assertEquals(shadowed.height, normalized.height)
        assertTrue(shadowed.copyPixels().contentEquals(snapshot))
    }

    @Test
    fun medianDenoiseReducesImpulseNoise() {
        val noisy = noisyPage(cleanPage())
        val before = SignalQualityAssessor.assess(noisy, smallImageThresholds) { }
        val denoised = PreprocessOps.medianDenoise(noisy) { }
        val after = SignalQualityAssessor.assess(denoised, smallImageThresholds) { }
        assertTrue(before.noiseSigma > 0.0)
        assertTrue(after.noiseSigma < before.noiseSigma)
        assertEquals(noisy.width, denoised.width)
    }

    @Test
    fun unsharpMaskRaisesEdgeEnergyWithoutChangingSize() {
        val blurred = boxBlur3(boxBlur3(cleanPage()))
        val before = SignalQualityAssessor.assess(blurred, smallImageThresholds) { }
        val sharpened = PreprocessOps.unsharpMask(blurred, 0.8) { }
        val after = SignalQualityAssessor.assess(sharpened, smallImageThresholds) { }
        assertTrue(after.laplacianVariance > before.laplacianVariance)
        assertEquals(blurred.width, sharpened.width)
        assertEquals(blurred.height, sharpened.height)
    }

    @Test
    fun rotationCorrectionFlattensMeasuredSkew() {
        val rotated = PreprocessOps.rotateClockwise(cleanPage(), 3.0) { }
        val measured = SignalQualityAssessor.assess(rotated, smallImageThresholds) { }
        assertEquals(3.0, abs(measured.skewDegrees), 0.75)
        val corrected = PreprocessOps.rotateClockwise(rotated, -measured.skewDegrees) { }
        val after = SignalQualityAssessor.assess(corrected, smallImageThresholds) { }
        assertTrue(abs(after.skewDegrees) < 1.0)
    }

    @Test
    fun sauvolaProducesTwoLevelImageAndKeepsBackgroundLight() {
        val page = cleanPage()
        val binary = PreprocessOps.sauvolaBinarize(page, BinarizationParameters()) { }
        var hasBlack = false
        var hasWhite = false
        for (y in 0 until binary.height) {
            for (x in 0 until binary.width) {
                val value = binary.pixelAt(x, y)
                if (value == 0) hasBlack = true
                if (value == 255) hasWhite = true
                assertTrue("unexpected value $value", value == 0 || value == 255)
            }
        }
        assertTrue(hasBlack)
        assertTrue(hasWhite)
        assertEquals(255, binary.pixelAt(5, 5))
        assertEquals(0, binary.pixelAt(30, 22))
    }

    @Test
    fun sauvolaRollingWindowMatchesNaiveReference() {
        val width = 23
        val height = 17
        val values = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            (x * 37 + y * 53 + x * y * 7) % 256
        }
        val image = GrayscaleImage.ofLuma(width, height, values)
        val parameters = BinarizationParameters(window = 5, k = 0.2, dynamicRange = 128.0)
        val actual = PreprocessOps.sauvolaBinarize(image, parameters) { }
        val radius = parameters.window / 2
        for (y in 0 until height) {
            for (x in 0 until width) {
                val x0 = max(0, x - radius)
                val x1 = minOf(width - 1, x + radius)
                val y0 = max(0, y - radius)
                val y1 = minOf(height - 1, y + radius)
                var sum = 0.0
                var sumSquares = 0.0
                var count = 0
                for (yy in y0..y1) {
                    for (xx in x0..x1) {
                        val value = image.pixelAt(xx, yy).toDouble()
                        sum += value
                        sumSquares += value * value
                        count++
                    }
                }
                val mean = sum / count
                val variance = max(0.0, sumSquares / count - mean * mean)
                val threshold = mean * (1 + parameters.k * (sqrt(variance) / parameters.dynamicRange - 1))
                val expected = if (image.pixelAt(x, y) < threshold) 0 else 255
                assertEquals("pixel ($x,$y)", expected, actual.pixelAt(x, y))
            }
        }
    }

    @Test
    fun operationsAreDeterministicAndNonDestructive() {
        val source = noisyPage(shadowPage())
        val snapshot = source.copyPixels()
        assertTrue(
            PreprocessOps.medianDenoise(source) { }.contentEquals(PreprocessOps.medianDenoise(source) { }),
        )
        assertTrue(
            PreprocessOps.normalizeIllumination(source, 32, 235) { }
                .contentEquals(PreprocessOps.normalizeIllumination(source, 32, 235) { }),
        )
        assertTrue(
            PreprocessOps.sauvolaBinarize(source, BinarizationParameters()) { }
                .contentEquals(PreprocessOps.sauvolaBinarize(source, BinarizationParameters()) { }),
        )
        assertTrue(source.copyPixels().contentEquals(snapshot))
    }

    // --- fixtures ---

    /** 320x200 light page with six dark text lines. */
    private fun cleanPage(): GrayscaleImage {
        val width = 320
        val height = 200
        val pixels = IntArray(width * height) { 245 }
        for (line in 0 until 6) {
            val top = 18 + line * 28
            for (y in top until top + 7) {
                for (x in 24 until width - 24) pixels[y * width + x] = 20
            }
        }
        return GrayscaleImage.ofLuma(width, height, pixels)
    }

    private fun shadowPage(): GrayscaleImage {
        val width = 320
        val height = 200
        val page = cleanPage()
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val background = 60 + (x * 170) / (width - 1)
                val ink = page.pixelAt(x, y) < 100
                pixels[y * width + x] = if (ink) 10 else background
            }
        }
        return GrayscaleImage.ofLuma(width, height, pixels)
    }

    private fun noisyPage(page: GrayscaleImage): GrayscaleImage {
        val width = page.width
        val height = page.height
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            if ((x * 31 + y * 17) % 97 == 0) {
                if ((x + y) % 2 == 0) 0 else 255
            } else {
                page.pixelAt(x, y)
            }
        }
        return GrayscaleImage.ofLuma(width, height, pixels)
    }

    private fun boxBlur3(page: GrayscaleImage): GrayscaleImage {
        val width = page.width
        val height = page.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var sum = 0
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val sx = (x + dx).coerceIn(0, width - 1)
                        val sy = (y + dy).coerceIn(0, height - 1)
                        sum += page.pixelAt(sx, sy)
                    }
                }
                pixels[y * width + x] = sum / 9
            }
        }
        return GrayscaleImage.ofLuma(width, height, pixels)
    }
}
