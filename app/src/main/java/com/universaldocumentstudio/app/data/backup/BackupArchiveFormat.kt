package com.universaldocumentstudio.app.data.backup

import com.universaldocumentstudio.app.domain.backup.BACKUP_FORMAT_VERSION
import com.universaldocumentstudio.app.domain.backup.BackupArchive
import com.universaldocumentstudio.app.domain.backup.BackupEntryKind
import com.universaldocumentstudio.app.domain.backup.BackupFailureReason
import com.universaldocumentstudio.app.domain.backup.BackupLimits
import com.universaldocumentstudio.app.domain.backup.BackupManifest
import com.universaldocumentstudio.app.domain.backup.BackupManifestEntry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json

internal class BackupArchiveException(
    val reason: BackupFailureReason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Versioned ZIP archive reader/writer with per-entry SHA-256 integrity checks.
 *
 * The archive contains `manifest.json` plus one payload per [BackupEntryKind]. Every entry path is
 * restricted to a safe relative ASCII path, every size is bounded, and a passphrase (when supplied)
 * wraps the whole ZIP in an authenticated AES-256-GCM envelope. All failures are reported through
 * [BackupArchiveException] with a stable reason.
 */
internal object BackupArchiveFormat {
    const val MANIFEST_PATH: String = "manifest.json"

    private val MAGIC = "UDSB1".toByteArray(Charsets.US_ASCII)
    private const val CRYPTO_VERSION: Byte = 1
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val HEX = "0123456789abcdef"
    private const val SAFE_PATH = "[A-Za-z0-9._-]+(/[A-Za-z0-9._-]+)*"
    private val safePathRegex = Regex(SAFE_PATH)
    private val shaRegex = Regex("[0-9a-f]{64}")

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    fun write(
        manifest: BackupManifest,
        payloads: Map<BackupEntryKind, ByteArray>,
        passphrase: String?,
    ): ByteArray {
        validateManifestForWrite(manifest, payloads)
        val zipBytes = try {
            ByteArrayOutputStream().use { buffer ->
                ZipOutputStream(buffer).use { zip ->
                    writeEntry(
                        zip = zip,
                        path = MANIFEST_PATH,
                        bytes = json.encodeToString(BackupManifest.serializer(), manifest)
                            .toByteArray(Charsets.UTF_8),
                    )
                    for (entry in manifest.entries) {
                        val bytes = payloads[entry.kind]
                            ?: throw BackupArchiveException(
                                BackupFailureReason.MALFORMED_PAYLOAD,
                                "Missing payload for ${entry.kind}",
                            )
                        writeEntry(zip, entry.path, bytes)
                    }
                }
                buffer.toByteArray()
            }
        } catch (error: BackupArchiveException) {
            throw error
        } catch (error: Exception) {
            throw BackupArchiveException(
                BackupFailureReason.IO,
                "Could not create backup archive",
                error,
            )
        }
        val normalizedPassphrase = passphrase?.takeIf { it.isNotEmpty() }
        if (normalizedPassphrase == null) return zipBytes
        if (normalizedPassphrase.length !in
            BackupLimits.MIN_PASSPHRASE_LENGTH..BackupLimits.MAX_PASSPHRASE_LENGTH
        ) {
            throw BackupArchiveException(
                BackupFailureReason.INVALID_PASSPHRASE,
                "Passphrase length is outside the supported range",
            )
        }
        return encrypt(zipBytes, normalizedPassphrase)
    }

    fun read(archive: ByteArray, passphrase: String?): BackupArchive {
        if (archive.isEmpty()) {
            throw BackupArchiveException(BackupFailureReason.NOT_ARCHIVE, "Archive is empty")
        }
        if (archive.size.toLong() > BackupLimits.MAX_ARCHIVE_BYTES) {
            throw BackupArchiveException(BackupFailureReason.TOO_LARGE, "Archive is too large")
        }
        val zipBytes = if (isEncrypted(archive)) {
            val normalized = passphrase?.takeIf { it.isNotEmpty() }
                ?: throw BackupArchiveException(
                    BackupFailureReason.ENCRYPTION_REQUIRED,
                    "Archive is encrypted",
                )
            decrypt(archive, normalized)
        } else {
            archive
        }
        if (zipBytes.size.toLong() > BackupLimits.MAX_ARCHIVE_BYTES) {
            throw BackupArchiveException(
                BackupFailureReason.TOO_LARGE,
                "Decrypted archive is too large",
            )
        }
        if (zipBytes.size < 4 ||
            zipBytes[0] != 'P'.code.toByte() ||
            zipBytes[1] != 'K'.code.toByte()
        ) {
            throw BackupArchiveException(
                BackupFailureReason.NOT_ARCHIVE,
                "Archive does not start with a ZIP signature",
            )
        }
        val entries = readZipEntries(zipBytes)
        val manifestBytes = entries[MANIFEST_PATH]
            ?: throw BackupArchiveException(
                BackupFailureReason.CORRUPT_MANIFEST,
                "Archive has no manifest",
            )
        val manifest = try {
            json.decodeFromString(BackupManifest.serializer(), manifestBytes.toString(Charsets.UTF_8))
        } catch (error: Exception) {
            throw BackupArchiveException(
                BackupFailureReason.CORRUPT_MANIFEST,
                "Manifest is not valid JSON",
                error,
            )
        }
        validateManifest(manifest, entries)
        val payloads = LinkedHashMap<BackupEntryKind, ByteArray>()
        for (entry in manifest.entries) {
            val bytes = entries[entry.path]
                ?: throw BackupArchiveException(
                    BackupFailureReason.CORRUPT_MANIFEST,
                    "Manifest entry is missing from the archive",
                )
            if (bytes.size.toLong() != entry.sizeBytes) {
                throw BackupArchiveException(
                    BackupFailureReason.CHECKSUM_MISMATCH,
                    "Entry size does not match the manifest",
                )
            }
            if (sha256(bytes) != entry.sha256) {
                throw BackupArchiveException(
                    BackupFailureReason.CHECKSUM_MISMATCH,
                    "Entry checksum does not match the manifest",
                )
            }
            payloads[entry.kind] = bytes
        }
        return BackupArchive(manifest = manifest, payloads = payloads)
    }

    private fun validateManifestForWrite(
        manifest: BackupManifest,
        payloads: Map<BackupEntryKind, ByteArray>,
    ) {
        if (manifest.formatVersion != BACKUP_FORMAT_VERSION) {
            throw BackupArchiveException(
                BackupFailureReason.UNSUPPORTED_VERSION,
                "Unsupported backup format version",
            )
        }
        val expectedKinds = BackupEntryKind.fromScope(manifest.scope)
        if (manifest.entries.size != expectedKinds.size ||
            manifest.entries.map { it.kind }.toSet() != expectedKinds.toSet() ||
            payloads.keys != expectedKinds.toSet()
        ) {
            throw BackupArchiveException(
                BackupFailureReason.MALFORMED_PAYLOAD,
                "Payloads do not match the backup scope",
            )
        }
        if (manifest.entries.size + 1 > BackupLimits.MAX_ENTRIES) {
            throw BackupArchiveException(
                BackupFailureReason.TOO_MANY_ENTRIES,
                "Too many archive entries",
            )
        }
        var total = 0L
        for (entry in manifest.entries) {
            if (entry.path != entry.kind.expectedPath || !isSafePath(entry.path)) {
                throw BackupArchiveException(
                    BackupFailureReason.UNSAFE_PATH,
                    "Manifest path is not allowed",
                )
            }
            val bytes = payloads.getValue(entry.kind)
            if (bytes.isEmpty() || bytes.size.toLong() > BackupLimits.MAX_ENTRY_BYTES) {
                throw BackupArchiveException(
                    BackupFailureReason.TOO_LARGE,
                    "Payload size is outside the supported range",
                )
            }
            if (entry.sizeBytes != bytes.size.toLong()) {
                throw BackupArchiveException(
                    BackupFailureReason.MALFORMED_PAYLOAD,
                    "Manifest size does not match the payload",
                )
            }
            if (!shaRegex.matches(entry.sha256) || entry.sha256 != sha256(bytes)) {
                throw BackupArchiveException(
                    BackupFailureReason.CHECKSUM_MISMATCH,
                    "Manifest checksum does not match the payload",
                )
            }
            total += bytes.size.toLong()
        }
        if (total > BackupLimits.MAX_TOTAL_BYTES) {
            throw BackupArchiveException(BackupFailureReason.TOO_LARGE, "Payloads are too large")
        }
    }

    private fun validateManifest(
        manifest: BackupManifest,
        entries: Map<String, ByteArray>,
    ) {
        if (manifest.formatVersion != BACKUP_FORMAT_VERSION) {
            throw BackupArchiveException(
                BackupFailureReason.UNSUPPORTED_VERSION,
                "Unsupported backup format version",
            )
        }
        if (manifest.createdAtEpochMillis < 0L || manifest.appVersionName.length > 120) {
            throw BackupArchiveException(
                BackupFailureReason.CORRUPT_MANIFEST,
                "Manifest metadata is invalid",
            )
        }
        val expectedKinds = BackupEntryKind.fromScope(manifest.scope)
        if (manifest.entries.size != expectedKinds.size) {
            throw BackupArchiveException(
                BackupFailureReason.CORRUPT_MANIFEST,
                "Manifest entry count does not match the scope",
            )
        }
        val seenKinds = HashSet<BackupEntryKind>()
        val seenPaths = HashSet<String>()
        var total = entries.getValue(MANIFEST_PATH).size.toLong()
        for (entry in manifest.entries) {
            if (entry.kind !in expectedKinds || !seenKinds.add(entry.kind)) {
                throw BackupArchiveException(
                    BackupFailureReason.CORRUPT_MANIFEST,
                    "Manifest entry kind is invalid",
                )
            }
            if (entry.path != entry.kind.expectedPath || !isSafePath(entry.path) ||
                !seenPaths.add(entry.path)
            ) {
                throw BackupArchiveException(
                    BackupFailureReason.UNSAFE_PATH,
                    "Manifest entry path is invalid",
                )
            }
            if (!shaRegex.matches(entry.sha256) ||
                entry.sizeBytes <= 0L ||
                entry.sizeBytes > BackupLimits.MAX_ENTRY_BYTES
            ) {
                throw BackupArchiveException(
                    BackupFailureReason.CORRUPT_MANIFEST,
                    "Manifest entry metadata is invalid",
                )
            }
            total += entry.sizeBytes
        }
        if (total > BackupLimits.MAX_TOTAL_BYTES) {
            throw BackupArchiveException(BackupFailureReason.TOO_LARGE, "Archive content is too large")
        }
        val expectedPaths = buildSet {
            add(MANIFEST_PATH)
            manifest.entries.forEach { add(it.path) }
        }
        if (entries.keys != expectedPaths) {
            throw BackupArchiveException(
                BackupFailureReason.CORRUPT_MANIFEST,
                "Archive contains entries that are not listed in the manifest",
            )
        }
    }

    private fun writeEntry(zip: ZipOutputStream, path: String, bytes: ByteArray) {
        if (!isSafePath(path)) {
            throw BackupArchiveException(BackupFailureReason.UNSAFE_PATH, "Entry path is unsafe")
        }
        zip.putNextEntry(ZipEntry(path))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun readZipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        var total = 0L
        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
                var count = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    count += 1
                    if (count > BackupLimits.MAX_ENTRIES) {
                        throw BackupArchiveException(
                            BackupFailureReason.TOO_MANY_ENTRIES,
                            "Archive has too many entries",
                        )
                    }
                    val name = entry.name
                    if (entry.isDirectory) {
                        zip.closeEntry()
                        continue
                    }
                    if (!isSafePath(name)) {
                        throw BackupArchiveException(
                            BackupFailureReason.UNSAFE_PATH,
                            "Archive entry path is unsafe",
                        )
                    }
                    if (entries.containsKey(name)) {
                        throw BackupArchiveException(
                            BackupFailureReason.CORRUPT_MANIFEST,
                            "Archive contains duplicate entry names",
                        )
                    }
                    val remaining = BackupLimits.MAX_TOTAL_BYTES - total
                    if (remaining <= 0L) {
                        throw BackupArchiveException(
                            BackupFailureReason.TOO_LARGE,
                            "Archive content is too large",
                        )
                    }
                    val perEntryLimit = if (name == MANIFEST_PATH) {
                        BackupLimits.MAX_MANIFEST_BYTES
                    } else {
                        BackupLimits.MAX_ENTRY_BYTES
                    }
                    val bytes = readBounded(zip, minOf(perEntryLimit, remaining))
                    total += bytes.size.toLong()
                    entries[name] = bytes
                    zip.closeEntry()
                }
            }
        } catch (error: BackupArchiveException) {
            throw error
        } catch (error: Exception) {
            throw BackupArchiveException(
                BackupFailureReason.NOT_ARCHIVE,
                "Archive is not a readable ZIP file",
                error,
            )
        }
        return entries
    }

    private fun readBounded(input: InputStream, limit: Long): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read.toLong()
            if (total > limit) {
                throw BackupArchiveException(
                    BackupFailureReason.TOO_LARGE,
                    "Archive entry exceeds the supported size",
                )
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun isSafePath(path: String): Boolean =
        path.length in 1..200 &&
            safePathRegex.matches(path) &&
            path.split('/').none { it == "." || it == ".." }

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val result = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val value = byte.toInt() and 0xff
            result.append(HEX[value ushr 4])
            result.append(HEX[value and 0x0f])
        }
        return result.toString()
    }

    private fun isEncrypted(archive: ByteArray): Boolean =
        archive.size >= MAGIC.size && MAGIC.indices.all { archive[it] == MAGIC[it] }

    private fun encrypt(plain: ByteArray, passphrase: String): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        return try {
            val key = deriveKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            val ciphertext = cipher.doFinal(plain)
            ByteArrayOutputStream().use { output ->
                output.write(MAGIC)
                output.write(CRYPTO_VERSION.toInt())
                output.write(salt.size)
                output.write(iv.size)
                output.write(salt)
                output.write(iv)
                output.write(ciphertext)
                output.toByteArray()
            }
        } catch (error: Exception) {
            throw BackupArchiveException(
                BackupFailureReason.UNKNOWN,
                "Could not encrypt the backup archive",
                error,
            )
        }
    }

    private fun decrypt(archive: ByteArray, passphrase: String): ByteArray {
        val headerLength = MAGIC.size + 3
        if (archive.size <= headerLength) {
            throw BackupArchiveException(
                BackupFailureReason.DECRYPTION_FAILED,
                "Encrypted archive is incomplete",
            )
        }
        val version = archive[MAGIC.size].toInt()
        val saltLength = archive[MAGIC.size + 1].toInt() and 0xff
        val ivLength = archive[MAGIC.size + 2].toInt() and 0xff
        if (version != CRYPTO_VERSION.toInt() ||
            saltLength != SALT_BYTES ||
            ivLength != IV_BYTES
        ) {
            throw BackupArchiveException(
                BackupFailureReason.DECRYPTION_FAILED,
                "Encrypted archive header is invalid",
            )
        }
        val saltStart = headerLength
        val ivStart = saltStart + saltLength
        val cipherStart = ivStart + ivLength
        if (cipherStart >= archive.size) {
            throw BackupArchiveException(
                BackupFailureReason.DECRYPTION_FAILED,
                "Encrypted archive is incomplete",
            )
        }
        val salt = archive.copyOfRange(saltStart, ivStart)
        val iv = archive.copyOfRange(ivStart, cipherStart)
        val ciphertext = archive.copyOfRange(cipherStart, archive.size)
        return try {
            val key = deriveKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (error: Exception) {
            throw BackupArchiveException(
                BackupFailureReason.DECRYPTION_FAILED,
                "Could not decrypt the backup archive",
                error,
            )
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(
            passphrase.toCharArray(),
            salt,
            PBKDF2_ITERATIONS,
            KEY_BITS,
        )
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } finally {
            spec.clearPassword()
        }
    }
}
