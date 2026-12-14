package com.universaldocumentstudio.app.domain.job

/**
 * Typed reason a job failed permanently. Transient failures are retried first and only surface as
 * [Retryable] when a caller inspects them; an exhausted retry budget reports [RetryExhausted].
 *
 * [wireCode] is the value persisted with the job so the reason survives process death; unknown or
 * missing codes map to [Unknown] rather than being silently dropped.
 */
sealed interface JobFailureReason {
    val wireCode: String

    data object Retryable : JobFailureReason {
        override val wireCode: String = "RETRYABLE"
    }

    data object Permanent : JobFailureReason {
        override val wireCode: String = "PERMANENT"
    }

    data object Timeout : JobFailureReason {
        override val wireCode: String = "TIMEOUT"
    }

    data object NoHandler : JobFailureReason {
        override val wireCode: String = "NO_HANDLER"
    }

    data object RetryExhausted : JobFailureReason {
        override val wireCode: String = "RETRY_EXHAUSTED"
    }

    data object Unknown : JobFailureReason {
        override val wireCode: String = "UNKNOWN"
    }

    companion object {
        fun fromWireCode(code: String?): JobFailureReason = when (code) {
            Retryable.wireCode -> Retryable
            Permanent.wireCode -> Permanent
            Timeout.wireCode -> Timeout
            NoHandler.wireCode -> NoHandler
            RetryExhausted.wireCode -> RetryExhausted
            else -> Unknown
        }
    }
}
