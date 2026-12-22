package com.universaldocumentstudio.app.data.storage

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class StoredExportDestination(
    val version: Int = ExportDestinationStore.CURRENT_VERSION,
    val treeUri: String,
    val folderName: String? = null,
)

/**
 * Small app-private JSON store for the optional SAF export folder.
 *
 * The SAF URI is kept out of [com.universaldocumentstudio.app.domain.settings.AppSettings] and out
 * of backups. Invalid, malformed or unsupported data reads as "not set" instead of crashing.
 */
internal class ExportDestinationStore(
    private val file: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    suspend fun read(): StoredExportDestination? = withContext(ioDispatcher) {
        if (!file.isFile) return@withContext null
        if (file.length() > MAX_STORE_BYTES) return@withContext null
        runCatching {
            val decoded = json.decodeFromString(
                StoredExportDestination.serializer(),
                file.readText(),
            )
            decoded.takeIf { isValid(it) }?.copy(
                folderName = sanitizeFolderDisplayName(decoded.folderName),
            )
        }.getOrNull()
    }

    suspend fun write(destination: StoredExportDestination) {
        withContext(ioDispatcher) {
            require(isValid(destination)) { "Invalid export destination" }
            val parent = file.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.exists()) {
                throw IOException("Could not create storage directory")
            }
            val normalized = destination.copy(
                version = CURRENT_VERSION,
                folderName = sanitizeFolderDisplayName(destination.folderName),
            )
            val temp = File(parent, ".${file.name}.tmp")
            try {
                temp.writeText(json.encodeToString(StoredExportDestination.serializer(), normalized))
                try {
                    Files.move(
                        temp.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (error: AtomicMoveNotSupportedException) {
                    Files.move(
                        temp.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
    }

    suspend fun clear() {
        withContext(ioDispatcher) {
            Files.deleteIfExists(file.toPath())
        }
    }

    private fun isValid(destination: StoredExportDestination): Boolean =
        destination.version == CURRENT_VERSION &&
            destination.treeUri.startsWith(CONTENT_SCHEME) &&
            destination.treeUri.length <= MAX_URI_LENGTH

    companion object {
        const val CURRENT_VERSION: Int = 1
        const val MAX_FOLDER_NAME_LENGTH: Int = 80
        const val MAX_STORE_BYTES: Long = 64L * 1024L
        private const val MAX_URI_LENGTH: Int = 2048
        private const val CONTENT_SCHEME: String = "content://"
    }
}

internal fun sanitizeFolderDisplayName(value: String?): String? =
    value
        ?.filterNot { it.isISOControl() }
        ?.trim()
        ?.take(ExportDestinationStore.MAX_FOLDER_NAME_LENGTH)
        ?.takeIf { it.isNotEmpty() }
