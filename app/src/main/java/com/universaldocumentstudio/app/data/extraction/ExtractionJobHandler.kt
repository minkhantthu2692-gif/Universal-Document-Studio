package com.universaldocumentstudio.app.data.extraction

import com.universaldocumentstudio.app.domain.extraction.DocumentExtractionPipeline
import com.universaldocumentstudio.app.domain.extraction.ExtractionFailureReason
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobInputCodec
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobMessages
import com.universaldocumentstudio.app.domain.extraction.ExtractionOutcome
import com.universaldocumentstudio.app.domain.job.JobExecutionContext
import com.universaldocumentstudio.app.domain.job.JobHandler
import com.universaldocumentstudio.app.domain.job.JobResult

/**
 * Runs one persisted document extraction job.
 *
 * Invalid input is a permanent failure. Unsupported sources and permanent extraction failures are
 * not retried; transient IO failures use a bounded retryable failure. Failure messages carry stable
 * codes only so the UI can localize them without ever showing document content.
 */
class ExtractionJobHandler(
    private val pipeline: DocumentExtractionPipeline,
) : JobHandler {

    override suspend fun run(context: JobExecutionContext): JobResult {
        val configuration = ExtractionJobInputCodec.decode(context.input)
            ?: return JobResult.PermanentFailure(ExtractionJobMessages.INVALID_INPUT)
        val outcome = pipeline.extract(configuration) { progress ->
            context.reportProgress(progress)
        }
        return when (outcome) {
            is ExtractionOutcome.Success -> JobResult.Success
            is ExtractionOutcome.Unsupported -> JobResult.PermanentFailure(
                ExtractionJobMessages.unsupported(outcome.reason),
            )

            is ExtractionOutcome.Failure -> when (outcome.reason) {
                ExtractionFailureReason.IO_ERROR -> JobResult.RetryableFailure(
                    ExtractionJobMessages.failure(outcome.reason),
                )

                else -> JobResult.PermanentFailure(
                    ExtractionJobMessages.failure(outcome.reason),
                )
            }
        }
    }
}
