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

## Implementation status (P0.9)
No extraction/export pipeline implements these rules yet. The PDF, DOCX, PPTX and text spikes run on the caller thread; Phase 2 tasks must add cooperative cancellation, stage progress, streaming ZIP/XML, page virtualization and bounded caches before any of these limits can be claimed.
