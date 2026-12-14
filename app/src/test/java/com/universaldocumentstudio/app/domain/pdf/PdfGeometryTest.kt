package com.universaldocumentstudio.app.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PdfGeometryTest {
    @Test
    fun `rect computes width and height`() {
        val rect = PdfRect(left = 10f, top = 20f, right = 110f, bottom = 60f)

        assertEquals(100f, rect.width, 0f)
        assertEquals(40f, rect.height, 0f)
    }

    @Test
    fun `rect allows a zero-area rectangle`() {
        val rect = PdfRect(left = 5f, top = 5f, right = 5f, bottom = 5f)

        assertEquals(0f, rect.width, 0f)
        assertEquals(0f, rect.height, 0f)
    }

    @Test
    fun `rect rejects an inverted horizontal range`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfRect(left = 10f, top = 0f, right = 5f, bottom = 10f)
        }
    }

    @Test
    fun `rect rejects an inverted vertical range`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfRect(left = 0f, top = 10f, right = 10f, bottom = 5f)
        }
    }

    @Test
    fun `rect rejects non-finite coordinates`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfRect(left = Float.NaN, top = 0f, right = 10f, bottom = 10f)
        }
    }

    @Test
    fun `page size accepts positive dimensions`() {
        val size = PdfPageSize(widthPoints = 595f, heightPoints = 842f)

        assertEquals(595f, size.widthPoints, 0f)
        assertEquals(842f, size.heightPoints, 0f)
    }

    @Test
    fun `page size rejects non-positive dimensions`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfPageSize(widthPoints = 0f, heightPoints = 842f)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PdfPageSize(widthPoints = 595f, heightPoints = -1f)
        }
    }

    @Test
    fun `page size rejects non-finite dimensions`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfPageSize(widthPoints = Float.POSITIVE_INFINITY, heightPoints = 842f)
        }
    }
}
