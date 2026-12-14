package com.universaldocumentstudio.app.data.job

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.universaldocumentstudio.app.domain.job.JobExecutionContext
import com.universaldocumentstudio.app.domain.job.JobFailureReason
import com.universaldocumentstudio.app.domain.job.JobHandler
import com.universaldocumentstudio.app.domain.job.JobId
import com.universaldocumentstudio.app.domain.job.JobProgress
import com.universaldocumentstudio.app.domain.job.JobResult
import com.universaldocumentstudio.app.domain.job.JobSpec
import com.universaldocumentstudio.app.domain.job.JobState
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented coverage for the WorkManager implementation. Compiles as part of
 * `:app:assembleDebugAndroidTest`; executing it requires a device or emulator.
 */
@RunWith(AndroidJUnit4::class)
class WorkManagerJobRepositoryTest {
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setMinimumLoggingLevel(android.util.Log.DEBUG)
                .setExecutor(SynchronousExecutor())
                .build(),
        )
        workManager = WorkManager.getInstance(context)
        JobHandlers.clear()
    }

    @After
    fun tearDown() {
        JobHandlers.clear()
    }

    @Test
    fun enqueueRunsARegisteredHandlerToSuccess() = runBlocking {
        val type = "test.success.${UUID.randomUUID()}"
        JobHandlers.register(
            type,
            object : JobHandler {
                override suspend fun run(context: JobExecutionContext): JobResult {
                    context.reportProgress(JobProgress(0.5f, "half", "Halfway"))
                    return JobResult.Success
                }
            },
        )

        val id = repository().enqueue(JobSpec(type, timeoutMillis = 30_000L))
        val state = awaitTerminal(id)

        assertEquals(JobState.Succeeded, state)
    }

    @Test
    fun aJobWithoutAHandlerFailsWithNoHandler() = runBlocking {
        val id = repository().enqueue(
            JobSpec("test.missing.${UUID.randomUUID()}", timeoutMillis = 30_000L),
        )

        val state = awaitTerminal(id)

        assertTrue(state is JobState.Failed)
        assertEquals(JobFailureReason.NoHandler, (state as JobState.Failed).reason)
    }

    @Test
    fun permanentFailureKeepsItsReasonAndMessage() = runBlocking {
        val type = "test.permanent.${UUID.randomUUID()}"
        JobHandlers.register(
            type,
            object : JobHandler {
                override suspend fun run(context: JobExecutionContext) =
                    JobResult.PermanentFailure("Unsupported source")
            },
        )

        val id = repository().enqueue(JobSpec(type, timeoutMillis = 30_000L))
        val state = awaitTerminal(id)

        assertEquals(JobState.Failed(JobFailureReason.Permanent, "Unsupported source"), state)
    }

    @Test
    fun aRetryableFailureExhaustsABoundedBudget() = runBlocking {
        val type = "test.retry.${UUID.randomUUID()}"
        JobHandlers.register(
            type,
            object : JobHandler {
                override suspend fun run(context: JobExecutionContext) =
                    JobResult.RetryableFailure("Busy")
            },
        )

        val id = repository().enqueue(
            JobSpec(type, maxAttempts = 1, timeoutMillis = 30_000L),
        )
        val state = awaitTerminal(id)

        assertEquals(JobState.Failed(JobFailureReason.RetryExhausted, "Busy"), state)
    }

    private fun repository() = WorkManagerJobRepository(
        workManager = workManager,
        ioDispatcher = Dispatchers.Unconfined,
    )

    private suspend fun awaitTerminal(id: JobId): JobState? =
        withTimeout(15_000L) {
            repository().observe(id).first { state ->
                state is JobState.Succeeded || state is JobState.Failed || state is JobState.Cancelled
            }
        }
}
