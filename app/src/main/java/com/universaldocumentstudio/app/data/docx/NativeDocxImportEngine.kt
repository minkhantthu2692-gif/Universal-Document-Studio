package com.universaldocumentstudio.app.data.docx

import com.universaldocumentstudio.app.data.image.NativeEmbeddedImageExtractor
import com.universaldocumentstudio.app.domain.docx.DocxFailureReason
import com.universaldocumentstudio.app.domain.docx.DocxImportEngine
import com.universaldocumentstudio.app.domain.docx.DocxImportOutcome
import com.universaldocumentstudio.app.domain.docx.DocxImportProgress
import com.universaldocumentstudio.app.domain.docx.DocxImportRequest
import com.universaldocumentstudio.app.domain.docx.DocxImportResult
import com.universaldocumentstudio.app.domain.docx.DocxImportStage
import com.universaldocumentstudio.app.domain.docx.DocxImportStats
import com.universaldocumentstudio.app.domain.docx.DocxReadLimits
import com.universaldocumentstudio.app.domain.docx.DocxUnsupportedReason
import com.universaldocumentstudio.app.domain.docx.MalformedDocxPackageException
import com.universaldocumentstudio.app.domain.docx.NotADocxPackageException
import com.universaldocumentstudio.app.domain.docx.UnsafeDocxPackageException
import com.universaldocumentstudio.app.domain.image.EmbeddedImageExtractor
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.DocumentMetadata
import com.universaldocumentstudio.app.domain.ir.DocumentSettings
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.Section
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import com.universaldocumentstudio.app.domain.ir.ExtractionMethod
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xml.sax.SAXException

/**
 * Production DOCX text, style and table importer backed by platform ZIP and SAX APIs.
 */
