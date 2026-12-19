package com.universaldocumentstudio.app.ui.render

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.data.render.AndroidPageRenderers
import com.universaldocumentstudio.app.data.render.AndroidRenderedImage
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.render.BoundedPageCache
import com.universaldocumentstudio.app.domain.render.PageCacheBudget
import com.universaldocumentstudio.app.domain.render.PageCacheKey
import com.universaldocumentstudio.app.domain.render.PageRenderCoordinator
import com.universaldocumentstudio.app.domain.render.PageRenderFailureReason
import com.universaldocumentstudio.app.domain.render.PageRenderLimits
import com.universaldocumentstudio.app.domain.render.PageRenderResult
import com.universaldocumentstudio.app.domain.render.PageRenderTarget
import com.universaldocumentstudio.app.domain.render.PageRenderUnsupportedReason
import com.universaldocumentstudio.app.domain.render.PageRenderer
import com.universaldocumentstudio.app.domain.render.PageSizing
import com.universaldocumentstudio.app.domain.render.PageVirtualizer
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import java.io.File
import kotlin.math.roundToInt

object PageViewerTestTags {
    const val SURFACE = "page-viewer-surface"
    const val CANVAS = "page-viewer-canvas"
    const val EMPTY = "page-viewer-empty"
    const val NO_SOURCE = "page-viewer-no-source"

    fun page(index: Int): String = "page-viewer-page-$index"

    fun retry(index: Int): String = "page-viewer-retry-$index"
}

internal data class ViewerPageMetrics(
    val widthPx: Int,
    val heightPx: Int,
    val target: PageRenderTarget?,
    val sizeUnavailable: Boolean = false,
    val exceedsRenderLimit: Boolean = false,
)

internal fun viewerRenderWidthPx(viewportWidthPx: Int, zoom: Float): Int {
    require(viewportWidthPx > 0) { "viewportWidthPx must be positive" }
    require(zoom.isFinite() && zoom > 0f) { "zoom must be positive and finite" }
    return (viewportWidthPx * zoom).roundToInt().coerceAtLeast(1)
}

internal fun computeViewerPageMetrics(
    pageSizes: List<PageSize>,
    renderWidthPx: Int,
    densityDpi: Int,
    unavailableHeightPx: Int,
    limits: PageRenderLimits = PageRenderLimits(),
): List<ViewerPageMetrics> {
    require(renderWidthPx > 0) { "renderWidthPx must be positive" }
    require(densityDpi > 0) { "densityDpi must be positive" }
    require(unavailableHeightPx > 0) { "unavailableHeightPx must be positive" }
    return pageSizes.mapIndexed { index, pageSize ->
        val base = PageSizing.pixelSize(pageSize, zoom = 1.0, densityDpi = densityDpi)
        if (base == null) {
            return@mapIndexed ViewerPageMetrics(
                widthPx = renderWidthPx,
                heightPx = unavailableHeightPx,
                target = null,
                sizeUnavailable = true,
            )
        }
        val heightPx = (
            renderWidthPx.toDouble() * base.heightPx.toDouble() / base.widthPx.toDouble()
            ).roundToInt().coerceAtLeast(1)
        val target = if (limits.permits(renderWidthPx, heightPx)) {
            PageRenderTarget(
                pageIndex = index,
                widthPx = renderWidthPx,
                heightPx = heightPx,
            )
        } else {
            null
        }
        ViewerPageMetrics(
            widthPx = renderWidthPx,
            heightPx = heightPx,
            target = target,
            exceedsRenderLimit = target == null,
        )
    }
}

/**
 * Virtualized Compose document page viewer backed by the P3.2 render pipeline.
 *
 * The viewer lays out only the visible prefetch window, renders pages on the coordinator's IO
 * dispatcher, displays Android rasters, and maps missing sources, unknown page sizes, unsupported
 * formats and render failures to explicit states instead of fabricating content. The P3.2 cache is
 * bounded, but eviction here is non-destructive: the UI closes each raster only after its page slot
 * leaves composition, so an evicted page that is still being displayed is never recycled.
 *
 * Callers must pass a real [sourceFile] and the document's declared page sizes. The UI.5 sample
 * workspace has no source file, so it intentionally does not mount this viewer.
 */
@Composable
fun VirtualizedPageViewer(
    sourceFile: File?,
    sourceType: SourceType,
    pageSizes: List<PageSize>,
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
    password: String? = null,
    renderer: PageRenderer? = null,
) {
    require(zoom.isFinite() && zoom > 0f) { "zoom must be positive and finite" }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .testTag(PageViewerTestTags.SURFACE),
    ) {
        when {
            pageSizes.isEmpty() -> PageViewerMessage(
                text = stringResource(R.string.page_viewer_empty),
                modifier = Modifier.testTag(PageViewerTestTags.EMPTY),
            )

            sourceFile == null -> PageViewerMessage(
                text = stringResource(R.string.page_viewer_no_source),
                modifier = Modifier.testTag(PageViewerTestTags.NO_SOURCE),
            )

            else -> VirtualizedPageCanvas(
                sourceFile = sourceFile,
                sourceType = sourceType,
                pageSizes = pageSizes,
                zoom = zoom,
                password = password,
                renderer = renderer,
            )
        }
    }
}

