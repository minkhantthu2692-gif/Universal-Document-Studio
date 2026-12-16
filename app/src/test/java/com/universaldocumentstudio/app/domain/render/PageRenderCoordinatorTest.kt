package com.universaldocumentstudio.app.domain.render

import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PageRenderCoordinatorTest {
    private val source = File("unused.pdf")

    private fun target(pageIndex: Int) = PageRenderTarget(pageIndex, 100, 200)

    @Test
    fun `renders a window and serves later requests from the cache`() = runTest {
        val renderer = FakePageRenderer()
        val cache = BoundedPageCache(maxBytes = 1_000)
        val coordinator = PageRenderCoordinator(renderer, cache, UnconfinedTestDispatcher(testScheduler))

        val first = coordinator.renderWindow(source, listOf(target(0), target(1), target(2)), 0)

        assertEquals(listOf(0, 1, 2), renderer.requestedPages)
        assertEquals(3, cache.size)
        assertTrue(first.results.values.all { it is PageRenderResult.Success })

        val second = coordinator.renderWindow(source, listOf(target(0), target(1)), 0)

        assertEquals(3, renderer.calls)
        assertTrue(second.results.values.all { it is PageRenderResult.Success })
    }

    @Test
    fun `cache keys are separated by scale bucket`() = runTest {
        val renderer = FakePageRenderer()
        val coordinator = PageRenderCoordinator(renderer, BoundedPageCache(maxBytes = 1_000), UnconfinedTestDispatcher(testScheduler))

        coordinator.renderWindow(source, listOf(target(0)), scaleBucket = 0)
        coordinator.renderWindow(source, listOf(target(0)), scaleBucket = 1)

        assertEquals(2, renderer.calls)
        assertEquals(2, coordinator.cachedPageCount)
    }

    @Test
    fun `failures are not cached`() = runTest {
        val renderer = FakePageRenderer { request ->
            PageRenderResult.Failure(PageRenderFailureReason.CORRUPT_OR_INVALID, "page=${request.pageIndex}")
        }
        val cache = BoundedPageCache(maxBytes = 1_000)
        val coordinator = PageRenderCoordinator(renderer, cache, UnconfinedTestDispatcher(testScheduler))

        coordinator.renderWindow(source, listOf(target(0)), 0)
        coordinator.renderWindow(source, listOf(target(0)), 0)

        assertEquals(2, renderer.calls)
        assertEquals(0, cache.size)
    }

    @Test
    fun `unsupported results are not cached`() = runTest {
        val renderer = FakePageRenderer {
            PageRenderResult.Unsupported(PageRenderUnsupportedReason.SOURCE_TYPE_UNSUPPORTED)
        }
        val cache = BoundedPageCache(maxBytes = 1_000)
        val coordinator = PageRenderCoordinator(renderer, cache, UnconfinedTestDispatcher(testScheduler))

        val window = coordinator.renderWindow(source, listOf(target(0)), 0)

        assertTrue(window.result(0) is PageRenderResult.Unsupported)
        assertEquals(0, cache.size)
    }

    @Test
    fun `unexpected renderer exceptions become typed failures`() = runTest {
        val renderer = object : PageRenderer {
            override val rendererId: String = "throwing-renderer"

            override suspend fun render(request: PageRenderRequest): PageRenderResult =
                throw IllegalStateException("boom")
        }
        val cache = BoundedPageCache(maxBytes = 1_000)
        val coordinator = PageRenderCoordinator(renderer, cache, UnconfinedTestDispatcher(testScheduler))

        val window = coordinator.renderWindow(source, listOf(target(0)), 0)

        val result = window.result(0)
        assertTrue(result is PageRenderResult.Failure)
        assertEquals(PageRenderFailureReason.RENDER_FAILED, (result as PageRenderResult.Failure).reason)
        assertEquals(0, cache.size)
    }

    @Test
    fun `cancellation propagates and leaves the cache empty`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val renderer = object : PageRenderer {
            override val rendererId: String = "blocking-renderer"

            override suspend fun render(request: PageRenderRequest): PageRenderResult {
                gate.await()
                return PageRenderResult.Success(RenderedPage(request.pageIndex, FakeRenderedImage()))
            }
        }
        val coordinator = PageRenderCoordinator(renderer, BoundedPageCache(maxBytes = 1_000), UnconfinedTestDispatcher(testScheduler))

        val job = launch { coordinator.renderWindow(source, listOf(target(0)), 0) }
        job.cancel()
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(0, coordinator.cachedPageCount)
    }

    @Test
    fun `clear cache closes retained rasters`() = runTest {
        val images = mutableListOf<FakeRenderedImage>()
        val renderer = FakePageRenderer { request ->
            val image = FakeRenderedImage(16)
            images += image
            PageRenderResult.Success(RenderedPage(request.pageIndex, image))
        }
        val coordinator = PageRenderCoordinator(renderer, BoundedPageCache(maxBytes = 1_000), UnconfinedTestDispatcher(testScheduler))

        coordinator.renderWindow(source, listOf(target(0), target(1)), 0)
        coordinator.clearCache()

        assertEquals(2, images.size)
        assertTrue(images.all { it.closed })
        assertEquals(0, coordinator.cachedPageCount)
        assertEquals(0L, coordinator.cachedBytes)
    }
}
