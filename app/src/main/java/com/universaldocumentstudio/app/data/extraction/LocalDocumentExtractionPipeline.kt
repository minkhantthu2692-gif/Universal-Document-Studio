package com.universaldocumentstudio.app.data.extraction

import com.universaldocumentstudio.app.domain.docx.DocxFailureReason
import com.universaldocumentstudio.app.domain.docx.DocxImportEngine
import com.universaldocumentstudio.app.domain.docx.DocxImportOutcome
import com.universaldocumentstudio.app.domain.docx.DocxImportProgressReporter
import com.universaldocumentstudio.app.domain.docx.DocxImportRequest
import com.universaldocumentstudio.app.domain.docx.DocxImportStage
import com.universaldocumentstudio.app.domain.docx.DocxUnsupportedReason
import com.universaldocumentstudio.app.domain.extraction.DocumentExtractionPipeline
import com.universaldocumentstudio.app.domain.extraction.ExtractionCapabilities
import com.universaldocumentstudio.app.domain.extraction.ExtractionCapability
import com.universaldocumentstudio.app.domain.extraction.ExtractionConfiguration
import com.universaldocumentstudio.app.domain.extraction.ExtractionDocumentIds
import com.universaldocumentstudio.app.domain.extraction.ExtractionFailureReason
import com.universaldocumentstudio.app.domain.extraction.ExtractionOutcome
import com.universaldocumentstudio.app.domain.extraction.ExtractionResultStore
import com.universaldocumentstudio.app.domain.extraction.ExtractionStages
import com.universaldocumentstudio.app.domain.extraction.ExtractionStorageLayout
import com.universaldocumentstudio.app.domain.extraction.ExtractionStoreException
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.extraction.ExtractionUnsupportedReason
import com.universaldocumentstudio.app.domain.extraction.extractionCapabilitiesFor
import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.intake.SourceStore
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.job.JobProgress
import com.universaldocumentstudio.app.domain.normalize.DocumentIdentity
import com.universaldocumentstudio.app.domain.normalize.NormalizationOutcome
import com.universaldocumentstudio.app.domain.normalize.PdfTextNormalizer
import com.universaldocumentstudio.app.domain.normalize.PrintedOcrNormalizer
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrFailureReason
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrRecognizer
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrRequest
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrResult
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrUnsupportedReason
import com.universaldocumentstudio.app.domain.pdf.PdfFailureReason
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractionRequest
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractionResult
import com.universaldocumentstudio.app.domain.pdf.PdfTextExtractor
import com.universaldocumentstudio.app.domain.pdf.PdfUnsupportedReason
import com.universaldocumentstudio.app.domain.pptx.PptxFailureReason
import com.universaldocumentstudio.app.domain.pptx.PptxImportEngine
import com.universaldocumentstudio.app.domain.pptx.PptxImportOutcome
import com.universaldocumentstudio.app.domain.pptx.PptxImportProgressReporter
import com.universaldocumentstudio.app.domain.pptx.PptxImportRequest
import com.universaldocumentstudio.app.domain.pptx.PptxImportStage
import com.universaldocumentstudio.app.domain.pptx.PptxUnsupportedReason
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Local extraction pipeline for the formats the app can process natively today.
 *
 * PDF uses platform text extraction plus normalization; DOCX/PPTX use the native package engines;
 * PNG/JPEG/WEBP images use printed OCR with installed language packs. Unsupported formats and
 * unavailable capabilities produce typed unsupported outcomes instead of empty documents.
 *
 * The original source file is only read. Derived results and preserved package parts live under the
 * app-private extraction directory and are removed when a run fails or is cancelled. Unexpected
 * exceptions never leak engine detail or document content; cancellation propagates.
 */
