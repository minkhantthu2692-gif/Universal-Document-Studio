package com.universaldocumentstudio.app.spike.image

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tan

/** Coarse quality grade. Not a percentage; [DocumentQualitySignals.reasons] explains it. */
enum class QualityGrade { GOOD, USABLE, DEGRADED, POOR, UNREADABLE }

/** Named degradation reasons surfaced to the user, never inferred from document text. */
enum class QualityReason {
    LOW_CONTRAST,
    BLUR,
    NOISE,
    UNEVEN_ILLUMINATION,
    SKEW,
    LOW_RESOLUTION,
    POSSIBLE_CLIPPING,
}

/**
 * Provisional thresholds for the P0.11 spike. They are calibrated only on the synthetic committed
 * corpus; P2.9 must re-calibrate them against real captures before shipping.
 */
data class QualityThresholds(
    val goodContrast: Double = 50.0,
    val usableContrast: Double = 32.0,
    val poorContrast: Double = 16.0,
    val goodRelativeSharpness: Double = 0.30,
    val usableRelativeSharpness: Double = 0.12,
    val blurRelativeSharpness: Double = 0.15,
    val noiseSigma: Double = 5.0,
    val illuminationSpread: Double = 42.0,
    val skewDegrees: Double = 0.5,
    val minimumShortSidePx: Int = 400,
)

/**
 * Measured quality signals for one image. Values are unit-bearing where possible so the UI can
 * explain *why* an input is degraded instead of showing an opaque score.
 *
 * Glare/clipping is intentionally absent: on a light page a saturated specular highlight and plain
 * white paper share the same luma histogram, so this spike does not claim to detect it.
 */
data class DocumentQualitySignals(
    val width: Int,
    val height: Int,
    val meanLuma: Double,
    /** Standard deviation of luma in `0..255`; low values mean flat, faded input. */
    val contrast: Double,
    /** Variance of the 4-neighbour Laplacian; scale-dependent focus measure. */
    val laplacianVariance: Double,
    /** Variance-of-Laplacian divided by contrast squared; comparable across exposures. */
    val relativeSharpness: Double,
    /**
     * Background-region noise estimate in luma units: the RMS standard deviation of blocks that are
     * mostly page background. Edges, text strokes and dark shadow regions are excluded so a sparse
     * impulse or JPEG artefact is not averaged away by the flat paper around it.
     */
    val noiseSigma: Double,
    /** p90 - p10 of block background luma; large values mean shadows or uneven light. */
    val illuminationSpread: Double,
    /** Background luma p10 / p90; 0.75 or lower indicates a strong shadow gradient. */
    val illuminationUniformity: Double,
    /** Fraction of pixels below their local block threshold. */
    val inkCoverage: Double,
    /** Estimated baseline angle in degrees; positive means text slopes down to the right. */
    val skewDegrees: Double,
    val grade: QualityGrade,
    val reasons: List<QualityReason>,
)

/**
 * Computes [DocumentQualitySignals] from a single luma image. Pure Kotlin and deterministic; the
 * spike runs on the caller thread, and P2.9 must move it to a bounded worker with cancellation.
 */
object QualityAssessor {
    private const val BLOCK_SIZE = 16
    private const val MAX_SKEW_SAMPLE_WIDTH = 480

