package com.universaldocumentstudio.app.domain.job

/**
 * Observable lifecycle state of one job.
 *
 * States are immutable values so the UI can render them without synchronization. A job never returns
 * to [Queued] after [Succeeded], [Failed] or [Cancelled]; a retry after a transient failure is still
 * [Queued] because WorkManager reschedules the same request.
 */
sealed interface JobState {
    data object Queued : JobState

    data class Running(val progress: JobProgress = JobProgress.Indeterminate) : JobState

    data object Succeeded : JobState

    data class Failed(
        val reason: JobFailureReason,
        val message: String? = null,
    ) : JobState {
        init {
            require(message == null || message.length <= JobProgress.MAX_TEXT_LENGTH) {
                "message must be at most ${JobProgress.MAX_TEXT_LENGTH} characters"
            }
        }
    }

    data object Cancelled : JobState
}

/** One job and its current state, used by list observations. */
data class JobSnapshot(
    val jobId: JobId,
    val state: JobState,
)
