package com.universaldocumentstudio.app.spike.image

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Spike-only preprocessing primitives operating on [LumaImage]. Each returns a new image and leaves
 * the input untouched. Parameters are explicit so a plan can be recorded and reproduced.
 */
object PreprocessingOps {
    private const val BACKGROUND_PERCENTILE = 0.75

    /** Linear histogram stretch between [lowPercentile] and [highPercentile]. */
    fun percentileStretch(
        image: LumaImage,
        lowPercentile: Double = 2.0,
        highPercentile: Double = 98.0,
    ): LumaImage {
        require(lowPercentile in 0.0..100.0 && highPercentile in 0.0..100.0)
        require(lowPercentile < highPercentile) { "percentiles must be ordered" }
        val histogram = IntArray(256)
        for (y in 0 until image.height) for (x in 0 until image.width) histogram[image[x, y]]++
        val total = image.width * image.height
        val low = percentileValue(histogram, total, lowPercentile)
        val high = percentileValue(histogram, total, highPercentile)
        val range = max(1, high - low)
        val output = IntArray(total)
        var index = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                output[index++] = ((image[x, y] - low) * 255 / range).coerceIn(0, 255)
            }
        }
        return image.copyWith(output)
    }

    /**
     * Flattens illumination by dividing each pixel by a smooth background estimate, then rescaling
     * to [targetBackground]. The background is the 75th percentile of each block, bilinearly
     * interpolated, so dark text does not drag the estimate down and create halos.
     */
    fun normalizeIllumination(
        image: LumaImage,
        blockSize: Int = 32,
        targetBackground: Int = 235,
    ): LumaImage {
        require(blockSize >= 8) { "block size must be at least 8" }
        val gridWidth = (image.width + blockSize - 1) / blockSize
        val gridHeight = (image.height + blockSize - 1) / blockSize
        val grid = DoubleArray(gridWidth * gridHeight)
        for (gy in 0 until gridHeight) {
            for (gx in 0 until gridWidth) {
                val startX = gx * blockSize
                val startY = gy * blockSize
                val endX = min(image.width, startX + blockSize)
                val endY = min(image.height, startY + blockSize)
                val histogram = IntArray(256)
                var count = 0
                for (y in startY until endY) {
                    for (x in startX until endX) {
                        histogram[image[x, y]]++
                        count++
                    }
                }
                grid[gy * gridWidth + gx] =
                    percentileValue(histogram, count, BACKGROUND_PERCENTILE).toDouble()
            }
        }
        val output = IntArray(image.width * image.height)
        var index = 0
        for (y in 0 until image.height) {
            val fy = (y - blockSize / 2.0) / blockSize
            val gy0 = fy.toInt().coerceIn(0, gridHeight - 1)
            val gy1 = (gy0 + 1).coerceAtMost(gridHeight - 1)
            val ty = (fy - gy0).coerceIn(0.0, 1.0)
            for (x in 0 until image.width) {
                val fx = (x - blockSize / 2.0) / blockSize
                val gx0 = fx.toInt().coerceIn(0, gridWidth - 1)
                val gx1 = (gx0 + 1).coerceAtMost(gridWidth - 1)
                val tx = (fx - gx0).coerceIn(0.0, 1.0)
                val top = grid[gy0 * gridWidth + gx0] * (1 - tx) + grid[gy0 * gridWidth + gx1] * tx
                val bottom = grid[gy1 * gridWidth + gx0] * (1 - tx) + grid[gy1 * gridWidth + gx1] * tx
                val background = max(1.0, top * (1 - ty) + bottom * ty)
                output[index++] = (image[x, y] * targetBackground / background).toInt().coerceIn(0, 255)
            }
        }
        return image.copyWith(output)
    }

    /** 3x3 median filter; intended for impulse noise, not as a blanket smoothing step. */
    fun medianDenoise(image: LumaImage): LumaImage {
        if (image.width < 3 || image.height < 3) return image
        val output = IntArray(image.width * image.height)
        val window = IntArray(9)
        var index = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                var slot = 0
                for (dy in -1..1) for (dx in -1..1) window[slot++] = image.getClamped(x + dx, y + dy)
                window.sort()
                output[index++] = window[4]
            }
        }
        return image.copyWith(output)
    }

    /** Adds back a fraction of the difference from a 3x3 mean; sharpens but also amplifies noise. */
    fun unsharpMask(image: LumaImage, amount: Double = 0.8): LumaImage {
        require(amount >= 0.0) { "amount must be non-negative" }
        val output = IntArray(image.width * image.height)
        var index = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                var sum = 0
                for (dy in -1..1) for (dx in -1..1) sum += image.getClamped(x + dx, y + dy)
                val blur = sum / 9.0
                output[index++] = (image[x, y] + amount * (image[x, y] - blur)).toInt().coerceIn(0, 255)
            }
        }
        return image.copyWith(output)
    }

    /**
     * Rotates content clockwise by [degrees] with bilinear sampling and a paper-like fill. Keeps
     * the canvas size so no content is cropped by the operation itself.
     */
    fun rotateClockwise(image: LumaImage, degrees: Double): LumaImage {
        if (degrees == 0.0) return image
        val radians = Math.toRadians(degrees)
        val cos = cos(radians)
        val sin = sin(radians)
        val cx = (image.width - 1) / 2.0
        val cy = (image.height - 1) / 2.0
        val output = IntArray(image.width * image.height)
        var index = 0
        for (y in 0 until image.height) {
            val dy = y - cy
            for (x in 0 until image.width) {
                val dx = x - cx
                val sourceX = cx + dx * cos - dy * sin
                val sourceY = cy + dx * sin + dy * cos
                output[index++] = bilinear(image, sourceX, sourceY, 250)
            }
        }
        return image.copyWith(output)
    }

    /**
     * Sauvola adaptive threshold. Produces a recognition-only black/white variant; it destroys
     * anti-aliasing and grey marks, so it is never a preview/export image.
     */
    fun sauvolaBinarize(
        image: LumaImage,
        window: Int = 25,
        k: Double = 0.2,
        dynamicRange: Double = 128.0,
    ): LumaImage {
        require(window >= 3 && window % 2 == 1) { "window must be an odd number >= 3" }
        val integral = DoubleArray((image.width + 1) * (image.height + 1))
        val integralSquares = DoubleArray(integral.size)
        for (y in 1..image.height) {
            var rowSum = 0.0
            var rowSquareSum = 0.0
            for (x in 1..image.width) {
                val value = image[x - 1, y - 1].toDouble()
                rowSum += value
                rowSquareSum += value * value
                integral[y * (image.width + 1) + x] =
                    integral[(y - 1) * (image.width + 1) + x] + rowSum
                integralSquares[y * (image.width + 1) + x] =
                    integralSquares[(y - 1) * (image.width + 1) + x] + rowSquareSum
            }
        }
        val radius = window / 2
        val output = IntArray(image.width * image.height)
        var index = 0
        for (y in 0 until image.height) {
            val y0 = max(0, y - radius)
            val y1 = min(image.height - 1, y + radius)
            for (x in 0 until image.width) {
                val x0 = max(0, x - radius)
                val x1 = min(image.width - 1, x + radius)
                val count = (x1 - x0 + 1) * (y1 - y0 + 1)
                val sum = windowSum(integral, image.width + 1, x0, y0, x1, y1)
                val squareSum = windowSum(integralSquares, image.width + 1, x0, y0, x1, y1)
                val mean = sum / count
                val variance = max(0.0, squareSum / count - mean * mean)
                val threshold = mean * (1 + k * (sqrt(variance) / dynamicRange - 1))
                output[index++] = if (image[x, y] < threshold) 0 else 255
            }
        }
        return image.copyWith(output)
    }

    private fun windowSum(
        integral: DoubleArray,
        stride: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
    ): Double =
        integral[(y1 + 1) * stride + (x1 + 1)] -
            integral[y0 * stride + (x1 + 1)] -
            integral[(y1 + 1) * stride + x0] +
            integral[y0 * stride + x0]

    private fun bilinear(image: LumaImage, x: Double, y: Double, fill: Int): Int {
        if (x < -1.0 || y < -1.0 || x > image.width.toDouble() || y > image.height.toDouble()) {
            return fill
        }
        val x0 = x.toInt()
        val y0 = y.toInt()
        val tx = x - x0
        val ty = y - y0
        val top = image.getClamped(x0, y0) * (1 - tx) + image.getClamped(x0 + 1, y0) * tx
        val bottom = image.getClamped(x0, y0 + 1) * (1 - tx) + image.getClamped(x0 + 1, y0 + 1) * tx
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
