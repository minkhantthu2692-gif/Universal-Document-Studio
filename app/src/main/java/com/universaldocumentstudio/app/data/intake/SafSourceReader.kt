package com.universaldocumentstudio.app.data.intake

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.universaldocumentstudio.app.domain.intake.IntakeSource
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads SAF metadata and exposes a lazy stream for the selected document.
 *
 * Only metadata is queried here; validation and copying happen in the domain intake service on its
 * own IO dispatcher.
 */
class SafSourceReader(
    private val contentResolver: ContentResolver,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun read(uri: Uri): IntakeSource? = withContext(ioDispatcher) {
        var displayName: String? = null
        var sizeBytes: Long? = null

        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    displayName = cursor.getString(nameIndex)
                }
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    sizeBytes = cursor.getLong(sizeIndex)
                }
            }
        }

        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.takeIf { it.isNotBlank() }
            ?: return@withContext null

        IntakeSource(
            displayName = resolvedName,
            declaredMimeType = contentResolver.getType(uri),
            declaredSizeBytes = sizeBytes,
        ) {
            contentResolver.openInputStream(uri)
                ?: throw IOException("Selected document cannot be opened")
        }
    }
}
