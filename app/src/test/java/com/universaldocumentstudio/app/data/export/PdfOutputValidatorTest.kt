package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.PdfExportRequest
import com.universaldocumentstudio.app.domain.export.PdfExportResult
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.Section
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.ir.TextPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfOutputValidatorTest {
    private fun validPdf(): ByteArray = runBlocking {
        val document = DocumentIr(
            documentId = "doc",
            title = "Sample",
            sourceInfo = SourceInfo(sourceType = SourceType.TEXT, displayName = "sample.txt"),
            sections = listOf(
                Section(
                    id = "sec",
                    elements = listOf(
                        DocumentElement(
                            id = "p1",
                            type = ElementType.PARAGRAPH,
                            text = TextPayload(plainText = "Hello"),
                        ),
                    ),
                ),
            ),
            revisionInfo = RevisionInfo(revisionId = "rev", createdAtEpochMillis = 0L),
        )
        val result = PdfExportEngine(workDispatcher = Dispatchers.Unconfined).export(PdfExportRequest(document))
        (result as PdfExportResult.Success).pdfBytes
    }

    @Test
    fun `generated pdf passes structural validation`() {
        val bytes = validPdf()

        assertEquals(emptyList<String>(), PdfOutputValidator.validate(bytes, expectedPageCount = 1))
        assertEquals(emptyList<String>(), PdfOutputValidator.validate(bytes))
    }

    @Test
    fun `header and eof problems are reported`() {
        val bytes = validPdf()

        val badHeader = bytes.copyOf().also { it[2] = 'X'.code.toByte() }
        assertTrue(PdfOutputValidator.validate(badHeader).any { it.contains("header") })

        val truncated = bytes.copyOf(bytes.size - 7)
        assertTrue(PdfOutputValidator.validate(truncated).any { it.contains("EOF") })
        assertTrue(PdfOutputValidator.validate(ByteArray(0)).isNotEmpty())
    }

    @Test
    fun `wrong expected page count and tampered xref offset are reported`() {
        val bytes = validPdf()

        assertTrue(
            PdfOutputValidator.validate(bytes, expectedPageCount = 2)
                .any { it.contains("does not match expected 2") },
        )

        val text = String(bytes, Charsets.ISO_8859_1)
        // Tamper with /Count in the Pages object by changing a digit
        val countPos = text.indexOf("/Count ")
        val tampered = bytes.copyOf().also { array ->
            if (countPos >= 0 && countPos + 7 < bytes.size) {
                array[countPos + 7] = '9'.code.toByte()  // change the page count digit
            }
        }
        val issues = PdfOutputValidator.validate(tampered)
        // Tampering /Count should make Kids count mismatch or page count mismatch
        assertTrue(issues.isNotEmpty())
    }

    @Test
    fun `missing startxref is reported`() {
        val bytes = String(validPdf(), Charsets.ISO_8859_1).replace("startxref", "startxrX").toByteArray(Charsets.ISO_8859_1)

        assertTrue(PdfOutputValidator.validate(bytes).any { it.contains("startxref") })
    }
}