    fun assess(
        image: LumaImage,
        thresholds: QualityThresholds = QualityThresholds(),
    ): DocumentQualitySignals {
        val (mean, variance) = meanAndVariance(image)
        val contrast = sqrt(variance)
        val laplacianVariance = laplacianVariance(image)
        val relativeSharpness = laplacianVariance / max(1.0, variance)
        val noiseSigma = noiseSigma(image)
        val (spread, uniformity) = illumination(image)
        val inkCoverage = inkCoverage(image)
        val skew = estimateSkewDegrees(image)

        val reasons = buildList {
            if (contrast < thresholds.usableContrast) add(QualityReason.LOW_CONTRAST)
            if (relativeSharpness < thresholds.blurRelativeSharpness) add(QualityReason.BLUR)
            if (noiseSigma > thresholds.noiseSigma) add(QualityReason.NOISE)
            if (spread > thresholds.illuminationSpread) add(QualityReason.UNEVEN_ILLUMINATION)
            if (abs(skew) > thresholds.skewDegrees) add(QualityReason.SKEW)
            if (min(image.width, image.height) < thresholds.minimumShortSidePx) {
                add(QualityReason.LOW_RESOLUTION)
            }
            if (inkCoverage > 0.28) add(QualityReason.POSSIBLE_CLIPPING)
        }

        val grade = when {
            contrast < thresholds.poorContrast -> QualityGrade.UNREADABLE
            contrast < thresholds.usableContrast &&
                relativeSharpness < thresholds.usableRelativeSharpness -> QualityGrade.POOR
            contrast < thresholds.usableContrast ||
                relativeSharpness < thresholds.usableRelativeSharpness ||
                reasons.any { it == QualityReason.UNEVEN_ILLUMINATION || it == QualityReason.NOISE } ->
                QualityGrade.DEGRADED
            contrast >= thresholds.goodContrast &&
                relativeSharpness >= thresholds.goodRelativeSharpness &&
                reasons.isEmpty() -> QualityGrade.GOOD
            else -> QualityGrade.USABLE
        }

        return DocumentQualitySignals(
            width = image.width,
            height = image.height,
            meanLuma = mean,
            contrast = contrast,
            laplacianVariance = laplacianVariance,
            relativeSharpness = relativeSharpness,
            noiseSigma = noiseSigma,
            illuminationSpread = spread,
            illuminationUniformity = uniformity,
            inkCoverage = inkCoverage,
            skewDegrees = skew,
            grade = grade,
            reasons = reasons,
        )
    }

