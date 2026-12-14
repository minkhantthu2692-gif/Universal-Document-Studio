package com.universaldocumentstudio.app.domain.job

/**
 * Opaque, stable identifier for one enqueued background job.
 *
 * The local implementation uses a UUID string, but callers must treat it as opaque so a different
 * job backend can keep its own identifier format.
 */
@JvmInline
value class JobId(val value: String) {
    init {
        require(value.isNotBlank()) { "Job id must not be blank" }
        require(value.length <= MAX_LENGTH) { "Job id must be at most $MAX_LENGTH characters" }
    }

    override fun toString(): String = value

    companion object {
        const val MAX_LENGTH: Int = 128
    }
}
