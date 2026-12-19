package com.universaldocumentstudio.app.data.review

import com.universaldocumentstudio.app.domain.extraction.ExtractionDocumentIds
import com.universaldocumentstudio.app.domain.extraction.ExtractionStorageLayout
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummaryJson
import com.universaldocumentstudio.app.domain.intake.SourceStore
import com.universaldocumentstudio.app.domain.ir.DocumentIrCodec
import com.universaldocumentstudio.app.domain.review.DocumentIrReviewer
import com.universaldocumentstudio.app.domain.review.ReviewPersistenceException
import com.universaldocumentstudio.app.domain.review.ReviewPersistenceReason
import com.universaldocumentstudio.app.domain.review.ReviewSessionSeed
import com.universaldocumentstudio.app.domain.review.ReviewSessionSource
import com.universaldocumentstudio.app.domain.review.ReviewSourcePreview
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Builds a review seed from one stored extraction result.
 *
 * The original intake file is resolved read-only for the P3.2 viewer; the stored Document IR is
 * decoded and mapped with [DocumentIrReviewer.createSession]. The source and result are never
 * modified. Missing results return null, while unreadable/corrupt stored results raise
 * [ReviewPersistenceException] so the UI can report a load failure.
 */
class ExtractionReviewSessionSource(
    private val extractedRoot: File,
    private val sourcesRoot: File,
    private val sourceStore: SourceStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ReviewSessionSource {

    override suspend fun loadSeed(sessionId: String): ReviewSessionSeed? = withContext(ioDispatcher) {
        if (!ExtractionDocumentIds.isValid(sessionId)) return@withContext null
        val resultDirectory = File(extractedRoot, sessionId)
        val documentFile = File(resultDirectory, ExtractionStorageLayout.DOCUMENT_FILE)
        if (!documentFile.isFile) return@withContext null
        if (documentFile.length() > MAX_DOCUMENT_BYTES) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.TOO_LARGE,
                "Stored extraction result exceeds the review size limit",
            )
        }
        val document = try {
            DocumentIrCodec.decode(documentFile.readText(Charsets.UTF_8))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.CORRUPT,
                "Stored extraction result could not be decoded",
                error,
            )
        }
        val sourceId = readSummarySourceId(resultDirectory)
        val sourceFile = sourceId?.let { id ->
            val registration = try {
                sourceStore.find(id)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            registration?.let { resolveSourceFile(it.storageRelativePath) }
        }
        val session = try {
            DocumentIrReviewer.createSession(
                document = document,
                timestampEpochMillis = clock(),
                sessionId = sessionId,
            )
        } catch (error: IllegalArgumentException) {
            throw ReviewPersistenceException(
                ReviewPersistenceReason.CORRUPT,
                "Stored extraction result cannot be reviewed",
                error,
            )
        }
        ReviewSessionSeed(
            session = session,
            sourcePreview = ReviewSourcePreview(
                sourceFile = sourceFile,
                sourceType = document.sourceInfo.sourceType,
                pageSizes = document.pages.map { it.size },
                processedVariantAvailable = false,
            ),
        )
    }

    private fun readSummarySourceId(resultDirectory: File): String? {
        val summaryFile = File(resultDirectory, ExtractionStorageLayout.SUMMARY_FILE)
        if (!summaryFile.isFile || summaryFile.length() > MAX_SUMMARY_BYTES) return null
        return try {
            ExtractionSummaryJson.decodeFromString(
                ExtractionSummary.serializer(),
                summaryFile.readText(Charsets.UTF_8),
            ).sourceId
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveSourceFile(relativePath: String): File? {
        if (relativePath.isBlank()) return null
        return try {
            val rootPath = sourcesRoot.canonicalFile.toPath()
            val canonical = File(sourcesRoot, relativePath).canonicalFile
            if (!canonical.toPath().startsWith(rootPath)) return null
            if (!canonical.isFile) return null
            canonical
        } catch (_: IOException) {
            null
        }
    }

    private companion object {
        const val MAX_DOCUMENT_BYTES: Long = 32L * 1024L * 1024L
        const val MAX_SUMMARY_BYTES: Long = 64L * 1024L
    }
}
