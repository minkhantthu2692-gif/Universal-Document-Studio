package com.universaldocumentstudio.app.data.ai

import android.content.Context
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailSettings
import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailStore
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
 * App-private file-backed [AiUsageGuardrailStore].
 *
 * Settings live in a versioned `guardrails.json` file under [rootDirectory] (app-private
 * `files/ai-usage-guardrails` in production). Writes go through a synced temporary file and atomic
 * move, so a crash or I/O failure cannot leave a half-written file. The file contains only the
 * output-token maximum and optional session/daily request budgets; it stores no credentials,
 * secrets or document content.
 *
 * A missing file yields default settings. An unreadable, oversized, unsupported-version or
 * invalid file yields `null` so callers fail closed instead of overwriting it. Write failures
 * return `false` without changing the stored file. Operations are serialized by a mutex and run on
 * [ioDispatcher].
 */
class FileAiUsageGuardrailStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiUsageGuardrailStore {
    private val guardrailFile = File(rootDirectory, GUARDRAILS_FILE_NAME)
    private val mutex = Mutex()

    override suspend fun read(): AiUsageGuardrailSettings? = mutex.withLock {
        withContext(ioDispatcher) {
            readLocked()
        }
    }

    override suspend fun write(settings: AiUsageGuardrailSettings): Boolean = mutex.withLock {
        withContext(ioDispatcher) {
            try {
                val bytes = AiUsageGuardrailCodec.encode(settings).toByteArray(Charsets.UTF_8)
                if (bytes.size > AiUsageGuardrailCodec.MAX_FILE_BYTES) return@withContext false
                ensureDirectory()
                writeAtomically(guardrailFile, bytes)
                true
            } catch (error: IOException) {
                false
            }
        }
    }

    private fun readLocked(): AiUsageGuardrailSettings? {
        if (!guardrailFile.exists()) return AiUsageGuardrailSettings()
        if (!guardrailFile.isFile || guardrailFile.length() > AiUsageGuardrailCodec.MAX_FILE_BYTES) {
            return null
        }
        val raw = try {
            guardrailFile.readText(Charsets.UTF_8)
        } catch (error: IOException) {
            return null
        }
        return AiUsageGuardrailCodec.decode(raw)
    }

    private fun ensureDirectory() {
        if (!rootDirectory.isDirectory && !rootDirectory.mkdirs() && !rootDirectory.isDirectory) {
            throw IOException("Cannot create usage guardrail directory")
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
        const val ROOT_DIRECTORY_NAME: String = "ai-usage-guardrails"
        const val GUARDRAILS_FILE_NAME: String = "guardrails.json"

        /** Creates the production store backed by app-private `files/`. */
        fun create(context: Context): FileAiUsageGuardrailStore =
            FileAiUsageGuardrailStore(File(context.filesDir, ROOT_DIRECTORY_NAME))
    }
}
