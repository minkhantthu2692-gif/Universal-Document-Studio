package com.universaldocumentstudio.app.data.fonts

import com.universaldocumentstudio.app.domain.fonts.FontDescriptor
import com.universaldocumentstudio.app.domain.fonts.FontFormat
import com.universaldocumentstudio.app.domain.fonts.FontImportFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontImportResult
import com.universaldocumentstudio.app.domain.fonts.FontInspection
import com.universaldocumentstudio.app.domain.fonts.FontInspectionFailure
import com.universaldocumentstudio.app.domain.fonts.FontLimits
import com.universaldocumentstudio.app.domain.fonts.FontMetadata
import com.universaldocumentstudio.app.domain.fonts.FontRemoveFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontRemoveResult
import com.universaldocumentstudio.app.domain.fonts.FontSource
import com.universaldocumentstudio.app.domain.fonts.SfntFontInspector
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FontLibrarySnapshot(
    val fonts: List<FontDescriptor>,
    val skippedFiles: Int,
)

class ImportedFontLibrary(
    private val directory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val inspect: (ByteArray) -> FontInspection = SfntFontInspector::inspect,
    private val maxImportedFonts: Int = FontLimits.MAX_IMPORTED_FONTS,
    private val maxFontBytes: Int = FontLimits.MAX_FONT_BYTES,
) {
    suspend fun list(): FontLibrarySnapshot = withContext(ioDispatcher) {
        val canonicalDirectory = directory.canonicalFile
        if (canonicalDirectory.exists() && !canonicalDirectory.isDirectory) {
            throw IOException("Imported font path is not a directory")
        }
        val files = canonicalDirectory.listFiles()
            ?: return@withContext if (canonicalDirectory.exists()) {
                throw IOException("Imported font directory is unreadable")
            } else {
                FontLibrarySnapshot(emptyList(), skippedFiles = 0)
            }
        var skipped = 0
        val fonts = mutableListOf<FontDescriptor>()
        files.sortedBy { it.name }.forEach { file ->
            if (!isImportedFilename(file.name)) return@forEach
            if (!isRegularFileInside(file, canonicalDirectory)) {
                skipped += 1
                return@forEach
            }
            val bytes = readExistingFont(file) ?: run {
                skipped += 1
                return@forEach
            }
            val expectedHash = file.name.substringBefore('.')
            if (sha256(bytes) != expectedHash) {
                skipped += 1
                return@forEach
            }
            when (val inspection = inspect(bytes)) {
                is FontInspection.Success -> {
                    val metadata = inspection.metadata
                    fonts += metadata.toImportedDescriptor("$IMPORTED_ID_PREFIX${file.name}")
                }
                is FontInspection.Failure -> skipped += 1
            }
        }
        FontLibrarySnapshot(fonts, skipped)
    }

    suspend fun importStream(openStream: () -> InputStream?): FontImportResult =
        withContext(ioDispatcher) {
            if (!directory.exists() && !directory.mkdirs()) {
                return@withContext FontImportResult.Failure(FontImportFailureReason.STORAGE_ERROR)
            }
            val canonicalDirectory = directory.canonicalFile
            if (!canonicalDirectory.isDirectory) {
                return@withContext FontImportResult.Failure(FontImportFailureReason.STORAGE_ERROR)
            }
            val bytes = when (val read = readBounded(openStream)) {
                is BoundedRead.Success -> read.bytes
                is BoundedRead.Failure -> {
                    return@withContext FontImportResult.Failure(read.reason)
                }
            }
            val inspection = when (val result = inspect(bytes)) {
                is FontInspection.Success -> result.metadata
                is FontInspection.Failure -> {
                    val reason = when (result.reason) {
                        FontInspectionFailure.EMPTY -> FontImportFailureReason.EMPTY_FILE
                        FontInspectionFailure.TOO_LARGE -> FontImportFailureReason.TOO_LARGE
                        FontInspectionFailure.UNSUPPORTED_FORMAT ->
                            FontImportFailureReason.UNSUPPORTED_FORMAT
                        FontInspectionFailure.INVALID_FONT -> FontImportFailureReason.INVALID_FONT
                    }
                    return@withContext FontImportResult.Failure(reason)
                }
            }
            val extension = when (inspection.format) {
                FontFormat.TTF -> "ttf"
                FontFormat.OTF -> "otf"
                FontFormat.UNKNOWN -> {
                    return@withContext FontImportResult.Failure(FontImportFailureReason.UNSUPPORTED_FORMAT)
                }
            }
            val hash = sha256(bytes)
            val filename = "$hash.$extension"
            val target = File(canonicalDirectory, filename)
            val descriptor = inspection.toImportedDescriptor("$IMPORTED_ID_PREFIX$filename")
            if (target.exists()) {
                return@withContext FontImportResult.Success(descriptor, alreadyImported = true)
            }
            val existingCount = canonicalDirectory.listFiles()
                ?.count { isImportedFilename(it.name) } ?: 0
            if (existingCount >= maxImportedFonts) {
                return@withContext FontImportResult.Failure(FontImportFailureReason.LIMIT_REACHED)
            }
            val temp = try {
                File.createTempFile(".font-import-", ".tmp", canonicalDirectory)
            } catch (_: IOException) {
                return@withContext FontImportResult.Failure(FontImportFailureReason.STORAGE_ERROR)
            }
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
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(
                        temp.toPath(),
                        target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } catch (_: FileAlreadyExistsException) {
                    temp.delete()
                    return@withContext FontImportResult.Success(descriptor, alreadyImported = true)
                }
                FontImportResult.Success(descriptor, alreadyImported = false)
            } catch (_: IOException) {
                temp.delete()
                FontImportResult.Failure(FontImportFailureReason.STORAGE_ERROR)
            }
        }

    suspend fun remove(fontId: String): FontRemoveResult = withContext(ioDispatcher) {
        if (!fontId.startsWith(IMPORTED_ID_PREFIX)) {
            return@withContext FontRemoveResult.Failure(FontRemoveFailureReason.NOT_REMOVABLE)
        }
        val filename = fontId.removePrefix(IMPORTED_ID_PREFIX)
        if (!isImportedFilename(filename)) {
            return@withContext FontRemoveResult.Failure(FontRemoveFailureReason.NOT_REMOVABLE)
        }
        val canonicalDirectory = directory.canonicalFile
        val target = File(canonicalDirectory, filename)
        if (!isRegularFileInside(target, canonicalDirectory)) {
            return@withContext if (target.exists()) {
                FontRemoveResult.Failure(FontRemoveFailureReason.STORAGE_ERROR)
            } else {
                FontRemoveResult.Success
            }
        }
        try {
            if (target.delete() || !target.exists()) {
                FontRemoveResult.Success
            } else {
                FontRemoveResult.Failure(FontRemoveFailureReason.STORAGE_ERROR)
            }
        } catch (_: SecurityException) {
            FontRemoveResult.Failure(FontRemoveFailureReason.STORAGE_ERROR)
        }
    }

    private fun readBounded(openStream: () -> InputStream?): BoundedRead {
        val stream = try {
            openStream()
        } catch (_: IOException) {
            return BoundedRead.Failure(FontImportFailureReason.UNREADABLE)
        } catch (_: SecurityException) {
            return BoundedRead.Failure(FontImportFailureReason.UNREADABLE)
        } catch (_: IllegalArgumentException) {
            return BoundedRead.Failure(FontImportFailureReason.UNREADABLE)
        } ?: return BoundedRead.Failure(FontImportFailureReason.UNREADABLE)
        return try {
            stream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8_192)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    total += read
                    if (total > maxFontBytes || total > SfntFontInspector.MAX_FONT_BYTES) {
                        return BoundedRead.Failure(FontImportFailureReason.TOO_LARGE)
                    }
                    output.write(buffer, 0, read)
                }
                if (total == 0) {
                    BoundedRead.Failure(FontImportFailureReason.EMPTY_FILE)
                } else {
                    BoundedRead.Success(output.toByteArray())
                }
            }
        } catch (_: IOException) {
            BoundedRead.Failure(FontImportFailureReason.UNREADABLE)
        } catch (_: SecurityException) {
            BoundedRead.Failure(FontImportFailureReason.UNREADABLE)
        }
    }

    private fun readExistingFont(file: File): ByteArray? {
        return try {
            val length = file.length()
            if (length <= 0L || length > minOf(maxFontBytes, SfntFontInspector.MAX_FONT_BYTES).toLong()) {
                return null
            }
            val bytes = file.readBytes()
            bytes.takeIf { it.isNotEmpty() && it.size <= maxFontBytes }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun isRegularFileInside(file: File, canonicalDirectory: File): Boolean =
        try {
            file.isFile && file.canonicalFile.parentFile == canonicalDirectory
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }

    private fun isImportedFilename(name: String): Boolean = IMPORTED_FILENAME.matches(name)

    private fun FontMetadata.toImportedDescriptor(id: String): FontDescriptor = FontDescriptor(
        id = id,
        displayName = displayName.take(FontDescriptor.MAX_DISPLAY_NAME_LENGTH),
        familyName = familyName,
        styleName = styleName,
        version = version,
        manufacturer = manufacturer,
        designer = designer,
        source = FontSource.IMPORTED,
        format = format,
        weight = weight,
        italic = italic,
        latinCoverage = latinCoverage,
        myanmarCoverage = myanmarCoverage,
        license = license,
        embeddingPermission = embeddingPermission,
        canRemove = true,
    )

    private sealed interface BoundedRead {
        data class Success(val bytes: ByteArray) : BoundedRead

        data class Failure(val reason: FontImportFailureReason) : BoundedRead
    }

    companion object {
        const val IMPORTED_ID_PREFIX = "imported:"
        private val IMPORTED_FILENAME = Regex("^[0-9a-f]{64}\\.(ttf|otf)$")

        fun sha256(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val builder = StringBuilder(digest.size * 2)
            digest.forEach { byte ->
                val value = byte.toInt() and 0xFF
                builder.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
            }
            return builder.toString()
        }

        private const val HEX = "0123456789abcdef"
    }
}
