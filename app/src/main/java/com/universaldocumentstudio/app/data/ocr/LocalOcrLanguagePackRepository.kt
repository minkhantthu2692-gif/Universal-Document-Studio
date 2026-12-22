package com.universaldocumentstudio.app.data.ocr

import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackManifest
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackRepository
import com.universaldocumentstudio.app.domain.ocr.OcrPackDependencyChecker
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import com.universaldocumentstudio.app.domain.ocr.OcrPackInstallProgress
import com.universaldocumentstudio.app.domain.ocr.OcrPackInstallRequest
import com.universaldocumentstudio.app.domain.ocr.OcrPackInstallResult
import com.universaldocumentstudio.app.domain.ocr.OcrPackRejection
import com.universaldocumentstudio.app.domain.ocr.OcrPackRejectionReason
import com.universaldocumentstudio.app.domain.ocr.OcrPackRemoveRequest
import com.universaldocumentstudio.app.domain.ocr.OcrPackRemoveResult
import com.universaldocumentstudio.app.domain.ocr.OcrPackUpdateStatus
import com.universaldocumentstudio.app.domain.ocr.OcrPackVerification
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Local OCR language-pack manager backed by app-private storage.
 *
 * Layout under [rootDirectory]: `files/` holds committed payloads, `staging/` holds temporary copies
 * and `pack-index.json` records installed metadata. An install streams the source into `staging/`
 * while hashing, verifies size and checksum, moves the payload into `files/` atomically and only then
 * rewrites the index atomically. The index therefore commits an install or removal; a crash can
 * leave an orphan payload but never a half-written or mismatched installed pack.
 */
