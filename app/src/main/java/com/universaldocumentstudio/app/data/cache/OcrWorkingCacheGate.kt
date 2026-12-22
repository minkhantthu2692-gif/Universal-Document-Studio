package com.universaldocumentstudio.app.data.cache

import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Process-wide read/write gate around the disposable Tesseract working cache.
 *
 * OCR recognition holds a read lock while staging and using traineddata copies; cache clearing
 * takes the write lock so it cannot remove staged files from underneath an active recognition.
 */
internal object OcrWorkingCacheGate {
    private val lock = ReentrantReadWriteLock(true)

    fun <T> withRead(block: () -> T): T = lock.read { block() }

    fun <T> withWrite(block: () -> T): T = lock.write { block() }
}
