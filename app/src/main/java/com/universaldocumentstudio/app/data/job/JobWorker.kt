package com.universaldocumentstudio.app.data.job

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.universaldocumentstudio.app.domain.job.JobExecutionContext
import com.universaldocumentstudio.app.domain.job.JobFailureReason
import com.universaldocumentstudio.app.domain.job.JobResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Generic WorkManager worker for [com.universaldocumentstudio.app.domain.job.JobSpec] requests.
 *
 * The worker owns only scheduling concerns: it resolves a registered handler, applies the per-attempt
 * timeout, forwards progress to WorkManager (so it survives process death) and maps the handler result
 * to a bounded retry or a typed permanent failure. It never parses documents itself.
 *
 * No production handlers are registered yet, so an enqueued job currently fails with
 * [JobFailureReason.NoHandler] instead of pretending to do work.
 */
class JobWorker(
    appContext: Context,
    workerParameters: WorkerParameters,
) : CoroutineWorker(appContext, workerParameters) {
    override suspend fun doWork(): Result {
        val decoded = JobData.decodeInput(inputData)
            ?: return Result.failure(JobData.failureOutput(JobFailureReason.Permanent, null))

        val handler = JobHandlers.handlerFor(decoded.type)
            ?: return Result.failure(JobData.failureOutput(JobFailureReason.NoHandler, null))

        val execution = JobExecutionContext(
            jobId = decoded.jobId,
            type = decoded.type,
            input = decoded.input,
            progressReporter = { progress -> setProgress(JobData.progressOutput(progress)) },
        )

        val result = try {
            withTimeout(decoded.timeoutMillis) { handler.run(execution) }
        } catch (timeout: TimeoutCancellationException) {
            return Result.failure(JobData.failureOutput(JobFailureReason.Timeout, null))
        } catch (cancelled: CancellationException) {
            // WorkManager cancelled the job; the observed state already becomes Cancelled.
            throw cancelled
        } catch (error: Exception) {
            // Do not log the message or stack trace: they can contain handler-specific data.
            Log.w(TAG, "Job type ${decoded.type} failed with ${error.javaClass.simpleName}")
            return Result.failure(JobData.failureOutput(JobFailureReason.Unknown, null))
        }

        return when (result) {
            JobResult.Success -> Result.success()
            is JobResult.PermanentFailure -> Result.failure(
                JobData.failureOutput(JobFailureReason.Permanent, result.message),
            )
            is JobResult.RetryableFailure -> if (runAttemptCount + 1 < decoded.maxAttempts) {
                Result.retry()
            } else {
                Result.failure(
                    JobData.failureOutput(JobFailureReason.RetryExhausted, result.message),
                )
            }
        }
    }

    private companion object {
        const val TAG = "JobWorker"
    }
}
