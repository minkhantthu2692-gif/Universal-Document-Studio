package com.universaldocumentstudio.app.data.extraction

import com.universaldocumentstudio.app.domain.docx.DocxFailureReason
import com.universaldocumentstudio.app.domain.docx.DocxImportEngine
import com.universaldocumentstudio.app.domain.docx.DocxImportOutcome
import com.universaldocumentstudio.app.domain.docx.DocxImportProgress
import com.universaldocumentstudio.app.domain.docx.DocxImportRequest
import com.universaldocumentstudio.app.domain.docx.DocxImportResult
import com.universaldocumentstudio.app.domain.docx.DocxImportStage
import com.universaldocumentstudio.app.domain.docx.DocxImportStats
import com.universaldocumentstudio.app.domain.docx.DocxUnsupportedFeature
import com.universaldocumentstudio.app.domain.docx.DocxUnsupportedReason
import com.universaldocumentstudio.app.domain.extraction.ExtractionConfiguration
import com.universaldocumentstudio.app.domain.extraction.ExtractionFailureReason
import com.universaldocumentstudio.app.domain.extraction.ExtractionOutcome
import com.universaldocumentstudio.app.domain.extraction.ExtractionResultStore
import com.universaldocumentstudio.app.domain.extraction.ExtractionStages
import com.universaldocumentstudio.app.domain.extraction.ExtractionStorageLayout
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.extraction.ExtractionUnsupportedReason
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.intake.SourceStore
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.DocumentIrTestFixtures
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.job.JobProgress
import com.universaldocumentstudio.app.domain.ocr.OcrConfidence
import com.universaldocumentstudio.app.domain.ocr.OcrEngineId
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import com.universaldocumentstudio.app.domain.ocr.OcrPreprocessingVariant
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrFailureReason
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrPage
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrRecognizer
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrRequest
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrResult
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrUnsupportedReason
import com.universaldocumentstudio.app.domain.pdf.PdfExtractionMethod
import com.universaldocumentstudio.app.domain.pdf.PdfFailureReason
import com.universaldocumentstudio.app.domain.pdf.PdfPageSize
import com.universaldocumentstudio.app.domain.pdf.PdfPageText
import com.universaldocumentstudio.app.domain.pdf.PdfSourceMapping
import com.universaldocumentstudio.app.domain.pdf.PdfTextDocument
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractionRequest
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractionResult
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractor
import com.universaldocumentstudio.app.domain.pdf.PdfTextRun
import com.universaldocumentstudio.app.domain.pdf.PdfUnsupportedReason
import com.universaldocumentstudio.app.domain.pptx.PptxFailureReason
import com.universaldocumentstudio.app.domain.pptx.PptxImportEngine
import com.universaldocumentstudio.app.domain.pptx.PptxImportOutcome
import com.universaldocumentstudio.app.domain.pptx.PptxImportProgress
import com.universaldocumentstudio.app.domain.pptx.PptxImportRequest
import com.universaldocumentstudio.app.domain.pptx.PptxImportResult
import com.universaldocumentstudio.app.domain.pptx.PptxImportStage
import com.universaldocumentstudio.app.domain.pptx.PptxImportStats
import com.universaldocumentstudio.app.domain.pptx.PptxUnsupportedFeature
import com.universaldocumentstudio.app.domain.pptx.PptxUnsupportedReason
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalDocumentExtractionPipelineTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val sourcesRoot: File get() = File(temporaryFolder.root, "sources")
    private val extractedRoot: File get() = File(temporaryFolder.root, "extracted")

    private val pdfSource by lazy { createSource("source-pdf", SourceFormat.PDF, "report.pdf", "pdfs/source-pdf.pdf") }
    private val docxSource by lazy { createSource("source-docx", SourceFormat.DOCX, "notes.docx", "docx/source-docx.docx") }
    private val pptxSource by lazy { createSource("source-pptx", SourceFormat.PPTX, "deck.pptx", "pptx/source-pptx.pptx") }
    private val imageSource by lazy { createSource("source-image", SourceFormat.PNG, "scan.png", "images/source-image.png") }
    private val textSource by lazy { createSource("source-text", SourceFormat.TEXT, "notes.txt", "texts/source-text.txt") }

    private fun createSource(
        id: String,
        format: SourceFormat,
        displayName: String,
        relativePath: String,
        content: String = "original-$id",
    ): SourceRegistration {
        val file = File(sourcesRoot, relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content)
        return SourceRegistration(
            id = id,
            displayName = displayName,
            mimeType = "application/octet-stream",
            format = format,
            sizeBytes = file.length(),
            sha256 = "0".repeat(64),
            importedAtEpochMillis = 10L,
            storageRelativePath = relativePath,
        )
    }

    private class FakeSources(private val values: List<SourceRegistration>) : SourceStore {
        override suspend fun list(): List<SourceRegistration> = values
        override suspend fun find(id: String): SourceRegistration? = values.firstOrNull { it.id == id }
        override suspend fun add(registration: SourceRegistration) = Unit
    }

    private fun pipeline(
        sources: List<SourceRegistration> = listOf(pdfSource, docxSource, pptxSource, imageSource, textSource),
        resultStore: ExtractionResultStore = LocalExtractionResultStore(extractedRoot, Dispatchers.Unconfined),
        pdf: suspend (PdfTextExtractionRequest) -> PdfTextExtractionResult = { error("PDF not expected") },
        docx: suspend (DocxImportRequest) -> DocxImportOutcome = { error("DOCX not expected") },
        pptx: suspend (PptxImportRequest) -> PptxImportOutcome = { error("PPTX not expected") },
        ocr: suspend (PrintedOcrRequest) -> PrintedOcrResult = { error("OCR not expected") },
        clock: () -> Long = { 1_000L },
        id: () -> String = { "doc-test" },
    ) = LocalDocumentExtractionPipeline(
        sourcesRoot = sourcesRoot,
        extractedRoot = extractedRoot,
        sourceStore = FakeSources(sources),
        resultStore = resultStore,
        pdfExtractor = object : PdfTextExtractor {
            override suspend fun extract(request: PdfTextExtractionRequest) = pdf(request)
        },
        docxEngine = object : DocxImportEngine {
            override suspend fun extract(request: DocxImportRequest) = docx(request)
        },
        pptxEngine = object : PptxImportEngine {
            override suspend fun extract(request: PptxImportRequest) = pptx(request)
        },
        ocrRecognizer = object : PrintedOcrRecognizer {
            override suspend fun recognize(request: PrintedOcrRequest) = ocr(request)
        },
        ioDispatcher = Dispatchers.Unconfined,
        clock = clock,
        documentIdGenerator = id,
    )

    private fun recordProgress(): Pair<MutableList<String>, suspend (JobProgress) -> Unit> {
        val stages = mutableListOf<String>()
        return stages to { progress -> progress.stage?.let(stages::add) }
    }

    @Test
    fun `unsupported format and unknown or unreadable sources return typed outcomes`() = runTest {
        val pipeline = pipeline(
            sources = listOf(
                textSource,
                pdfSource.copy(id = "missing-file", storageRelativePath = "pdfs/absent.pdf"),
                pdfSource.copy(id = "escape", storageRelativePath = "../outside.pdf"),
                pdfSource.copy(id = "blank-path", storageRelativePath = " "),
            ),
        )
        assertEquals(
            ExtractionOutcome.Unsupported(ExtractionUnsupportedReason.FORMAT_NOT_SUPPORTED),
            pipeline.extract(ExtractionConfiguration(textSource.id)),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.SOURCE_NOT_FOUND),
            pipeline.extract(ExtractionConfiguration("does-not-exist")),
        )
        listOf("missing-file", "escape", "blank-path").forEach { id ->
            assertEquals(
                ExtractionOutcome.Failure(ExtractionFailureReason.SOURCE_UNREADABLE),
                pipeline.extract(ExtractionConfiguration(id)),
            )
        }
        assertFalse(extractedRoot.exists())
    }

    @Test
    fun `PDF success normalizes text persists a validated result and leaves the source unchanged`() = runTest {
        val sourceFile = File(sourcesRoot, pdfSource.storageRelativePath)
        val originalBytes = sourceFile.readBytes()
        val (stages, progress) = recordProgress()
        var requestedFile: File? = null
        val pipeline = pipeline(
            pdf = { request ->
                requestedFile = request.sourceFile
                PdfTextExtractionResult.Success(
                    PdfTextDocument(
                        pageCount = 1,
                        pages = listOf(
                            PdfPageText(
                                pageIndex = 0,
                                size = PdfPageSize(595f, 842f),
                                rotationDegrees = 0,
                                runs = listOf(
                                    PdfTextRun(
                                        text = "Quarterly report",
                                        bounds = null,
                                        mapping = PdfSourceMapping(
                                            pageIndex = 0,
                                            pagePart = "page-1",
                                            method = PdfExtractionMethod.PLATFORM_TEXT_CONTENTS,
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
            },
        )

        val outcome = pipeline.extract(ExtractionConfiguration(pdfSource.id), progress)

        assertTrue(outcome is ExtractionOutcome.Success)
        val summary = (outcome as ExtractionOutcome.Success).summary
        assertEquals("doc-test", summary.documentId)
        assertEquals(pdfSource.id, summary.sourceId)
        assertEquals("report.pdf", summary.displayName)
        assertEquals("PDF", summary.sourceFormat)
        assertEquals(1, summary.pageCount)
        assertEquals(1, summary.elementCount)
        assertEquals(ExtractionMethod.NATIVE_TEXT.name, summary.extractionMethod)
        assertEquals(ExtractionStorageLayout.documentRelativePath("doc-test"), summary.outputRelativePath)
        assertEquals(0, summary.noticeCount)
        assertEquals(0, summary.unsupportedFeatureCount)
        assertEquals(1_000L, summary.completedAtEpochMillis)
        assertEquals(sourceFile.canonicalFile, requestedFile?.canonicalFile)
        assertEquals(
            listOf(
                ExtractionStages.VALIDATING_SOURCE,
                ExtractionStages.EXTRACTING,
                ExtractionStages.NORMALIZING,
                ExtractionStages.VALIDATING_OUTPUT,
                ExtractionStages.SAVING,
                ExtractionStages.COMPLETED,
            ),
            stages,
        )
        assertTrue(originalBytes.contentEquals(sourceFile.readBytes()))

        val savedJson = File(File(extractedRoot, "doc-test"), ExtractionStorageLayout.DOCUMENT_FILE).readText()
        val savedDocument = DocumentIrCodec.decode(savedJson)
        assertEquals("doc-test", savedDocument.documentId)
        assertEquals(1, savedDocument.pages.size)
        assertEquals(summary, LocalExtractionResultStore(extractedRoot, Dispatchers.Unconfined).latestForSource(pdfSource.id))
    }

    @Test
    fun `PDF failures and unsupported tiers map without leaking engine detail`() = runTest {
        suspend fun outcome(result: PdfTextExtractionResult): ExtractionOutcome =
            pipeline(pdf = { result }).extract(ExtractionConfiguration(pdfSource.id))

        assertEquals(
            ExtractionOutcome.Unsupported(ExtractionUnsupportedReason.PDF_TEXT_UNAVAILABLE),
            outcome(PdfTextExtractionResult.Unsupported(PdfUnsupportedReason.TEXT_API_UNAVAILABLE)),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.PASSWORD_REQUIRED),
            outcome(PdfTextExtractionResult.Failure(PdfFailureReason.PASSWORD_REQUIRED, "secret detail")),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.PASSWORD_REQUIRED),
            outcome(PdfTextExtractionResult.Failure(PdfFailureReason.PASSWORD_INVALID)),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE),
            outcome(PdfTextExtractionResult.Failure(PdfFailureReason.CORRUPT_OR_INVALID)),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.IO_ERROR),
            outcome(PdfTextExtractionResult.Failure(PdfFailureReason.IO_ERROR)),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.UNKNOWN),
            outcome(PdfTextExtractionResult.Failure(PdfFailureReason.UNKNOWN)),
        )
    }

    @Test
    fun `DOCX success records warnings unsupported features and preserved part directories`() = runTest {
        val sample = DocumentIrTestFixtures.sampleDocument()
        val expectedElements = sample.sections.sumOf { it.elements.size } + sample.pages.sumOf { it.elements.size }
        var request: DocxImportRequest? = null
        val (stages, progress) = recordProgress()
        val pipeline = pipeline(
            docx = { incoming ->
                request = incoming
                incoming.progressReporter.report(DocxImportProgress(DocxImportStage.VALIDATING))
                incoming.progressReporter.report(DocxImportProgress(DocxImportStage.EXTRACTING))
                incoming.progressReporter.report(DocxImportProgress(DocxImportStage.COMPLETED))
                DocxImportOutcome.Success(
                    DocxImportResult(
                        document = sample,
                        parts = emptyList(),
                        unsupportedFeatures = listOf(DocxUnsupportedFeature("chart", "Unsupported chart")),
                        warnings = listOf("warning-one", "warning-two"),
                        stats = DocxImportStats(1, 0, 1, 0, 0, 5, 1L),
                    ),
                )
            },
        )

        val outcome = pipeline.extract(ExtractionConfiguration(docxSource.id), progress)

        val summary = (outcome as ExtractionOutcome.Success).summary
        assertEquals(ExtractionMethod.NATIVE_STRUCTURE.name, summary.extractionMethod)
        assertEquals(sample.pages.size, summary.pageCount)
        assertEquals(expectedElements, summary.elementCount)
        assertEquals(2, summary.noticeCount)
        assertEquals(1, summary.unsupportedFeatureCount)
        assertEquals("DOCX", summary.sourceFormat)
        assertEquals(
            listOf(
                ExtractionStages.VALIDATING_SOURCE,
                ExtractionStages.VALIDATING_SOURCE,
                ExtractionStages.EXTRACTING,
                ExtractionStages.VALIDATING_OUTPUT,
                ExtractionStages.SAVING,
                ExtractionStages.COMPLETED,
            ),
            stages,
        )
        val resultDirectory = File(extractedRoot, "doc-test")
        assertEquals(File(resultDirectory, ExtractionStorageLayout.PRESERVED_PARTS_DIR), request?.preserveUnknownPartsTo)
        assertEquals(File(resultDirectory, ExtractionStorageLayout.EMBEDDED_ASSETS_DIR), request?.embeddedAssetsTo)
        assertTrue(request?.preserveUnknownPartsTo?.isDirectory == true)
        assertTrue(request?.embeddedAssetsTo?.isDirectory == true)
        assertEquals(File(sourcesRoot, docxSource.storageRelativePath).canonicalFile, request?.sourceFile?.canonicalFile)
    }

    @Test
    fun `DOCX unsupported and failed outcomes map to typed failures and remove result files`() = runTest {
        suspend fun outcome(result: DocxImportOutcome): ExtractionOutcome =
            pipeline(docx = { result }).extract(ExtractionConfiguration(docxSource.id))

        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE),
            outcome(DocxImportOutcome.Unsupported(DocxUnsupportedReason.NOT_A_DOCX_PACKAGE)),
        )
        assertFalse(File(extractedRoot, "doc-test").exists())
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.SOURCE_TOO_LARGE),
            outcome(DocxImportOutcome.Failure(DocxFailureReason.SOURCE_TOO_LARGE, "detail")),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE),
            outcome(DocxImportOutcome.Failure(DocxFailureReason.UNSAFE_PACKAGE)),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.IO_ERROR),
            outcome(DocxImportOutcome.Failure(DocxFailureReason.IO_ERROR)),
        )
        assertFalse(File(extractedRoot, "doc-test").exists())
    }

    @Test
    fun `PPTX success and unsupported package are mapped like DOCX`() = runTest {
        val sample = DocumentIrTestFixtures.sampleDocument()
        var request: PptxImportRequest? = null
        val successPipeline = pipeline(
            pptx = { incoming ->
                request = incoming
                incoming.progressReporter.report(PptxImportProgress(PptxImportStage.VALIDATING))
                incoming.progressReporter.report(PptxImportProgress(PptxImportStage.EXTRACTING))
                PptxImportOutcome.Success(
                    PptxImportResult(
                        document = sample,
                        parts = emptyList(),
                        unsupportedFeatures = listOf(PptxUnsupportedFeature("animation", "Unsupported animation")),
                        warnings = listOf("warning"),
                        stats = PptxImportStats(1, 0, 1, 0, 0, 0, 5, 1L),
                    ),
                )
            },
        )
        val success = successPipeline.extract(ExtractionConfiguration(pptxSource.id))
        val summary = (success as ExtractionOutcome.Success).summary
        assertEquals(ExtractionMethod.NATIVE_STRUCTURE.name, summary.extractionMethod)
        assertEquals(1, summary.noticeCount)
        assertEquals(1, summary.unsupportedFeatureCount)
        assertEquals(File(extractedRoot, "doc-test/preserved-parts"), request?.preserveUnknownPartsTo)

        val unsupported = pipeline(
            pptx = { PptxImportOutcome.Unsupported(PptxUnsupportedReason.NOT_A_PPTX_PACKAGE) },
            id = { "doc-unsupported" },
        ).extract(ExtractionConfiguration(pptxSource.id))
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE),
            unsupported,
        )
        val failed = pipeline(
            pptx = { PptxImportOutcome.Failure(PptxFailureReason.MALFORMED_PACKAGE) },
            id = { "doc-failed" },
        ).extract(ExtractionConfiguration(pptxSource.id))
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE),
            failed,
        )
        assertFalse(File(extractedRoot, "doc-unsupported").exists())
        assertFalse(File(extractedRoot, "doc-failed").exists())
    }

    @Test
    fun `OCR requires a primary pack and never calls the recognizer without one`() = runTest {
        var called = false
        val outcome = pipeline(
            ocr = {
                called = true
                error("recognizer must not be called")
            },
        ).extract(ExtractionConfiguration(imageSource.id))

        assertEquals(
            ExtractionOutcome.Unsupported(ExtractionUnsupportedReason.OCR_PACK_REQUIRED),
            outcome,
        )
        assertFalse(called)
        assertFalse(extractedRoot.exists())
    }

    @Test
    fun `OCR success normalizes recognized text and records the primary and companion packs`() = runTest {
        var request: PrintedOcrRequest? = null
        val (stages, progress) = recordProgress()
        val pipeline = pipeline(
            ocr = { incoming ->
                request = incoming
                PrintedOcrResult.Success(
                    PrintedOcrPage(
                        rawText = "Hello world",
                        normalizedText = "Hello world",
                        words = emptyList(),
                        blocks = emptyList(),
                        meanConfidence = OcrConfidence.Unknown,
                        engine = OcrEngineId("tesseract"),
                        engineVersion = "5.3.0",
                        packId = OcrPackId("tesseract-mya"),
                        packVersionCode = 1L,
                        packVersionLabel = "mya-1",
                        preprocessing = OcrPreprocessingVariant.NONE,
                        imageWidthPx = 100,
                        imageHeightPx = 200,
                    ),
                )
            },
        )

        val outcome = pipeline.extract(
            ExtractionConfiguration(
                sourceId = imageSource.id,
                primaryOcrPackId = "tesseract-mya",
                companionOcrPackIds = listOf("tesseract-eng"),
            ),
            progress,
        )

        val summary = (outcome as ExtractionOutcome.Success).summary
        assertEquals("PNG", summary.sourceFormat)
        assertEquals(ExtractionMethod.OCR.name, summary.extractionMethod)
        assertEquals(1, summary.pageCount)
        assertEquals(OcrPackId("tesseract-mya"), request?.packId)
        assertEquals(listOf(OcrPackId("tesseract-eng")), request?.companionPackIds)
        assertEquals(File(sourcesRoot, imageSource.storageRelativePath).canonicalFile, request?.imageFile?.canonicalFile)
        assertEquals(
            listOf(
                ExtractionStages.VALIDATING_SOURCE,
                ExtractionStages.EXTRACTING,
                ExtractionStages.NORMALIZING,
                ExtractionStages.VALIDATING_OUTPUT,
                ExtractionStages.SAVING,
                ExtractionStages.COMPLETED,
            ),
            stages,
        )
    }

    @Test
    fun `OCR typed outcomes map to unsupported reasons and failures`() = runTest {
        suspend fun outcome(result: PrintedOcrResult): ExtractionOutcome =
            pipeline(ocr = { result }).extract(
                ExtractionConfiguration(imageSource.id, primaryOcrPackId = "tesseract-mya"),
            )

        assertEquals(
            ExtractionOutcome.Unsupported(ExtractionUnsupportedReason.OCR_PACK_NOT_INSTALLED),
            outcome(PrintedOcrResult.PackNotInstalled(OcrPackId("tesseract-mya"))),
        )
        assertEquals(
            ExtractionOutcome.Unsupported(ExtractionUnsupportedReason.OCR_PACK_CORRUPTED),
            outcome(PrintedOcrResult.PackCorrupted(OcrPackId("tesseract-mya"), "bad checksum")),
        )
        assertEquals(
            ExtractionOutcome.Unsupported(ExtractionUnsupportedReason.OCR_ENGINE_UNAVAILABLE),
            outcome(PrintedOcrResult.Unsupported(PrintedOcrUnsupportedReason.ENGINE_UNAVAILABLE)),
        )
        assertEquals(
            ExtractionOutcome.Unsupported(ExtractionUnsupportedReason.OCR_LANGUAGE_NOT_SUPPORTED),
            outcome(PrintedOcrResult.Unsupported(PrintedOcrUnsupportedReason.LANGUAGE_NOT_SUPPORTED)),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.OUTPUT_TOO_LARGE),
            outcome(PrintedOcrResult.Failure(PrintedOcrFailureReason.OUTPUT_TOO_LARGE)),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.SOURCE_TOO_LARGE),
            outcome(PrintedOcrResult.Failure(PrintedOcrFailureReason.IMAGE_TOO_LARGE)),
        )
        assertEquals(
            ExtractionOutcome.Unsupported(ExtractionUnsupportedReason.OCR_PACK_CORRUPTED),
            outcome(PrintedOcrResult.Failure(PrintedOcrFailureReason.PACK_PAYLOAD_INVALID)),
        )
        assertEquals(
            ExtractionOutcome.Unsupported(ExtractionUnsupportedReason.OCR_ENGINE_UNAVAILABLE),
            outcome(PrintedOcrResult.Failure(PrintedOcrFailureReason.ENGINE_INIT_FAILED)),
        )
        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.UNKNOWN),
            outcome(PrintedOcrResult.Failure(PrintedOcrFailureReason.UNKNOWN)),
        )
    }

    @Test
    fun `unexpected exceptions return UNKNOWN and cleanup result directories`() = runTest {
        val outcome = pipeline(
            docx = { request ->
                File(request.preserveUnknownPartsTo, "partial.bin").writeText("partial")
                throw IllegalStateException("engine detail that must not escape")
            },
        ).extract(ExtractionConfiguration(docxSource.id))

        assertEquals(
            ExtractionOutcome.Failure(ExtractionFailureReason.UNKNOWN),
            outcome,
        )
        assertFalse(File(extractedRoot, "doc-test").exists())
    }

    @Test
    fun `cancellation during extraction propagates and removes partial result files`() = runTest {
        val pipeline = pipeline(
            pptx = { request ->
                File(request.embeddedAssetsTo, "partial.bin").writeText("partial")
                throw CancellationException("cancelled")
            },
        )
        try {
            pipeline.extract(ExtractionConfiguration(pptxSource.id))
            fail("Expected cancellation to propagate")
        } catch (_: CancellationException) {
            // Expected: pipeline must not swallow cancellation.
        }
        assertFalse(File(extractedRoot, "doc-test").exists())
    }

    @Test
    fun `existing result directory is treated as IO failure without overwriting it`() = runTest {
        val existing = File(extractedRoot, "doc-test").apply { mkdirs() }
        File(existing, "keep.txt").writeText("keep")
        var called = false
        val outcome = pipeline(pdf = { called = true; error("unused") })
            .extract(ExtractionConfiguration(pdfSource.id))

        assertEquals(ExtractionOutcome.Failure(ExtractionFailureReason.IO_ERROR), outcome)
        assertFalse(called)
        assertEquals("keep", File(existing, "keep.txt").readText())
    }

    @Test
    fun `invalid generated document id is rejected before any work`() = runTest {
        var called = false
        val outcome = pipeline(
            pdf = { called = true; error("unused") },
            id = { "../escape" },
        ).extract(ExtractionConfiguration(pdfSource.id))

        assertEquals(ExtractionOutcome.Failure(ExtractionFailureReason.IO_ERROR), outcome)
        assertFalse(called)
        assertFalse(File(temporaryFolder.root, "escape").exists())
    }

    @Test
    fun `save failures map to IO error and cleanup newly created result directories`() = runTest {
        val failingStore = object : ExtractionResultStore {
            override suspend fun save(summary: ExtractionSummary, documentIrJson: String): ExtractionSummary {
                throw IOException("disk full")
            }

            override suspend fun latestForSource(sourceId: String): ExtractionSummary? = null
        }
        val pipeline = pipeline(
            resultStore = failingStore,
            docx = { request ->
                File(request.preserveUnknownPartsTo, "partial.bin").writeText("partial")
                DocxImportOutcome.Success(
                    DocxImportResult(
                        document = DocumentIrTestFixtures.sampleDocument(),
                        parts = emptyList(),
                        unsupportedFeatures = emptyList(),
                        warnings = emptyList(),
                        stats = DocxImportStats(0, 0, 0, 0, 0, 0, 0L),
                    ),
                )
            },
        )
        val outcome = pipeline.extract(ExtractionConfiguration(docxSource.id))

        assertEquals(ExtractionOutcome.Failure(ExtractionFailureReason.IO_ERROR), outcome)
        assertFalse(File(extractedRoot, "doc-test").exists())
    }
}
