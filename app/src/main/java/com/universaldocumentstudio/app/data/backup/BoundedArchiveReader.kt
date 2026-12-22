package com.universaldocumentstudio.app.data.backup

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Result of a bounded stream read before a user-selected backup archive is previewed. */
internal sealed interface BoundedStreamRead {
    data class Success(val bytes: ByteArray) : BoundedStreamRead
    data object TooLarge : BoundedStreamRead
    data object Failed : BoundedStreamRead
}

/**
 * Reads [input] until EOF, stopping as soon as more than [maxBytes] would be read.
 *
 * The caller owns and closes [input]. Read failures return [BoundedStreamRead.Failed] instead of
 * propagating IO exceptions into UI callers, and no unbounded buffer is ever allocated.
 */
internal fun readBoundedStream(input: InputStream, maxBytes: Long): BoundedStreamRead {
    if (maxBytes < 0L) return BoundedStreamRead.Failed
    return try {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read.toLong()
            if (total > maxBytes) return BoundedStreamRead.TooLarge
            output.write(buffer, 0, read)
        }
        BoundedStreamRead.Success(output.toByteArray())
    } catch (_: Exception) {
        BoundedStreamRead.Failed
    }
}

private const val BUFFER_BYTES = 8 * 1024
