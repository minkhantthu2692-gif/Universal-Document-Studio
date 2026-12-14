package com.universaldocumentstudio.app.data.job

import androidx.work.WorkInfo
import com.universaldocumentstudio.app.domain.job.JobFailureReason
import com.universaldocumentstudio.app.domain.job.JobProgress
import com.universaldocumentstudio.app.domain.job.JobState

/**
 * Pure mapping between WorkManager values and the domain job model.
 *
 * Keeping the mapping here, over primitives rather than over a [WorkInfo] instance, makes every
 * branch testable on the JVM without an Android runtime or a WorkManager database.
 */
internal object JobStateMapper {
    fun toState(
        workState: WorkInfo.State,
        progress: JobProgress,
        failureReason: JobFailureReason?,
        failureMessage: String?,
    ): JobState = when (workState) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> JobState.Queued
        WorkInfo.State.RUNNING -> JobState.Running(progress)
        WorkInfo.State.SUCCEEDED -> JobState.Succeeded
        WorkInfo.State.FAILED -> JobState.Failed(
            reason = failureReason ?: JobFailureReason.Unknown,
            message = failureMessage.cleanText(),
        )
        WorkInfo.State.CANCELLED -> JobState.Cancelled
    }

    fun toProgress(fraction: Float?, stage: String?, message: String?): JobProgress = JobProgress(
        fraction = fraction?.takeIf { it.isFinite() }?.coerceIn(0f, 1f),
        stage = stage.cleanText(),
        message = message.cleanText(),
    )

    fun toFailureReason(code: String?): JobFailureReason = JobFailureReason.fromWireCode(code)

    private fun String?.cleanText(): String? =
        this?.trim()?.take(JobProgress.MAX_TEXT_LENGTH)?.takeIf { it.isNotEmpty() }
}
