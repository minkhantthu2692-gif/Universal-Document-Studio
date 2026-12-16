package com.universaldocumentstudio.app.domain.render

import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.PageSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageSizingTest {
    @Test
    fun `points convert through inches at the given density`() {
        val size = PageSize(612.0, 792.0, LengthUnit.POINT)
        val pixel = PageSizing.pixelSize(size, zoom = 1.0, densityDpi = 72)

        assertEquals(612, pixel!!.widthPx)
        assertEquals(792, pixel.heightPx)
    }

    @Test
    fun `a4 points round to whole pixels`() {
        val size = PageSize(595.28, 841.89, LengthUnit.POINT)
        val pixel = PageSizing.pixelSize(size, zoom = 1.0, densityDpi = 72)

        assertEquals(595, pixel!!.widthPx)
        assertEquals(842, pixel.heightPx)
    }

    @Test
    fun `pixels are scaled directly by zoom`() {
        val size = PageSize(800.0, 600.0, LengthUnit.PIXEL)

        assertEquals(800, PageSizing.pixelSize(size, 1.0, 72)!!.widthPx)
        assertEquals(400, PageSizing.pixelSize(size, 0.5, 72)!!.widthPx)
        assertEquals(300, PageSizing.pixelSize(size, 0.5, 72)!!.heightPx)
    }

    @Test
    fun `emu converts through inches`() {
        val size = PageSize(
            width = PageSizing.EMU_PER_INCH,
            height = PageSizing.EMU_PER_INCH / 2.0,
            unit = LengthUnit.EMU,
        )
        val pixel = PageSizing.pixelSize(size, zoom = 1.0, densityDpi = 96)

        assertEquals(96, pixel!!.widthPx)
        assertEquals(48, pixel.heightPx)
    }

    @Test
    fun `unsupported units return null instead of a guessed size`() {
        assertNull(PageSizing.pixelSize(PageSize(50.0, 50.0, LengthUnit.PERCENT), 1.0, 72))
        assertNull(PageSizing.pixelSize(PageSize(50.0, 50.0, LengthUnit.UNKNOWN), 1.0, 72))
    }

    @Test
    fun `sub-pixel pages return null`() {
        assertNull(PageSizing.pixelSize(PageSize(0.1, 0.1, LengthUnit.POINT), 1.0, 72))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects non-positive zoom`() {
        PageSizing.pixelSize(PageSize(612.0, 792.0, LengthUnit.POINT), 0.0, 72)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects non-positive density`() {
        PageSizing.pixelSize(PageSize(612.0, 792.0, LengthUnit.POINT), 1.0, 0)
    }
}
