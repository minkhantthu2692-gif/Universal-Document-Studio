package com.universaldocumentstudio.app.domain.intake

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Copies a validated selection into immutable app-private storage and records it.
 *
 * The original is streamed once: leading bytes are inspected first, then the same stream is copied
 * with a hard byte limit while a SHA-256 digest is computed. User-supplied file names never become
 * path segments; stored files are named `original.<ext>` inside a generated id directory.
 */
class SourceIntakeService(
    private val sourcesRoot: File,
    private val sourceStore: SourceStore,
    private val policy: IntakePolicy = IntakePolicy(),
    private val validator: SourceValidator = SourceValidator(policy),
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun intake(source: IntakeSource): IntakeResult =
        withContext(ioDispatcher) { performIntake(source) }

    private suspend fun performIntake(source: IntakeSource): IntakeResult {
        if (!sourcesRoot.exists() && !sourcesRoot.mkdirs()) return IntakeResult.Failed()
        val incomingDir = File(sourcesRoot, INCOMING_DIR)
        if (!incomingDir.exists() && !incomingDir.mkdirs()) return IntakeResult.Failed()

        val id = idGenerator()
        val tempFile = File(incomingDir, "$id.part")
        val stream = try {
            source.openStream()
        } catch (error: Exception) {
            return IntakeResult.Failed(error)
        }

        return try {
            stream.use { input -> copyAndRegister(source, id, tempFile, input) }
        } catch (error: IOException) {
            tempFile.delete()
            IntakeResult.Failed(error)
        }
    }

    private suspend fun copyAndRegister(
        source: IntakeSource,
        id: String,
        tempFile: File,
        input: InputStream,
    ): IntakeResult {
        val header = readHeader(input, policy.signatureBytes)
        val validation = validator.validate(
            displayName = source.displayName,
            declaredMimeType = source.declaredMimeType,
            declaredSizeBytes = source.declaredSizeBytes,
            header = header,
        )
        if (validation is IntakeValidation.Rejected) {
            tempFile.delete()
            return IntakeResult.Rejected(validation.reason)
        }
        val accepted = validation as IntakeValidation.Accepted
        if (header.size.toLong() > policy.maxBytes) {
            tempFile.delete()
            return IntakeResult.Rejected(IntakeRejection.TOO_LARGE)
        }

        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(header)
        var totalBytes = header.size.toLong()
        var exceededLimit = false

        FileOutputStream(tempFile).use { output ->
            output.write(header)
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                totalBytes += read
                if (totalBytes > policy.maxBytes) {
                    exceededLimit = true
                    break
                }
                digest.update(buffer, 0, read)
                output.write(buffer, 0, read)
            }
        }

        if (exceededLimit) {
            tempFile.delete()
            return IntakeResult.Rejected(IntakeRejection.TOO_LARGE)
        }
        if (totalBytes <= 0L) {
            tempFile.delete()
            return IntakeResult.Rejected(IntakeRejection.EMPTY_FILE)
        }

        val sha256 = digest.digest().toHex()
        val sourceDir = File(sourcesRoot, id)
        if (!sourceDir.mkdirs()) {
            tempFile.delete()
            return IntakeResult.Failed()
        }
        val storedFileName = "$ORIGINAL_STEM.${accepted.extension}"
        val target = File(sourceDir, storedFileName)
        if (!moveFile(tempFile, target)) {
            sourceDir.deleteRecursively()
            tempFile.delete()
            return IntakeResult.Failed()
        }
        runCatching { target.setWritable(false, false) }
        runCatching { target.setReadOnly() }

        val registration = SourceRegistration(
            id = id,
            displayName = source.displayName.trim(),
            mimeType = accepted.mimeType,
            declaredMimeType = source.declaredMimeType,
            declaredMimeMatched = accepted.declaredMimeMatched,
            format = accepted.format,
            sizeBytes = totalBytes,
            sha256 = sha256,
            importedAtEpochMillis = clock(),
            storageRelativePath = "$id/$storedFileName",
            readOnly = true,
        )
        return try {
            sourceStore.add(registration)
            IntakeResult.Registered(registration)
        } catch (error: Exception) {
            sourceDir.deleteRecursively()
            IntakeResult.Failed(error)
        }
    }

    private fun readHeader(input: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(maxBytes)
        var offset = 0
        while (offset < maxBytes) {
            val read = input.read(buffer, offset, maxBytes - offset)
            if (read < 0) break
            offset += read
        }
        return if (offset == buffer.size) buffer else buffer.copyOf(offset)
    }

    private fun moveFile(source: File, target: File): Boolean = try {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        true
    } catch (atomicFailure: Exception) {
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (fallbackFailure: Exception) {
            source.renameTo(target)
        }
    }

    private fun ByteArray.toHex(): String {
        val digits = "0123456789abcdef"
        val builder = StringBuilder(size * 2)
        for (byte in this) {
            val value = byte.toInt() and 0xFF
            builder.append(digits[value ushr 4]).append(digits[value and 0x0F])
        }
        return builder.toString()
    }

    private companion object {
        const val INCOMING_DIR = ".incoming"
        const val ORIGINAL_STEM = "original"
    }
}
