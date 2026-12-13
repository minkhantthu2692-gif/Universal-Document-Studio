package com.universaldocumentstudio.app.spike.layout

import com.universaldocumentstudio.app.spike.image.LumaImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the P0.12 pure-Kotlin layout/table/equation baseline. */
class LayoutSpikeTest {

    // --- geometry and binarization ---

    @Test
    fun `iou of overlapping boxes is intersection over union`() {
        val a = PixelBox.of(0, 0, 10, 10)
        val b = PixelBox.of(5, 0, 10, 10)
        assertEquals(1.0 / 3.0, a.iou(b), 1e-9)
        assertEquals(0.0, a.iou(PixelBox.of(50, 50, 5, 5)), 1e-9)
    }

    @Test
    fun `bounding box unions all inputs`() {
        val bounds = PixelBox.bounding(
            listOf(PixelBox.of(10, 10, 5, 5), PixelBox.of(40, 30, 5, 5)),
        )
        assertEquals(PixelBox.of(10, 10, 35, 25), bounds)
    }

    @Test
    fun `otsu binarization marks dark pixels as ink`() {
        val image = rect(page(10, 2), 0, 0, 5, 2, 0)
        val binary = Binarizer.binarize(image)
        assertTrue(binary.isInk(0, 0))
        assertTrue(binary.isInk(4, 1))
        assertFalse(binary.isInk(5, 0))
        assertFalse(binary.isInk(9, 1))
        assertTrue(Binarizer.otsuThreshold(image) in 0..127)
    }

    // --- layout ---

    @Test
    fun `two column page yields two columns in column major order`() {
        var image = page(420, 320)
        for (row in 0 until 4) {
            val top = 40 + row * 30
            image = rect(image, 20, top, 180, top + 12)
            image = rect(image, 240, top, 400, top + 12)
        }
        val result = LayoutAnalyzer.analyze(image)
        assertEquals(2, result.regions.size)
        assertEquals(RegionKind.COLUMN, result.regions[0].kind)
        assertEquals(0, result.regions[0].readingOrder)
        assertEquals(1, result.regions[1].readingOrder)
        assertTrue(result.regions[0].bounds.right < result.regions[1].bounds.left)
        assertTrue(result.lines.size >= 8)
        assertTrue(result.regions.all { it.lineCount >= 4 })
    }

    @Test
    fun `single column page yields one column`() {
        var image = page(400, 300)
        for (row in 0 until 5) {
            val top = 35 + row * 30
            image = rect(image, 20, top, 380, top + 12)
        }
        val result = LayoutAnalyzer.analyze(image)
        assertEquals(1, result.regions.size)
        assertEquals(RegionKind.COLUMN, result.regions.first().kind)
        assertEquals(5, result.regions.first().lineCount)
    }

    @Test
    fun `body margins exclude heading and footer`() {
        var image = page(420, 320)
        image = rect(image, 20, 2, 400, 14) // running heading in the top margin
        for (row in 0 until 3) {
            val top = 50 + row * 30
            image = rect(image, 20, top, 180, top + 12)
            image = rect(image, 240, top, 400, top + 12)
        }
        image = rect(image, 20, 310, 400, 318) // footer in the bottom margin
        val result = LayoutAnalyzer.analyze(image)
        assertEquals(2, result.regions.size)
        assertTrue(result.regions.all { it.bounds.top >= 40 && it.bounds.bottom <= 160 })
    }

    @Test
    fun `analysis is deterministic`() {
        var image = page(420, 320)
        for (row in 0 until 4) {
            val top = 40 + row * 30
            image = rect(image, 20, top, 180, top + 12)
            image = rect(image, 240, top, 400, top + 12)
        }
        val first = LayoutAnalyzer.analyze(image)
        val second = LayoutAnalyzer.analyze(image)
        assertEquals(first.regions.map { it.bounds }, second.regions.map { it.bounds })
        assertEquals(first.lines.map { it.bounds }, second.lines.map { it.bounds })
    }

    // --- table ---

    @Test
    fun `borderless table detector recovers rows columns and separators`() {
        var image = page(320, 200)
        val columnRanges = listOf(20 to 80, 120 to 180, 220 to 280)
        val rowRanges = listOf(30 to 55, 95 to 120)
        for ((left, right) in columnRanges) {
            for ((top, bottom) in rowRanges) image = rect(image, left, top, right, bottom)
        }
        val table = TableStructureDetector.detect(Binarizer.binarize(image), PixelBox.of(0, 0, 320, 200))
        assertEquals(3, table.columns)
        assertEquals(2, table.rows)
        assertEquals(6, table.cells.size)
        assertFalse(table.mergedCellsDetected)
        assertEquals(listOf(100.0, 200.0), table.columnSeparators)
        assertEquals(listOf(75.0), table.rowSeparators)
    }

    // --- equation ---

    @Test
    fun `fraction layout is classified as an equation region`() {
        var image = page(300, 120)
        image = rect(image, 60, 58, 240, 61) // fraction bar
        image = rect(image, 110, 30, 190, 45) // numerator
        image = rect(image, 120, 75, 180, 95) // denominator
        val verdict = EquationRegionDetector.detect(
            Binarizer.binarize(image),
            PixelBox.of(0, 0, 300, 120),
        )
        assertTrue(verdict.fractionBarDetected)
        assertTrue(verdict.isEquation)
    }

    @Test
    fun `left aligned running text is not an equation region`() {
        var image = page(300, 120)
        for (row in 0 until 5) {
            val top = 8 + row * 22
            image = rect(image, 20, top, 250, top + 12)
        }
        val verdict = EquationRegionDetector.detect(
            Binarizer.binarize(image),
            PixelBox.of(0, 0, 300, 120),
        )
        assertFalse(verdict.fractionBarDetected)
        assertFalse(verdict.isEquation)
        assertEquals(5, verdict.lineCount)
    }

    // --- fixtures ---

    private fun page(width: Int, height: Int, value: Int = 255): LumaImage =
        LumaImage.ofLuma(width, height, IntArray(width * height) { value })

    private fun rect(image: LumaImage, left: Int, top: Int, right: Int, bottom: Int, value: Int = 0): LumaImage {
        val pixels = image.copyPixels()
        for (y in top until bottom) {
            for (x in left until right) pixels[y * image.width + x] = value
        }
        return image.copyWith(pixels)
    }
}
