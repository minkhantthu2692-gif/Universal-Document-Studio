package com.universaldocumentstudio.app.data.pptx

import com.universaldocumentstudio.app.data.image.NativeEmbeddedImageExtractor
import com.universaldocumentstudio.app.domain.image.EmbeddedImageExtractor
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.DocumentMetadata
import com.universaldocumentstudio.app.domain.ir.DocumentSettings
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.pptx.MalformedPptxPackageException
import com.universaldocumentstudio.app.domain.pptx.NotAPptxPackageException
import com.universaldocumentstudio.app.domain.pptx.PptxFailureReason
import com.universaldocumentstudio.app.domain.pptx.PptxImportEngine
import com.universaldocumentstudio.app.domain.pptx.PptxImportOutcome
import com.universaldocumentstudio.app.domain.pptx.PptxImportProgress
import com.universaldocumentstudio.app.domain.pptx.PptxImportRequest
import com.universaldocumentstudio.app.domain.pptx.PptxImportResult
import com.universaldocumentstudio.app.domain.pptx.PptxImportStage
import com.universaldocumentstudio.app.domain.pptx.PptxImportStats
import com.universaldocumentstudio.app.domain.pptx.PptxReadLimits
import com.universaldocumentstudio.app.domain.pptx.PptxUnsupportedReason
import com.universaldocumentstudio.app.domain.pptx.UnsafePptxPackageException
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
 * Production PPTX slide/text/basic-shape importer backed by platform ZIP and SAX APIs.
 *
 * No parsing, XML traversal or package work runs on the caller's thread. Unsupported structures are
 * reported rather than silently dropped, and every uninterpreted package part can be preserved.
 */
class NativePptxImportEngine(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val imageExtractor: EmbeddedImageExtractor = NativeEmbeddedImageExtractor(),
) : PptxImportEngine {

    override suspend fun extract(request: PptxImportRequest): PptxImportOutcome =
        withContext(ioDispatcher) {
            val context = currentCoroutineContext()
            val checkCancellation = { context.ensureActive() }
            val file = request.sourceFile
            if (!file.isFile) {
                return@withContext PptxImportOutcome.Failure(PptxFailureReason.SOURCE_NOT_FOUND)
            }
            if (file.length() > request.limits.maxSourceBytes) {
                return@withContext PptxImportOutcome.Failure(PptxFailureReason.SOURCE_TOO_LARGE)
            }
            try {
                request.progressReporter.report(PptxImportProgress(PptxImportStage.VALIDATING))
                if (!PptxPackage.containsPptxMainPart(file)) {
                    return@withContext PptxImportOutcome.Unsupported(
                        PptxUnsupportedReason.NOT_A_PPTX_PACKAGE,
                    )
                }
                request.progressReporter.report(PptxImportProgress(PptxImportStage.EXTRACTING))
                val extraction = importDocument(
                    file,
                    request.limits,
                    request.preserveUnknownPartsTo,
                    request.embeddedAssetsTo,
                    checkCancellation,
                )
                request.progressReporter.report(PptxImportProgress(PptxImportStage.COMPLETED))
                PptxImportOutcome.Success(extraction)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: UnsafePptxPackageException) {
                PptxImportOutcome.Failure(
                    PptxFailureReason.UNSAFE_PACKAGE,
                    failure.javaClass.simpleName,
                )
            } catch (failure: MalformedPptxPackageException) {
                PptxImportOutcome.Failure(
                    PptxFailureReason.MALFORMED_PACKAGE,
                    failure.javaClass.simpleName,
                )
            } catch (failure: NotAPptxPackageException) {
                PptxImportOutcome.Failure(
                    PptxFailureReason.NOT_A_READABLE_PACKAGE,
                    failure.javaClass.simpleName,
                )
            } catch (failure: java.io.IOException) {
                PptxImportOutcome.Failure(
                    PptxFailureReason.IO_ERROR,
                    failure.javaClass.simpleName,
                )
            } catch (failure: SAXException) {
                PptxImportOutcome.Failure(
                    PptxFailureReason.MALFORMED_PACKAGE,
                    failure.javaClass.simpleName,
                )
            } catch (failure: Exception) {
                PptxImportOutcome.Failure(
                    PptxFailureReason.UNKNOWN,
                    failure.javaClass.simpleName,
                )
            }
        }

    private fun importDocument(
        file: File,
        limits: PptxReadLimits,
        preserveUnknownPartsTo: File,
        embeddedAssetsTo: File,
        checkCancellation: () -> Unit,
    ): PptxImportResult {
        val startedAt = System.nanoTime()
        val sourceHash = sha256OfFile(file, checkCancellation)
        PptxPackage.open(file, limits, checkCancellation).use { packageRef ->
            checkCancellation()
            val parser = PptxDocumentParser(
                packageRef,
                limits,
                embeddedAssetsTo,
                imageExtractor,
                checkCancellation,
            )
            val parsed = parser.parse()
            val core = readPptxCoreProperties(packageRef, checkCancellation)
            val title = core.title
                ?: parsed.title
                ?: file.nameWithoutExtension

            val document = DocumentIr(
                documentId = "pptx-${sourceHash.take(16)}",
                title = title,
                sourceInfo = SourceInfo(
                    sourceType = SourceType.PPTX,
                    displayName = file.name,
                    mimeType = PPTX_MIME_TYPE,
                    sizeBytes = file.length(),
                    contentHash = sourceHash,
                    pageCount = parsed.slideCount,
                    originalUnits = "EMU",
                ),
                documentSettings = DocumentSettings(
                    defaultLayoutMode = LayoutMode.FIXED,
                    pageSize = parsed.slideSize,
                ),
                pages = parsed.pages,
                assets = parsed.assets,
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
                    createdBy = "pptx-native",
                    note = "Native PPTX slide/text/shape extraction",
                ),
            )

            val validationIssues = DocumentIrValidator.validate(document)
            val warnings = parsed.warnings.toMutableList()
            if (validationIssues.isNotEmpty()) {
                warnings += "Document IR validation reported ${validationIssues.size} issue(s): " +
                    validationIssues.joinToString("; ") { "${it.path}: ${it.message}" }
            }

            val preserved = packageRef.preserveParts(
                targetDirectory = preserveUnknownPartsTo,
                skippedParts = setOf("[Content_Types].xml", "_rels/.rels"),
            )

            return PptxImportResult(
                document = document,
                parts = packageRef.parts,
                unsupportedFeatures = parsed.unsupported,
                warnings = warnings,
                stats = PptxImportStats(
                    partCount = packageRef.parts.size,
                    unknownPartCount = packageRef.parts.count { !it.isKnown },
                    slideCount = parsed.slideCount,
                    shapeCount = parsed.shapeCount,
                    imageCount = parsed.imageCount,
                    textElementCount = parsed.textElementCount,
                    characterCount = parsed.characterCount,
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
        const val PPTX_MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    }
}
