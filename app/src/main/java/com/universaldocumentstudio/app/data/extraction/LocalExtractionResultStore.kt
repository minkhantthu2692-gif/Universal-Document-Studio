package com.universaldocumentstudio.app.data.extraction

import com.universaldocumentstudio.app.domain.extraction.ExtractionDocumentIds
import com.universaldocumentstudio.app.domain.extraction.ExtractionResultStore
import com.universaldocumentstudio.app.domain.extraction.ExtractionStorageLayout
import com.universaldocumentstudio.app.domain.extraction.ExtractionStoreException
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummaryJson
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * App-private storage for extraction results.
 *
 * Each result lives in its own `extracted/<documentId>/` directory containing the validated
 * Document IR JSON and `summary.json`. Both files are written to temporary siblings and moved into
 * place so a partially written result is never discoverable through [latestForSource]. Corrupt or
 * incomplete result directories are skipped instead of failing the whole lookup.
 */
class LocalExtractionResultStore(
    private val extractedRoot: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val json: Json = ExtractionSummaryJson,
) : ExtractionResultStore {

    override suspend fun save(
        summary: ExtractionSummary,
        documentIrJson: String,
    ): ExtractionSummary = withContext(ioDispatcher) {
        if (summary.outputRelativePath !=
            ExtractionStorageLayout.documentRelativePath(summary.documentId)
        ) {
            throw ExtractionStoreException("Summary output path does not match its document id")
        }
        val resultDirectory = File(extractedRoot, summary.documentId)
        val existedBefore = resultDirectory.exists()
        if (!existedBefore && !resultDirectory.mkdirs() && !resultDirectory.isDirectory) {
            throw ExtractionStoreException("Cannot create extraction result directory")
        }
        val documentTarget = File(resultDirectory, ExtractionStorageLayout.DOCUMENT_FILE)
        val summaryTarget = File(resultDirectory, ExtractionStorageLayout.SUMMARY_FILE)
        val documentTemp = File(resultDirectory, ExtractionStorageLayout.DOCUMENT_FILE + TEMP_SUFFIX)
        val summaryTemp = File(resultDirectory, ExtractionStorageLayout.SUMMARY_FILE + TEMP_SUFFIX)
        try {
            documentTemp.writeText(documentIrJson, Charsets.UTF_8)
            val summaryText = json.encodeToString(ExtractionSummary.serializer(), summary)
            summaryTemp.writeText(summaryText, Charsets.UTF_8)
            moveReplacing(documentTemp, documentTarget)
            moveReplacing(summaryTemp, summaryTarget)
        } catch (cancellation: CancellationException) {
            cleanupFailedSave(resultDirectory, existedBefore, documentTemp, summaryTemp)
            throw cancellation
        } catch (error: Exception) {
            cleanupFailedSave(resultDirectory, existedBefore, documentTemp, summaryTemp)
            throw ExtractionStoreException("Cannot save extraction result", error)
        }
        summary
    }

    override suspend fun latestForSource(sourceId: String): ExtractionSummary? =
        withContext(ioDispatcher) {
            if (sourceId.isBlank()) return@withContext null
            val directories = extractedRoot.listFiles() ?: return@withContext null
            var newest: ExtractionSummary? = null
            for (directory in directories) {
                if (!directory.isDirectory) continue
                if (!ExtractionDocumentIds.isValid(directory.name)) continue
                val summaryFile = File(directory, ExtractionStorageLayout.SUMMARY_FILE)
                if (!summaryFile.isFile) continue
                if (summaryFile.length() > MAX_SUMMARY_BYTES) continue
                val decoded = try {
                    json.decodeFromString(
                        ExtractionSummary.serializer(),
                        summaryFile.readText(Charsets.UTF_8),
                    )
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    continue
                }
                if (decoded.documentId != directory.name) continue
                if (decoded.outputRelativePath !=
                    ExtractionStorageLayout.documentRelativePath(decoded.documentId)
                ) {
                    continue
                }
                if (decoded.sourceId != sourceId) continue
                val documentFile = File(directory, ExtractionStorageLayout.DOCUMENT_FILE)
                if (!documentFile.isFile) continue
                val current = newest
                if (current == null ||
                    decoded.completedAtEpochMillis > current.completedAtEpochMillis ||
                    (decoded.completedAtEpochMillis == current.completedAtEpochMillis &&
                        decoded.documentId > current.documentId)
                ) {
                    newest = decoded
                }
            }
            newest
        }

    private fun cleanupFailedSave(
        resultDirectory: File,
        existedBefore: Boolean,
        vararg temporaryFiles: File,
    ) {
        temporaryFiles.forEach { temp -> runCatching { temp.delete() } }
        if (!existedBefore) {
            runCatching { resultDirectory.deleteRecursively() }
        }
    }

    private fun moveReplacing(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private companion object {
        const val TEMP_SUFFIX = ExtractionStorageLayout.TEMP_SUFFIX
        const val MAX_SUMMARY_BYTES: Long = 1024L * 1024L
    }
}
