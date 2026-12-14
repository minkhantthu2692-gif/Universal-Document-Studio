package com.universaldocumentstudio.app.domain.pdf

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PdfTextExtractionRequestTest {
    private val file = File("unused.pdf")

    @Test
    fun `defaults bound pages and lines`() {
        val request = PdfTextExtractionRequest(sourceFile = file)

        assertEquals(PdfTextExtractionRequest.DEFAULT_MAX_PAGES, request.maxPages)
        assertEquals(PdfTextExtractionRequest.DEFAULT_MAX_LINES_PER_PAGE, request.maxLinesPerPage)
        assertNull(request.password)
    }

    @Test
    fun `rejects a page cap below one or above the maximum`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextExtractionRequest(sourceFile = file, maxPages = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextExtractionRequest(
                sourceFile = file,
                maxPages = PdfTextExtractionRequest.MAX_PAGES + 1,
            )
        }
    }

    @Test
    fun `rejects a line cap below one or above the maximum`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextExtractionRequest(sourceFile = file, maxLinesPerPage = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextExtractionRequest(
                sourceFile = file,
                maxLinesPerPage = PdfTextExtractionRequest.MAX_LINES_PER_PAGE + 1,
            )
        }
    }

    @Test
    fun `rejects an empty password when supplied`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextExtractionRequest(sourceFile = file, password = "")
        }
    }

    @Test
    fun `accepts a non-empty password`() {
        val request = PdfTextExtractionRequest(sourceFile = file, password = "spike")

        assertEquals("spike", request.password)
    }
}