@Composable
private fun VirtualizedPageCanvas(
    sourceFile: File,
    sourceType: SourceType,
    pageSizes: List<PageSize>,
    zoom: Float,
    password: String?,
    renderer: PageRenderer?,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportWidthPx = constraints.maxWidth
        val viewportHeightPx = constraints.maxHeight
        if (viewportWidthPx <= 0 || viewportHeightPx <= 0) return@BoxWithConstraints

        val density = LocalDensity.current
        val densityDpi = (density.density * 160f).roundToInt().coerceAtLeast(1)
        val renderWidthPx = viewerRenderWidthPx(viewportWidthPx, zoom)
        val unavailableHeightPx = with(density) { 140.dp.roundToPx() }.coerceAtLeast(1)
        val metrics = remember(pageSizes, renderWidthPx, densityDpi, unavailableHeightPx) {
            computeViewerPageMetrics(
                pageSizes = pageSizes,
                renderWidthPx = renderWidthPx,
                densityDpi = densityDpi,
                unavailableHeightPx = unavailableHeightPx,
            )
        }
        val gapPx = with(density) { StudioSpacing.medium.roundToPx() }

        VirtualizedPageContent(
            sourceFile = sourceFile,
            sourceType = sourceType,
            password = password,
            renderer = renderer,
            metrics = metrics,
            scaleBucket = renderWidthPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            gapPx = gapPx,
        )
    }
}