    private fun meanAndVariance(image: LumaImage): Pair<Double, Double> {
        var sum = 0.0
        var sumSquares = 0.0
        val total = image.width * image.height
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val value = image[x, y].toDouble()
                sum += value
                sumSquares += value * value
            }
        }
        val mean = sum / total
        return mean to max(0.0, sumSquares / total - mean * mean)
    }

    private fun laplacianVariance(image: LumaImage): Double {
        var sum = 0.0
        var sumSquares = 0.0
        var count = 0
        for (y in 1 until image.height - 1) {
            for (x in 1 until image.width - 1) {
                val laplacian =
                    (4 * image[x, y] - image[x - 1, y] - image[x + 1, y] -
                        image[x, y - 1] - image[x, y + 1]).toDouble()
                sum += laplacian
                sumSquares += laplacian * laplacian
                count++
            }
        }
        if (count == 0) return 0.0
        val mean = sum / count
        return max(0.0, sumSquares / count - mean * mean)
    }

    private fun noiseSigma(image: LumaImage): Double {
        val blockVariances = ArrayList<Double>()
        var blockY = 0
        while (blockY < image.height) {
            var blockX = 0
            while (blockX < image.width) {
                val endY = min(image.height, blockY + BLOCK_SIZE)
                val endX = min(image.width, blockX + BLOCK_SIZE)
                val count = (endY - blockY) * (endX - blockX)
                var sum = 0.0
                var sumSquares = 0.0
                for (y in blockY until endY) {
                    for (x in blockX until endX) {
                        val value = image[x, y].toDouble()
                        sum += value
                        sumSquares += value * value
                    }
                }
                val mean = sum / count
                val variance = max(0.0, sumSquares / count - mean * mean)
                var ink = 0
                if (mean > 170.0) {
                    for (y in blockY until endY) {
                        for (x in blockX until endX) if (image[x, y] < mean - 40) ink++
                    }
                }
                if (mean > 170.0 && ink.toDouble() / count < 0.05) {
                    blockVariances += variance
                }
                blockX += BLOCK_SIZE
            }
            blockY += BLOCK_SIZE
        }
        if (blockVariances.isEmpty()) return 0.0
        // Median, not mean: a few blocks clipped by glyph edges must not imply page-wide noise.
        blockVariances.sort()
        return sqrt(blockVariances[blockVariances.size / 2])
    }

    private fun illumination(image: LumaImage): Pair<Double, Double> {
        val backgrounds = ArrayList<Double>()
        var blockY = 0
        while (blockY < image.height) {
            var blockX = 0
            while (blockX < image.width) {
                val values = ArrayList<Int>()
                val endY = min(image.height, blockY + BLOCK_SIZE)
                val endX = min(image.width, blockX + BLOCK_SIZE)
                for (y in blockY until endY) {
                    for (x in blockX until endX) values += image[x, y]
                }
                if (values.isNotEmpty()) {
                    values.sort()
                    // 75th percentile approximates the local paper background under text.
                    backgrounds += values[(values.size * 3) / 4].toDouble()
                }
                blockX += BLOCK_SIZE
            }
            blockY += BLOCK_SIZE
        }
        if (backgrounds.isEmpty()) return 0.0 to 1.0
        backgrounds.sort()
        val p10 = backgrounds[(backgrounds.size * 10) / 100]
        val p90 = backgrounds[(backgrounds.size * 90) / 100]
        return (p90 - p10) to p10 / max(1.0, p90)
    }

    private fun inkCoverage(image: LumaImage): Double {
        var ink = 0
        var total = 0
        var blockY = 0
        while (blockY < image.height) {
            var blockX = 0
            while (blockX < image.width) {
                val endY = min(image.height, blockY + BLOCK_SIZE)
                val endX = min(image.width, blockX + BLOCK_SIZE)
                var sum = 0.0
                var sumSquares = 0.0
                val count = (endY - blockY) * (endX - blockX)
                for (y in blockY until endY) {
                    for (x in blockX until endX) {
                        val value = image[x, y].toDouble()
                        sum += value
                        sumSquares += value * value
                    }
                }
                val mean = sum / count
                val std = sqrt(max(0.0, sumSquares / count - mean * mean))
                val threshold = mean - 0.5 * std
                for (y in blockY until endY) {
                    for (x in blockX until endX) if (image[x, y] < threshold) ink++
                }
                total += count
                blockX += BLOCK_SIZE
            }
            blockY += BLOCK_SIZE
        }
        return if (total == 0) 0.0 else ink.toDouble() / total
    }

    /**
     * Projection-profile skew estimate: dark pixels are sheared by candidate angles and the angle
     * with the strongest row alignment wins. The image is subsampled to bound cost. This is a spike
     * estimator, not a perspective/page-boundary detector.
     */
    fun estimateSkewDegrees(
        image: LumaImage,
        maxAngle: Double = 6.0,
        step: Double = 0.25,
    ): Double {
        val stride = max(1, image.width / MAX_SKEW_SAMPLE_WIDTH)
        val sampleWidth = image.width / stride
        val sampleHeight = image.height / stride
        if (sampleWidth < 8 || sampleHeight < 8) return 0.0

        val (mean, variance) = meanAndVariance(image)
        val threshold = mean - 0.6 * sqrt(variance)
        val darkX = ArrayList<Int>()
        val darkY = ArrayList<Int>()
        for (y in 0 until image.height step stride) {
            for (x in 0 until image.width step stride) {
                if (image[x, y] < threshold) {
                    darkX += x / stride
                    darkY += y / stride
                }
            }
        }
        if (darkX.size < 40) return 0.0

        val margin = (sampleWidth * tan(Math.toRadians(maxAngle))).toInt() + 1
        val rows = IntArray(sampleHeight + 2 * margin)
        var bestAngle = 0.0
        var bestScore = -1.0
        var angle = -maxAngle
        while (angle <= maxAngle + 1e-9) {
            val slope = tan(Math.toRadians(angle))
            rows.fill(0)
            for (index in darkX.indices) {
                val row = (darkY[index] + darkX[index] * slope).toInt() + margin
                if (row in rows.indices) rows[row]++
            }
            var score = 0.0
            for (value in rows) score += value.toDouble() * value
            if (score > bestScore) {
                bestScore = score
                bestAngle = angle
            }
            angle += step
        }
        return bestAngle
    }
}
