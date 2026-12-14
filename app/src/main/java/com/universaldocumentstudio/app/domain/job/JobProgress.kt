package com.universaldocumentstudio.app.domain.job

/**
 * Progress reported by a running job.
 *
 * [fraction] is null when the job cannot estimate completion, otherwise it is between 0 and 1.
 * [stage] is an opaque, stable key chosen by the handler (for example `render-pages`) so the UI can
 * localize the label; [message] is optional supplemental text. Neither field may carry document
 * content or credentials.
 */
data class JobProgress(
    val fraction: Float? = null,
    val stage: String? = null,
    val message: String? = null,
) {
    init {
        require(fraction == null || fraction in 0f..1f) { "fraction must be between 0 and 1" }
        require(stage == null || stage.length <= MAX_TEXT_LENGTH) {
            "stage must be at most $MAX_TEXT_LENGTH characters"
        }
        require(message == null || message.length <= MAX_TEXT_LENGTH) {
            "message must be at most $MAX_TEXT_LENGTH characters"
        }
    }

    companion object {
        const val MAX_TEXT_LENGTH: Int = 200

        /** Progress for a job that is running but cannot estimate completion. */
        val Indeterminate: JobProgress = JobProgress()
    }
}
