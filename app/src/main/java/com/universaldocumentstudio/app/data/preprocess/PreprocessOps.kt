package com.universaldocumentstudio.app.data.preprocess

import com.universaldocumentstudio.app.domain.preprocess.BinarizationParameters
import com.universaldocumentstudio.app.domain.preprocess.GrayscaleImage
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin preprocessing primitives returning new immutable images.
 *
 * Buffers are sized by the caller's pixel limits; every loop checks [checkCancellation] periodically
 * and never mutates the source image.
 */
internal object PreprocessOps {
    private const val BACKGROUND_PERCENTILE = 0.75

    fun percentileStretch(
        image: GrayscaleImage,
        lowPercentile: Double,
        highPercentile: Double,
        checkCancellation: () -> Unit,
    ): GrayscaleImage {
        require(lowPercentile in 0.0..100.0 && highPercentile in 0.0..100.0)
        require(lowPercentile < highPercentile) { "percentiles must be ordered" }
        val width = image.width
        val height = image.height
        val source = image.lumaBytesReadOnly()
        val histogram = IntArray(256)
        for (y in 0 until height) {
            if (y and 63 == 0) checkCancellation()
            val base = y * width
            for (x in 0 until width) histogram[source[base + x].toInt() and 0xFF]++
        }
        val total = width * height
        val low = percentileValue(histogram, total, lowPercentile)
        val high = percentileValue(histogram, total, highPercentile)
        val range = max(1, high - low)
        val output = ByteArray(total)
        for (y in 0 until height) {
            if (y and 63 == 0) checkCancellation()
            val base = y * width
            for (x in 0 until width) {
                val value = source[base + x].toInt() and 0xFF
                output[base + x] = ((value - low) * 255 / range).coerceIn(0, 255).toByte()
            }
        }
        return GrayscaleImage.fromOwnedBytes(width, height, output)
    }

    fun normalizeIllumination(
        image: GrayscaleImage,
        blockSize: Int,
        targetBackground: Int,
        checkCancellation: () -> Unit,
    ): GrayscaleImage {
        require(blockSize >= 8) { "blockSize must be at least 8" }
        require(targetBackground in 1..255) { "targetBackground must be within 1..255" }
        val width = image.width
        val height = image.height
        val source = image.lumaBytesReadOnly()
        val gridWidth = (width + blockSize - 1) / blockSize
        val gridHeight = (height + blockSize - 1) / blockSize
        val grid = DoubleArray(gridWidth * gridHeight)
        val histogram = IntArray(256)
        for (gy in 0 until gridHeight) {
            if (gy and 15 == 0) checkCancellation()
            for (gx in 0 until gridWidth) {
                val startX = gx * blockSize
                val startY = gy * blockSize
                val endX = min(width, startX + blockSize)
                val endY = min(height, startY + blockSize)
                histogram.fill(0)
                var count = 0
                for (y in startY until endY) {
                    val base = y * width
                    for (x in startX until endX) {
                        histogram[source[base + x].toInt() and 0xFF]++
                        count++
                    }
                }
                grid[gy * gridWidth + gx] =
                    percentileValue(histogram, count, BACKGROUND_PERCENTILE).toDouble()
            }
        }
        val output = ByteArray(width * height)
        for (y in 0 until height) {
            if (y and 63 == 0) checkCancellation()
            val fy = (y - blockSize / 2.0) / blockSize
            val gy0 = fy.toInt().coerceIn(0, gridHeight - 1)
            val gy1 = (gy0 + 1).coerceAtMost(gridHeight - 1)
            val ty = (fy - gy0).coerceIn(0.0, 1.0)
            val base = y * width
            for (x in 0 until width) {
                val fx = (x - blockSize / 2.0) / blockSize
                val gx0 = fx.toInt().coerceIn(0, gridWidth - 1)
                val gx1 = (gx0 + 1).coerceAtMost(gridWidth - 1)
                val tx = (fx - gx0).coerceIn(0.0, 1.0)
                val top = grid[gy0 * gridWidth + gx0] * (1 - tx) + grid[gy0 * gridWidth + gx1] * tx
                val bottom = grid[gy1 * gridWidth + gx0] * (1 - tx) + grid[gy1 * gridWidth + gx1] * tx
                val background = max(1.0, top * (1 - ty) + bottom * ty)
                val value = source[base + x].toInt() and 0xFF
                output[base + x] = (value * targetBackground / background).toInt().coerceIn(0, 255).toByte()
            }
        }
        return GrayscaleImage.fromOwnedBytes(width, height, output)
    }

