package com.universaldocumentstudio.app.data.intake

import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.intake.SourceStore
import com.universaldocumentstudio.app.domain.intake.SourceStoreException
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * JSON-backed source registry in app-private storage.
 *
 * Room persistence is a later roadmap item, so this keeps the intake boundary small while providing
 * atomic index writes and serialized access. The index is additive and ignores unknown keys.
 */
class LocalSourceStore(
    private val sourcesRoot: File,
    private val json: Json = SourceStoreJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SourceStore {
    private val mutex = Mutex()
    private val indexFile = File(sourcesRoot, INDEX_FILE)

    override suspend fun list(): List<SourceRegistration> = withContext(ioDispatcher) {
        mutex.withLock { readIndex() }
    }

    override suspend fun find(id: String): SourceRegistration? =
        list().firstOrNull { it.id == id }

    override suspend fun add(registration: SourceRegistration): Unit = withContext(ioDispatcher) {
        mutex.withLock {
            val current = readIndex()
            writeIndex(current.filterNot { it.id == registration.id } + registration)
        }
    }

    private fun readIndex(): List<SourceRegistration> {
        if (!indexFile.exists()) return emptyList()
        if (indexFile.length() > MAX_INDEX_BYTES) {
            throw SourceStoreException("Source index is too large")
        }
        return try {
            json.decodeFromString<List<SourceRegistration>>(indexFile.readText())
        } catch (error: Exception) {
            throw SourceStoreException("Source index is unreadable", error)
        }
    }

    private fun writeIndex(entries: List<SourceRegistration>) {
        if (!sourcesRoot.exists() && !sourcesRoot.mkdirs()) {
            throw SourceStoreException("Cannot create sources directory")
        }
        val temp = File(sourcesRoot, "$INDEX_FILE.tmp")
        try {
            temp.writeText(json.encodeToString(entries))
        } catch (error: Exception) {
            throw SourceStoreException("Cannot write source index", error)
        }
        try {
            Files.move(
                temp.toPath(),
                indexFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (atomicFailure: Exception) {
            try {
                Files.move(temp.toPath(), indexFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (fallbackFailure: Exception) {
                temp.delete()
                throw SourceStoreException("Cannot replace source index", fallbackFailure)
            }
        }
    }

    companion object {
        const val INDEX_FILE = "index.json"
        const val MAX_INDEX_BYTES: Long = 4L * 1024L * 1024L

        val SourceStoreJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
            prettyPrint = true
        }
    }
}