class LocalDocumentExtractionPipeline(
    private val sourcesRoot: File,
    private val extractedRoot: File,
    private val sourceStore: SourceStore,
    private val resultStore: ExtractionResultStore,
    private val pdfExtractor: PdfTextExtractor,
    private val docxEngine: DocxImportEngine,
    private val pptxEngine: PptxImportEngine,
    private val ocrRecognizer: PrintedOcrRecognizer,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val documentIdGenerator: () -> String = ExtractionDocumentIds::newId,
) : DocumentExtractionPipeline {

    override suspend fun extract(
        configuration: ExtractionConfiguration,
        onProgress: suspend (JobProgress) -> Unit,
    ): ExtractionOutcome = withContext(ioDispatcher) {
        val source = sourceStore.find(configuration.sourceId)
            ?: return@withContext ExtractionOutcome.Failure(ExtractionFailureReason.SOURCE_NOT_FOUND)
        val sourceFile = resolveSourceFile(source)
            ?: return@withContext ExtractionOutcome.Failure(ExtractionFailureReason.SOURCE_UNREADABLE)
        val capabilities = extractionCapabilitiesFor(source.format)
        if (!capabilities.isSupported) {
            return@withContext ExtractionOutcome.Unsupported(
                ExtractionUnsupportedReason.FORMAT_NOT_SUPPORTED,
            )
        }
        val documentId = documentIdGenerator()
        if (!ExtractionDocumentIds.isValid(documentId)) {
            return@withContext ExtractionOutcome.Failure(ExtractionFailureReason.IO_ERROR)
        }
        val resultDirectory = File(extractedRoot, documentId)
        if (resultDirectory.exists()) {
            return@withContext ExtractionOutcome.Failure(ExtractionFailureReason.IO_ERROR)
        }
        onProgress(JobProgress(stage = ExtractionStages.VALIDATING_SOURCE))
        val outcome = try {
            runExtraction(
                source = source,
                sourceFile = sourceFile,
                capabilities = capabilities,
                configuration = configuration,
                documentId = documentId,
                resultDirectory = resultDirectory,
                onProgress = onProgress,
            )
        } catch (cancellation: CancellationException) {
            withContext(NonCancellable) { deleteResultDirectory(resultDirectory) }
            throw cancellation
        } catch (_: Exception) {
            ExtractionOutcome.Failure(ExtractionFailureReason.UNKNOWN)
        }
        if (outcome !is ExtractionOutcome.Success) {
            withContext(NonCancellable) { deleteResultDirectory(resultDirectory) }
        }
        outcome
    }

    private suspend fun runExtraction(
        source: SourceRegistration,
        sourceFile: File,
        capabilities: ExtractionCapabilities,
        configuration: ExtractionConfiguration,
        documentId: String,
        resultDirectory: File,
        onProgress: suspend (JobProgress) -> Unit,
    ): ExtractionOutcome {
        val attempt = when (capabilities.capability) {
            ExtractionCapability.NATIVE_TEXT -> when (source.format) {
                SourceFormat.PDF -> extractPdf(
                    source = source,
                    sourceFile = sourceFile,
                    documentId = documentId,
                    onProgress = onProgress,
                )

                SourceFormat.DOCX -> extractDocx(
                    sourceFile = sourceFile,
                    resultDirectory = resultDirectory,
                    onProgress = onProgress,
                )

                SourceFormat.PPTX -> extractPptx(
                    sourceFile = sourceFile,
                    resultDirectory = resultDirectory,
                    onProgress = onProgress,
                )

                else -> Attempt.Unsupported(ExtractionUnsupportedReason.FORMAT_NOT_SUPPORTED)
            }

            ExtractionCapability.OCR -> extractOcr(
                source = source,
                sourceFile = sourceFile,
                configuration = configuration,
                documentId = documentId,
                onProgress = onProgress,
            )

            ExtractionCapability.UNSUPPORTED ->
                Attempt.Unsupported(ExtractionUnsupportedReason.FORMAT_NOT_SUPPORTED)
        }
        return when (attempt) {
            is Attempt.Extracted -> finalizeResult(
                source = source,
                documentId = documentId,
                extracted = attempt.value,
                onProgress = onProgress,
            )

            is Attempt.Unsupported -> ExtractionOutcome.Unsupported(attempt.reason)
            is Attempt.Failed -> ExtractionOutcome.Failure(attempt.reason)
        }
    }

    private suspend fun extractPdf(
        source: SourceRegistration,
        sourceFile: File,
        documentId: String,
        onProgress: suspend (JobProgress) -> Unit,
    ): Attempt {
        onProgress(JobProgress(stage = ExtractionStages.EXTRACTING))
        val result = pdfExtractor.extract(PdfTextExtractionRequest(sourceFile = sourceFile))
        return when (result) {
            is PdfTextExtractionResult.Success -> {
                onProgress(JobProgress(stage = ExtractionStages.NORMALIZING))
                val identity = identityFor(
                    documentId = documentId,
                    source = source,
                    sourceType = SourceType.PDF,
                    pageCount = result.document.pageCount,
                )
                when (val normalized = PdfTextNormalizer.normalize(result.document, identity)) {
                    is NormalizationOutcome.Success -> Attempt.Extracted(
                        ExtractedDocument(
                            document = normalized.document,
                            extractionMethod = ExtractionMethod.NATIVE_TEXT,
                            noticeCount = normalized.report.diagnostics.size,
                            unsupportedFeatureCount = 0,
                        ),
                    )

                    is NormalizationOutcome.Failure ->
                        Attempt.Failed(ExtractionFailureReason.INVALID_OUTPUT)
                }
            }

            is PdfTextExtractionResult.Unsupported -> when (result.reason) {
                PdfUnsupportedReason.TEXT_API_UNAVAILABLE ->
                    Attempt.Unsupported(ExtractionUnsupportedReason.PDF_TEXT_UNAVAILABLE)
            }

            is PdfTextExtractionResult.Failure ->
                Attempt.Failed(mapPdfFailure(result.reason))
        }
    }

    private suspend fun extractDocx(
        sourceFile: File,
        resultDirectory: File,
        onProgress: suspend (JobProgress) -> Unit,
    ): Attempt {
        val workDirectories = preparePackageDirectories(resultDirectory)
            ?: return Attempt.Failed(ExtractionFailureReason.IO_ERROR)
        val outcome = docxEngine.extract(
            DocxImportRequest(
                sourceFile = sourceFile,
                preserveUnknownPartsTo = workDirectories.first,
                embeddedAssetsTo = workDirectories.second,
                progressReporter = DocxImportProgressReporter { progress ->
                    val stage = when (progress.stage) {
                        DocxImportStage.VALIDATING -> ExtractionStages.VALIDATING_SOURCE
                        DocxImportStage.EXTRACTING -> ExtractionStages.EXTRACTING
                        DocxImportStage.COMPLETED -> null
                    }
                    if (stage != null) onProgress(JobProgress(stage = stage))
                },
            ),
        )
        return when (outcome) {
            is DocxImportOutcome.Success -> Attempt.Extracted(
                ExtractedDocument(
                    document = outcome.extraction.document,
                    extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                    noticeCount = outcome.extraction.warnings.size,
                    unsupportedFeatureCount = outcome.extraction.unsupportedFeatures.size,
                ),
            )

            is DocxImportOutcome.Unsupported -> when (outcome.reason) {
                DocxUnsupportedReason.NOT_A_DOCX_PACKAGE ->
                    Attempt.Failed(ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE)
            }

            is DocxImportOutcome.Failure -> Attempt.Failed(mapDocxFailure(outcome.reason))
        }
    }

    private suspend fun extractPptx(
        sourceFile: File,
        resultDirectory: File,
        onProgress: suspend (JobProgress) -> Unit,
    ): Attempt {
        val workDirectories = preparePackageDirectories(resultDirectory)
            ?: return Attempt.Failed(ExtractionFailureReason.IO_ERROR)
        val outcome = pptxEngine.extract(
            PptxImportRequest(
                sourceFile = sourceFile,
                preserveUnknownPartsTo = workDirectories.first,
                embeddedAssetsTo = workDirectories.second,
                progressReporter = PptxImportProgressReporter { progress ->
                    val stage = when (progress.stage) {
                        PptxImportStage.VALIDATING -> ExtractionStages.VALIDATING_SOURCE
                        PptxImportStage.EXTRACTING -> ExtractionStages.EXTRACTING
                        PptxImportStage.COMPLETED -> null
                    }
                    if (stage != null) onProgress(JobProgress(stage = stage))
                },
            ),
        )
        return when (outcome) {
            is PptxImportOutcome.Success -> Attempt.Extracted(
                ExtractedDocument(
                    document = outcome.extraction.document,
                    extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                    noticeCount = outcome.extraction.warnings.size,
                    unsupportedFeatureCount = outcome.extraction.unsupportedFeatures.size,
                ),
            )

            is PptxImportOutcome.Unsupported -> when (outcome.reason) {
                PptxUnsupportedReason.NOT_A_PPTX_PACKAGE ->
                    Attempt.Failed(ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE)
            }

            is PptxImportOutcome.Failure -> Attempt.Failed(mapPptxFailure(outcome.reason))
        }
    }

    private suspend fun extractOcr(
        source: SourceRegistration,
        sourceFile: File,
        configuration: ExtractionConfiguration,
        documentId: String,
        onProgress: suspend (JobProgress) -> Unit,
    ): Attempt {
        val primaryId = configuration.primaryOcrPackId
            ?: return Attempt.Unsupported(ExtractionUnsupportedReason.OCR_PACK_REQUIRED)
        val primary = runCatching { OcrPackId(primaryId) }.getOrNull()
            ?: return Attempt.Failed(ExtractionFailureReason.UNKNOWN)
        val companions = configuration.companionOcrPackIds.map { raw ->
            runCatching { OcrPackId(raw) }.getOrNull()
                ?: return Attempt.Failed(ExtractionFailureReason.UNKNOWN)
        }
        onProgress(JobProgress(stage = ExtractionStages.EXTRACTING))
        val result = ocrRecognizer.recognize(
            PrintedOcrRequest(
                imageFile = sourceFile,
                packId = primary,
                companionPackIds = companions,
            ),
        )
        return when (result) {
            is PrintedOcrResult.Success -> {
                onProgress(JobProgress(stage = ExtractionStages.NORMALIZING))
                val identity = identityFor(
                    documentId = documentId,
                    source = source,
                    sourceType = SourceType.IMAGE,
                    pageCount = 1,
                )
                when (val normalized = PrintedOcrNormalizer.normalize(result.page, identity)) {
                    is NormalizationOutcome.Success -> Attempt.Extracted(
                        ExtractedDocument(
                            document = normalized.document,
                            extractionMethod = ExtractionMethod.OCR,
                            noticeCount = normalized.report.diagnostics.size,
                            unsupportedFeatureCount = 0,
                        ),
                    )

                    is NormalizationOutcome.Failure ->
                        Attempt.Failed(ExtractionFailureReason.INVALID_OUTPUT)
                }
            }

            is PrintedOcrResult.Unsupported -> when (result.reason) {
                PrintedOcrUnsupportedReason.ENGINE_UNAVAILABLE ->
                    Attempt.Unsupported(ExtractionUnsupportedReason.OCR_ENGINE_UNAVAILABLE)

                PrintedOcrUnsupportedReason.LANGUAGE_NOT_SUPPORTED ->
                    Attempt.Unsupported(ExtractionUnsupportedReason.OCR_LANGUAGE_NOT_SUPPORTED)
            }

            is PrintedOcrResult.PackNotInstalled ->
                Attempt.Unsupported(ExtractionUnsupportedReason.OCR_PACK_NOT_INSTALLED)

            is PrintedOcrResult.PackCorrupted ->
                Attempt.Unsupported(ExtractionUnsupportedReason.OCR_PACK_CORRUPTED)

            is PrintedOcrResult.Failure -> mapOcrFailure(result.reason)
        }
    }

    private suspend fun finalizeResult(
        source: SourceRegistration,
        documentId: String,
        extracted: ExtractedDocument,
        onProgress: suspend (JobProgress) -> Unit,
    ): ExtractionOutcome {
        onProgress(JobProgress(stage = ExtractionStages.VALIDATING_OUTPUT))
        if (DocumentIrValidator.validate(extracted.document).isNotEmpty()) {
            return ExtractionOutcome.Failure(ExtractionFailureReason.INVALID_OUTPUT)
        }
        val documentJson = try {
            DocumentIrCodec.encode(extracted.document)
        } catch (_: Exception) {
            return ExtractionOutcome.Failure(ExtractionFailureReason.INVALID_OUTPUT)
        }
        val summary = ExtractionSummary(
            documentId = documentId,
            sourceId = source.id,
            displayName = source.displayName,
            sourceFormat = source.format.name,
            pageCount = extracted.document.pages.size,
            elementCount = countElements(extracted.document),
            extractionMethod = extracted.extractionMethod.name,
            outputRelativePath = ExtractionStorageLayout.documentRelativePath(documentId),
            noticeCount = extracted.noticeCount,
            unsupportedFeatureCount = extracted.unsupportedFeatureCount,
            completedAtEpochMillis = clock(),
        )
        onProgress(JobProgress(stage = ExtractionStages.SAVING))
        val saved = try {
            resultStore.save(summary, documentJson)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: ExtractionStoreException) {
            return ExtractionOutcome.Failure(ExtractionFailureReason.IO_ERROR)
        } catch (_: Exception) {
            return ExtractionOutcome.Failure(ExtractionFailureReason.IO_ERROR)
        }
        onProgress(JobProgress(stage = ExtractionStages.COMPLETED))
        return ExtractionOutcome.Success(saved)
    }

    private fun identityFor(
        documentId: String,
        source: SourceRegistration,
        sourceType: SourceType,
        pageCount: Int,
    ): DocumentIdentity = DocumentIdentity(
        documentId = documentId,
        title = titleFor(source),
        sourceInfo = SourceInfo(
            sourceType = sourceType,
            displayName = source.displayName,
            mimeType = source.mimeType,
            sizeBytes = source.sizeBytes,
            contentHash = source.sha256,
            importedAtEpochMillis = source.importedAtEpochMillis,
            pageCount = pageCount,
        ),
        revisionInfo = RevisionInfo(
            revisionId = "rev-1",
            createdAtEpochMillis = clock(),
            createdBy = "document-extraction",
            note = "Document extraction result",
        ),
    )

    private fun titleFor(source: SourceRegistration): String =
        source.displayName.substringBeforeLast('.').ifBlank { source.displayName }

    private fun resolveSourceFile(source: SourceRegistration): File? {
        val relative = source.storageRelativePath
        if (relative.isBlank()) return null
        return try {
            val rootPath = sourcesRoot.canonicalFile.toPath()
            val canonical = File(sourcesRoot, relative).canonicalFile
            if (!canonical.toPath().startsWith(rootPath)) return null
            if (!canonical.isFile) return null
            canonical
        } catch (_: IOException) {
            null
        }
    }

    private fun preparePackageDirectories(resultDirectory: File): Pair<File, File>? {
        if (!ensureDirectory(resultDirectory)) return null
        val preserved = File(resultDirectory, ExtractionStorageLayout.PRESERVED_PARTS_DIR)
        val assets = File(resultDirectory, ExtractionStorageLayout.EMBEDDED_ASSETS_DIR)
        if (!ensureDirectory(preserved) || !ensureDirectory(assets)) return null
        return preserved to assets
    }

    private fun ensureDirectory(directory: File): Boolean =
        directory.isDirectory || directory.mkdirs() || directory.isDirectory

    private fun deleteResultDirectory(resultDirectory: File) {
        runCatching { if (resultDirectory.exists()) resultDirectory.deleteRecursively() }
    }

    private fun countElements(document: DocumentIr): Int =
        document.sections.sumOf { it.elements.size } + document.pages.sumOf { it.elements.size }

    private fun mapPdfFailure(reason: PdfFailureReason): ExtractionFailureReason = when (reason) {
        PdfFailureReason.PASSWORD_REQUIRED,
        PdfFailureReason.PASSWORD_INVALID,
        -> ExtractionFailureReason.PASSWORD_REQUIRED

        PdfFailureReason.CORRUPT_OR_INVALID,
        PdfFailureReason.EMPTY_DOCUMENT,
        -> ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE

        PdfFailureReason.IO_ERROR -> ExtractionFailureReason.IO_ERROR
        PdfFailureReason.UNKNOWN -> ExtractionFailureReason.UNKNOWN
    }

    private fun mapDocxFailure(reason: DocxFailureReason): ExtractionFailureReason = when (reason) {
        DocxFailureReason.SOURCE_NOT_FOUND -> ExtractionFailureReason.SOURCE_NOT_FOUND
        DocxFailureReason.SOURCE_TOO_LARGE -> ExtractionFailureReason.SOURCE_TOO_LARGE
        DocxFailureReason.NOT_A_READABLE_PACKAGE,
        DocxFailureReason.MALFORMED_PACKAGE,
        DocxFailureReason.UNSAFE_PACKAGE,
        -> ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE

        DocxFailureReason.IO_ERROR -> ExtractionFailureReason.IO_ERROR
        DocxFailureReason.UNKNOWN -> ExtractionFailureReason.UNKNOWN
    }

    private fun mapPptxFailure(reason: PptxFailureReason): ExtractionFailureReason = when (reason) {
        PptxFailureReason.SOURCE_NOT_FOUND -> ExtractionFailureReason.SOURCE_NOT_FOUND
        PptxFailureReason.SOURCE_TOO_LARGE -> ExtractionFailureReason.SOURCE_TOO_LARGE
        PptxFailureReason.NOT_A_READABLE_PACKAGE,
        PptxFailureReason.MALFORMED_PACKAGE,
        PptxFailureReason.UNSAFE_PACKAGE,
        -> ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE

        PptxFailureReason.IO_ERROR -> ExtractionFailureReason.IO_ERROR
        PptxFailureReason.UNKNOWN -> ExtractionFailureReason.UNKNOWN
    }

    private fun mapOcrFailure(reason: PrintedOcrFailureReason): Attempt = when (reason) {
        PrintedOcrFailureReason.IMAGE_MISSING -> Attempt.Failed(ExtractionFailureReason.SOURCE_NOT_FOUND)
        PrintedOcrFailureReason.IMAGE_NOT_A_FILE -> Attempt.Failed(ExtractionFailureReason.SOURCE_UNREADABLE)
        PrintedOcrFailureReason.IMAGE_EMPTY -> Attempt.Failed(ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE)
        PrintedOcrFailureReason.IMAGE_TOO_LARGE -> Attempt.Failed(ExtractionFailureReason.SOURCE_TOO_LARGE)
        PrintedOcrFailureReason.IMAGE_DECODE_FAILED -> Attempt.Failed(ExtractionFailureReason.CORRUPT_OR_UNSAFE_SOURCE)
        PrintedOcrFailureReason.INVALID_REGION -> Attempt.Failed(ExtractionFailureReason.INVALID_OUTPUT)
        PrintedOcrFailureReason.PACK_PAYLOAD_MISSING,
        PrintedOcrFailureReason.PACK_PAYLOAD_INVALID,
        -> Attempt.Unsupported(ExtractionUnsupportedReason.OCR_PACK_CORRUPTED)

        PrintedOcrFailureReason.ENGINE_INIT_FAILED ->
            Attempt.Unsupported(ExtractionUnsupportedReason.OCR_ENGINE_UNAVAILABLE)

        PrintedOcrFailureReason.OUTPUT_TOO_LARGE -> Attempt.Failed(ExtractionFailureReason.OUTPUT_TOO_LARGE)
        PrintedOcrFailureReason.IO_ERROR -> Attempt.Failed(ExtractionFailureReason.IO_ERROR)
        PrintedOcrFailureReason.UNKNOWN -> Attempt.Failed(ExtractionFailureReason.UNKNOWN)
    }

    private data class ExtractedDocument(
        val document: DocumentIr,
        val extractionMethod: ExtractionMethod,
        val noticeCount: Int,
        val unsupportedFeatureCount: Int,
    )

    private sealed interface Attempt {
        data class Extracted(val value: ExtractedDocument) : Attempt

        data class Unsupported(val reason: ExtractionUnsupportedReason) : Attempt

        data class Failed(val reason: ExtractionFailureReason) : Attempt
    }
}