class LocalOcrLanguagePackRepository(
    private val rootDirectory: File,
    private val currentAppVersionCode: Long,
    private val dependencyChecker: OcrPackDependencyChecker = OcrPackDependencyChecker.None,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : OcrLanguagePackRepository {

    private val filesDirectory = File(rootDirectory, FILES_DIRECTORY)
    private val stagingDirectory = File(rootDirectory, STAGING_DIRECTORY)
    private val indexFile = File(rootDirectory, INDEX_FILE)

    private val state = MutableStateFlow<List<InstalledOcrLanguagePack>>(emptyList())
    private val mutex = Mutex()

    @Volatile
    private var loaded = false

    override val installedPacks: Flow<List<InstalledOcrLanguagePack>> = flow {
        ensureLoaded()
        emitAll(state)
    }

    override suspend fun install(
        request: OcrPackInstallRequest,
        onProgress: (OcrPackInstallProgress) -> Unit,
    ): OcrPackInstallResult = mutex.withLock {
        loadLocked()
        withContext(ioDispatcher) { installLocked(request, onProgress) }
    }

    override suspend fun remove(request: OcrPackRemoveRequest): OcrPackRemoveResult = mutex.withLock {
        loadLocked()
        withContext(ioDispatcher) {
            val pack = state.value.firstOrNull { it.manifest.packId == request.packId }
                ?: return@withContext OcrPackRemoveResult.NotFound(request.packId)
            if (!request.allowDependents) {
                val dependents = dependencyChecker.dependentsOf(request.packId)
                if (dependents.isNotEmpty()) {
                    return@withContext OcrPackRemoveResult.BlockedByDependents(pack, dependents)
                }
            }
            val next = state.value.filterNot { it.manifest.packId == request.packId }
            writeIndex(next)
            state.value = next
            resolvePackFile(pack)?.delete()
            OcrPackRemoveResult.Removed(pack)
        }
    }

    override suspend fun updateStatus(candidate: OcrLanguagePackManifest): OcrPackUpdateStatus =
        mutex.withLock {
            loadLocked()
            val installed = state.value.firstOrNull { it.manifest.packId == candidate.packId }
                ?: return@withLock OcrPackUpdateStatus.NotInstalled
            when {
                candidate.versionCode > installed.manifest.versionCode ->
                    OcrPackUpdateStatus.UpdateAvailable(installed)

                candidate.versionCode == installed.manifest.versionCode ->
                    OcrPackUpdateStatus.UpToDate(installed)

                else -> OcrPackUpdateStatus.InstalledNewer(installed)
            }
        }

    override suspend fun verify(packId: OcrPackId): OcrPackVerification = mutex.withLock {
        loadLocked()
        withContext(ioDispatcher) {
            val pack = state.value.firstOrNull { it.manifest.packId == packId }
                ?: return@withContext OcrPackVerification.NotInstalled(packId)
            val file = resolvePackFile(pack)
                ?: return@withContext OcrPackVerification.Corrupted(pack, "Payload path is invalid")
            if (!file.isFile) {
                return@withContext OcrPackVerification.Corrupted(pack, "Payload file is missing")
            }
            if (file.length() != pack.manifest.byteSize) {
                return@withContext OcrPackVerification.Corrupted(pack, "Payload size does not match")
            }
            if (sha256OfFile(file) != pack.manifest.checksum.sha256) {
                return@withContext OcrPackVerification.Corrupted(pack, "Payload checksum does not match")
            }
            OcrPackVerification.Verified(pack)
        }
    }

    override suspend fun isOfflineAvailable(packId: OcrPackId): Boolean = mutex.withLock {
        loadLocked()
        withContext(ioDispatcher) {
            val pack = state.value.firstOrNull { it.manifest.packId == packId }
                ?: return@withContext false
            val file = resolvePackFile(pack) ?: return@withContext false
            file.isFile && file.length() == pack.manifest.byteSize
        }
    }

    override suspend fun payloadFile(packId: OcrPackId): File? = mutex.withLock {
        loadLocked()
        withContext(ioDispatcher) {
            val pack = state.value.firstOrNull { it.manifest.packId == packId }
                ?: return@withContext null
            val file = resolvePackFile(pack) ?: return@withContext null
            if (file.isFile && file.length() == pack.manifest.byteSize) file else null
        }
    }

    private suspend fun installLocked(
        request: OcrPackInstallRequest,
        onProgress: (OcrPackInstallProgress) -> Unit,
    ): OcrPackInstallResult {
        val manifest = request.manifest
        if (manifest.minAppVersionCode > currentAppVersionCode) {
            return rejected(
                OcrPackRejectionReason.INCOMPATIBLE_APP_VERSION,
                "Pack requires a newer app build",
            )
        }
        val source = request.sourceFile
        if (!source.exists()) {
            return rejected(OcrPackRejectionReason.SOURCE_MISSING, "Pack source file is missing")
        }
        if (!source.isFile) {
            return rejected(OcrPackRejectionReason.SOURCE_NOT_A_FILE, "Pack source is not a file")
        }
        ensureDirectories()

        val temp = File(stagingDirectory, "${manifest.packId.value}-${UUID.randomUUID()}.tmp")
        try {
            onProgress(OcrPackInstallProgress(bytesProcessed = 0L, totalBytes = manifest.byteSize))
            val copy = copyAndHash(source, temp, manifest.byteSize, onProgress)
            if (copy.byteSize != manifest.byteSize) {
                return rejected(
                    OcrPackRejectionReason.SIZE_MISMATCH,
                    "Pack byte size does not match its metadata",
                )
            }
            if (copy.sha256 != manifest.checksum.sha256) {
                return rejected(
                    OcrPackRejectionReason.CHECKSUM_MISMATCH,
                    "Pack checksum does not match its metadata",
                )
            }
            currentCoroutineContext().ensureActive()

            val fileName = fileNameFor(manifest)
            val destination = File(filesDirectory, fileName)
            if (destination.isFile && destination.length() == copy.byteSize &&
                sha256OfFile(destination) == copy.sha256
            ) {
                temp.delete()
            } else {
                moveIntoPlace(temp, destination)
            }

            val previous = state.value.firstOrNull { it.manifest.packId == manifest.packId }
            val installed = InstalledOcrLanguagePack(
                manifest = manifest,
                fileName = fileName,
                installedAtEpochMillis = clock(),
            )
            commitInstalled(installed, previous)
            return OcrPackInstallResult.Installed(installed, previous)
        } catch (cancelled: CancellationException) {
            temp.delete()
            throw cancelled
        } catch (oversized: PackSizeMismatchException) {
            temp.delete()
            return rejected(
                OcrPackRejectionReason.SIZE_MISMATCH,
                "Pack byte size does not match its metadata",
            )
        } catch (io: IOException) {
            temp.delete()
            return rejected(OcrPackRejectionReason.IO_FAILURE, "Pack install failed")
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun commitInstalled(
        installed: InstalledOcrLanguagePack,
        previous: InstalledOcrLanguagePack?,
    ) {
        val next = (state.value.filterNot { it.manifest.packId == installed.manifest.packId } + installed)
            .sortedBy { it.manifest.packId.value }
        writeIndex(next)
        state.value = next
        if (previous != null && previous.fileName != installed.fileName) {
            resolvePackFile(previous)?.delete()
        }
    }

    private suspend fun ensureLoaded() = mutex.withLock { loadLocked() }

    private suspend fun loadLocked() {
        if (loaded) return
        withContext(ioDispatcher) {
            deleteStaleStagingFiles()
            state.value = readIndex()
            loaded = true
        }
    }

    private fun readIndex(): List<InstalledOcrLanguagePack> {
        if (!indexFile.isFile) return emptyList()
        if (indexFile.length() > MAX_INDEX_BYTES) return emptyList()
        val raw = runCatching { indexFile.readText() }.getOrNull() ?: return emptyList()
        return OcrPackIndexCodec.decode(raw)
    }

    private fun writeIndex(packs: List<InstalledOcrLanguagePack>) {
        ensureDirectories()
        val temp = File.createTempFile("pack-index-", ".tmp", rootDirectory)
        try {
            temp.writeText(OcrPackIndexCodec.encode(packs))
            moveIntoPlace(temp, indexFile)
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private suspend fun copyAndHash(
        source: File,
        destination: File,
        expectedBytes: Long,
        onProgress: (OcrPackInstallProgress) -> Unit,
    ): CopyResult {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        source.inputStream().use { input ->
            destination.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > expectedBytes) throw PackSizeMismatchException()
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                    onProgress(OcrPackInstallProgress(total, expectedBytes))
                }
            }
        }
        return CopyResult(total, digest.digest().toHex())
    }

    private fun resolvePackFile(pack: InstalledOcrLanguagePack): File? {
        val name = pack.fileName
        if (name.isBlank() || name.contains('/') || name.contains('\\') || name.contains("..")) {
            return null
        }
        val candidate = runCatching { File(filesDirectory, name).canonicalFile }.getOrNull()
            ?: return null
        val root = runCatching { filesDirectory.canonicalFile }.getOrNull() ?: return null
        return if (candidate.parentFile == root) candidate else null
    }

    private fun ensureDirectories() {
        for (directory in listOf(rootDirectory, filesDirectory, stagingDirectory)) {
            if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
                throw IOException("Cannot create OCR pack directory")
            }
        }
    }

    private fun deleteStaleStagingFiles() {
        val stale = stagingDirectory.listFiles() ?: return
        for (file in stale) {
            if (file.isFile && file.name.endsWith(".tmp")) file.delete()
        }
    }

    private fun moveIntoPlace(source: File, destination: File) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (unsupported: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private fun fileNameFor(manifest: OcrLanguagePackManifest): String =
        "${manifest.packId.value}-${manifest.checksum.sha256.take(16)}.pack"

    private fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun rejected(
        reason: OcrPackRejectionReason,
        message: String,
    ): OcrPackInstallResult = OcrPackInstallResult.Rejected(OcrPackRejection(reason, message))

    private data class CopyResult(val byteSize: Long, val sha256: String)

    private class PackSizeMismatchException : Exception()

    companion object {
        private const val FILES_DIRECTORY = "files"
        private const val STAGING_DIRECTORY = "staging"
        private const val INDEX_FILE = "pack-index.json"
        const val MAX_INDEX_BYTES: Long = 1024L * 1024L
    }
}

private fun ByteArray.toHex(): String {
    val chars = CharArray(size * 2)
    for (index in indices) {
        val value = this[index].toInt() and 0xFF
        chars[index * 2] = HEX_DIGITS[value ushr 4]
        chars[index * 2 + 1] = HEX_DIGITS[value and 0x0F]
    }
    return String(chars)
}

private const val HEX_DIGITS = "0123456789abcdef"
