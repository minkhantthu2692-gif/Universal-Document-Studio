package com.universaldocumentstudio.app.data.ai

import android.content.Context
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredential
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredentialId
import com.universaldocumentstudio.app.domain.ai.ApiKeyDefaultResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyDeleteResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyHealthStatus
import com.universaldocumentstudio.app.domain.ai.ApiKeyHealthUpdateResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyRejection
import com.universaldocumentstudio.app.domain.ai.ApiKeyRenameResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyRevealResult
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveRejectionReason
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveRequest
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveResult
import com.universaldocumentstudio.app.domain.ai.ApiKeySecret
import com.universaldocumentstudio.app.domain.ai.ApiKeyValidation
import com.universaldocumentstudio.app.domain.ai.ApiKeyVault
import com.universaldocumentstudio.app.domain.ai.ApiKeyVaultFailureReason
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * App-private file-backed [ApiKeyVault] that seals every secret with [SecretCipher].
 *
 * Layout under [rootDirectory] (app-private `files/ai-key-vault` in production):
 * - `credentials.json` is the versioned metadata index. It stores credential ids, provider ids,
 *   labels, timestamps and encrypted-blob file names, never secret bytes.
 * - `secrets/<uuid>.enc` holds one sealed secret blob per credential.
 *
 * A save seals the new secret first, writes the blob through a synced temporary file and atomic
 * move, rewrites the index atomically and only then deletes the previous blob. The index is the
 * commit point, so a crash or I/O failure leaves either the previous credential or the new one,
 * never a half-written record. Unreferenced blobs and stale temporary files are cleaned on the next
 * successful load.
 *
 * Each provider may hold multiple credentials. Selecting or clearing the provider's default
 * rewrites the index atomically without touching secrets or credential timestamps; updating a
 * credential keeps its default selection only while it stays with the same provider, and deleting
 * the default leaves the provider without a default (no silent promotion). Renaming validates and
 * normalizes the label, updates `updatedAtEpochMillis` without going backwards, and leaves the
 * encrypted blob untouched. An index written by the P5.1 vault (version 1) loads with no selected
 * defaults and is written as version 2 on the next change.
 *
 * An unreadable, oversized, unsupported-version or invalid index fails closed: reads emit an empty
 * metadata list, and save/reveal/delete return typed storage failures without modifying or deleting
 * any stored credential file. Corrupt secrets are reported as typed failures instead of being
 * regenerated. Operations are serialized by a mutex and run on [ioDispatcher].
 */
