# Performance and Background Work

## Rules
- Main thread is for UI only.
- Coroutines for cancellable in-process work.
- WorkManager for persistent/deferrable jobs such as long extraction/export when appropriate.
- Progress stages: queued, validating, parsing, OCR, normalizing, reconstructing, saving, completed, failed, cancelled.
- Cooperative cancellation between pages/parts.
- Streaming ZIP/XML parsing.
- Visible-page rendering and bounded prefetch.
- LRU bitmap and thumbnail caches with memory-aware limits.
- Downsample large images for preview; preserve original asset for export.
- Debounced autosave and transactional commits.
- Avoid excessive wake locks and foreground services.
- Expose diagnostics for memory, job failures and cache sizes without collecting document content.

## Implementation status (P3.2, refreshed UI.5 and P6.8)
P6.8 moved backup archive work off the main dispatcher: `BackupCoordinator` runs `create`, `preview` and `restore` (ZIP traversal, JSON, hashing, optional PBKDF2/AES-GCM and rollback) on an injectable IO dispatcher, and the backup import screen reads a selected SAF archive through the bounded `readBoundedStream` helper on `Dispatchers.IO`. Oversized app-private index/summary reads are bounded (`LocalSourceStore`, `ExportDestinationStore`, `LocalOcrLanguagePackRepository`, `LocalExtractionResultStore.latestForSource`). Host-JVM tests verify functional bounds and dispatcher usage only; no on-device timing, peak-memory or low/mid-range device measurements were collected, and no continuous benchmark gate exists. See `docs/TESTING/PRODUCTION_VERIFICATION.md` (ADR-0066).

## Implementation status (P3.2, refreshed UI.5)
PDF, DOCX, PPTX and OCR engines provide bounded, IO-dispatched work with cooperative cancellation. P3.2 adds visible-plus-prefetch page virtualization, IR page-size to pixel conversion, a byte/entry-bounded LRU raster cache with a runtime-derived budget, and an IO-dispatched render coordinator; the platform PDF renderer caps target pixels, opens one page at a time and closes pages/renderers/descriptors defensively. UI.5 adds a reusable `ui.render.VirtualizedPageViewer` Compose seam with bounded prefetch, scroll-state-derived windowing and lifecycle-safe raster release, but it is not mounted to a real document source; thumbnails and disk caches are not implemented, and on-device latency/PSS results are not claimed.
