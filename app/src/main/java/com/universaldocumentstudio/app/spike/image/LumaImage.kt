package com.universaldocumentstudio.app.spike.image

/**
 * Spike-only 8-bit luma image. Deliberately free of Android, Compose and `java.awt` imports so the
 * same code can run in host unit tests and later be ported to an Android bitmap wrapper.
 *
 * Pixels are row-major, one unsigned byte per pixel stored in an [Int] in `0..255`. The original
 * source is never mutated; every operation returns a new instance.
 */
class LumaImage private constructor(
    val width: Int,
    val height: Int,
    private val pixels: IntArray,
) {
    init {
        require(width > 0) { "width must be positive" }
        require(height > 0) { "height must be positive" }
        require(pixels.size == width * height) { "pixel buffer does not match dimensions" }
    }

    operator fun get(x: Int, y: Int): Int = pixels[y * width + x]

    /** Clamped sampling, used by resampling operations that may read just outside the image. */
    fun getClamped(x: Int, y: Int): Int =
        pixels[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]

    fun copyPixels(): IntArray = pixels.copyOf()

    fun copyWith(newPixels: IntArray): LumaImage =
        LumaImage(width, height, IntArray(newPixels.size) { newPixels[it].coerceIn(0, 255) })

    companion object {
        fun ofLuma(width: Int, height: Int, luma: IntArray): LumaImage =
            LumaImage(width, height, IntArray(luma.size) { luma[it].coerceIn(0, 255) })

        /** Converts packed ARGB to luma with Rec. 601 weights; alpha is ignored. */
        fun fromArgb(width: Int, height: Int, argb: IntArray): LumaImage {
            require(argb.size == width * height) { "pixel buffer does not match dimensions" }
            val luma = IntArray(argb.size) { index ->
                val color = argb[index]
                val red = (color shr 16) and 0xFF
                val green = (color shr 8) and 0xFF
                val blue = color and 0xFF
                (red * 299 + green * 587 + blue * 114) / 1000
            }
            return LumaImage(width, height, luma)
        }
    }
}
