package com.universaldocumentstudio.app.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextModelsTest {
    private fun run(
        pageIndex: Int,
        text: String,
        bounds: PdfRect? = null,
    ): PdfTextRun = PdfTextRun(
        text = text,
        bounds = bounds,
        mapping = PdfSourceMapping(
            pageIndex = pageIndex,
            pagePart = "page:$pageIndex",
            method = if (bounds != null) {
                PdfExtractionMethod.PLATFORM_SELECTION
            } else {
                PdfExtractionMethod.PLATFORM_TEXT_CONTENTS
            },
        ),
    )

    private fun page(index: Int, vararg runs: PdfTextRun): PdfPageText = PdfPageText(
        pageIndex = index,
        size = PdfPageSize(595f, 842f),
        rotationDegrees = 0,
        runs = runs.toList(),
    )

    @Test
    fun `text run rejects empty text`() {
        assertThrows(IllegalArgumentException::class.java) {
            run(pageIndex = 0, text = "")
        }
    }

    @Test
    fun `source mapping rejects negative page index and blank part`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfSourceMapping(pageIndex = -1, pagePart = "page:-1", method = PdfExtractionMethod.PLATFORM_SELECTION)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PdfSourceMapping(pageIndex = 0, pagePart = " ", method = PdfExtractionMethod.PLATFORM_SELECTION)
        }
    }

    @Test
    fun `page joins runs with newlines and counts bounded runs`() {
        val bounds = PdfRect(10f, 20f, 200f, 40f)
        val page = page(
            0,
            run(0, "First line", bounds),
            run(0, "Second line"),
        )

        assertEquals("First line\nSecond line", page.text)
        assertTrue(page.hasText)
        assertEquals(1, page.runsWithBounds)
    }

    @Test
    fun `page without runs has no text`() {
        val page = page(0)

        assertFalse(page.hasText)
        assertEquals("", page.text)
        assertEquals(0, page.runsWithBounds)
    }

    @Test
    fun `page rejects a run mapped to another page`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfPageText(
                pageIndex = 1,
                size = PdfPageSize(595f, 842f),
                rotationDegrees = 0,
                runs = listOf(run(0, "Wrong page")),
            )
        }
    }

    @Test
    fun `page rejects an invalid rotation`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfPageText(
                pageIndex = 0,
                size = PdfPageSize(595f, 842f),
                rotationDegrees = 45,
                runs = emptyList(),
            )
        }
    }

    @Test
    fun `document counts pages and runs`() {
        val bounds = PdfRect(0f, 0f, 10f, 10f)
        val document = PdfTextDocument(
            pageCount = 3,
            pages = listOf(
                page(0, run(0, "Text", bounds)),
                page(1),
                page(2, run(2, "More")),
            ),
        )

        assertEquals(2, document.pagesWithText)
        assertEquals(1, document.pagesWithoutText)
        assertEquals(2, document.totalRuns)
        assertEquals(1, document.runsWithBounds)
        assertFalse(document.truncated)
    }

    @Test
    fun `untruncated document must contain every page`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextDocument(pageCount = 2, pages = listOf(page(0)), truncated = false)
        }
    }

    @Test
    fun `truncated document may contain a page subset`() {
        val document = PdfTextDocument(pageCount = 5, pages = listOf(page(0)), truncated = true)

        assertTrue(document.truncated)
        assertEquals(1, document.pages.size)
    }

    @Test
    fun `untruncated document rejects a truncated page`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextDocument(
                pageCount = 1,
                pages = listOf(
                    PdfPageText(
                        pageIndex = 0,
                        size = PdfPageSize(595f, 842f),
                        rotationDegrees = 0,
                        runs = listOf(run(0, "Capped line")),
                        truncated = true,
                    ),
                ),
            )
        }
    }

    @Test
    fun `document rejects duplicate page indices`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextDocument(
                pageCount = 2,
                pages = listOf(page(0), page(0)),
                truncated = true,
            )
        }
    }

    @Test
    fun `document rejects a page index outside the document`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextDocument(
                pageCount = 2,
                pages = listOf(page(2)),
                truncated = true,
            )
        }
    }

    @Test
    fun `document requires at least one page`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextDocument(pageCount = 0, pages = emptyList(), truncated = false)
        }
    }

    @Test
    fun `failure rejects oversized detail`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextExtractionResult.Failure(
                reason = PdfFailureReason.UNKNOWN,
                detail = "x".repeat(PdfTextExtractionResult.MAX_DETAIL_LENGTH + 1),
            )
        }
    }

    @Test
    fun `unsupported rejects a negative page count`() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfTextExtractionResult.Unsupported(
                reason = PdfUnsupportedReason.TEXT_API_UNAVAILABLE,
                pageCount = -1,
            )
        }
    }
}
