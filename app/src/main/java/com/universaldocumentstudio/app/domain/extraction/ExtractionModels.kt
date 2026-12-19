package com.universaldocumentstudio.app.domain.extraction

import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.job.JobProgress
import com.universaldocumentstudio.app.domain.job.JobResult
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Job type key of a persisted document extraction run. */
object ExtractionJobType {
    const val DOCUMENT: String = "extract.document"
}

/** Stable stage keys reported through [JobProgress.stage]; the UI localizes them. */
object ExtractionStages {
    const val VALIDATING_SOURCE: String = "validating_source"
    const val EXTRACTING: String = "extracting"
    const val NORMALIZING: String = "normalizing"
    const val VALIDATING_OUTPUT: String = "validating_output"
    const val SAVING: String = "saving"
    const val COMPLETED: String = "completed"
}

/** Machine-readable failure codes carried in [JobResult] messages, never document text. */
object ExtractionJobMessages {
    const val PREFIX: String = "extraction:"
    const val INVALID_INPUT: String = "${PREFIX}INVALID_INPUT"

    fun failure(reason: ExtractionFailureReason): String = PREFIX + reason.name

    fun unsupported(reason: ExtractionUnsupportedReason): String = PREFIX + reason.name
}

/** Parses a pipeline failure code produced by [ExtractionJobMessages.failure]. */
fun extractionFailureReasonFromMessage(message: String?): ExtractionFailureReason? {
    val code = message?.takeIf { it.startsWith(ExtractionJobMessages.PREFIX) }
        ?.removePrefix(ExtractionJobMessages.PREFIX)
        ?: return null
    return ExtractionFailureReason.entries.firstOrNull { it.name == code }
}

/** Parses an unsupported-extraction code produced by [ExtractionJobMessages.unsupported]. */
fun extractionUnsupportedReasonFromMessage(message: String?): ExtractionUnsupportedReason? {
    val code = message?.takeIf { it.startsWith(ExtractionJobMessages.PREFIX) }
        ?.removePrefix(ExtractionJobMessages.PREFIX)
        ?: return null
    return ExtractionUnsupportedReason.entries.firstOrNull { it.name == code }
}

/** Storage layout of one extraction result under the app-private extraction root. */
object ExtractionStorageLayout {
    const val DOCUMENT_FILE: String = "document.ir.json"
    const val SUMMARY_FILE: String = "summary.json"
    const val TEMP_SUFFIX: String = ".tmp"
    const val PRESERVED_PARTS_DIR: String = "preserved-parts"
    const val EMBEDDED_ASSETS_DIR: String = "embedded-assets"

    fun documentFileNameFor(documentId: String): String = DOCUMENT_FILE

    fun documentRelativePath(documentId: String): String = "$documentId/$DOCUMENT_FILE"

    fun summaryRelativePath(documentId: String): String = "$documentId/$SUMMARY_FILE"
}

/** Validated document storage identifiers. */
object ExtractionDocumentIds {
    private val PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")

    fun isValid(value: String): Boolean = PATTERN.matches(value)

    fun newId(): String = "doc-${UUID.randomUUID()}"
}

/**
 * User-selected configuration of one extraction run.
 *
 * OCR packs are optional for formats with native text and required for image formats. Companion
 * packs are additional installed languages recognized alongside the primary one; the list is
 * bounded and must be distinct.
 */
data class ExtractionConfiguration(
    val sourceId: String,
    val primaryOcrPackId: String? = null,
    val companionOcrPackIds: List<String> = emptyList(),
) {
    init {
        require(sourceId.isNotBlank()) { "sourceId must not be blank" }
        require(sourceId.length <= MAX_SOURCE_ID_LENGTH) {
            "sourceId must be at most $MAX_SOURCE_ID_LENGTH characters"
        }
        primaryOcrPackId?.let(::requirePackId)
        companionOcrPackIds.forEach(::requirePackId)
        require(companionOcrPackIds.size <= MAX_COMPANION_PACKS) {
            "at most $MAX_COMPANION_PACKS companion OCR packs are supported"
        }
        require(companionOcrPackIds.distinct().size == companionOcrPackIds.size) {
            "companion OCR packs must not contain duplicates"
        }
        require(primaryOcrPackId == null || primaryOcrPackId !in companionOcrPackIds) {
            "the primary OCR pack must not also be a companion"
        }
    }

    companion object {
        const val MAX_SOURCE_ID_LENGTH: Int = 128
        const val MAX_COMPANION_PACKS: Int = 3

        private fun requirePackId(value: String) {
            require(runCatching { OcrPackId(value) }.isSuccess) { "OCR pack id is invalid" }
        }
    }
}

/** How the current app can extract a source format. */
enum class ExtractionCapability {
    NATIVE_TEXT,
    OCR,
    UNSUPPORTED,
}

data class ExtractionCapabilities(
    val format: SourceFormat,
    val capability: ExtractionCapability,
) {
    val isSupported: Boolean get() = capability != ExtractionCapability.UNSUPPORTED

    val requiresOcrPack: Boolean get() = capability == ExtractionCapability.OCR
}

/** Capability mapping for every intake source format; no format is silently treated as empty. */
fun extractionCapabilitiesFor(format: SourceFormat): ExtractionCapabilities =
    ExtractionCapabilities(
        format = format,
        capability = when (format) {
            SourceFormat.PDF,
            SourceFormat.DOCX,
            SourceFormat.PPTX,
            -> ExtractionCapability.NATIVE_TEXT

            SourceFormat.PNG,
            SourceFormat.JPEG,
            SourceFormat.WEBP,
            -> ExtractionCapability.OCR

            SourceFormat.TIFF,
            SourceFormat.TEXT,
            SourceFormat.UNKNOWN,
            -> ExtractionCapability.UNSUPPORTED
        },
    )

