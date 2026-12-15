package com.universaldocumentstudio.app.data.preprocess

import com.universaldocumentstudio.app.domain.preprocess.DocumentQualityReport
import com.universaldocumentstudio.app.domain.preprocess.DocumentQualitySignals
import com.universaldocumentstudio.app.domain.preprocess.DocumentQualityThresholds
import com.universaldocumentstudio.app.domain.preprocess.DocumentQualityEngine
import com.universaldocumentstudio.app.domain.preprocess.GrayscaleImage
import com.universaldocumentstudio.app.domain.preprocess.ImageProcessingEngineId
import com.universaldocumentstudio.app.domain.preprocess.QualityAssessmentOutcome
import com.universaldocumentstudio.app.domain.preprocess.QualityFailureReason
import com.universaldocumentstudio.app.domain.preprocess.QualityGrade
import com.universaldocumentstudio.app.domain.preprocess.QualityReason
import com.universaldocumentstudio.app.domain.preprocess.QualityUnsupportedSignal
import com.universaldocumentstudio.app.domain.preprocess.QualityEngineRequest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure-Kotlin signal quality assessor ported from the P0.11 baseline.
 *
 * Every calculation checks [checkCancellation] periodically, uses bounded transient arrays and
 * never invents a signal that the measurement does not support.
 */
internal object SignalQualityAssessor {
    private const val BLOCK_SIZE = 16
    private const val MAX_SKEW_SAMPLE_WIDTH = 480

