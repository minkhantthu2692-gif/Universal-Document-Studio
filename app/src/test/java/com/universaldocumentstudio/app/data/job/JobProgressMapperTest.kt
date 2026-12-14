package com.universaldocumentstudio.app.data.job

import com.universaldocumentstudio.app.domain.job.JobProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JobProgressMapperTest {
    @Test
    fun `null fraction stays indeterminate`() {
        val progress = JobStateMapper.toProgress(null, null, null)

        assertEquals(JobProgress.Indeterminate, progress)
        assertNull(progress.fraction)
    }

    @Test
    fun `fractions are clamped to the unit interval`() {
        assertEquals(1f, JobStateMapper.toProgress(1.4f, null, null).fraction)
        assertEquals(0f, JobStateMapper.toProgress(-0.3f, null, null).fraction)
        assertEquals(0.5f, JobStateMapper.toProgress(0.5f, null, null).fraction)
    }

    @Test
    fun `non-finite fractions become indeterminate`() {
        assertNull(JobStateMapper.toProgress(Float.NaN, null, null).fraction)
        assertNull(JobStateMapper.toProgress(Float.POSITIVE_INFINITY, null, null).fraction)
        assertNull(JobStateMapper.toProgress(Float.NEGATIVE_INFINITY, null, null).fraction)
    }

    @Test
    fun `stage and message are trimmed and blanks become null`() {
        val progress = JobStateMapper.toProgress(0.1f, "  pages  ", "   ")

        assertEquals("pages", progress.stage)
        assertNull(progress.message)
    }

    @Test
    fun `long text is truncated to the domain limit`() {
        val progress = JobStateMapper.toProgress(0.1f, "s".repeat(400), "m".repeat(400))

        assertEquals(JobProgress.MAX_TEXT_LENGTH, progress.stage?.length)
        assertEquals(JobProgress.MAX_TEXT_LENGTH, progress.message?.length)
    }
}