/** Stable reasons extraction is not supported for the selected source or configuration. */
enum class ExtractionUnsupportedReason {
    FORMAT_NOT_SUPPORTED,
    PDF_TEXT_UNAVAILABLE,
    OCR_PACK_REQUIRED,
    OCR_PACK_NOT_INSTALLED,
    OCR_PACK_CORRUPTED,
    OCR_ENGINE_UNAVAILABLE,
    OCR_LANGUAGE_NOT_SUPPORTED,
}

/** Stable failure reasons; they never carry document text or sensitive engine messages. */
enum class ExtractionFailureReason {
    SOURCE_NOT_FOUND,
    SOURCE_UNREADABLE,
    SOURCE_TOO_LARGE,
    CORRUPT_OR_UNSAFE_SOURCE,
    PASSWORD_REQUIRED,
    INVALID_OUTPUT,
    OUTPUT_TOO_LARGE,
    IO_ERROR,
    UNKNOWN,
}

/**
 * Persisted summary of one successful extraction.
 *
 * [outputRelativePath] is relative to the extraction result root and always points at the stored
 * Document IR JSON for this result. Counts are reported evidence, not reconstructed content.
 */
@Serializable
data class ExtractionSummary(
    val documentId: String,
    val sourceId: String,
    val displayName: String,
    val sourceFormat: String,
    val pageCount: Int,
    val elementCount: Int,
    val extractionMethod: String,
    val outputRelativePath: String,
    val noticeCount: Int = 0,
    val unsupportedFeatureCount: Int = 0,
    val completedAtEpochMillis: Long,
) {
    init {
        require(ExtractionDocumentIds.isValid(documentId)) { "documentId is invalid" }
        require(sourceId.isNotBlank()) { "sourceId must not be blank" }
        require(displayName.isNotBlank()) { "displayName must not be blank" }
        require(pageCount >= 0) { "pageCount must not be negative" }
        require(elementCount >= 0) { "elementCount must not be negative" }
        require(noticeCount >= 0) { "noticeCount must not be negative" }
        require(unsupportedFeatureCount >= 0) { "unsupportedFeatureCount must not be negative" }
        require(completedAtEpochMillis >= 0L) { "completedAtEpochMillis must not be negative" }
        require(outputRelativePath == ExtractionStorageLayout.documentRelativePath(documentId)) {
            "outputRelativePath must match the extraction storage layout"
        }
    }
}

/** Typed result of one pipeline invocation. */
sealed interface ExtractionOutcome {
    data class Success(val summary: ExtractionSummary) : ExtractionOutcome

    data class Unsupported(
        val reason: ExtractionUnsupportedReason,
        val detail: String? = null,
    ) : ExtractionOutcome

    data class Failure(
        val reason: ExtractionFailureReason,
        val detail: String? = null,
    ) : ExtractionOutcome
}

class ExtractionStoreException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** Persistence contract for validated extraction summaries and Document IR JSON. */
interface ExtractionResultStore {
    /**
     * Stores [documentIrJson] and [summary] atomically per result directory.
     *
     * @throws ExtractionStoreException when the summary is inconsistent or writing fails.
     */
    suspend fun save(summary: ExtractionSummary, documentIrJson: String): ExtractionSummary

    /** Returns the newest readable summary for [sourceId], or null when none exists. */
    suspend fun latestForSource(sourceId: String): ExtractionSummary?
}

/** Extraction pipeline producing a persisted, validated result per configuration. */
interface DocumentExtractionPipeline {
    suspend fun extract(
        configuration: ExtractionConfiguration,
        onProgress: suspend (JobProgress) -> Unit = {},
    ): ExtractionOutcome
}

/** Encodes and decodes the bounded WorkManager job input for extraction. */
object ExtractionJobInputCodec {
    private const val KEY_SOURCE_ID = "sourceId"
    private const val KEY_PRIMARY_PACK = "primaryOcrPackId"
    private const val KEY_COMPANION_PACKS = "companionOcrPackIds"
    private const val LIST_SEPARATOR = ","

    private val KNOWN_KEYS = setOf(KEY_SOURCE_ID, KEY_PRIMARY_PACK, KEY_COMPANION_PACKS)

    fun encode(configuration: ExtractionConfiguration): Map<String, String> = buildMap {
        put(KEY_SOURCE_ID, configuration.sourceId)
        configuration.primaryOcrPackId?.let { put(KEY_PRIMARY_PACK, it) }
        if (configuration.companionOcrPackIds.isNotEmpty()) {
            put(KEY_COMPANION_PACKS, configuration.companionOcrPackIds.joinToString(LIST_SEPARATOR))
        }
    }

    fun decode(input: Map<String, String>): ExtractionConfiguration? {
        if (input.isEmpty() || !KNOWN_KEYS.containsAll(input.keys)) return null
        val sourceId = input[KEY_SOURCE_ID]?.takeIf { it.isNotBlank() } ?: return null
        val companionRaw = input[KEY_COMPANION_PACKS]
        val companions = if (companionRaw == null) {
            emptyList()
        } else {
            if (companionRaw.isEmpty()) return null
            companionRaw.split(LIST_SEPARATOR)
        }
        return runCatching {
            ExtractionConfiguration(
                sourceId = sourceId,
                primaryOcrPackId = input[KEY_PRIMARY_PACK],
                companionOcrPackIds = companions,
            )
        }.getOrNull()
    }
}

/** JSON configuration for persisted extraction summaries. */
val ExtractionSummaryJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}