class FileApiKeyVault(
    private val rootDirectory: File,
    private val cipher: SecretCipher,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxCredentials: Int = DEFAULT_MAX_CREDENTIALS,
) : ApiKeyVault {
    init {
        require(maxCredentials > 0) { "maxCredentials must be positive" }
    }

    private val secretsDirectory = File(rootDirectory, SECRETS_DIRECTORY)
    private val indexFile = File(rootDirectory, INDEX_FILE)
    private val state = MutableStateFlow<List<ApiKeyCredential>>(emptyList())
    private val mutex = Mutex()

    private var records: List<StoredApiKeyCredential> = emptyList()
    private var loaded = false
    private var indexCorrupt = false

    override val credentials: Flow<List<ApiKeyCredential>> = flow {
        ensureLoaded()
        emitAll(state)
    }

    override suspend fun save(request: ApiKeySaveRequest): ApiKeySaveResult = mutex.withLock {
        val label = ApiKeyValidation.normalizeLabel(request.userLabel)
            ?: return@withLock rejected(
                ApiKeySaveRejectionReason.INVALID_LABEL,
                "Label must be 1-${ApiKeyValidation.MAX_LABEL_LENGTH} printable characters",
            )
        ApiKeyValidation.secretProblem(request.secret)?.let { problem ->
            return@withLock rejected(problem, rejectionMessage(problem))
        }
        loadLocked()
        if (indexCorrupt) {
            return@withLock rejected(
                ApiKeySaveRejectionReason.STORAGE_FAILURE,
                "Credential index is unreadable",
            )
        }
        val credentialId = request.credentialId ?: ApiKeyCredentialId(UUID.randomUUID().toString())
        val existing = records.firstOrNull { it.credentialId == credentialId.value }
        if (existing == null && records.size >= maxCredentials) {
            return@withLock rejected(
                ApiKeySaveRejectionReason.CREDENTIAL_LIMIT_REACHED,
                "Credential limit reached",
            )
        }
        withContext(ioDispatcher) {
            saveLocked(request, label, credentialId, existing)
        }
    }

    override suspend fun reveal(credentialId: ApiKeyCredentialId): ApiKeyRevealResult = mutex.withLock {
        loadLocked()
        if (indexCorrupt) {
            return@withLock ApiKeyRevealResult.Failed(
                ApiKeyVaultFailureReason.STORAGE_FAILURE,
                "Credential index is unreadable",
            )
        }
        val record = records.firstOrNull { it.credentialId == credentialId.value }
            ?: return@withLock ApiKeyRevealResult.NotFound(credentialId)
        withContext(ioDispatcher) {
            revealLocked(record)
        }
    }

    override suspend fun delete(credentialId: ApiKeyCredentialId): ApiKeyDeleteResult = mutex.withLock {
        loadLocked()
        if (indexCorrupt) {
            return@withLock ApiKeyDeleteResult.Failed(
                ApiKeyVaultFailureReason.STORAGE_FAILURE,
                "Credential index is unreadable",
            )
        }
        val record = records.firstOrNull { it.credentialId == credentialId.value }
            ?: return@withLock ApiKeyDeleteResult.NotFound(credentialId)
        withContext(ioDispatcher) {
            deleteLocked(record)
        }
    }

    override suspend fun selectDefault(credentialId: ApiKeyCredentialId): ApiKeyDefaultResult =
        mutex.withLock {
            loadLocked()
            if (indexCorrupt) {
                return@withLock defaultFailed(
                    ApiKeyVaultFailureReason.STORAGE_FAILURE,
                    "Credential index is unreadable",
                )
            }
            val record = records.firstOrNull { it.credentialId == credentialId.value }
                ?: return@withLock ApiKeyDefaultResult.NotFound(credentialId)
            if (record.selectedAsDefault) {
                return@withLock ApiKeyDefaultResult.Updated(
                    AiProviderId(record.providerId),
                    record.toDomain(),
                )
            }
            withContext(ioDispatcher) {
                selectDefaultLocked(record)
            }
        }

    override suspend fun clearDefault(providerId: AiProviderId): ApiKeyDefaultResult = mutex.withLock {
        loadLocked()
        if (indexCorrupt) {
            return@withLock defaultFailed(
                ApiKeyVaultFailureReason.STORAGE_FAILURE,
                "Credential index is unreadable",
            )
        }
        if (records.none { it.providerId == providerId.value && it.selectedAsDefault }) {
            return@withLock ApiKeyDefaultResult.Updated(providerId, null)
        }
        withContext(ioDispatcher) {
            clearDefaultLocked(providerId)
        }
    }

    override suspend fun rename(
        credentialId: ApiKeyCredentialId,
        userLabel: String,
    ): ApiKeyRenameResult {
        val label = ApiKeyValidation.normalizeLabel(userLabel)
            ?: return ApiKeyRenameResult.InvalidLabel(
                "Label must be 1-${ApiKeyValidation.MAX_LABEL_LENGTH} printable characters",
            )
        return mutex.withLock {
            loadLocked()
            if (indexCorrupt) {
                return@withLock ApiKeyRenameResult.Failed(
                    ApiKeyVaultFailureReason.STORAGE_FAILURE,
                    "Credential index is unreadable",
                )
            }
            val record = records.firstOrNull { it.credentialId == credentialId.value }
                ?: return@withLock ApiKeyRenameResult.NotFound(credentialId)
            if (record.userLabel == label) {
                return@withLock ApiKeyRenameResult.Renamed(record.toDomain())
            }
            withContext(ioDispatcher) {
                renameLocked(record, label)
            }
        }
    }

    override suspend fun updateHealth(
            credentialId: ApiKeyCredentialId,
            healthStatus: ApiKeyHealthStatus,
            lastTestedAtEpochMillis: Long?,
        ): ApiKeyHealthUpdateResult = mutex.withLock {
            val invalid = when {
                healthStatus == ApiKeyHealthStatus.UNKNOWN && lastTestedAtEpochMillis != null ->
                    "UNKNOWN health requires no test timestamp"
                healthStatus != ApiKeyHealthStatus.UNKNOWN && lastTestedAtEpochMillis == null ->
                    "Real health statuses require a test timestamp"
                healthStatus != ApiKeyHealthStatus.UNKNOWN &&
                    (lastTestedAtEpochMillis ?: 0L) < 0L ->
                    "Test timestamp must not be negative"
                else -> null
            }
            if (invalid != null) {
                return@withLock ApiKeyHealthUpdateResult.InvalidRequest(invalid)
            }
            loadLocked()
            if (indexCorrupt) {
                return@withLock ApiKeyHealthUpdateResult.Failed(
                    ApiKeyVaultFailureReason.STORAGE_FAILURE,
                    "Credential index is unreadable",
                )
            }
            val record = records.firstOrNull { it.credentialId == credentialId.value }
                ?: return@withLock ApiKeyHealthUpdateResult.NotFound(credentialId)
            if (
                record.healthStatus == healthStatus &&
                record.lastTestedAtEpochMillis == lastTestedAtEpochMillis
            ) {
                return@withLock ApiKeyHealthUpdateResult.Updated(record.toDomain())
            }
            withContext(ioDispatcher) {
                updateHealthLocked(record, healthStatus, lastTestedAtEpochMillis)
            }
        }

    private fun saveLocked(
        request: ApiKeySaveRequest,
        label: String,
        credentialId: ApiKeyCredentialId,
        existing: StoredApiKeyCredential?,
    ): ApiKeySaveResult {
        val plaintext = request.secret.copyUtf8Bytes()
        val sealed: ByteArray = try {
            try {
                cipher.seal(plaintext)
            } catch (error: SecretCipherException) {
                return rejected(
                    ApiKeySaveRejectionReason.CRYPTO_UNAVAILABLE,
                    "Secret encryption is unavailable",
                )
            }
        } finally {
            plaintext.fill(0)
        }
        try {
            if (sealed.isEmpty() || sealed.size > MAX_SEALED_BYTES) {
                return rejected(
                    ApiKeySaveRejectionReason.STORAGE_FAILURE,
                    "Secret could not be encrypted",
                )
            }
            val now = clock()
            if (now < 0L) {
                return rejected(ApiKeySaveRejectionReason.STORAGE_FAILURE, "Clock is invalid")
            }
            ensureDirectories()
            val fileName = "${UUID.randomUUID()}.enc"
            val destination = File(secretsDirectory, fileName)
            writeAtomically(destination, sealed)
            val record = StoredApiKeyCredential(
                credentialId = credentialId.value,
                providerId = request.providerId.value,
                userLabel = label,
                secretFileName = fileName,
                createdAtEpochMillis = existing?.createdAtEpochMillis ?: now,
                updatedAtEpochMillis = maxOf(now, existing?.updatedAtEpochMillis ?: now),
                selectedAsDefault = existing?.selectedAsDefault == true &&
                    existing.providerId == request.providerId.value,
                healthStatus = ApiKeyHealthStatus.UNKNOWN,
                lastTestedAtEpochMillis = null,
            )
            val next = (records.filterNot { it.credentialId == credentialId.value } + record)
                .sortedBy { it.credentialId }
            try {
                writeIndex(next)
            } catch (error: IOException) {
                destination.delete()
                return rejected(
                    ApiKeySaveRejectionReason.STORAGE_FAILURE,
                    "Could not save credential",
                )
            }
            records = next
            state.value = next.map { it.toDomain() }
            if (existing != null && existing.secretFileName != record.secretFileName) {
                resolveSecretFile(existing.secretFileName)?.delete()
            }
            return ApiKeySaveResult.Saved(record.toDomain())
        } catch (error: IOException) {
            return rejected(ApiKeySaveRejectionReason.STORAGE_FAILURE, "Could not save credential")
        } finally {
            sealed.fill(0)
        }
    }

    private fun revealLocked(record: StoredApiKeyCredential): ApiKeyRevealResult {
        val credential = record.toDomain()
        val file = resolveSecretFile(record.secretFileName)
            ?: return revealFailed(
                ApiKeyVaultFailureReason.CORRUPTED_SECRET,
                "Stored secret reference is invalid",
            )
        if (!file.isFile) {
            return revealFailed(ApiKeyVaultFailureReason.CORRUPTED_SECRET, "Stored secret is missing")
        }
        if (file.length() > MAX_SEALED_BYTES) {
            return revealFailed(ApiKeyVaultFailureReason.CORRUPTED_SECRET, "Stored secret is invalid")
        }
        val sealed = try {
            file.readBytes()
        } catch (error: IOException) {
            return revealFailed(ApiKeyVaultFailureReason.STORAGE_FAILURE, "Could not read stored secret")
        }
        if (sealed.size > MAX_SEALED_BYTES) {
            return revealFailed(ApiKeyVaultFailureReason.CORRUPTED_SECRET, "Stored secret is invalid")
        }
        val plaintext = try {
            cipher.open(sealed)
        } catch (error: SecretCipherException) {
            return when (error.reason) {
                SecretCipherFailureReason.UNAVAILABLE -> revealFailed(
                    ApiKeyVaultFailureReason.CRYPTO_UNAVAILABLE,
                    "Secret decryption is unavailable",
                )

                else -> revealFailed(
                    ApiKeyVaultFailureReason.CORRUPTED_SECRET,
                    "Stored secret could not be decrypted",
                )
            }
        } finally {
            sealed.fill(0)
        }
        return try {
            if (plaintext.isEmpty() || plaintext.size > ApiKeyValidation.MAX_SECRET_BYTES) {
                revealFailed(ApiKeyVaultFailureReason.CORRUPTED_SECRET, "Stored secret is invalid")
            } else {
                val secret = ApiKeySecret.fromUtf8(plaintext)
                if (ApiKeyValidation.secretProblem(secret) != null) {
                    revealFailed(ApiKeyVaultFailureReason.CORRUPTED_SECRET, "Stored secret is invalid")
                } else {
                    ApiKeyRevealResult.Revealed(credential, secret)
                }
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun deleteLocked(record: StoredApiKeyCredential): ApiKeyDeleteResult {
        val next = records.filterNot { it.credentialId == record.credentialId }
        try {
            writeIndex(next)
        } catch (error: IOException) {
            return ApiKeyDeleteResult.Failed(
                ApiKeyVaultFailureReason.STORAGE_FAILURE,
                "Could not delete credential",
            )
        }
        records = next
        state.value = next.map { it.toDomain() }
        resolveSecretFile(record.secretFileName)?.delete()
        return ApiKeyDeleteResult.Deleted(record.toDomain())
    }

    private fun selectDefaultLocked(record: StoredApiKeyCredential): ApiKeyDefaultResult {
        val next = records.map { candidate ->
            when {
                candidate.credentialId == record.credentialId ->
                    candidate.copy(selectedAsDefault = true)

                candidate.providerId == record.providerId ->
                    candidate.copy(selectedAsDefault = false)

                else -> candidate
            }
        }
        return try {
            writeIndex(next)
            commitRecords(next)
            ApiKeyDefaultResult.Updated(
                AiProviderId(record.providerId),
                next.first { it.credentialId == record.credentialId }.toDomain(),
            )
        } catch (error: IOException) {
            defaultFailed(
                ApiKeyVaultFailureReason.STORAGE_FAILURE,
                "Could not update default credential",
            )
        }
    }

    private fun clearDefaultLocked(providerId: AiProviderId): ApiKeyDefaultResult {
        val next = records.map { candidate ->
            if (candidate.providerId == providerId.value && candidate.selectedAsDefault) {
                candidate.copy(selectedAsDefault = false)
            } else {
                candidate
            }
        }
        return try {
            writeIndex(next)
            commitRecords(next)
            ApiKeyDefaultResult.Updated(providerId, null)
        } catch (error: IOException) {
            defaultFailed(
                ApiKeyVaultFailureReason.STORAGE_FAILURE,
                "Could not update default credential",
            )
        }
    }

    private fun renameLocked(record: StoredApiKeyCredential, label: String): ApiKeyRenameResult {
        val now = clock()
        if (now < 0L) {
            return ApiKeyRenameResult.Failed(
                ApiKeyVaultFailureReason.STORAGE_FAILURE,
                "Clock is invalid",
            )
        }
        val updated = record.copy(
            userLabel = label,
            updatedAtEpochMillis = maxOf(now, record.updatedAtEpochMillis),
        )
        val next = records.map { candidate ->
            if (candidate.credentialId == record.credentialId) updated else candidate
        }
        return try {
            writeIndex(next)
            commitRecords(next)
            ApiKeyRenameResult.Renamed(updated.toDomain())
        } catch (error: IOException) {
            ApiKeyRenameResult.Failed(
                ApiKeyVaultFailureReason.STORAGE_FAILURE,
                "Could not rename credential",
            )
        }
    }

    private fun updateHealthLocked(
        record: StoredApiKeyCredential,
        healthStatus: ApiKeyHealthStatus,
        lastTestedAtEpochMillis: Long?,
    ): ApiKeyHealthUpdateResult {
        val updated = record.copy(
            healthStatus = healthStatus,
            lastTestedAtEpochMillis = lastTestedAtEpochMillis,
        )
        val next = records.map { candidate ->
            if (candidate.credentialId == record.credentialId) updated else candidate
        }
        return try {
            writeIndex(next)
            commitRecords(next)
            ApiKeyHealthUpdateResult.Updated(updated.toDomain())
        } catch (error: IOException) {
            ApiKeyHealthUpdateResult.Failed(
                ApiKeyVaultFailureReason.STORAGE_FAILURE,
                "Could not update credential health",
            )
        }
    }

    private fun commitRecords(next: List<StoredApiKeyCredential>) {
        records = next
        state.value = next.map { it.toDomain() }
    }

    private suspend fun ensureLoaded() = mutex.withLock { loadLocked() }

    private suspend fun loadLocked() {
        if (loaded) return
        withContext(ioDispatcher) {
            when (val read = readIndex()) {
                IndexRead.Missing -> {
                    indexCorrupt = false
                    records = emptyList()
                    state.value = emptyList()
                    cleanLeftovers()
                }

                IndexRead.Unreadable -> {
                    indexCorrupt = true
                    records = emptyList()
                    state.value = emptyList()
                }

                is IndexRead.Loaded -> {
                    indexCorrupt = false
                    records = read.records
                    state.value = read.records.map { it.toDomain() }
                    cleanLeftovers()
                }
            }
            loaded = true
        }
    }

    private fun readIndex(): IndexRead {
        if (!indexFile.exists()) return IndexRead.Missing
        if (!indexFile.isFile || indexFile.length() > MAX_INDEX_BYTES) return IndexRead.Unreadable
        val raw = try {
            indexFile.readText(Charsets.UTF_8)
        } catch (error: IOException) {
            return IndexRead.Unreadable
        }
        val records = ApiKeyVaultCodec.decode(raw) ?: return IndexRead.Unreadable
        return IndexRead.Loaded(records)
    }

    private fun cleanLeftovers() {
        val indexTemp = File(rootDirectory, INDEX_TEMP_NAME)
        if (indexTemp.isFile) indexTemp.delete()
        val referenced = records.map { it.secretFileName }.toSet()
        val files = secretsDirectory.listFiles() ?: return
        for (file in files) {
            if (file.isFile && file.name !in referenced) file.delete()
        }
    }

    private fun writeIndex(next: List<StoredApiKeyCredential>) {
        ensureDirectories()
        val bytes = ApiKeyVaultCodec.encode(next).toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_INDEX_BYTES) throw IOException("Credential index exceeds size limit")
        writeAtomically(indexFile, bytes)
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

    private fun resolveSecretFile(name: String): File? {
        if (!SAFE_SECRET_FILE_NAME.matches(name) || name.contains("..")) return null
        val candidate = runCatching { File(secretsDirectory, name).canonicalFile }.getOrNull()
            ?: return null
        val root = runCatching { secretsDirectory.canonicalFile }.getOrNull() ?: return null
        return if (candidate.parentFile == root) candidate else null
    }

    private fun ensureDirectories() {
        for (directory in listOf(rootDirectory, secretsDirectory)) {
            if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
                throw IOException("Cannot create API key vault directory")
            }
        }
    }

    private fun rejected(reason: ApiKeySaveRejectionReason, message: String): ApiKeySaveResult =
        ApiKeySaveResult.Rejected(ApiKeyRejection(reason, message))

    private fun defaultFailed(reason: ApiKeyVaultFailureReason, message: String): ApiKeyDefaultResult =
        ApiKeyDefaultResult.Failed(reason, message)

    private fun rejectionMessage(reason: ApiKeySaveRejectionReason): String = when (reason) {
        ApiKeySaveRejectionReason.EMPTY_SECRET -> "API key must not be empty"
        ApiKeySaveRejectionReason.INVALID_SECRET ->
            "API key must contain only printable ASCII characters without spaces"
        ApiKeySaveRejectionReason.SECRET_TOO_LONG -> "API key is too long"
        ApiKeySaveRejectionReason.INVALID_LABEL ->
            "Label must be 1-${ApiKeyValidation.MAX_LABEL_LENGTH} printable characters"
        ApiKeySaveRejectionReason.CREDENTIAL_LIMIT_REACHED -> "Credential limit reached"
        ApiKeySaveRejectionReason.CRYPTO_UNAVAILABLE -> "Secret encryption is unavailable"
        ApiKeySaveRejectionReason.STORAGE_FAILURE -> "Credential storage failed"
    }

    private fun revealFailed(reason: ApiKeyVaultFailureReason, message: String): ApiKeyRevealResult =
        ApiKeyRevealResult.Failed(reason, message)

    private sealed interface IndexRead {
        data object Missing : IndexRead
        data object Unreadable : IndexRead
        data class Loaded(val records: List<StoredApiKeyCredential>) : IndexRead
    }

    companion object {
        const val ROOT_DIRECTORY_NAME: String = "ai-key-vault"
        const val DEFAULT_MAX_CREDENTIALS: Int = 128
        const val MAX_INDEX_BYTES: Long = 1L * 1024L * 1024L
        const val MAX_SEALED_BYTES: Int = 8 * 1024

        private const val INDEX_FILE = "credentials.json"
        private const val SECRETS_DIRECTORY = "secrets"
        private const val INDEX_TEMP_NAME = ".credentials.json.tmp"
        private val SAFE_SECRET_FILE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}\\.enc")

        /** Creates the production vault backed by Android Keystore and app-private `files/`. */
        fun create(context: Context): FileApiKeyVault = FileApiKeyVault(
            rootDirectory = File(context.filesDir, ROOT_DIRECTORY_NAME),
            cipher = AndroidKeystoreSecretCipher(),
        )
    }
}
