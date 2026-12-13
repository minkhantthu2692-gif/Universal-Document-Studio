package com.universaldocumentstudio.app.domain.intake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceValidatorTest {
    private val validator = SourceValidator()

    @Test
    fun `pdf is accepted from its signature`() {
        val result = accepted(
            validator.validate("report.pdf", "application/pdf", 100, PDF),
        )

        assertEquals(SourceFormat.PDF, result.format)
        assertEquals("application/pdf", result.mimeType)
        assertTrue(result.declaredMimeMatched)
    }

    @Test
    fun `strong signature wins over a mismatched declaration`() {
        val result = accepted(
            validator.validate("report.pdf", "image/jpeg", 100, PNG),
        )

        assertEquals(SourceFormat.PNG, result.format)
        assertFalse(result.declaredMimeMatched)
    }

    @Test
    fun `docx is resolved from the declared mime type`() {
        val result = accepted(
            validator.validate("document.bin", DOCX_MIME, 100, ZIP),
        )

        assertEquals(SourceFormat.DOCX, result.format)
    }

    @Test
    fun `pptx is resolved from the extension`() {
        val result = accepted(
            validator.validate("slides.pptx", null, 100, ZIP),
        )

        assertEquals(SourceFormat.PPTX, result.format)
    }

    @Test
    fun `generic zip is rejected as ambiguous`() {
        val result = validator.validate("archive.zip", "application/zip", 100, ZIP)

        assertEquals(IntakeRejection.UNSUPPORTED_FORMAT, rejection(result))
    }

    @Test
    fun `zip declared as pdf is a signature mismatch`() {
        val result = validator.validate("fake.pdf", "application/pdf", 100, ZIP)

        assertEquals(IntakeRejection.SIGNATURE_MISMATCH, rejection(result))
    }

    @Test
    fun `plain text is accepted`() {
        val result = accepted(
            validator.validate("notes.txt", null, 10, "hello".toByteArray()),
        )

        assertEquals(SourceFormat.TEXT, result.format)
    }

    @Test
    fun `binary content with a text name is rejected`() {
        val result = validator.validate(
            "notes.txt",
            "text/plain",
            10,
            byteArrayOf(0x00, 0x01, 0x02),
        )

        assertEquals(IntakeRejection.UNSUPPORTED_FORMAT, rejection(result))
    }

    @Test
    fun `empty header is rejected`() {
        val result = validator.validate("empty.txt", "text/plain", null, ByteArray(0))

        assertEquals(IntakeRejection.EMPTY_FILE, rejection(result))
    }

    @Test
    fun `declared size above the policy limit is rejected`() {
        val strict = SourceValidator(IntakePolicy(maxBytes = 10))
        val result = strict.validate("report.pdf", "application/pdf", 11, PDF)

        assertEquals(IntakeRejection.TOO_LARGE, rejection(result))
    }

    @Test
    fun `blank name is rejected`() {
        val result = validator.validate("   ", "application/pdf", 10, PDF)

        assertEquals(IntakeRejection.INVALID_NAME, rejection(result))
    }

    @Test
    fun `disallowed format is rejected`() {
        val textOnly = SourceValidator(
            IntakePolicy(allowedFormats = setOf(SourceFormat.TEXT)),
        )
        val result = textOnly.validate("report.pdf", "application/pdf", 10, PDF)

        assertEquals(IntakeRejection.UNSUPPORTED_FORMAT, rejection(result))
    }

    private fun accepted(validation: IntakeValidation): IntakeValidation.Accepted =
        validation as IntakeValidation.Accepted

    private fun rejection(validation: IntakeValidation): IntakeRejection =
        (validation as IntakeValidation.Rejected).reason

    private companion object {
        const val DOCX_MIME =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        val PDF = "%PDF-1.7\n".toByteArray()
        val ZIP = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    }
}