    fun assess(
        image: GrayscaleImage,
        thresholds: DocumentQualityThresholds,
        checkCancellation: () -> Unit,
    ): DocumentQualitySignals {
        val width = image.width
        val height = image.height
        val pixels = image.lumaBytesReadOnly()
        val (mean, variance) = meanAndVariance(pixels, width, height, checkCancellation)
        val contrast = sqrt(variance)
        val laplacianVariance = laplacianVariance(pixels, width, height, checkCancellation)
        val relativeSharpness = laplacianVariance / max(1.0, variance)
        val noiseSigma = noiseSigma(pixels, width, height, checkCancellation)
        val (spread, uniformity) = illumination(pixels, width, height, checkCancellation)
        val inkCoverage = inkCoverage(pixels, width, height, checkCancellation)
        val skew = estimateSkewDegrees(pixels, width, height, checkCancellation)

        val reasons = buildList {
            if (contrast < thresholds.usableContrast) add(QualityReason.LOW_CONTRAST)
            if (relativeSharpness < thresholds.blurRelativeSharpness) add(QualityReason.BLUR)
            if (noiseSigma > thresholds.noiseSigma) add(QualityReason.NOISE)
            if (spread > thresholds.illuminationSpread) add(QualityReason.UNEVEN_ILLUMINATION)
            if (abs(skew) > thresholds.skewDegrees) add(QualityReason.SKEW)
            if (min(width, height) < thresholds.minimumShortSidePx) {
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
                reasons.any {
                    it == QualityReason.UNEVEN_ILLUMINATION || it == QualityReason.NOISE
                } -> QualityGrade.DEGRADED
            contrast >= thresholds.goodContrast &&
                relativeSharpness >= thresholds.goodRelativeSharpness &&
                reasons.isEmpty() -> QualityGrade.GOOD
            else -> QualityGrade.USABLE
        }

        return DocumentQualitySignals(
            width = width,
            height = height,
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

    private fun meanAndVariance(
        pixels: ByteArray,
        width: Int,
        height: Int,
        checkCancellation: () -> Unit,
    ): Pair<Double, Double> {
        var sum = 0.0
        var sumSquares = 0.0
        for (y in 0 until height) {
            if (y and 63 == 0) checkCancellation()
            val base = y * width
            for (x in 0 until width) {
                val value = (pixels[base + x].toInt() and 0xFF).toDouble()
                sum += value
                sumSquares += value * value
            }
        }
        val total = width * height
        val mean = sum / total
        return mean to max(0.0, sumSquares / total - mean * mean)
    }

    private fun laplacianVariance(
        pixels: ByteArray,
        width: Int,
        height: Int,
        checkCancellation: () -> Unit,
    ): Double {
        var sum = 0.0
        var sumSquares = 0.0
        var count = 0
        fun p(x: Int, y: Int): Int = pixels[y * width + x].toInt() and 0xFF
        for (y in 1 until height - 1) {
            if (y and 63 == 0) checkCancellation()
            for (x in 1 until width - 1) {
                val laplacian =
                    (4 * p(x, y) - p(x - 1, y) - p(x + 1, y) - p(x, y - 1) - p(x, y + 1)).toDouble()
                sum += laplacian
                sumSquares += laplacian * laplacian
                count++
            }
        }
        if (count == 0) return 0.0
        val mean = sum / count
        return max(0.0, sumSquares / count - mean * mean)
    }

    private fun noiseSigma(
        pixels: ByteArray,
        width: Int,
        height: Int,
        checkCancellation: () -> Unit,
    ): Double {
        val blockVariances = ArrayList<Double>()
        var blockY = 0
        while (blockY < height) {
            if ((blockY / BLOCK_SIZE) and 15 == 0) checkCancellation()
            var blockX = 0
            while (blockX < width) {
                val endY = min(height, blockY + BLOCK_SIZE)
                val endX = min(width, blockX + BLOCK_SIZE)
                val count = (endY - blockY) * (endX - blockX)
                var sum = 0.0
                var sumSquares = 0.0
                for (y in blockY until endY) {
                    val base = y * width
                    for (x in blockX until endX) {
                        val value = (pixels[base + x].toInt() and 0xFF).toDouble()
                        sum += value
                        sumSquares += value * value
                    }
                }
                val mean = sum / count
                val variance = max(0.0, sumSquares / count - mean * mean)
                var ink = 0
                if (mean > 170.0) {
                    val threshold = mean - 40.0
                    for (y in blockY until endY) {
                        val base = y * width
                        for (x in blockX until endX) {
                            if ((pixels[base + x].toInt() and 0xFF) < threshold) ink++
                        }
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
        blockVariances.sort()
        return sqrt(blockVariances[blockVariances.size / 2])
    }

    private fun illumination(
        pixels: ByteArray,
        width: Int,
        height: Int,
        checkCancellation: () -> Unit,
    ): Pair<Double, Double> {
        val backgrounds = ArrayList<Double>()
        var blockY = 0
        while (blockY < height) {
            if ((blockY / BLOCK_SIZE) and 15 == 0) checkCancellation()
            var blockX = 0
            while (blockX < width) {
                val endY = min(height, blockY + BLOCK_SIZE)
                val endX = min(width, blockX + BLOCK_SIZE)
                val count = (endY - blockY) * (endX - blockX)
                val values = IntArray(count)
                var index = 0
                for (y in blockY until endY) {
                    val base = y * width
                    for (x in blockX until endX) {
                        values[index++] = pixels[base + x].toInt() and 0xFF
                    }
                }
                values.sort()
                backgrounds += values[(values.size * 3) / 4].toDouble()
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

    private fun inkCoverage(
        pixels: ByteArray,
        width: Int,
        height: Int,
        checkCancellation: () -> Unit,
    ): Double {
        var ink = 0
        var total = 0
        var blockY = 0
        while (blockY < height) {
            if ((blockY / BLOCK_SIZE) and 15 == 0) checkCancellation()
            var blockX = 0
            while (blockX < width) {
                val endY = min(height, blockY + BLOCK_SIZE)
                val endX = min(width, blockX + BLOCK_SIZE)
                val count = (endY - blockY) * (endX - blockX)
                var sum = 0.0
                var sumSquares = 0.0
                for (y in blockY until endY) {
                    val base = y * width
                    for (x in blockX until endX) {
                        val value = (pixels[base + x].toInt() and 0xFF).toDouble()
                        sum += value
                        sumSquares += value * value
                    }
                }
                val mean = sum / count
                val std = sqrt(max(0.0, sumSquares / count - mean * mean))
                val threshold = mean - 0.5 * std
                for (y in blockY until endY) {
                    val base = y * width
                    for (x in blockX until endX) {
                        if ((pixels[base + x].toInt() and 0xFF) < threshold) ink++
                    }
                }
                total += count
                blockX += BLOCK_SIZE
            }
            blockY += BLOCK_SIZE
        }
        return if (total == 0) 0.0 else ink.toDouble() / total
    }

    private fun estimateSkewDegrees(
        pixels: ByteArray,
        width: Int,
        height: Int,
        checkCancellation: () -> Unit,
        maxAngle: Double = 6.0,
        step: Double = 0.25,
    ): Double {
        val stride = max(1, width / MAX_SKEW_SAMPLE_WIDTH)
        val sampleWidth = width / stride
        val sampleHeight = height / stride
        if (sampleWidth < 8 || sampleHeight < 8) return 0.0

        val (mean, variance) = meanAndVariance(pixels, width, height, checkCancellation)
        val threshold = mean - 0.6 * sqrt(variance)
        var darkX = IntArray(64)
        var darkY = IntArray(64)
        var darkCount = 0
        for (y in 0 until height step stride) {
            if ((y / stride) and 63 == 0) checkCancellation()
            for (x in 0 until width step stride) {
                if ((pixels[y * width + x].toInt() and 0xFF) < threshold) {
                    if (darkCount == darkX.size) {
                        darkX = darkX.copyOf(darkCount * 2)
                        darkY = darkY.copyOf(darkCount * 2)
                    }
                    darkX[darkCount] = x / stride
                    darkY[darkCount] = y / stride
                    darkCount++
                }
            }
        }
        if (darkCount < 40) return 0.0

        val margin = (sampleWidth * tan(Math.toRadians(maxAngle))).toInt() + 1
        val rows = IntArray(sampleHeight + 2 * margin)
        var bestAngle = 0.0
        var bestScore = -1.0
        var angle = -maxAngle
        while (angle <= maxAngle + 1e-9) {
            checkCancellation()
            val slope = tan(Math.toRadians(angle))
            rows.fill(0)
            for (index in 0 until darkCount) {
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

/**
 * Production quality engine using deterministic luma signals. It reports explicit unsupported
 * capabilities and always returns `Unknown`-free numerical signals with an engine/version/timestamp
 * provenance; no calibrated confidence percentage is fabricated.
 */
class SignalDocumentQualityEngine(
    private val decoder: PreprocessImageDecoder,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : DocumentQualityEngine {
    override val engineId: ImageProcessingEngineId =
        ImageProcessingEngineId("signal-document-quality")

    override val engineVersion: String = ENGINE_VERSION

    override fun assess(
        request: QualityEngineRequest,
        checkCancellation: () -> Unit,
    ): QualityAssessmentOutcome {
        checkCancellation()
        val dimensions = decoder.probeDimensions(request.imageFile)
            ?: return QualityAssessmentOutcome.Failure(QualityFailureReason.IMAGE_DECODE_FAILED)
        val limits = request.limits
        if (dimensions.width > limits.maxDimensionPx ||
            dimensions.height > limits.maxDimensionPx ||
            dimensions.width.toLong() * dimensions.height > limits.maxPixelCount
        ) {
            return QualityAssessmentOutcome.Failure(QualityFailureReason.IMAGE_TOO_LARGE)
        }
        checkCancellation()
        val image = decoder.decodeLuma(request.imageFile, checkCancellation)
            ?: return QualityAssessmentOutcome.Failure(QualityFailureReason.IMAGE_DECODE_FAILED)
        if (image.width != dimensions.width || image.height != dimensions.height) {
            return QualityAssessmentOutcome.Failure(QualityFailureReason.IMAGE_DECODE_FAILED)
        }
        checkCancellation()
        val signals = SignalQualityAssessor.assess(image, request.thresholds, checkCancellation)
        checkCancellation()
        return QualityAssessmentOutcome.Success(
            DocumentQualityReport(
                signals = signals,
                assessor = engineId,
                assessorVersion = engineVersion,
                assessedAtEpochMillis = clock().coerceAtLeast(0L),
                unsupportedSignals = UNSUPPORTED_SIGNALS,
            ),
        )
    }

    companion object {
        const val ENGINE_VERSION: String = "1"

        val UNSUPPORTED_SIGNALS: Set<QualityUnsupportedSignal> = setOf(
            QualityUnsupportedSignal.GLARE_OR_REFLECTION_DETECTION,
            QualityUnsupportedSignal.PERSPECTIVE_OR_CURVATURE_DETECTION,
            QualityUnsupportedSignal.DOCUMENT_BOUNDARY_DETECTION,
            QualityUnsupportedSignal.EFFECTIVE_TEXT_HEIGHT_MEASUREMENT,
            QualityUnsupportedSignal.SCRIPT_OR_HANDWRITING_CLASSIFICATION,
            QualityUnsupportedSignal.CONTENT_TYPE_CLASSIFICATION,
            QualityUnsupportedSignal.CALIBRATED_CONFIDENCE,
        )
    }
}
