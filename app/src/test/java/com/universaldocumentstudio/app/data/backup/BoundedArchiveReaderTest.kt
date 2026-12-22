package com.universaldocumentstudio.app.data.backup

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedArchiveReaderTest {

    @Test
    fun `reads a stream up to and including the exact limit`() {
        val bytes = ByteArray(32) { it.toByte() }

        val result = readBoundedStream(ByteArrayInputStream(bytes), maxBytes = 32L)

        assertTrue(result is BoundedStreamRead.Success)
        assertArrayEquals(bytes, (result as BoundedStreamRead.Success).bytes)
    }

    @Test
    fun `accepts an empty stream`() {
        val result = readBoundedStream(ByteArrayInputStream(ByteArray(0)), maxBytes = 0L)

        assertTrue(result is BoundedStreamRead.Success)
        assertEquals(0, (result as BoundedStreamRead.Success).bytes.size)
    }

    @Test
    fun `rejects a stream larger than the limit`() {
        val result = readBoundedStream(
            ByteArrayInputStream(ByteArray(33)),
            maxBytes = 32L,
        )

        assertTrue(result is BoundedStreamRead.TooLarge)
    }

    @Test
    fun `read failure returns failed instead of throwing`() {
        val failing = object : InputStream() {
            override fun read(): Int = throw IOException("boom")
        }

        val result = readBoundedStream(failing, maxBytes = 32L)

        assertTrue(result is BoundedStreamRead.Failed)
    }

    @Test
    fun `negative limit fails without reading`() {
        val result = readBoundedStream(ByteArrayInputStream(ByteArray(1)), maxBytes = -1L)

        assertTrue(result is BoundedStreamRead.Failed)
    }
}
