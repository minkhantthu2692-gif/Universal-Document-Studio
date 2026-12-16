package com.universaldocumentstudio.app.domain.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedPageCacheTest {
    private val key0 = PageCacheKey(0, 0)
    private val key1 = PageCacheKey(1, 0)
    private val key2 = PageCacheKey(2, 0)

    @Test
    fun `evicts the least recently used entry by bytes`() {
        val cache = BoundedPageCache(maxBytes = 100)
        val first = FakeRenderedImage(60)
        val second = FakeRenderedImage(60)

        cache.put(key0, first)
        cache.put(key1, second)

        assertNull(cache.get(key0))
        assertTrue(first.closed)
        assertSame(second, cache.get(key1))
        assertEquals(1, cache.size)
        assertEquals(60L, cache.totalBytes)
    }

    @Test
    fun `reads refresh recency before eviction`() {
        val cache = BoundedPageCache(maxBytes = 120)
        val first = FakeRenderedImage(60)
        val second = FakeRenderedImage(60)
        val third = FakeRenderedImage(60)

        cache.put(key0, first)
        cache.put(key1, second)
        cache.get(key0)
        cache.put(key2, third)

        assertSame(first, cache.get(key0))
        assertNull(cache.get(key1))
        assertTrue(second.closed)
        assertSame(third, cache.get(key2))
    }

    @Test
    fun `enforces the entry count cap`() {
        val cache = BoundedPageCache(maxBytes = 10_000, maxEntries = 2)
        val first = FakeRenderedImage()
        val second = FakeRenderedImage()
        val third = FakeRenderedImage()

        cache.put(key0, first)
        cache.put(key1, second)
        cache.put(key2, third)

        assertNull(cache.get(key0))
        assertTrue(first.closed)
        assertEquals(2, cache.size)
    }

    @Test
    fun `replacing a key closes the replaced raster`() {
        val cache = BoundedPageCache(maxBytes = 1_000)
        val first = FakeRenderedImage(10)
        val replacement = FakeRenderedImage(20)

        cache.put(key0, first)
        cache.put(key0, replacement)

        assertTrue(first.closed)
        assertSame(replacement, cache.get(key0))
        assertEquals(20L, cache.totalBytes)
    }

    @Test
    fun `remove closes the raster and shrinks the total`() {
        val cache = BoundedPageCache(maxBytes = 1_000)
        val image = FakeRenderedImage(30)
        cache.put(key0, image)

        val removed = cache.remove(key0)

        assertSame(image, removed)
        assertTrue(image.closed)
        assertEquals(0L, cache.totalBytes)
        assertFalse(cache.contains(key0))
    }

    @Test
    fun `clear closes every retained raster`() {
        val cache = BoundedPageCache(maxBytes = 1_000)
        val first = FakeRenderedImage(10)
        val second = FakeRenderedImage(10)
        cache.put(key0, first)
        cache.put(key1, second)

        cache.clear()

        assertTrue(first.closed)
        assertTrue(second.closed)
        assertEquals(0, cache.size)
        assertEquals(0L, cache.totalBytes)
    }

    @Test
    fun `retains a single raster larger than the budget`() {
        val cache = BoundedPageCache(maxBytes = 50)
        val large = FakeRenderedImage(60)

        cache.put(key0, large)

        assertSame(large, cache.get(key0))
        assertEquals(1, cache.size)
        assertEquals(60L, cache.totalBytes)
    }

    @Test
    fun `failed release does not break eviction`() {
        val cache = BoundedPageCache(maxBytes = 60) { throw IllegalStateException("release-failed") }
        cache.put(key0, FakeRenderedImage(60))
        cache.put(key1, FakeRenderedImage(60))

        assertNull(cache.get(key0))
        assertEquals(1, cache.size)
    }
}
