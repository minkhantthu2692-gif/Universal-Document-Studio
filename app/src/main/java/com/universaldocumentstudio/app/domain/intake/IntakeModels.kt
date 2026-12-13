package com.universaldocumentstudio.app.domain.intake

import java.io.InputStream
import kotlinx.serialization.Serializable

/**
 * Immutable constraints applied before a selected document is copied into app storage.
 */
data class IntakePolicy(
    val maxBytes: Long = DEFAULT_MAX_BYTES,
    val signatureBytes: Int = DEFAULT_SIGNATURE_BYTES,
    val allowedFormats: Set<SourceFormat> = DEFAULT_ALLOWED_FORMATS,
) {
    init {
        require(maxBytes > 0) { "maxBytes must be positive" }
        require(signatureBytes > 0) { "signatureBytes must be positive" }
    }

    fun allows(format: SourceFormat): Boolean =
        format != SourceFormat.UNKNOWN && format in allowedFormats

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 200L * 1024 * 1024
        const val DEFAULT_SIGNATURE_BYTES: Int = 1024

        val DEFAULT_ALLOWED_FORMATS: Set<SourceFormat> = setOf(
            SourceFormat.PDF,
            SourceFormat.DOCX,
            SourceFormat.PPTX,
            SourceFormat.PNG,
            SourceFormat.JPEG,
            SourceFormat.WEBP,
            SourceFormat.TIFF,
            SourceFormat.TEXT,
        )
    }
}

/**
 * A user-selected document that has not been validated or stored yet.
 *
 * [openStream] is invoked on an IO dispatcher and must return a fresh stream for the selected URI.
 */
class IntakeSource(
    val displayName: String,
    val declaredMimeType: String?,
    val declaredSizeBytes: Long?,
    val openStream: () -> InputStream,
)

enum class IntakeRejection {
    INVALID_NAME,
    EMPTY_FILE,
    TOO_LARGE,
    UNSUPPORTED_FORMAT,
    SIGNATURE_MISMATCH,
}

sealed interface IntakeValidation {
    data class Accepted(
        val format: SourceFormat,
        val mimeType: String,
        val extension: String,
        val declaredMimeMatched: Boolean,
    ) : IntakeValidation

    data class Rejected(val reason: IntakeRejection) : IntakeValidation
}

sealed interface IntakeResult {
    data class Registered(val source: SourceRegistration) : IntakeResult
    data class Rejected(val reason: IntakeRejection) : IntakeResult
    data class Failed(val cause: Throwable? = null) : IntakeResult
}

/**
 * Registry entry for an immutable source copy.
 *
 * [storageRelativePath] is relative to the app-private sources root and never contains user-supplied
 * path segments.
 */
@Serializable
data class SourceRegistration(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val declaredMimeType: String? = null,
    val declaredMimeMatched: Boolean = true,
    val format: SourceFormat,
    val sizeBytes: Long,
    val sha256: String,
    val importedAtEpochMillis: Long,
    val storageRelativePath: String,
    val readOnly: Boolean = true,
)

class SourceStoreException(message: String, cause: Throwable? = null) : Exception(message, cause)

interface SourceStore {
    suspend fun list(): List<SourceRegistration>
    suspend fun find(id: String): SourceRegistration?
    suspend fun add(registration: SourceRegistration)
}
