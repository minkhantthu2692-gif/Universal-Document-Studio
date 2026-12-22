package com.universaldocumentstudio.app.data.backup

import com.universaldocumentstudio.app.domain.backup.BACKUP_FORMAT_VERSION
import com.universaldocumentstudio.app.domain.backup.BackupEntryKind
import com.universaldocumentstudio.app.domain.backup.BackupFailureReason
import com.universaldocumentstudio.app.domain.backup.BackupLimits
import com.universaldocumentstudio.app.domain.backup.BackupManifest
import com.universaldocumentstudio.app.domain.backup.BackupManifestEntry
import com.universaldocumentstudio.app.domain.backup.BackupScope
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupArchiveFormatTest {
    private val json = Json {
        encodeDefaults = true
        explicitNulls = false
    }

    @Test
    fun `full unencrypted archive round trips manifest and payloads`() {
        val settingsBytes = """{"version":1,"settings":{"themeMode":"dark"}}""".encodeToByteArray()
        val projectsBytes = """{"version":1,"projects":[]}""".encodeToByteArray()
        val manifest = manifest(
            scope = BackupScope.FULL,
            entries = listOf(
                entry(BackupEntryKind.SETTINGS, settingsBytes),
                entry(BackupEntryKind.PROJECTS, projectsBytes),
            ),
        )

        val archive = BackupArchiveFormat.write(
            manifest = manifest,
            payloads = mapOf(
                BackupEntryKind.SETTINGS to settingsBytes,
                BackupEntryKind.PROJECTS to projectsBytes,
            ),
            passphrase = null,
        )
        val parsed = BackupArchiveFormat.read(archive, passphrase = null)

        assertEquals(manifest, parsed.manifest)
        assertArrayEquals(settingsBytes, parsed.payloads.getValue(BackupEntryKind.SETTINGS))
        assertArrayEquals(projectsBytes, parsed.payloads.getValue(BackupEntryKind.PROJECTS))
    }

    @Test
    fun `encrypted archive requires the correct passphrase and hides zip contents`() {
        val settingsBytes = """{"version":1,"settings":{"themeMode":"light"}}""".encodeToByteArray()
        val manifest = manifest(
            scope = BackupScope.SETTINGS,
            entries = listOf(entry(BackupEntryKind.SETTINGS, settingsBytes)),
        )

        val archive = BackupArchiveFormat.write(
            manifest = manifest,
            payloads = mapOf(BackupEntryKind.SETTINGS to settingsBytes),
            passphrase = "correct horse battery",
        )

        val magic = "UDSB1".encodeToByteArray()
        assertTrue(archive.size > magic.size && magic.indices.all { archive[it] == magic[it] })
        assertFalse(String(archive, Charsets.ISO_8859_1).contains("manifest.json"))
        assertFailure(BackupFailureReason.ENCRYPTION_REQUIRED) {
            BackupArchiveFormat.read(archive, passphrase = null)
        }
        assertFailure(BackupFailureReason.DECRYPTION_FAILED) {
            BackupArchiveFormat.read(archive, passphrase = "wrong passphrase")
        }

        val parsed = BackupArchiveFormat.read(archive, passphrase = "correct horse battery")
        assertEquals(manifest, parsed.manifest)
        assertArrayEquals(settingsBytes, parsed.payloads.getValue(BackupEntryKind.SETTINGS))
    }

    @Test
    fun `tampered encrypted ciphertext fails authentication`() {
        val settingsBytes = """{"version":1,"settings":{"themeMode":"dark"}}""".encodeToByteArray()
        val manifest = manifest(
            scope = BackupScope.SETTINGS,
            entries = listOf(entry(BackupEntryKind.SETTINGS, settingsBytes)),
        )
        val archive = BackupArchiveFormat.write(
            manifest = manifest,
            payloads = mapOf(BackupEntryKind.SETTINGS to settingsBytes),
            passphrase = "correct horse battery",
        )
        val tampered = archive.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0x01).toByte()

        assertFailure(BackupFailureReason.DECRYPTION_FAILED) {
            BackupArchiveFormat.read(tampered, passphrase = "correct horse battery")
        }
    }

    @Test
    fun `write rejects invalid passphrases and unsupported versions`() {
        val settingsBytes = """{"version":1,"settings":{}}""".encodeToByteArray()
        val manifest = manifest(
            scope = BackupScope.SETTINGS,
            entries = listOf(entry(BackupEntryKind.SETTINGS, settingsBytes)),
        )

        assertFailure(BackupFailureReason.INVALID_PASSPHRASE) {
            BackupArchiveFormat.write(
                manifest,
                mapOf(BackupEntryKind.SETTINGS to settingsBytes),
                passphrase = "short",
            )
        }
        assertFailure(BackupFailureReason.UNSUPPORTED_VERSION) {
            BackupArchiveFormat.write(
                manifest.copy(formatVersion = BACKUP_FORMAT_VERSION + 1),
                mapOf(BackupEntryKind.SETTINGS to settingsBytes),
                passphrase = null,
            )
        }
        assertFailure(BackupFailureReason.MALFORMED_PAYLOAD) {
            BackupArchiveFormat.write(
                manifest,
                emptyMap(),
                passphrase = null,
            )
        }
        assertFailure(BackupFailureReason.UNSAFE_PATH) {
            BackupArchiveFormat.write(
                manifest.copy(
                    entries = listOf(
                        entry(BackupEntryKind.SETTINGS, settingsBytes).copy(path = "../settings.json"),
                    ),
                ),
                mapOf(BackupEntryKind.SETTINGS to settingsBytes),
                passphrase = null,
            )
        }
    }

    @Test
    fun `empty and non zip input is rejected as not an archive`() {
        assertFailure(BackupFailureReason.NOT_ARCHIVE) {
            BackupArchiveFormat.read(ByteArray(0), passphrase = null)
        }
        assertFailure(BackupFailureReason.NOT_ARCHIVE) {
            BackupArchiveFormat.read("not a backup".encodeToByteArray(), passphrase = null)
        }
    }

    @Test
    fun `tampered payload fails checksum verification`() {
        val original = """{"version":1,"settings":{"a":1}}""".encodeToByteArray()
        val modified = """{"version":1,"settings":{"a":2}}""".encodeToByteArray()
        val manifest = manifest(
            scope = BackupScope.SETTINGS,
            entries = listOf(entry(BackupEntryKind.SETTINGS, original)),
        )
        val zip = zipOf(
            manifestJson(manifest),
            BackupEntryKind.SETTINGS.expectedPath to modified,
        )

        assertFailure(BackupFailureReason.CHECKSUM_MISMATCH) {
            BackupArchiveFormat.read(zip, passphrase = null)
        }
    }

    @Test
    fun `manifest path traversal and unlisted entries are rejected`() {
        val bytes = """{"version":1,"settings":{}}""".encodeToByteArray()
        val unsafeManifest = manifest(
            scope = BackupScope.SETTINGS,
            entries = listOf(
                entry(BackupEntryKind.SETTINGS, bytes).copy(path = "../settings.json"),
            ),
        )
        val unsafeZip = zipOf(
            manifestJson(unsafeManifest),
            "../settings.json" to bytes,
        )
        assertFailure(BackupFailureReason.UNSAFE_PATH) {
            BackupArchiveFormat.read(unsafeZip, passphrase = null)
        }

        val validManifest = manifest(
            scope = BackupScope.SETTINGS,
            entries = listOf(entry(BackupEntryKind.SETTINGS, bytes)),
        )
        val extraZip = zipOf(
            manifestJson(validManifest),
            BackupEntryKind.SETTINGS.expectedPath to bytes,
            "extra.json" to """{"extra":true}""".encodeToByteArray(),
        )
        assertFailure(BackupFailureReason.CORRUPT_MANIFEST) {
            BackupArchiveFormat.read(extraZip, passphrase = null)
        }
    }

    @Test
    fun `unsupported manifest version and corrupt manifest are rejected`() {
        val bytes = """{"version":1,"settings":{}}""".encodeToByteArray()
        val manifest = manifest(
            scope = BackupScope.SETTINGS,
            entries = listOf(entry(BackupEntryKind.SETTINGS, bytes)),
        )
        val futureZip = zipOf(
            manifestJson(manifest.copy(formatVersion = BACKUP_FORMAT_VERSION + 1)),
            BackupEntryKind.SETTINGS.expectedPath to bytes,
        )
        assertFailure(BackupFailureReason.UNSUPPORTED_VERSION) {
            BackupArchiveFormat.read(futureZip, passphrase = null)
        }

        val corruptZip = zipOf("not json".encodeToByteArray())
        assertFailure(BackupFailureReason.CORRUPT_MANIFEST) {
            BackupArchiveFormat.read(corruptZip, passphrase = null)
        }
    }

    @Test
    fun `archive entry count and decompressed size are bounded`() {
        val tooMany = zipOf(
            *Array(BackupLimits.MAX_ENTRIES + 1) { index ->
                "entry-$index.bin" to ByteArray(0)
            },
        )
        assertFailure(BackupFailureReason.TOO_MANY_ENTRIES) {
            BackupArchiveFormat.read(tooMany, passphrase = null)
        }

        val bytes = """{"version":1,"settings":{}}""".encodeToByteArray()
        val manifest = manifest(
            scope = BackupScope.SETTINGS,
            entries = listOf(entry(BackupEntryKind.SETTINGS, bytes)),
        )
        val oversizedEntry = ByteArray((BackupLimits.MAX_ENTRY_BYTES + 1).toInt())
        val bomb = zipOf(
            manifestJson(manifest),
            BackupEntryKind.SETTINGS.expectedPath to oversizedEntry,
        )
        assertFailure(BackupFailureReason.TOO_LARGE) {
            BackupArchiveFormat.read(bomb, passphrase = null)
        }
    }

    @Test
    fun `rebuilding zip entries preserves payloads for tamper checks`() {
        val bytes = """{"version":1,"settings":{"a":1}}""".encodeToByteArray()
        val manifest = manifest(
            scope = BackupScope.SETTINGS,
            entries = listOf(entry(BackupEntryKind.SETTINGS, bytes)),
        )
        val zip = zipOf(manifestJson(manifest), BackupEntryKind.SETTINGS.expectedPath to bytes)
        val entries = readZip(zip)
        assertArrayEquals(bytes, entries.getValue(BackupEntryKind.SETTINGS.expectedPath))
    }

    private fun manifest(
        scope: BackupScope,
        entries: List<BackupManifestEntry>,
    ): BackupManifest = BackupManifest(
        formatVersion = BACKUP_FORMAT_VERSION,
        scope = scope,
        createdAtEpochMillis = 1_700_000_000_000L,
        appVersionName = "0.1.0",
        entries = entries,
    )

    private fun entry(kind: BackupEntryKind, bytes: ByteArray): BackupManifestEntry =
        BackupManifestEntry(
            path = kind.expectedPath,
            kind = kind,
            sizeBytes = bytes.size.toLong(),
            sha256 = sha256Hex(bytes),
        )

    private fun manifestJson(manifest: BackupManifest): ByteArray =
        json.encodeToString(BackupManifest.serializer(), manifest).encodeToByteArray()

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return buffer.toByteArray()
    }

    private fun zipOf(manifestBytes: ByteArray, vararg entries: Pair<String, ByteArray>): ByteArray =
        zipOf(*arrayOf(BackupArchiveFormat.MANIFEST_PATH to manifestBytes, *entries))

    private fun readZip(zipBytes: ByteArray): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                result[entry.name] = zip.readBytes()
                zip.closeEntry()
            }
        }
        return result
    }

    private fun assertFailure(
        expected: BackupFailureReason,
        block: () -> Unit,
    ) {
        val error = runCatching(block).exceptionOrNull()
        assertTrue("Expected BackupArchiveException, got $error", error is BackupArchiveException)
        assertEquals(expected, (error as BackupArchiveException).reason)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it)
        }
}
