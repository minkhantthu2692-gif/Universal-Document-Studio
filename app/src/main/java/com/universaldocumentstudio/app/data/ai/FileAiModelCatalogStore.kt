package com.universaldocumentstudio.app.data.ai

import android.content.Context
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogState
import com.universaldocumentstudio.app.domain.ai.AiModelCatalogStore
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * App-private file-backed [AiModelCatalogStore].
 *
 * All provider states live in one versioned `catalog.json` file under [rootDirectory] (app-private
 * `files/ai-model-catalog` in production). Writes go through a synced temporary file and atomic
 * move, so a crash or I/O failure cannot leave a half-written catalog. The file contains no
 * credentials or document content: only provider IDs, API version, discovered model metadata,
 * user-entered model IDs, favorites, recently-used IDs and cache timestamps.
 *
 * A missing file yields empty state. An unreadable, oversized, unsupported-version or invalid file
 * also yields empty state (the cache is reconstructible by discovery); the next successful write
 * replaces it. Write failures return `false` without changing the stored file. Operations are
 * serialized by a mutex and run on [ioDispatcher].
 */
class FileAiModelCatalogStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiModelCatalogStore {
    private val catalogFile = File(rootDirectory, CATALOG_FILE_NAME)
    private val mutex = Mutex()

    override suspend fun read(providerId: AiProviderId): AiModelCatalogState = mutex.withLock {
        withContext(ioDispatcher) {
            loadStates()[providerId] ?: AiModelCatalogState(providerId)
        }
    }

    override suspend fun write(state: AiModelCatalogState): Boolean = mutex.withLock {
        withContext(ioDispatcher) {
            try {
                val states = loadStates().toMutableMap()
                states[state.providerId] = state
                val bytes = AiModelCatalogCodec.encode(states.values).toByteArray(Charsets.UTF_8)
                if (bytes.size > AiModelCatalogCodec.MAX_FILE_BYTES) return@withContext false
                ensureDirectory()
                writeAtomically(catalogFile, bytes)
                true
            } catch (error: IOException) {
                false
            }
        }
    }

    private fun loadStates(): Map<AiProviderId, AiModelCatalogState> {
        if (!catalogFile.exists()) return emptyMap()
        if (!catalogFile.isFile || catalogFile.length() > AiModelCatalogCodec.MAX_FILE_BYTES) {
            return emptyMap()
        }
        val raw = try {
            catalogFile.readText(Charsets.UTF_8)
        } catch (error: IOException) {
            return emptyMap()
        }
        val states = AiModelCatalogCodec.decode(raw) ?: return emptyMap()
        return states.associateBy { it.providerId }
    }

    private fun ensureDirectory() {
        if (!rootDirectory.isDirectory && !rootDirectory.mkdirs() && !rootDirectory.isDirectory) {
            throw IOException("Cannot create model catalog directory")
        }
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: throw IOException("Storage directory is unavailable")
        val temp = File(parent, ".${target.name}.tmp")
        try {
            FileOutputStream(temp).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (error: AtomicMoveNotSupportedException) {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    companion object {
        const val ROOT_DIRECTORY_NAME: String = "ai-model-catalog"
        const val CATALOG_FILE_NAME: String = "catalog.json"

        /** Creates the production store backed by app-private `files/`. */
        fun create(context: Context): FileAiModelCatalogStore =
            FileAiModelCatalogStore(File(context.filesDir, ROOT_DIRECTORY_NAME))
    }
}
