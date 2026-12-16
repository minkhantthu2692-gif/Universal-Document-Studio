package com.universaldocumentstudio.app.domain.render

import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.PageSize
import kotlin.math.roundToInt

/**
 * Converts Document IR page sizes into render target pixels without guessing missing units.
 *
 * The caller supplies the zoom (1.0 = 100%) and the display density in dots per inch. Units that
 * cannot be converted to physical pixels ([LengthUnit.PERCENT], [LengthUnit.UNKNOWN]) return null so
 * the caller can show an explicit placeholder instead of inventing a page size.
 */
object PageSizing {
    const val POINTS_PER_INCH = 72.0
    const val EMU_PER_INCH = 914_400.0

    private const val MAX_PIXEL_DIMENSION = 100_000.0

    data class PixelSize(val widthPx: Int, val heightPx: Int) {
        init {
            require(widthPx > 0) { "widthPx must be positive" }
            require(heightPx > 0) { "heightPx must be positive" }
        }
    }

    fun pixelSize(size: PageSize, zoom: Double, densityDpi: Int): PixelSize? {
        require(zoom.isFinite() && zoom > 0.0) { "zoom must be positive and finite" }
        require(densityDpi > 0) { "densityDpi must be positive" }

        val widthPx = when (size.unit) {
            LengthUnit.POINT -> size.width / POINTS_PER_INCH * densityDpi * zoom
            LengthUnit.PIXEL -> size.width * zoom
            LengthUnit.EMU -> size.width / EMU_PER_INCH * densityDpi * zoom
            LengthUnit.PERCENT, LengthUnit.UNKNOWN -> return null
        }
        val heightPx = when (size.unit) {
            LengthUnit.POINT -> size.height / POINTS_PER_INCH * densityDpi * zoom
            LengthUnit.PIXEL -> size.height * zoom
            LengthUnit.EMU -> size.height / EMU_PER_INCH * densityDpi * zoom
            LengthUnit.PERCENT, LengthUnit.UNKNOWN -> return null
        }

        if (!widthPx.isFinite() || !heightPx.isFinite()) return null
        if (widthPx < 1.0 || heightPx < 1.0) return null
        if (widthPx > MAX_PIXEL_DIMENSION || heightPx > MAX_PIXEL_DIMENSION) return null
        return PixelSize(widthPx.roundToInt(), heightPx.roundToInt())
    }
}