@Composable
private fun VirtualizedPageContent(
    sourceFile: File,
    sourceType: SourceType,
    password: String?,
    renderer: PageRenderer?,
    metrics: List<ViewerPageMetrics>,
    scaleBucket: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    gapPx: Int,
) {
    val density = LocalDensity.current
    val activeRenderer = remember(sourceType, renderer) {
        renderer ?: AndroidPageRenderers.create(sourceType)
    }
    val cache = remember(activeRenderer, sourceFile, password, metrics, scaleBucket) {
        BoundedPageCache(
            maxBytes = PageCacheBudget.fromRuntimeMemory(),
            onEvicted = {},
        )
    }
    DisposableEffect(cache) {
        onDispose { releasePageCache(cache) }
    }
    val coordinator = remember(activeRenderer, cache) {
        PageRenderCoordinator(activeRenderer, cache)
    }
    val results = remember(cache) { mutableStateMapOf<Int, PageRenderResult>() }
    var retryToken by remember(cache) { mutableIntStateOf(0) }

    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()
    val pageHeightsPx = remember(metrics) { metrics.map { it.heightPx } }
    val window by remember(metrics, gapPx, viewportHeightPx, verticalScroll) {
        derivedStateOf {
            PageVirtualizer.compute(
                pageHeightsPx = pageHeightsPx,
                gapPx = gapPx,
                viewportHeightPx = viewportHeightPx,
                scrollOffsetPx = verticalScroll.value.toLong(),
                prefetchCount = 1,
            )
        }
    }

    LaunchedEffect(
        sourceFile,
        password,
        coordinator,
        scaleBucket,
        window.firstPrefetch,
        window.lastPrefetch,
        retryToken,
    ) {
        if (window.prefetchIndices.isEmpty()) return@LaunchedEffect
        val targets = window.prefetchIndices.mapNotNull { index ->
            val target = metrics.getOrNull(index)?.target ?: return@mapNotNull null
            if (results[index] != null) null else target
        }
        if (targets.isEmpty()) return@LaunchedEffect
        val rendered = coordinator.renderWindow(
            sourceFile = sourceFile,
            targets = targets,
            scaleBucket = scaleBucket,
            password = password,
        )
        for (target in targets) {
            results[target.pageIndex] = rendered.result(target.pageIndex)
                ?: PageRenderResult.Failure(PageRenderFailureReason.UNKNOWN)
        }
    }

    val canvasWidthPx = maxOf(viewportWidthPx, metrics.maxOfOrNull { it.widthPx } ?: viewportWidthPx)
    val canvasWidthDp = with(density) { canvasWidthPx.toDp() }
    val totalHeightDp = longPxToDp(window.totalHeightPx, density.density)
    val canvasDescription = stringResource(R.string.page_viewer_canvas_description)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag(PageViewerTestTags.CANVAS)
            .semantics { contentDescription = canvasDescription }
            .horizontalScroll(horizontalScroll),
    ) {
        Box(
            modifier = Modifier
                .requiredWidth(canvasWidthDp)
                .fillMaxHeight()
                .verticalScroll(verticalScroll),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(totalHeightDp),
            ) {
                for (index in window.prefetchIndices) {
                    val entry = metrics[index]
                    val topDp = longPxToDp(window.pageTopsPx[index], density.density)
                    val pageWidthDp = with(density) { entry.widthPx.toDp() }
                    val pageHeightDp = with(density) { entry.heightPx.toDp() }
                    PageSlot(
                        index = index,
                        metrics = entry,
                        result = results[index],
                        cache = cache,
                        results = results,
                        scaleBucket = scaleBucket,
                        onRetry = { failedIndex ->
                            results.remove(failedIndex)
                            retryToken += 1
                        },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = topDp)
                            .width(pageWidthDp)
                            .height(pageHeightDp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PageSlot(
    index: Int,
    metrics: ViewerPageMetrics,
    result: PageRenderResult?,
    cache: BoundedPageCache,
    results: SnapshotStateMap<Int, PageRenderResult>,
    scaleBucket: Int,
    onRetry: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pageNumber = index + 1
    val pageDescription = stringResource(R.string.page_viewer_page_description, pageNumber)

    DisposableEffect(result, cache, results, scaleBucket, index) {
        onDispose {
            if (results[index] === result) {
                results.remove(index)
            }
            if (result is PageRenderResult.Success) {
                val key = PageCacheKey(index, scaleBucket)
                if (cache.get(key) === result.page.image) {
                    cache.remove(key)
                }
                result.page.image.close()
            }
        }
    }

    Surface(
        modifier = modifier
            .testTag(PageViewerTestTags.page(index))
            .semantics { contentDescription = pageDescription },
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        when {
            metrics.sizeUnavailable -> PageViewerStatus(
                text = stringResource(R.string.page_viewer_size_unavailable),
            )

            metrics.exceedsRenderLimit || metrics.target == null -> PageViewerStatus(
                text = stringResource(R.string.page_viewer_limit_exceeded),
            )

            result == null -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                StudioLoadingState(
                    label = stringResource(R.string.page_viewer_loading, pageNumber),
                    modifier = Modifier.padding(StudioSpacing.medium),
                )
            }

            result is PageRenderResult.Success -> {
                val bitmap = (result.page.image as? AndroidRenderedImage)?.bitmap
                if (bitmap != null && !bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = pageDescription,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    PageViewerStatus(
                        text = stringResource(R.string.page_viewer_image_unavailable),
                    )
                }
            }

            result is PageRenderResult.Unsupported -> PageViewerStatus(
                text = unsupportedMessage(result.reason),
            )

            result is PageRenderResult.Failure -> PageViewerError(
                text = failureMessage(result.reason),
                retryLabel = stringResource(R.string.page_viewer_retry),
                onRetry = { onRetry(index) },
                retryTestTag = PageViewerTestTags.retry(index),
            )
        }
    }
}

@Composable
private fun PageViewerMessage(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(StudioSpacing.large),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PageViewerStatus(
    text: String,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(StudioSpacing.medium),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PageViewerError(
    text: String,
    retryLabel: String,
    onRetry: () -> Unit,
    retryTestTag: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(StudioSpacing.medium),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.testTag(retryTestTag),
        ) {
            Text(retryLabel)
        }
    }
}

@Composable
private fun unsupportedMessage(reason: PageRenderUnsupportedReason): String = when (reason) {
    PageRenderUnsupportedReason.RENDERER_UNAVAILABLE ->
        stringResource(R.string.page_viewer_unsupported_renderer)

    PageRenderUnsupportedReason.SOURCE_TYPE_UNSUPPORTED ->
        stringResource(R.string.page_viewer_unsupported_source_type)

    PageRenderUnsupportedReason.PAGE_OUT_OF_RANGE ->
        stringResource(R.string.page_viewer_unsupported_page_range)
}

@Composable
private fun failureMessage(reason: PageRenderFailureReason): String = when (reason) {
    PageRenderFailureReason.SOURCE_NOT_FOUND ->
        stringResource(R.string.page_viewer_failure_source_missing)

    PageRenderFailureReason.EMPTY_DOCUMENT ->
        stringResource(R.string.page_viewer_failure_source_empty)

    PageRenderFailureReason.IO_ERROR ->
        stringResource(R.string.page_viewer_failure_io)

    PageRenderFailureReason.CORRUPT_OR_INVALID ->
        stringResource(R.string.page_viewer_failure_corrupt)

    PageRenderFailureReason.PASSWORD_REQUIRED ->
        stringResource(R.string.page_viewer_failure_password_required)

    PageRenderFailureReason.PASSWORD_INVALID ->
        stringResource(R.string.page_viewer_failure_password_invalid)

    PageRenderFailureReason.RENDER_LIMIT_EXCEEDED ->
        stringResource(R.string.page_viewer_failure_render_limit)

    PageRenderFailureReason.RENDER_FAILED,
    PageRenderFailureReason.UNKNOWN,
    -> stringResource(R.string.page_viewer_failure_generic)
}

internal fun releasePageCache(cache: BoundedPageCache) {
    cache.keys().forEach { key ->
        cache.remove(key)?.close()
    }
}

private fun longPxToDp(px: Long, density: Float): Dp =
    (px.toDouble() / density).toFloat().dp
