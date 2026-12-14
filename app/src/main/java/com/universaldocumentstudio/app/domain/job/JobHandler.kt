package com.universaldocumentstudio.app.domain.job

/** Result of one handler attempt. */
sealed interface JobResult {
    data object Success : JobResult

    /** A transient failure; the scheduler retries while the attempt budget remains. */
    data class RetryableFailure(val message: String? = null) : JobResult {
        init {
            require(message == null || message.length <= JobProgress.MAX_TEXT_LENGTH) {
                "message must be at most ${JobProgress.MAX_TEXT_LENGTH} characters"
            }
        }
    }

    /** A failure that retrying cannot fix, such as a missing input file or unsupported format. */
    data class PermanentFailure(val message: String? = null) : JobResult {
        init {
            require(message == null || message.length <= JobProgress.MAX_TEXT_LENGTH) {
                "message must be at most ${JobProgress.MAX_TEXT_LENGTH} characters"
            }
        }
    }
}

/**
 * Input available to a handler for one attempt.
 *
 * Handlers run on a background coroutine; cancellation and timeout cancel the coroutine, so a handler
 * must cooperate by calling suspending or cancellable APIs.
 */
class JobExecutionContext internal constructor(
    val jobId: JobId,
    val type: String,
    val input: Map<String, String>,
    private val progressReporter: suspend (JobProgress) -> Unit,
) {
    suspend fun reportProgress(progress: JobProgress) = progressReporter(progress)
}

/**
 * Work performed by one job type.
 *
 * Implementations are registered by capability key and must not assume a specific scheduler. They
 * must not log job input or document content, and they must return a typed [JobResult] rather than
 * throwing for expected failures; an unexpected exception is reported as
 * [JobFailureReason.Unknown].
 */
fun interface JobHandler {
    suspend fun run(context: JobExecutionContext): JobResult
}
