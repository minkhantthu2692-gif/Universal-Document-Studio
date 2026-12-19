package com.universaldocumentstudio.app.data.extraction

import com.universaldocumentstudio.app.domain.extraction.DocumentExtractionPipeline
import com.universaldocumentstudio.app.domain.extraction.ExtractionConfiguration
import com.universaldocumentstudio.app.domain.extraction.ExtractionFailureReason
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobInputCodec
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobMessages
import com.universaldocumentstudio.app.domain.extraction.ExtractionOutcome
import com.universaldocumentstudio.app.domain.extraction.ExtractionStages
import com.universaldocumentstudio.app.domain.extraction.ExtractionSummary
import com.universaldocumentstudio.app.domain.extraction.ExtractionUnsupportedReason
import com.universaldocumentstudio.app.domain.job.JobExecutionContext
import com.universaldocumentstudio.app.domain.job.JobId
import com.universaldocumentstudio.app.domain.job.JobProgress
import com.universaldocumentstudio.app.domain.job.JobResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractionJobHandlerTest {

    private val configuration = ExtractionConfiguration(
        sourceId = "source-1",
        primaryOcrPackId = "tesseract-mya",
        companionOcrPackIds = listOf("tesseract-eng"),
    )

    private fun context(
        input: Map<String, String> = ExtractionJobInputCodec.encode(configuration),
        onProgress: suspend (JobProgress) -> Unit = {},
    ) = JobExecutionContext(
        jobId = JobId("job-1"),
        type = "extract.document",
        input = input,
        progressReporter = onProgress,
    )

    @Test
    fun `invalid or unknown input is a permanent failure and never calls the pipeline`() = runTest {
        var called = false
        val handler = ExtractionJobHandler(
            object : DocumentExtractionPipeline {
                override suspend fun extract(
                    configuration: ExtractionConfiguration,
                    onProgress: suspend (JobProgress) -> Unit,
                ): ExtractionOutcome {
                    called = true
                    error("must not run")
                }
            },
        )
        val result = handler.run(context(input = mapOf("sourceId" to " ")))

        assertEquals(JobResult.PermanentFailure(ExtractionJobMessages.INVALID_INPUT), result)
        assertFalse(called)
        assertEquals(
            JobResult.PermanentFailure(ExtractionJobMessages.INVALID_INPUT),
            handler.run(context(input = mapOf("unknown" to "value"))),
        )
        assertFalse(called)
    }

    @Test
    fun `success decodes the configuration and forwards progress`() = runTest {
        var received: ExtractionConfiguration? = null
        val forwarded = mutableListOf<JobProgress>()
        val summary = ExtractionSummary(
            documentId = "doc-1",
            sourceId = "source-1",
            displayName = "scan.png",
            sourceFormat = "PNG",
            pageCount = 1,
            elementCount = 1,
            extractionMethod = "OCR",
            outputRelativePath = "doc-1/document.ir.json",
            completedAtEpochMillis = 1L,
        )
        val handler = ExtractionJobHandler(
            object : DocumentExtractionPipeline {
                override suspend fun extract(
                    configuration: ExtractionConfiguration,
                    onProgress: suspend (JobProgress) -> Unit,
                ): ExtractionOutcome {
                    received = configuration
                    onProgress(JobProgress(stage = ExtractionStages.EXTRACTING))
                    onProgress(JobProgress(stage = ExtractionStages.COMPLETED))
                    return ExtractionOutcome.Success(summary)
                }
            },
        )

        val result = handler.run(context { forwarded += it })

        assertEquals(JobResult.Success, result)
        assertEquals(configuration, received)
        assertEquals(
            listOf(
                JobProgress(stage = ExtractionStages.EXTRACTING),
                JobProgress(stage = ExtractionStages.COMPLETED),
            ),
            forwarded,
        )
    }

    @Test
    fun `unsupported outcomes are permanent failures with machine codes only`() = runTest {
        ExtractionUnsupportedReason.entries.forEach { reason ->
            val handler = ExtractionJobHandler(outcomePipeline(ExtractionOutcome.Unsupported(reason, "private detail")))
            val result = handler.run(context())

            assertEquals(
                JobResult.PermanentFailure(ExtractionJobMessages.unsupported(reason)),
                result,
            )
            assertFalse((result as JobResult.PermanentFailure).message!!.contains("private detail"))
        }
    }

    @Test
    fun `only IO failures are retryable and every other failure is permanent`() = runTest {
        ExtractionFailureReason.entries.forEach { reason ->
            val handler = ExtractionJobHandler(outcomePipeline(ExtractionOutcome.Failure(reason, "private detail")))
            val result = handler.run(context())
            val code = ExtractionJobMessages.failure(reason)

            if (reason == ExtractionFailureReason.IO_ERROR) {
                assertEquals(JobResult.RetryableFailure(code), result)
            } else {
                assertEquals(JobResult.PermanentFailure(code), result)
            }
            assertFalse(result.messageContains("private detail"))
        }
    }

    @Test
    fun `unexpected pipeline exception propagates to the scheduler instead of becoming success`() = runTest {
        val handler = ExtractionJobHandler(
            object : DocumentExtractionPipeline {
                override suspend fun extract(
                    configuration: ExtractionConfiguration,
                    onProgress: suspend (JobProgress) -> Unit,
                ): ExtractionOutcome = throw IllegalStateException("boom")
            },
        )
        val result = runCatching { handler.run(context()) }
        assertTrue(result.isFailure)
        assertFalse(result.isSuccess)
    }

    private fun outcomePipeline(outcome: ExtractionOutcome) = object : DocumentExtractionPipeline {
        override suspend fun extract(
            configuration: ExtractionConfiguration,
            onProgress: suspend (JobProgress) -> Unit,
        ): ExtractionOutcome = outcome
    }

    private fun JobResult.messageContains(value: String): Boolean = when (this) {
        JobResult.Success -> false
        is JobResult.RetryableFailure -> message?.contains(value) == true
        is JobResult.PermanentFailure -> message?.contains(value) == true
    }
}
