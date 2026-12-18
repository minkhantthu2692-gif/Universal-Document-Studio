package com.universaldocumentstudio.app.data.ai

import android.content.Context
import com.universaldocumentstudio.app.domain.ai.AiRoutingConfiguration
import com.universaldocumentstudio.app.domain.ai.AiRoutingStore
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
 * App-private file-backed [AiRoutingStore].
 *
 * The configuration lives in a versioned `routing.json` file under [rootDirectory] (app-private
 * `files/ai-routing` in production). Writes go through a synced temporary file and atomic move, so
 * a crash or I/O failure cannot leave a half-written file. The file contains only provider ids,
 * credential ids, model ids and task kind names; it stores no credentials, secrets or document
 * content.
 *
 * A missing file yields an empty configuration. An unreadable, oversized, unsupported-version or
 * invalid file yields `null` so callers fail closed instead of treating it as "not configured" or
 * overwriting it. Write failures return `false` without changing the stored file. Operations are
 * serialized by a mutex and run on [ioDispatcher].
 */
class FileAiRoutingStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiRoutingStore {
    private val routingFile = File(rootDirectory, ROUTING_FILE_NAME)
    private val mutex = Mutex()

    override suspend fun read(): AiRoutingConfiguration? = mutex.withLock {
        withContext(ioDispatcher) {
            readLocked()
        }
    }

    override suspend fun write(configuration: AiRoutingConfiguration): Boolean = mutex.withLock {
        withContext(ioDispatcher) {
            try {
                val bytes = AiRoutingCodec.encode(configuration).toByteArray(Charsets.UTF_8)
                if (bytes.size > AiRoutingCodec.MAX_FILE_BYTES) return@withContext false
                ensureDirectory()
                writeAtomically(routingFile, bytes)
                true
            } catch (error: IOException) {
                false
            }
        }
    }

    private fun readLocked(): AiRoutingConfiguration? {
        if (!routingFile.exists()) return AiRoutingConfiguration()
        if (!routingFile.isFile || routingFile.length() > AiRoutingCodec.MAX_FILE_BYTES) return null
        val raw = try {
            routingFile.readText(Charsets.UTF_8)
        } catch (error: IOException) {
            return null
        }
        return AiRoutingCodec.decode(raw)
    }

    private fun ensureDirectory() {
        if (!rootDirectory.isDirectory && !rootDirectory.mkdirs() && !rootDirectory.isDirectory) {
            throw IOException("Cannot create routing configuration directory")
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
        const val ROOT_DIRECTORY_NAME: String = "ai-routing"
        const val ROUTING_FILE_NAME: String = "routing.json"

        /** Creates the production store backed by app-private `files/`. */
        fun create(context: Context): FileAiRoutingStore =
            FileAiRoutingStore(File(context.filesDir, ROOT_DIRECTORY_NAME))
    }
}
