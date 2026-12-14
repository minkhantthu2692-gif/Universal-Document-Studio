package com.universaldocumentstudio.app.data.job

import androidx.work.WorkInfo
import com.universaldocumentstudio.app.domain.job.JobFailureReason
import com.universaldocumentstudio.app.domain.job.JobProgress
import com.universaldocumentstudio.app.domain.job.JobState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JobStateMapperTest {
    private val progress = JobProgress(0.25f, "render", "Rendering")

    @Test
    fun `enqueued and blocked work map to queued`() {
        assertEquals(
            JobState.Queued,
            JobStateMapper.toState(WorkInfo.State.ENQUEUED, progress, null, null),
        )
        assertEquals(
            JobState.Queued,
            JobStateMapper.toState(WorkInfo.State.BLOCKED, progress, null, null),
        )
    }

    @Test
    fun `running work keeps its progress`() {
        assertEquals(
            JobState.Running(progress),
            JobStateMapper.toState(WorkInfo.State.RUNNING, progress, null, null),
        )
    }

    @Test
    fun `succeeded and cancelled work map to terminal states`() {
        assertEquals(
            JobState.Succeeded,
            JobStateMapper.toState(WorkInfo.State.SUCCEEDED, progress, null, null),
        )
        assertEquals(
            JobState.Cancelled,
            JobStateMapper.toState(WorkInfo.State.CANCELLED, progress, null, null),
        )
    }

    @Test
    fun `failed work keeps the typed reason and sanitized message`() {
        val state = JobStateMapper.toState(
            WorkInfo.State.FAILED,
            progress,
            JobFailureReason.Timeout,
            "  Timed out  ",
        )

        assertEquals(JobState.Failed(JobFailureReason.Timeout, "Timed out"), state)
    }

    @Test
    fun `failed work without a reason falls back to unknown`() {
        val state = JobStateMapper.toState(WorkInfo.State.FAILED, progress, null, null)

        assertEquals(JobState.Failed(JobFailureReason.Unknown, null), state)
    }

    @Test
    fun `failure messages are blank-normalized and length-bounded`() {
        val blank = JobStateMapper.toState(WorkInfo.State.FAILED, progress, null, "   ")
        assertEquals(JobState.Failed(JobFailureReason.Unknown, null), blank)

        val long = JobStateMapper.toState(WorkInfo.State.FAILED, progress, null, "x".repeat(300))
        assertTrue(long is JobState.Failed)
        assertEquals(JobProgress.MAX_TEXT_LENGTH, (long as JobState.Failed).message?.length)
    }
}
