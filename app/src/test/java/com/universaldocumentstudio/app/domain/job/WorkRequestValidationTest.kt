package com.universaldocumentstudio.app.domain.job

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WorkRequestValidationTest {
    @Test
    fun `a minimal spec uses bounded defaults`() {
        val spec = JobSpec(type = "parse.pdf")

        assertEquals(JobSpec.DEFAULT_MAX_ATTEMPTS, spec.maxAttempts)
        assertEquals(JobSpec.DEFAULT_TIMEOUT_MILLIS, spec.timeoutMillis)
        assertEquals(emptyMap<String, String>(), spec.input)
    }

    @Test
    fun `blank and oversized types are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { JobSpec(type = "   ") }
        assertThrows(IllegalArgumentException::class.java) {
            JobSpec(type = "a".repeat(JobSpec.MAX_TYPE_LENGTH + 1))
        }
    }

    @Test
    fun `attempt bounds are enforced`() {
        assertEquals(1, JobSpec("parse.pdf", maxAttempts = 1).maxAttempts)
        assertEquals(JobSpec.MAX_ATTEMPTS, JobSpec("parse.pdf", maxAttempts = JobSpec.MAX_ATTEMPTS).maxAttempts)
        assertThrows(IllegalArgumentException::class.java) { JobSpec("parse.pdf", maxAttempts = 0) }
        assertThrows(IllegalArgumentException::class.java) {
            JobSpec("parse.pdf", maxAttempts = JobSpec.MAX_ATTEMPTS + 1)
        }
    }

    @Test
    fun `timeout stays inside the reportable window`() {
        assertEquals(
            JobSpec.MIN_TIMEOUT_MILLIS,
            JobSpec("parse.pdf", timeoutMillis = JobSpec.MIN_TIMEOUT_MILLIS).timeoutMillis,
        )
        assertEquals(
            JobSpec.MAX_TIMEOUT_MILLIS,
            JobSpec("parse.pdf", timeoutMillis = JobSpec.MAX_TIMEOUT_MILLIS).timeoutMillis,
        )
        assertThrows(IllegalArgumentException::class.java) {
            JobSpec("parse.pdf", timeoutMillis = JobSpec.MIN_TIMEOUT_MILLIS - 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            JobSpec("parse.pdf", timeoutMillis = JobSpec.MAX_TIMEOUT_MILLIS + 1)
        }
    }

    @Test
    fun `input entry count is bounded`() {
        val allowed = JobSpec("parse.pdf", input = (1..JobSpec.MAX_INPUT_ENTRIES).associate { "k$it" to "v" })
        assertEquals(JobSpec.MAX_INPUT_ENTRIES, allowed.input.size)

        assertThrows(IllegalArgumentException::class.java) {
            JobSpec(
                "parse.pdf",
                input = (1..JobSpec.MAX_INPUT_ENTRIES + 1).associate { "k$it" to "v" },
            )
        }
    }

    @Test
    fun `blank, oversized keys and oversized values are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            JobSpec("parse.pdf", input = mapOf(" " to "value"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            JobSpec("parse.pdf", input = mapOf("k".repeat(JobSpec.MAX_INPUT_KEY_LENGTH + 1) to "value"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            JobSpec("parse.pdf", input = mapOf("key" to "v".repeat(JobSpec.MAX_INPUT_VALUE_LENGTH + 1)))
        }
    }

    @Test
    fun `the total input budget is enforced`() {
        val value = "x".repeat(JobSpec.MAX_INPUT_VALUE_LENGTH)
        assertThrows(IllegalArgumentException::class.java) {
            JobSpec(
                "parse.pdf",
                input = (1..4).associate { "key$it" to value },
            )
        }
    }

    @Test
    fun `job ids are opaque but non-blank and bounded`() {
        assertEquals("job-1", JobId("job-1").value)
        assertThrows(IllegalArgumentException::class.java) { JobId(" ") }
        assertThrows(IllegalArgumentException::class.java) {
            JobId("a".repeat(JobId.MAX_LENGTH + 1))
        }
    }
}
