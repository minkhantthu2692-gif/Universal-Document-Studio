package com.universaldocumentstudio.app.domain.job

/**
 * Immutable description of one deferrable job.
 *
 * [type] selects the registered handler; it is a stable key such as `parse.pdf`, not a class name.
 * [input] is deliberately a small string map because job input must survive process death in
 * WorkManager's database, which accepts only primitive values and has a hard size limit. Callers must
 * pass identifiers or small settings here and read document bytes from local storage instead of
 * embedding content.
 *
 * [maxAttempts] bounds automatic retries, including the first attempt. [timeoutMillis] bounds one
 * attempt and is kept below WorkManager's own ten-minute execution window so a timeout is reported
 * as [JobFailureReason.Timeout] rather than as an opaque cancellation.
 */
data class JobSpec(
    val type: String,
    val input: Map<String, String> = emptyMap(),
    val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
    init {
        require(type.isNotBlank()) { "Job type must not be blank" }
        require(type.length <= MAX_TYPE_LENGTH) { "Job type must be at most $MAX_TYPE_LENGTH characters" }
        require(maxAttempts in 1..MAX_ATTEMPTS) { "maxAttempts must be between 1 and $MAX_ATTEMPTS" }
        require(timeoutMillis in MIN_TIMEOUT_MILLIS..MAX_TIMEOUT_MILLIS) {
            "timeoutMillis must be between $MIN_TIMEOUT_MILLIS and $MAX_TIMEOUT_MILLIS"
        }
        require(input.size <= MAX_INPUT_ENTRIES) { "Job input must have at most $MAX_INPUT_ENTRIES entries" }
        var totalChars = 0
        input.forEach { (key, value) ->
            require(key.isNotBlank()) { "Job input keys must not be blank" }
            require(key.length <= MAX_INPUT_KEY_LENGTH) {
                "Job input keys must be at most $MAX_INPUT_KEY_LENGTH characters"
            }
            require(value.length <= MAX_INPUT_VALUE_LENGTH) {
                "Job input values must be at most $MAX_INPUT_VALUE_LENGTH characters"
            }
            totalChars += key.length + value.length
        }
        require(totalChars <= MAX_INPUT_TOTAL_CHARS) {
            "Job input must contain at most $MAX_INPUT_TOTAL_CHARS characters in total"
        }
    }

    companion object {
        const val DEFAULT_MAX_ATTEMPTS: Int = 3
        const val MAX_ATTEMPTS: Int = 10
        const val DEFAULT_TIMEOUT_MILLIS: Long = 5 * 60 * 1_000L
        const val MIN_TIMEOUT_MILLIS: Long = 1_000L

        /** Below WorkManager's ten-minute execution limit so a timeout can still be reported. */
        const val MAX_TIMEOUT_MILLIS: Long = 9 * 60 * 1_000L

        const val MAX_TYPE_LENGTH: Int = 64
        const val MAX_INPUT_ENTRIES: Int = 32
        const val MAX_INPUT_KEY_LENGTH: Int = 64
        const val MAX_INPUT_VALUE_LENGTH: Int = 1_000

        /**
         * Conservative char budget: WorkManager rejects a Data payload over 10 KB, and non-ASCII
         * strings occupy two bytes per char in its Bundle, before metadata and progress.
         */
        const val MAX_INPUT_TOTAL_CHARS: Int = 3_000
    }
}
