package com.universaldocumentstudio.app.data.job

import com.universaldocumentstudio.app.domain.job.JobFailureReason
import org.junit.Assert.assertEquals
import org.junit.Test

class JobFailureReasonMapperTest {
    @Test
    fun `every reason round-trips through its wire code`() {
        val reasons = listOf(
            JobFailureReason.Retryable,
            JobFailureReason.Permanent,
            JobFailureReason.Timeout,
            JobFailureReason.NoHandler,
            JobFailureReason.RetryExhausted,
            JobFailureReason.Unknown,
        )

        reasons.forEach { reason ->
            assertEquals(reason, JobStateMapper.toFailureReason(reason.wireCode))
        }
    }

    @Test
    fun `missing and unrecognized codes map to unknown`() {
        assertEquals(JobFailureReason.Unknown, JobStateMapper.toFailureReason(null))
        assertEquals(JobFailureReason.Unknown, JobStateMapper.toFailureReason(""))
        assertEquals(JobFailureReason.Unknown, JobStateMapper.toFailureReason("SOMETHING_NEW"))
        assertEquals(JobFailureReason.Unknown, JobStateMapper.toFailureReason("retryable"))
    }
}