class NativeDocxImportEngine(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val imageExtractor: EmbeddedImageExtractor = NativeEmbeddedImageExtractor(),
) : DocxImportEngine {

    override suspend fun extract(request: DocxImportRequest): DocxImportOutcome =
        withContext(ioDispatcher) {
            val context = currentCoroutineContext()
            val checkCancellation = { context.ensureActive() }
            val file = request.sourceFile
            if (!file.isFile) {
                return@withContext DocxImportOutcome.Failure(DocxFailureReason.SOURCE_NOT_FOUND)
            }
            if (file.length() > request.limits.maxSourceBytes) {
                return@withContext DocxImportOutcome.Failure(DocxFailureReason.SOURCE_TOO_LARGE)
            }
            try {
                request.progressReporter.report(DocxImportProgress(DocxImportStage.VALIDATING))
                if (!DocxPackage.containsDocxMainPart(file)) {
                    return@withContext DocxImportOutcome.Unsupported(
                        DocxUnsupportedReason.NOT_A_DOCX_PACKAGE,
                    )
                }
                request.progressReporter.report(DocxImportProgress(DocxImportStage.EXTRACTING))
                val extraction = importDocument(
                    file,
                    request.limits,
                    request.preserveUnknownPartsTo,
                    request.embeddedAssetsTo,
                    checkCancellation,
                )
                request.progressReporter.report(DocxImportProgress(DocxImportStage.COMPLETED))
                DocxImportOutcome.Success(extraction)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: UnsafeDocxPackageException) {
                DocxImportOutcome.Failure(
                    DocxFailureReason.UNSAFE_PACKAGE,
                    failure.javaClass.simpleName,
                )
            } catch (failure: MalformedDocxPackageException) {
                DocxImportOutcome.Failure(
                    DocxFailureReason.MALFORMED_PACKAGE,
                    failure.javaClass.simpleName,
                )
            } catch (failure: NotADocxPackageException) {
                DocxImportOutcome.Failure(
                    DocxFailureReason.NOT_A_READABLE_PACKAGE,
                    failure.javaClass.simpleName,
                )
            } catch (failure: java.io.IOException) {
                DocxImportOutcome.Failure(
                    DocxFailureReason.IO_ERROR,
                    failure.javaClass.simpleName,
                )
            } catch (failure: SAXException) {
                DocxImportOutcome.Failure(
                    DocxFailureReason.MALFORMED_PACKAGE,
                    failure.javaClass.simpleName,
                )
            } catch (failure: Exception) {
                DocxImportOutcome.Failure(
                    DocxFailureReason.UNKNOWN,
                    failure.javaClass.simpleName,
                )
            }
        }

    private fun importDocument(
        file: File,
        limits: DocxReadLimits,
        preserveUnknownPartsTo: File,
        embeddedAssetsTo: File,
        checkCancellation: () -> Unit,
    ): DocxImportResult {
        val startedAt = System.nanoTime()
        val sourceHash = sha256OfFile(file, checkCancellation)
        DocxPackage.open(file, limits, checkCancellation).use { packageRef ->
            checkCancellation()
            val relationships = readDocumentRelationships(packageRef, checkCancellation)
            val parser = DocxDocumentParser(
                packageRef,
                relationships,
                limits,
                embeddedAssetsTo,
                imageExtractor,
                checkCancellation,
            )
            val body = parser.parse()
            val core = readCoreProperties(packageRef, checkCancellation)
            val firstHeading = body.elements
                .firstOrNull { it.type == com.universaldocumentstudio.app.domain.ir.ElementType.HEADING }
                ?.text
                ?.plainText
                ?.takeIf { it.isNotBlank() }
            val title = core.title
                ?: firstHeading
                ?: file.nameWithoutExtension

            val document = DocumentIr(
                documentId = "docx-${sourceHash.take(16)}",
                title = title,
                sourceInfo = SourceInfo(
                    sourceType = SourceType.DOCX,
                    displayName = file.name,
                    mimeType = DOCX_MIME_TYPE,
                    sizeBytes = file.length(),
                    contentHash = sourceHash,
                    pageCount = null,
                    originalUnits = "twip",
                ),
                documentSettings = DocumentSettings(
                    defaultLayoutMode = LayoutMode.FLOW,
                    pageSize = body.pageSize,
                ),
                sections = listOf(
                    Section(
                        id = "section-1",
                        title = title,
                        order = 0,
                        layoutMode = LayoutMode.FLOW,
                        elements = body.elements,
                        sourceMapping = com.universaldocumentstudio.app.domain.ir.SourceMapping(
                            sourceKind = SourceKind.DOCX,
                            packagePart = "word/document.xml",
                            elementRef = "w:body",
                            extractionMethod = ExtractionMethod.NATIVE_STRUCTURE,
                        ),
                    ),
                ),
                assets = body.assets,
                metadata = DocumentMetadata(
                    author = core.author,
                    subject = core.subject,
                    keywords = core.keywords,
                    createdAtEpochMillis = core.createdEpochMillis,
                    modifiedAtEpochMillis = core.modifiedEpochMillis,
                ),
                revisionInfo = RevisionInfo(
                    revisionId = "rev-1",
                    createdAtEpochMillis = System.currentTimeMillis(),
                    createdBy = "docx-native",
                    note = "Native DOCX text/style/table extraction",
                ),
            )

            val validationIssues = DocumentIrValidator.validate(document)
            val warnings = body.warnings.toMutableList()
            if (validationIssues.isNotEmpty()) {
                warnings += "Document IR validation reported ${validationIssues.size} issue(s): " +
                    validationIssues.joinToString("; ") { "${it.path}: ${it.message}" }
            }

            val preserved = packageRef.preserveParts(
                targetDirectory = preserveUnknownPartsTo,
                skippedParts = setOf("[Content_Types].xml", "_rels/.rels"),
                checkCancellation = checkCancellation,
            )

            return DocxImportResult(
                document = document,
                parts = packageRef.parts,
                unsupportedFeatures = body.unsupported,
                warnings = warnings,
                stats = DocxImportStats(
                    partCount = packageRef.parts.size,
                    unknownPartCount = packageRef.parts.count { !it.isKnown },
                    paragraphCount = body.paragraphCount,
                    tableCount = body.tableCount,
                    imageCount = body.imageCount,
                    characterCount = body.characterCount,
                    elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L,
                ),
                preservedUnknownParts = preserved,
            )
        }
    }

    private fun sha256OfFile(file: File, checkCancellation: () -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                checkCancellation()
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private companion object {
        const val DOCX_MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    }
}
