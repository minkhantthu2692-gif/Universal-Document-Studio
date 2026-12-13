package com.universaldocumentstudio.app.spike.image

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the P0.11 pure-Kotlin quality/preprocessing spike. */
class PreprocessingSpikeTest {
    private val smallImageThresholds = QualityThresholds(minimumShortSidePx = 0)

    // --- LumaImage ---

    @Test
    fun `argb conversion uses luma weights and ignores alpha`() {
        val image = LumaImage.fromArgb(
            3,
            1,
            intArrayOf(0xFFFFFFFF.toInt(), 0x00000000, 0x80FF0000.toInt()),
        )
        assertEquals(255, image[0, 0])
        assertEquals(0, image[1, 0])
        assertEquals(76, image[2, 0]) // 0.299 * 255
    }

    @Test(expected = IllegalArgumentException::class)
    fun `luma buffer must match dimensions`() {
        LumaImage.ofLuma(4, 4, IntArray(15))
    }

    // --- quality signals ---

    @Test
    fun `clean synthetic page grades good`() {
        val signals = QualityAssessor.assess(cleanPage(), smallImageThresholds)
        assertEquals(QualityGrade.GOOD, signals.grade)
        assertTrue(signals.reasons.isEmpty())
        assertEquals(0.0, signals.skewDegrees, 0.5)
    }

    @Test
    fun `low contrast is detected and graded degraded`() {
        val signals = QualityAssessor.assess(lowContrastPage(), smallImageThresholds)
        assertTrue(signals.contrast < 55)
        assertTrue(signals.reasons.contains(QualityReason.LOW_CONTRAST))
        assertNotEquals(QualityGrade.GOOD, signals.grade)
    }

    @Test
    fun `gaussian-like blur lowers relative sharpness`() {
        val clean = QualityAssessor.assess(cleanPage(), smallImageThresholds)
        val blurred = QualityAssessor.assess(boxBlur(cleanPage()), smallImageThresholds)
        assertTrue(blurred.laplacianVariance < clean.laplacianVariance)
        assertTrue(blurred.reasons.contains(QualityReason.BLUR))
    }

    @Test
    fun `impulse noise raises the noise estimate`() {
        val clean = QualityAssessor.assess(cleanPage(), smallImageThresholds)
        val noisy = QualityAssessor.assess(noisyPage(), smallImageThresholds)
        assertTrue(noisy.noiseSigma > clean.noiseSigma)
        assertTrue(noisy.reasons.contains(QualityReason.NOISE))
    }

    @Test
    fun `shadow gradient raises illumination spread`() {
        val clean = QualityAssessor.assess(cleanPage(), smallImageThresholds)
        val shadowed = QualityAssessor.assess(shadowPage(), smallImageThresholds)
        assertTrue(shadowed.illuminationSpread > clean.illuminationSpread)
        assertTrue(shadowed.illuminationSpread > 42)
        assertTrue(shadowed.reasons.contains(QualityReason.UNEVEN_ILLUMINATION))
    }

    @Test
    fun `skew estimator finds the rotation direction and magnitude`() {
        val rotated = PreprocessingOps.rotateClockwise(cleanPage(), 3.0)
        val signals = QualityAssessor.assess(rotated, smallImageThresholds)
        assertEquals(3.0, abs(signals.skewDegrees), 0.75)
        assertTrue(signals.reasons.contains(QualityReason.SKEW))
    }

    @Test
    fun `skew correction by the opposite angle flattens the estimate`() {
        val rotated = PreprocessingOps.rotateClockwise(cleanPage(), 3.0)
        val measured = QualityAssessor.estimateSkewDegrees(rotated)
        val corrected = PreprocessingOps.rotateClockwise(rotated, -measured)
        assertTrue(abs(QualityAssessor.estimateSkewDegrees(corrected)) < 1.0)
    }

    @Test
    fun `low resolution reason is reported for small images`() {
        val signals = QualityAssessor.assess(cleanPage())
        assertTrue(signals.reasons.contains(QualityReason.LOW_RESOLUTION))
    }

    // --- operations ---

    @Test
    fun `percentile stretch expands a narrow range without touching the input`() {
        val source = LumaImage.ofLuma(20, 1, IntArray(20) { 100 + it })
        val stretched = PreprocessingOps.percentileStretch(source)
        assertEquals(100, source[0, 0])
        assertEquals(119, source[19, 0])
        assertTrue(stretched[0, 0] < 30)
        assertTrue(stretched[19, 0] > 225)
    }

