package com.universaldocumentstudio.app.data.job

import androidx.work.Data
import com.universaldocumentstudio.app.domain.job.JobFailureReason
import com.universaldocumentstudio.app.domain.job.JobHandler
import com.universaldocumentstudio.app.domain.job.JobId
import com.universaldocumentstudio.app.domain.job.JobProgress
import com.universaldocumentstudio.app.domain.job.JobSpec
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-wide registry of job handlers.
 *
 * WorkManager instantiates [JobWorker] reflectively, so the default worker factory cannot receive
 * constructor dependencies. Until dependency injection is introduced, handlers are registered here by
 * the module that owns them. Lookup happens when an attempt starts, so a handler registered later
 * still applies to already-enqueued jobs.
 *
 * The registry is thread-safe and holds no document data. [clear] exists for tests and for a future
 * teardown when the application graph owns the registry.
 */
object JobHandlers {
    private val handlers = ConcurrentHashMap<String, JobHandler>()

    fun register(type: String, handler: JobHandler) {
        require(type.isNotBlank()) { "Handler type must not be blank" }
        require(type.length <= JobSpec.MAX_TYPE_LENGTH) {
            "Handler type must be at most ${JobSpec.MAX_TYPE_LENGTH} characters"
        }
        handlers[type] = handler
    }

    fun unregister(type: String): Boolean = handlers.remove(type) != null

    fun handlerFor(type: String): JobHandler? = handlers[type]

    fun registeredTypes(): Set<String> = handlers.keys.toSet()

    fun clear() = handlers.clear()
}

/**
 * Tag scheme used to find jobs through WorkManager.
 *
 * Every request carries [BASE]; the per-job tag keeps observation scoped to one request even after
 * WorkManager prunes older records.
 */
internal object JobTags {
    const val BASE: String = "uds.job"
    private const val ID_PREFIX: String = "uds.job.id:"

    fun forId(jobId: JobId): String = ID_PREFIX + jobId.value

    fun jobIdFrom(tags: Set<String>): JobId? {
        val raw = tags.firstOrNull { it.startsWith(ID_PREFIX) }?.removePrefix(ID_PREFIX)
        if (raw.isNullOrBlank()) return null
        return runCatching { JobId(raw) }.getOrNull()
    }
}

/** Stable keys for WorkManager input, progress and output data. */
internal object JobData {
    private const val INPUT_TYPE = "uds.job.type"
    private const val INPUT_JOB_ID = "uds.job.id"
    private const val INPUT_MAX_ATTEMPTS = "uds.job.max_attempts"
    private const val INPUT_TIMEOUT_MILLIS = "uds.job.timeout_millis"
    private const val INPUT_PREFIX = "uds.job.input."

    const val PROGRESS_FRACTION = "uds.job.progress.fraction"
    const val PROGRESS_STAGE = "uds.job.progress.stage"
    const val PROGRESS_MESSAGE = "uds.job.progress.message"

    const val FAILURE_REASON = "uds.job.failure.reason"
    const val FAILURE_MESSAGE = "uds.job.failure.message"

    fun encodeInput(jobId: JobId, spec: JobSpec): Data = Data.Builder()
        .putString(INPUT_TYPE, spec.type)
        .putString(INPUT_JOB_ID, jobId.value)
        .putInt(INPUT_MAX_ATTEMPTS, spec.maxAttempts)
        .putLong(INPUT_TIMEOUT_MILLIS, spec.timeoutMillis)
        .apply {
            spec.input.forEach { (key, value) -> putString(INPUT_PREFIX + key, value) }
        }
        .build()

    /**
     * Decodes worker input, or null when the persisted data is missing or outside the domain bounds.
     * Such a request can never succeed, so the worker reports a permanent failure instead of guessing.
     */
    fun decodeInput(data: Data): DecodedJobInput? {
        val type = data.getString(INPUT_TYPE)?.takeIf { it.isNotBlank() } ?: return null
        val jobId = data.getString(INPUT_JOB_ID)?.let { runCatching { JobId(it) }.getOrNull() } ?: return null
        val maxAttempts = data.getInt(INPUT_MAX_ATTEMPTS, 0)
        val timeoutMillis = data.getLong(INPUT_TIMEOUT_MILLIS, 0L)
        if (maxAttempts !in 1..JobSpec.MAX_ATTEMPTS) return null
        if (timeoutMillis !in JobSpec.MIN_TIMEOUT_MILLIS..JobSpec.MAX_TIMEOUT_MILLIS) return null

        val input = buildMap {
            data.keyValueMap.keys
                .filter { it.startsWith(INPUT_PREFIX) }
                .forEach { key -> data.getString(key)?.let { put(key.removePrefix(INPUT_PREFIX), it) } }
        }
        if (input.size > JobSpec.MAX_INPUT_ENTRIES) return null
        return DecodedJobInput(jobId, type, input, maxAttempts, timeoutMillis)
    }

    fun progressOutput(progress: JobProgress): Data {
        val builder = Data.Builder()
        progress.fraction?.let { builder.putFloat(PROGRESS_FRACTION, it) }
        progress.stage?.let { builder.putString(PROGRESS_STAGE, it) }
        progress.message?.let { builder.putString(PROGRESS_MESSAGE, it) }
        return builder.build()
    }

    fun failureOutput(reason: JobFailureReason, message: String?): Data = Data.Builder()
        .putString(FAILURE_REASON, reason.wireCode)
        .apply { message?.let { putString(FAILURE_MESSAGE, it) } }
        .build()
}

internal data class DecodedJobInput(
    val jobId: JobId,
    val type: String,
    val input: Map<String, String>,
    val maxAttempts: Int,
    val timeoutMillis: Long,
)
