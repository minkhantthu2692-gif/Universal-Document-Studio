package com.universaldocumentstudio.app.domain.render

internal class FakeRenderedImage(override val byteSize: Int = 10) : RenderedImage {
    override val widthPx: Int = 1
    override val heightPx: Int = 1
    var closed: Boolean = false
        private set

    override fun close() {
        closed = true
    }
}

internal class FakePageRenderer(
    private val respond: (PageRenderRequest) -> PageRenderResult = { request ->
        PageRenderResult.Success(RenderedPage(request.pageIndex, FakeRenderedImage()))
    },
) : PageRenderer {
    override val rendererId: String = "fake-page-renderer"

    var calls: Int = 0
        private set
    val requestedPages = mutableListOf<Int>()

    override suspend fun render(request: PageRenderRequest): PageRenderResult {
        calls++
        requestedPages += request.pageIndex
        return respond(request)
    }
}
