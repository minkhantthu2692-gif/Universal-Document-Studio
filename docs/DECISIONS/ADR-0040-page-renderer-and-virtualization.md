# ADR-0040: Page renderer and virtualization (P3.2)

- Status: Accepted
- Date: 2026-12-16
- Related: ADR-0005, ADR-0007, ADR-0039, `docs/specs/PERFORMANCE.md`,
  `docs/specs/DOCUMENT_IR.md`, `docs/ARCHITECTURE.md`

## Context

P3.1 normalizes extraction results into Document IR v2, but nothing in the production app can
rasterize a source page. `docs/specs/PERFORMANCE.md` requires visible-page rendering with bounded
prefetch, memory-aware bitmap caches and no rendering on the main thread. ADR-0007 already approves
the platform `android.graphics.pdf.PdfRenderer` for PDF preview on API 26+. The rendering layer must
stay replaceable, Compose-free in its domain contracts and honest about unsupported sources and
failures.

## Decision

1. **Add a Compose-free `domain.render` layer.** `PageRenderer` and `RenderedImage` define the
   replaceable raster contract. `PageRenderResult` is a sealed `Success`/`Unsupported`/`Failure` with
   typed unsupported reasons (`RENDERER_UNAVAILABLE`, `SOURCE_TYPE_UNSUPPORTED`,
   `PAGE_OUT_OF_RANGE`) and failure reasons (`SOURCE_NOT_FOUND`, `EMPTY_DOCUMENT`, `IO_ERROR`,
   `CORRUPT_OR_INVALID`, `PASSWORD_REQUIRED`, `PASSWORD_INVALID`, `RENDER_LIMIT_EXCEEDED`,
   `RENDER_FAILED`, `UNKNOWN`). `PageRenderLimits` caps each target at 8,192 px per side and
   16,000,000 px total.
2. **Size pages from Document IR, never from a guess.** `PageSizing` converts point, EMU and pixel
   page sizes at a caller-supplied zoom and density. `PERCENT` and `UNKNOWN` units return null so a
   caller shows an explicit placeholder instead of inventing dimensions.
3. **Virtualize with explicit geometry.** `PageVirtualizer` is a pure function over page heights,
   gap, viewport, scroll offset and prefetch count. It returns cumulative page tops, total height and
   clamped visible/prefetch index ranges. Scrolling is clamped to the document so the last page is
   reachable and a non-empty document never reports an empty window.
4. **Bound raster retention.** `BoundedPageCache` is a thread-safe access-order LRU bounded by both
   bytes and entry count; eviction, replacement, removal and clear close the evicted `RenderedImage`.
   A single raster larger than the budget is retained as the only entry. `PageCacheBudget` derives a
   conservative budget from process heap with an 8 MiB floor.
5. **Coordinate rendering off the UI thread.** `PageRenderCoordinator` renders a requested window
   through the renderer/cache on an IO dispatcher. Cache hits skip rendering; failures and unsupported
   outcomes are never cached; unexpected exceptions become `RENDER_FAILED`; coroutine cancellation is
   rethrown. The cache owns cached rasters, and `clearCache` releases them on teardown.
6. **Use the platform PDF renderer for PDF sources only.** `data.render.PlatformPdfPageRenderer` opens
   the source read-only, renders one page into an owned white ARGB_8888 bitmap with
   `RENDER_MODE_FOR_DISPLAY`, enforces pixel limits before allocation, maps password/corruption/IO
   conditions to typed outcomes, recycles the bitmap on failure and closes the page, renderer and file
   descriptor defensively. It reopens the document per call to keep ownership simple.
   `AndroidPageRenderers` selects it for `SourceType.PDF` and returns a typed
   `SOURCE_TYPE_UNSUPPORTED` renderer for every other format, which stays IR-only for now.
7. **Deliver no viewer UI in this task.** No Compose page surface, navigation entry, thumbnail cache,
   disk cache, export consumer or working-project wiring is added. P3.2 delivers the layer a later
   viewer/editor task will consume.

## Consequences

- Rendering contracts are host-JVM testable because they contain no Compose or Android framework
  types; the Android bitmap wrapper lives in `data.render`.
- Unsupported sources and failures are explicit; nothing fabricates page content, size or success.
- Cached rasters are released on eviction/teardown, and the coordinator never performs raster work on
  the calling/UI thread.
- Password-protected PDFs report `PASSWORD_REQUIRED`/`PASSWORD_INVALID` because no decryption path is
  wired; they are not treated as corrupt or rendered blank.
- Reopening the PDF per page reduces throughput in exchange for simple, leak-resistant ownership; a
  session-based renderer can be added behind the same contract.
- No dependency, Room schema or Document IR schema changes. No on-device raster, timing, PSS or
  password behaviour is verified because no device/emulator was attached.
- A Compose viewer, processed/original comparison, thumbnails, disk caching and renderer integration
  with review/editor navigation remain later work.