    fun medianDenoise(
        image: GrayscaleImage,
        checkCancellation: () -> Unit,
    ): GrayscaleImage {
        val width = image.width
        val height = image.height
        if (width < 3 || height < 3) return image
        val source = image.lumaBytesReadOnly()
        val output = ByteArray(width * height)
        val window = IntArray(9)
        for (y in 0 until height) {
            if (y and 31 == 0) checkCancellation()
            for (x in 0 until width) {
                var slot = 0
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val sx = (x + dx).coerceIn(0, width - 1)
                        val sy = (y + dy).coerceIn(0, height - 1)
                        window[slot++] = source[sy * width + sx].toInt() and 0xFF
                    }
                }
                window.sort()
                output[y * width + x] = window[4].toByte()
            }
        }
        return GrayscaleImage.fromOwnedBytes(width, height, output)
    }

    fun unsharpMask(
        image: GrayscaleImage,
        amount: Double,
        checkCancellation: () -> Unit,
    ): GrayscaleImage {
        require(amount.isFinite() && amount >= 0.0) { "amount must be finite and non-negative" }
        val width = image.width
        val height = image.height
        val source = image.lumaBytesReadOnly()
        val output = ByteArray(width * height)
        for (y in 0 until height) {
            if (y and 31 == 0) checkCancellation()
            for (x in 0 until width) {
                var sum = 0
                for (dy in -1..1) {
                    val sy = (y + dy).coerceIn(0, height - 1)
                    for (dx in -1..1) {
                        val sx = (x + dx).coerceIn(0, width - 1)
                        sum += source[sy * width + sx].toInt() and 0xFF
                    }
                }
                val value = source[y * width + x].toInt() and 0xFF
                val blur = sum / 9.0
                output[y * width + x] =
                    (value + amount * (value - blur)).toInt().coerceIn(0, 255).toByte()
            }
        }
        return GrayscaleImage.fromOwnedBytes(width, height, output)
    }

    fun rotateClockwise(
        image: GrayscaleImage,
        degrees: Double,
        checkCancellation: () -> Unit,
    ): GrayscaleImage {
        require(degrees.isFinite()) { "degrees must be finite" }
        if (degrees == 0.0) return image
        val width = image.width
        val height = image.height
        val source = image.lumaBytesReadOnly()
        val radians = Math.toRadians(degrees)
        val cos = cos(radians)
        val sin = sin(radians)
        val cx = (width - 1) / 2.0
        val cy = (height - 1) / 2.0
        val output = ByteArray(width * height)
        for (y in 0 until height) {
            if (y and 31 == 0) checkCancellation()
            val dy = y - cy
            val base = y * width
            for (x in 0 until width) {
                val dx = x - cx
                val sourceX = cx + dx * cos - dy * sin
                val sourceY = cy + dx * sin + dy * cos
                output[base + x] = bilinear(source, width, height, sourceX, sourceY, 250).toByte()
            }
        }
        return GrayscaleImage.fromOwnedBytes(width, height, output)
    }

    /**
     * Sauvola adaptive threshold with a bounded-memory rolling window: horizontal window sums are
     * kept for only `window` rows at a time instead of allocating a full integral image.
     */
    fun sauvolaBinarize(
        image: GrayscaleImage,
        parameters: BinarizationParameters,
        checkCancellation: () -> Unit,
    ): GrayscaleImage {
        val window = parameters.window
        val k = parameters.k
        val dynamicRange = parameters.dynamicRange
        val radius = window / 2
        val width = image.width
        val height = image.height
        val source = image.lumaBytesReadOnly()
        val rowSums = Array(window) { IntArray(width) }
        val rowSquares = Array(window) { IntArray(width) }
        val columnSum = LongArray(width)
        val columnSquareSum = LongArray(width)

        fun computeHorizontal(row: Int, outSums: IntArray, outSquares: IntArray) {
            val base = row * width
            var sum = 0
            var squareSum = 0
            val initialEnd = min(width - 1, radius)
            for (xx in 0..initialEnd) {
                val value = source[base + xx].toInt() and 0xFF
                sum += value
                squareSum += value * value
            }
            outSums[0] = sum
            outSquares[0] = squareSum
            for (x in 1 until width) {
                val end = min(width - 1, x + radius)
                val previousEnd = min(width - 1, x - 1 + radius)
                if (end > previousEnd) {
                    val value = source[base + end].toInt() and 0xFF
                    sum += value
                    squareSum += value * value
                }
                val start = max(0, x - radius)
                val previousStart = max(0, x - 1 - radius)
                if (start > previousStart) {
                    val value = source[base + previousStart].toInt() and 0xFF
                    sum -= value
                    squareSum -= value * value
                }
                outSums[x] = sum
                outSquares[x] = squareSum
            }
        }

        fun addRow(row: Int) {
            val slot = row % window
            computeHorizontal(row, rowSums[slot], rowSquares[slot])
            val sums = rowSums[slot]
            val squares = rowSquares[slot]
            for (x in 0 until width) {
                columnSum[x] += sums[x]
                columnSquareSum[x] += squares[x]
            }
        }

        fun removeRow(row: Int) {
            val slot = row % window
            val sums = rowSums[slot]
            val squares = rowSquares[slot]
            for (x in 0 until width) {
                columnSum[x] -= sums[x]
                columnSquareSum[x] -= squares[x]
            }
        }

        val initialLastRow = min(height - 1, radius)
        for (row in 0..initialLastRow) addRow(row)

        val output = ByteArray(width * height)
        for (y in 0 until height) {
            if (y and 15 == 0) checkCancellation()
            val yStart = max(0, y - radius)
            val yEnd = min(height - 1, y + radius)
            val verticalCount = yEnd - yStart + 1
            val base = y * width
            for (x in 0 until width) {
                val xStart = max(0, x - radius)
                val xEnd = min(width - 1, x + radius)
                val count = (xEnd - xStart + 1).toLong() * verticalCount
                val mean = columnSum[x].toDouble() / count
                val variance = max(0.0, columnSquareSum[x].toDouble() / count - mean * mean)
                val threshold = mean * (1 + k * (sqrt(variance) / dynamicRange - 1))
                val value = source[base + x].toInt() and 0xFF
                output[base + x] = (if (value < threshold) 0 else 255).toByte()
            }
            val removeRowIndex = y - radius
            if (removeRowIndex >= 0) removeRow(removeRowIndex)
            val addRowIndex = y + radius + 1
            if (addRowIndex < height) addRow(addRowIndex)
        }
        return GrayscaleImage.fromOwnedBytes(width, height, output)
    }

    private fun bilinear(
        source: ByteArray,
        width: Int,
        height: Int,
        x: Double,
        y: Double,
        fill: Int,
    ): Int {
        if (x < -1.0 || y < -1.0 || x > width.toDouble() || y > height.toDouble()) {
            return fill
        }
        val x0 = x.toInt()
        val y0 = y.toInt()
        val tx = x - x0
        val ty = y - y0
        fun sample(px: Int, py: Int): Int =
            source[py.coerceIn(0, height - 1) * width + px.coerceIn(0, width - 1)].toInt() and 0xFF
        val top = sample(x0, y0) * (1 - tx) + sample(x0 + 1, y0) * tx
        val bottom = sample(x0, y0 + 1) * (1 - tx) + sample(x0 + 1, y0 + 1) * tx
        return (top * (1 - ty) + bottom * ty).toInt().coerceIn(0, 255)
    }

    private fun percentileValue(histogram: IntArray, total: Int, percentile: Double): Int {
        if (total <= 0) return 0
        val target = (total * percentile / 100.0).toInt().coerceAtLeast(1)
        var seen = 0
        for (value in 0..255) {
            seen += histogram[value]
            if (seen >= target) return value
        }
        return 255
    }
}