    @Test
    fun `illumination normalization reduces measured spread`() {
        val shadowed = shadowPage()
        val before = QualityAssessor.assess(shadowed, smallImageThresholds)
        val normalized = PreprocessingOps.normalizeIllumination(shadowed)
        val after = QualityAssessor.assess(normalized, smallImageThresholds)
        assertTrue(after.illuminationSpread < before.illuminationSpread)
        assertEquals(shadowed.width, normalized.width)
        assertEquals(shadowed.height, normalized.height)
    }

    @Test
    fun `median denoise removes salt and pepper pixels`() {
        val page = cleanPage()
        val noisy = noisyPage(rate = 0.02)
        val denoised = PreprocessingOps.medianDenoise(noisy)
        val before = QualityAssessor.assess(noisy, smallImageThresholds).noiseSigma
        val after = QualityAssessor.assess(denoised, smallImageThresholds).noiseSigma
        assertTrue(after < before)
        assertEquals(page.width, denoised.width)
    }

    @Test
    fun `unsharp mask raises edge contrast but does not change size`() {
        val blurred = boxBlur(cleanPage())
        val before = QualityAssessor.assess(blurred, smallImageThresholds).laplacianVariance
        val sharpened = PreprocessingOps.unsharpMask(blurred, 0.8)
        val after = QualityAssessor.assess(sharpened, smallImageThresholds).laplacianVariance
        assertTrue(after > before)
        assertEquals(blurred.width, sharpened.width)
    }

    @Test
    fun `sauvola produces a two-level image and keeps dark text dark`() {
        val binary = PreprocessingOps.sauvolaBinarize(cleanPage())
        val values = binary.copyPixels().toSet()
        assertTrue(values.all { it == 0 || it == 255 })
        assertTrue(values.contains(0))
        assertTrue(values.contains(255))
        assertTrue(binary[5, 5] == 255) // background stays white
        assertTrue(binary[40, 20] == 0) // a text row pixel
    }

    @Test
    fun `operations are deterministic`() {
        val source = noisyPage()
        assertTrue(
            PreprocessingOps.medianDenoise(source).copyPixels()
                .contentEquals(PreprocessingOps.medianDenoise(source).copyPixels()),
        )
        assertTrue(
            PreprocessingOps.normalizeIllumination(shadowPage()).copyPixels()
                .contentEquals(PreprocessingOps.normalizeIllumination(shadowPage()).copyPixels()),
        )
    }

    // --- planner ---

    @Test
    fun `clean page plans no destructive operations`() {
        val plan = PreprocessingPlanner.plan(QualityAssessor.assess(cleanPage(), smallImageThresholds))
        assertTrue(plan.operations.isEmpty())
        assertFalse(plan.binarizationVariantRecommended)
        assertTrue(plan.skipped.any { it.operation == PreprocessingOperation.CONTRAST_STRETCH })
        assertTrue(plan.skipped.any { it.operation == PreprocessingOperation.DESKEW })
    }

    @Test
    fun `shadow plans illumination normalization before contrast`() {
        val signals = QualityAssessor.assess(shadowPage(), smallImageThresholds)
        val plan = PreprocessingPlanner.plan(signals)
        val ops = plan.operations.map { it.operation }
        assertTrue(ops.contains(PreprocessingOperation.ILLUMINATION_NORMALIZATION))
        if (ops.contains(PreprocessingOperation.CONTRAST_STRETCH)) {
            assertTrue(
                ops.indexOf(PreprocessingOperation.ILLUMINATION_NORMALIZATION) <
                    ops.indexOf(PreprocessingOperation.CONTRAST_STRETCH),
            )
        }
        assertTrue(plan.notes.any { it.contains("shadow", ignoreCase = true) })
    }

    @Test
    fun `noise plans denoise and refuses unsharp`() {
        val plan = PreprocessingPlanner.plan(QualityAssessor.assess(noisyPage(rate = 0.04), smallImageThresholds))
        assertTrue(plan.operations.any { it.operation == PreprocessingOperation.MEDIAN_DENOISE })
        assertTrue(plan.skipped.any { it.operation == PreprocessingOperation.UNSHARP_MASK })
    }

