package com.universaldocumentstudio.app.data.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.universaldocumentstudio.app.domain.storage.ExportDestinationFailureReason
import com.universaldocumentstudio.app.domain.storage.ExportDestinationRepository
import com.universaldocumentstudio.app.domain.storage.ExportDestinationResult
import com.universaldocumentstudio.app.domain.storage.ExportDestinationState
import com.universaldocumentstudio.app.domain.storage.ExportFileWriteFailureReason
import com.universaldocumentstudio.app.domain.storage.ExportFileWriteResult
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Storage Access Framework implementation of [ExportDestinationRepository].
 *
 * Folder access is requested only through the system tree picker and persisted with the read/write
 * grant the picker returns. The stored tree URI never leaves this layer; callers receive a display
 * name or a revoked-permission state.
 */
class AndroidExportDestinationRepository internal constructor(
    private val resolver: ContentResolver,
    private val store: ExportDestinationStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ExportDestinationRepository {

    override suspend fun current(): ExportDestinationState = withContext(ioDispatcher) {
        val stored = store.read() ?: return@withContext ExportDestinationState.NotSet
        val treeUri = stored.treeUri.toUri()
        if (hasPersistedAccess(treeUri)) {
            ExportDestinationState.Available(stored.folderName)
        } else {
            ExportDestinationState.PermissionRevoked(stored.folderName)
        }
    }

    override suspend fun select(treeUri: String): ExportDestinationResult = withContext(ioDispatcher) {
        if (!treeUri.startsWith(CONTENT_SCHEME)) {
            return@withContext ExportDestinationResult.Failure(
                ExportDestinationFailureReason.PERMISSION_DENIED,
            )
        }
        val uri = try {
            treeUri.toUri()
        } catch (error: Exception) {
            return@withContext ExportDestinationResult.Failure(
                ExportDestinationFailureReason.PERMISSION_DENIED,
            )
        }
        if (uri.scheme != "content" || uri.authority.isNullOrBlank()) {
            return@withContext ExportDestinationResult.Failure(
                ExportDestinationFailureReason.PERMISSION_DENIED,
            )
        }
        val previous = store.read()
        try {
            resolver.takePersistableUriPermission(uri, PERSISTABLE_FLAGS)
        } catch (error: SecurityException) {
            return@withContext ExportDestinationResult.Failure(
                ExportDestinationFailureReason.PERMISSION_DENIED,
            )
        } catch (error: Exception) {
            return@withContext ExportDestinationResult.Failure(
                ExportDestinationFailureReason.STORAGE_ERROR,
            )
        }
        val folderName = deriveFolderName(uri)
        try {
            store.write(
                StoredExportDestination(
                    treeUri = uri.toString(),
                    folderName = folderName,
                ),
            )
        } catch (error: Exception) {
            if (previous?.treeUri != uri.toString()) releaseQuietly(uri)
            return@withContext ExportDestinationResult.Failure(
                ExportDestinationFailureReason.STORAGE_ERROR,
            )
        }
        if (previous != null && previous.treeUri != uri.toString()) {
            releaseQuietly(previous.treeUri.toUri())
        }
        ExportDestinationResult.Success(ExportDestinationState.Available(folderName))
    }

    override suspend fun clear(): ExportDestinationResult = withContext(ioDispatcher) {
        val previous = store.read()
        if (previous == null) {
            return@withContext ExportDestinationResult.Success(ExportDestinationState.NotSet)
        }
        try {
            store.clear()
        } catch (error: Exception) {
            return@withContext ExportDestinationResult.Failure(
                ExportDestinationFailureReason.STORAGE_ERROR,
            )
        }
        releaseQuietly(previous.treeUri.toUri())
        ExportDestinationResult.Success(ExportDestinationState.NotSet)
    }

    override suspend fun writeFile(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): ExportFileWriteResult = withContext(ioDispatcher) {
        val stored = store.read()
            ?: return@withContext ExportFileWriteResult.Failure(
                ExportFileWriteFailureReason.NOT_CONFIGURED,
            )
        val treeUri = stored.treeUri.toUri()
        if (!hasPersistedAccess(treeUri)) {
            return@withContext ExportFileWriteResult.Failure(
                ExportFileWriteFailureReason.PERMISSION_REVOKED,
            )
        }
        val safeName = sanitizeExportFileName(fileName)
        val safeMimeType = mimeType.trim().takeIf { it.isNotEmpty() } ?: DEFAULT_MIME_TYPE
        try {
            val parentDocument = DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )
            val created = DocumentsContract.createDocument(
                resolver,
                parentDocument,
                safeMimeType,
                safeName,
            ) ?: return@withContext ExportFileWriteResult.Failure(ExportFileWriteFailureReason.IO)
            try {
                val output = resolver.openOutputStream(created, "w")
                    ?: throw IOException("Export document could not be opened")
                output.use { stream ->
                    stream.write(bytes)
                    stream.flush()
                }
                ExportFileWriteResult.Success
            } catch (error: SecurityException) {
                deleteQuietly(created)
                ExportFileWriteResult.Failure(ExportFileWriteFailureReason.PERMISSION_REVOKED)
            } catch (error: Exception) {
                deleteQuietly(created)
                ExportFileWriteResult.Failure(ExportFileWriteFailureReason.IO)
            }
        } catch (error: SecurityException) {
            ExportFileWriteResult.Failure(ExportFileWriteFailureReason.PERMISSION_REVOKED)
        } catch (error: Exception) {
            ExportFileWriteResult.Failure(ExportFileWriteFailureReason.IO)
        }
    }

    private fun hasPersistedAccess(treeUri: Uri): Boolean =
        resolver.persistedUriPermissions.any { permission ->
            permission.uri == treeUri &&
                permission.isReadPermission &&
                permission.isWritePermission
        }

    private fun deriveFolderName(treeUri: Uri): String? = runCatching {
        deriveFolderNameFromTreeDocumentId(DocumentsContract.getTreeDocumentId(treeUri))
    }.getOrNull()

    private fun releaseQuietly(treeUri: Uri) {
        runCatching {
            resolver.releasePersistableUriPermission(treeUri, PERSISTABLE_FLAGS)
        }
    }

    private fun deleteQuietly(documentUri: Uri) {
        runCatching { DocumentsContract.deleteDocument(resolver, documentUri) }
    }

    companion object {
        const val STORE_DIRECTORY: String = "datastore"
        const val STORE_FILE_NAME: String = "export_destination.json"
        const val DEFAULT_MIME_TYPE: String = "application/octet-stream"
        const val MAX_EXPORT_FILE_NAME_LENGTH: Int = 160
        private const val CONTENT_SCHEME: String = "content://"
        private const val PERSISTABLE_FLAGS: Int =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        fun create(context: Context): AndroidExportDestinationRepository {
            val appContext = context.applicationContext
            val storeFile = File(
                File(appContext.filesDir, STORE_DIRECTORY),
                STORE_FILE_NAME,
            )
            return AndroidExportDestinationRepository(
                resolver = appContext.contentResolver,
                store = ExportDestinationStore(storeFile),
            )
        }
    }
}

internal fun deriveFolderNameFromTreeDocumentId(documentId: String?): String? {
    val normalized = documentId?.trim().orEmpty()
    if (normalized.isEmpty()) return null
    val segment = normalized.substringAfterLast(':').substringAfterLast('/')
    return sanitizeFolderDisplayName(segment)
}

internal fun sanitizeExportFileName(fileName: String): String {
    val base = fileName
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .filterNot { it.isISOControl() }
        .trim()
        .take(AndroidExportDestinationRepository.MAX_EXPORT_FILE_NAME_LENGTH)
        .trim('.', ' ')
    return base.ifEmpty { "export.bin" }
}
