package com.universaldocumentstudio.app.data.job

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.universaldocumentstudio.app.domain.job.JobId
import com.universaldocumentstudio.app.domain.job.JobRepository
import com.universaldocumentstudio.app.domain.job.JobSnapshot
import com.universaldocumentstudio.app.domain.job.JobSpec
import com.universaldocumentstudio.app.domain.job.JobState
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * WorkManager-backed [JobRepository].
 *
 * Requests are one-time units of work tagged per job. WorkManager persists the request, its progress
 * and its output in its own database, so observations survive process death and device restart.
 * Enqueue and cancel block on WorkManager's operation off the main thread; observation is a cold Flow
 * backed by WorkManager's own invalidation tracker.
 *
 * [BACKOFF_MILLIS] is fixed because WorkManager requires at least ten seconds for backoff; the
 * number of attempts is bounded by [JobSpec.maxAttempts]. Job ids are UUID strings in this
 * implementation, but callers must treat [JobId] as opaque.
 */
class WorkManagerJobRepository(
    private val workManager: WorkManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : JobRepository {
    override suspend fun enqueue(spec: JobSpec): JobId {
        val jobId = JobId(idGenerator())
        val request = OneTimeWorkRequestBuilder<JobWorker>()
            .setInputData(JobData.encodeInput(jobId, spec))
            .addTag(JobTags.BASE)
            .addTag(JobTags.forId(jobId))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
            .build()
        withContext(ioDispatcher) {
            workManager.enqueue(request).result.get()
        }
        return jobId
    }

    override fun observe(jobId: JobId): Flow<JobState?> =
        workManager.getWorkInfosByTagFlow(JobTags.forId(jobId)).map { infos ->
            infos.firstOrNull()?.toDomainState()
        }

    override suspend fun cancel(jobId: JobId) {
        withContext(ioDispatcher) {
            workManager.cancelAllWorkByTag(JobTags.forId(jobId)).result.get()
        }
    }

    override fun observeAll(): Flow<List<JobSnapshot>> =
        workManager.getWorkInfosByTagFlow(JobTags.BASE).map { infos ->
            infos.mapNotNull { info ->
                JobTags.jobIdFrom(info.tags)?.let { JobSnapshot(it, info.toDomainState()) }
            }.sortedBy { it.jobId.value }
        }

    private fun WorkInfo.toDomainState(): JobState {
        val progressData = progress
        val fraction = if (progressData.keyValueMap.containsKey(JobData.PROGRESS_FRACTION)) {
            progressData.getFloat(JobData.PROGRESS_FRACTION, Float.NaN)
        } else {
            null
        }
        val jobProgress = JobStateMapper.toProgress(
            fraction = fraction,
            stage = progressData.getString(JobData.PROGRESS_STAGE),
            message = progressData.getString(JobData.PROGRESS_MESSAGE),
        )
        val output = outputData
        return JobStateMapper.toState(
            workState = state,
            progress = jobProgress,
            failureReason = if (output.keyValueMap.containsKey(JobData.FAILURE_REASON)) {
                JobStateMapper.toFailureReason(output.getString(JobData.FAILURE_REASON))
            } else {
                null
            },
            failureMessage = output.getString(JobData.FAILURE_MESSAGE),
        )
    }

    companion object {
        /** WorkManager's minimum backoff is ten seconds; longer waits grow exponentially. */
        const val BACKOFF_MILLIS: Long = 10_000L

        fun create(context: Context): WorkManagerJobRepository = WorkManagerJobRepository(
            workManager = WorkManager.getInstance(context.applicationContext),
        )
    }
}
