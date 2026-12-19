package com.universaldocumentstudio.app.domain.extraction

import com.universaldocumentstudio.app.domain.intake.SourceFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractionModelsTest {

    private val validConfiguration = ExtractionConfiguration(
        sourceId = "source-1",
        primaryOcrPackId = "tesseract-mya",
        companionOcrPackIds = listOf("tesseract-eng"),
    )

    @Test
    fun `maps every intake format to an explicit capability`() {
        assertEquals(ExtractionCapability.NATIVE_TEXT, extractionCapabilitiesFor(SourceFormat.PDF).capability)
        assertEquals(ExtractionCapability.NATIVE_TEXT, extractionCapabilitiesFor(SourceFormat.DOCX).capability)
        assertEquals(ExtractionCapability.NATIVE_TEXT, extractionCapabilitiesFor(SourceFormat.PPTX).capability)
        assertEquals(ExtractionCapability.OCR, extractionCapabilitiesFor(SourceFormat.PNG).capability)
        assertEquals(ExtractionCapability.OCR, extractionCapabilitiesFor(SourceFormat.JPEG).capability)
        assertEquals(ExtractionCapability.OCR, extractionCapabilitiesFor(SourceFormat.WEBP).capability)
        assertEquals(ExtractionCapability.UNSUPPORTED, extractionCapabilitiesFor(SourceFormat.TIFF).capability)
        assertEquals(ExtractionCapability.UNSUPPORTED, extractionCapabilitiesFor(SourceFormat.TEXT).capability)
        assertEquals(ExtractionCapability.UNSUPPORTED, extractionCapabilitiesFor(SourceFormat.UNKNOWN).capability)
        assertTrue(extractionCapabilitiesFor(SourceFormat.PDF).isSupported)
        assertFalse(extractionCapabilitiesFor(SourceFormat.PDF).requiresOcrPack)
        assertTrue(extractionCapabilitiesFor(SourceFormat.PNG).requiresOcrPack)
        assertFalse(extractionCapabilitiesFor(SourceFormat.TEXT).isSupported)
    }

    @Test
    fun `configuration rejects invalid bounds and OCR pack combinations`() {
        assertThrows(IllegalArgumentException::class.java) { validConfiguration.copy(sourceId = " ") }
        assertThrows(IllegalArgumentException::class.java) {
            validConfiguration.copy(sourceId = "s".repeat(ExtractionConfiguration.MAX_SOURCE_ID_LENGTH + 1))
        }
        assertThrows(IllegalArgumentException::class.java) { validConfiguration.copy(primaryOcrPackId = " ") }
        assertThrows(IllegalArgumentException::class.java) {
            validConfiguration.copy(primaryOcrPackId = "tesseract-mya", companionOcrPackIds = listOf("tesseract-mya"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            validConfiguration.copy(companionOcrPackIds = listOf("tesseract-eng", "tesseract-eng"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            validConfiguration.copy(
                companionOcrPackIds = listOf("tesseract-eng", "tesseract-jpn", "tesseract-fra", "tesseract-deu"),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            validConfiguration.copy(primaryOcrPackId = "tesseract-mya ")
        }
        val max = validConfiguration.copy(
            sourceId = "s".repeat(ExtractionConfiguration.MAX_SOURCE_ID_LENGTH),
            companionOcrPackIds = listOf("a", "b", "c"),
        )
        assertEquals(3, max.companionOcrPackIds.size)
    }

    @Test
    fun `job input codec roundtrips native and OCR configurations`() {
        val native = ExtractionConfiguration(sourceId = "source-pdf")
        val encodedNative = ExtractionJobInputCodec.encode(native)
        assertEquals(mapOf("sourceId" to "source-pdf"), encodedNative)
        assertEquals(native, ExtractionJobInputCodec.decode(encodedNative))

        val encodedOcr = ExtractionJobInputCodec.encode(validConfiguration)
        assertEquals(
            mapOf(
                "sourceId" to "source-1",
                "primaryOcrPackId" to "tesseract-mya",
                "companionOcrPackIds" to "tesseract-eng",
            ),
            encodedOcr,
        )
        assertEquals(validConfiguration, ExtractionJobInputCodec.decode(encodedOcr))

        val many = validConfiguration.copy(companionOcrPackIds = listOf("pack-a", "pack-b", "pack-c"))
        assertEquals(many, ExtractionJobInputCodec.decode(ExtractionJobInputCodec.encode(many)))
    }

    @Test
    fun `job input codec rejects malformed input without guessing`() {
        assertNull(ExtractionJobInputCodec.decode(emptyMap()))
        assertNull(ExtractionJobInputCodec.decode(mapOf("sourceId" to " ")))
        assertNull(ExtractionJobInputCodec.decode(mapOf("sourceId" to "s", "unknown" to "x")))
        assertNull(ExtractionJobInputCodec.decode(mapOf("sourceId" to "s", "companionOcrPackIds" to "")))
        assertNull(ExtractionJobInputCodec.decode(mapOf("sourceId" to "s", "companionOcrPackIds" to "a,a")))
        assertNull(
            ExtractionJobInputCodec.decode(
                mapOf("sourceId" to "s", "primaryOcrPackId" to "a", "companionOcrPackIds" to "a"),
            ),
        )
        assertNull(ExtractionJobInputCodec.decode(mapOf("sourceId" to "s".repeat(5000))))
    }

    @Test
    fun `job messages stay machine readable and never parse arbitrary text`() {
        ExtractionFailureReason.entries.forEach { reason ->
            val message = ExtractionJobMessages.failure(reason)
            assertTrue(message.startsWith(ExtractionJobMessages.PREFIX))
            assertEquals(reason, extractionFailureReasonFromMessage(message))
            assertNull(extractionUnsupportedReasonFromMessage(message))
        }
        ExtractionUnsupportedReason.entries.forEach { reason ->
            val message = ExtractionJobMessages.unsupported(reason)
            assertEquals(reason, extractionUnsupportedReasonFromMessage(message))
            assertNull(extractionFailureReasonFromMessage(message))
        }
        assertNull(extractionFailureReasonFromMessage(null))
        assertNull(extractionFailureReasonFromMessage("secret document text"))
        assertNull(extractionFailureReasonFromMessage("extraction:NOT_A_REASON"))
        assertNull(extractionFailureReasonFromMessage(ExtractionJobMessages.INVALID_INPUT))
        assertEquals(ExtractionJobMessages.INVALID_INPUT, "extraction:" + "INVALID_INPUT")
    }

    @Test
    fun `summary requires a consistent storage layout and non negative counts`() {
        val summary = summary()
        assertEquals("doc-1/document.ir.json", summary.outputRelativePath)
        assertEquals("doc-1/document.ir.json", ExtractionStorageLayout.documentRelativePath("doc-1"))
        assertEquals("doc-1/summary.json", ExtractionStorageLayout.summaryRelativePath("doc-1"))
        assertThrows(IllegalArgumentException::class.java) { summary.copy(outputRelativePath = "other/document.ir.json") }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(documentId = "../escape") }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(documentId = "") }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(sourceId = " ") }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(displayName = " ") }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(pageCount = -1) }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(elementCount = -1) }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(noticeCount = -1) }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(unsupportedFeatureCount = -1) }
        assertThrows(IllegalArgumentException::class.java) { summary.copy(completedAtEpochMillis = -1) }
    }

    @Test
    fun `document identifiers reject traversal and accept generated ids`() {
        assertTrue(ExtractionDocumentIds.isValid("doc-1"))
        assertTrue(ExtractionDocumentIds.isValid(ExtractionDocumentIds.newId()))
        assertFalse(ExtractionDocumentIds.isValid(""))
        assertFalse(ExtractionDocumentIds.isValid("../doc"))
        assertFalse(ExtractionDocumentIds.isValid("nested/doc"))
        assertFalse(ExtractionDocumentIds.isValid("doc 1"))
        assertFalse(ExtractionDocumentIds.isValid("d".repeat(129)))
    }

    @Test
    fun `summary JSON ignores unknown fields and requires known ones`() {
        val json = ExtractionSummaryJson.encodeToString(ExtractionSummary.serializer(), summary())
        val decoded = ExtractionSummaryJson.decodeFromString(ExtractionSummary.serializer(), json)
        assertEquals(summary(), decoded)
        val withUnknown = json.dropLast(1) + ""","futureField":"value"}"""
        assertEquals(summary(), ExtractionSummaryJson.decodeFromString(ExtractionSummary.serializer(), withUnknown))
        assertNotNull(json)
    }

    private fun summary() = ExtractionSummary(
        documentId = "doc-1",
        sourceId = "source-1",
        displayName = "report.pdf",
        sourceFormat = "PDF",
        pageCount = 2,
        elementCount = 3,
        extractionMethod = "NATIVE_TEXT",
        outputRelativePath = ExtractionStorageLayout.documentRelativePath("doc-1"),
        noticeCount = 1,
        unsupportedFeatureCount = 0,
        completedAtEpochMillis = 1_000L,
    )
}
