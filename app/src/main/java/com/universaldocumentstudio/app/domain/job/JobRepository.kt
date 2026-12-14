package com.universaldocumentstudio.app.domain.job

import kotlinx.coroutines.flow.Flow

/**
 * Scheduling and observation boundary for deferrable background jobs.
 *
 * The contract has no WorkManager, Android or database types so a different scheduler can replace the
 * WorkManager implementation without changing callers. Implementations must persist job state outside
 * the process so observations survive process death.
 */
interface JobRepository {
    /**
     * Schedules [spec] and returns its new opaque id.
     *
     * @throws IllegalArgumentException when [spec] is invalid; validation happens before any job is
     * scheduled.
     */
    suspend fun enqueue(spec: JobSpec): JobId

    /**
     * Observes one job. Emits null when no persisted record exists, which happens for an id that was
     * never enqueued or whose record has been pruned; an absent record is not a job failure.
     */
    fun observe(jobId: JobId): Flow<JobState?>

    /**
     * Requests cancellation. The request is cooperative: the observed state becomes
     * [JobState.Cancelled] once the scheduler has stopped the job. Cancelling an unknown or finished
     * job is a no-op.
     */
    suspend fun cancel(jobId: JobId)

    /** All known jobs, ordered by [JobId.value] for a stable list. */
    fun observeAll(): Flow<List<JobSnapshot>>
}