    @Test
    fun `blur plans unsharp mask when noise is low`() {
        val blurred = boxBlur(cleanPage())
        val signals = QualityAssessor.assess(blurred, smallImageThresholds)
        val plan = PreprocessingPlanner.plan(signals)
        assertTrue(plan.operations.any { it.operation == PreprocessingOperation.UNSHARP_MASK })
        assertFalse(plan.operations.any { it.operation == PreprocessingOperation.MEDIAN_DENOISE })
    }

    @Test
    fun `skew within the rotation limit plans deskew`() {
        val rotated = PreprocessingOps.rotateClockwise(cleanPage(), 3.0)
        val plan = PreprocessingPlanner.plan(QualityAssessor.assess(rotated, smallImageThresholds))
        val deskew = plan.operations.first { it.operation == PreprocessingOperation.DESKEW }
        assertEquals(-3.0, deskew.parameters.getValue("degrees"), 0.75)
    }

    @Test
    fun `large skew is skipped instead of rotated`() {
        val signals = QualityAssessor.assess(cleanPage(), smallImageThresholds).copy(skewDegrees = 14.0)
        val plan = PreprocessingPlanner.plan(signals)
        assertFalse(plan.operations.any { it.operation == PreprocessingOperation.DESKEW })
        assertTrue(plan.skipped.any { it.operation == PreprocessingOperation.DESKEW })
    }

    @Test
    fun `pipeline applies each operation once and leaves the source unchanged`() {
        val source = shadowPage()
        val snapshot = source.copyPixels()
        val plan = PreprocessingPlanner.plan(QualityAssessor.assess(source, smallImageThresholds))
        val result = PreprocessingPipeline.apply(source, plan)
        assertEquals(result.applied, result.applied.distinct())
        assertTrue(source.copyPixels().contentEquals(snapshot))
        assertEquals(source.width, result.image.width)
        assertNotEquals(0, result.applied.size)
    }

    @Test
    fun `binarization variant is generated only for low contrast sources`() {
        val clean = PreprocessingPipeline.apply(
            cleanPage(),
            PreprocessingPlanner.plan(QualityAssessor.assess(cleanPage(), smallImageThresholds)),
        )
        val faded = lowContrastPage()
        val fadedPlan = PreprocessingPlanner.plan(QualityAssessor.assess(faded, smallImageThresholds))
        val fadedResult = PreprocessingPipeline.apply(faded, fadedPlan)
        assertEquals(null, clean.binarizedForRecognition)
        assertTrue(fadedPlan.binarizationVariantRecommended)
        assertTrue(fadedResult.binarizedForRecognition != null)
    }

    // --- fixtures ---

    /** 320x200 white page with six dark text lines. */
    private fun cleanPage(): LumaImage {
        val width = 320
        val height = 200
        val pixels = IntArray(width * height) { 245 }
        for (line in 0 until 6) {
            val top = 18 + line * 28
            for (y in top until top + 7) {
                for (x in 16 until width - 16) pixels[y * width + x] = 35
            }
        }
        return LumaImage.ofLuma(width, height, pixels)
    }

    private fun lowContrastPage(): LumaImage {
        val clean = cleanPage()
        return clean.copyWith(IntArray(clean.width * clean.height) { 185 + clean[it % clean.width, it / clean.width] / 8 })
    }

    private fun noisyPage(rate: Double = 0.03): LumaImage {
        val clean = cleanPage()
        val random = Random(7)
        return clean.copyWith(
            IntArray(clean.width * clean.height) { index ->
                val x = index % clean.width
                val y = index / clean.width
                if (random.nextDouble() < rate) {
                    if (random.nextBoolean()) 0 else 255
                } else {
                    clean[x, y]
                }
            },
        )
    }

    private fun shadowPage(): LumaImage {
        val clean = cleanPage()
        return clean.copyWith(
            IntArray(clean.width * clean.height) { index ->
                val x = index % clean.width
                val y = index / clean.width
                val factor = 0.25 + 0.75 * x / clean.width.toDouble()
                (clean[x, y] * factor).toInt().coerceIn(0, 255)
            },
        )
    }

    private fun boxBlur(image: LumaImage): LumaImage {
        val output = IntArray(image.width * image.height)
        var index = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                var sum = 0
                for (dy in -2..2) for (dx in -2..2) sum += image.getClamped(x + dx, y + dy)
                output[index++] = sum / 25
            }
        }
        return image.copyWith(output)
    }
}
