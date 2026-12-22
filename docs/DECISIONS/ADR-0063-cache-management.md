# ADR-0063: Cache management

- **Date**: 2026-12-22
- **Status**: Completed (P6.5)
- **Related**: ADR-0022, ADR-0044, ADR-0062, `docs/specs/SETTINGS.md`, `docs/specs/OCR_LANGUAGE_PACKS.md`, `docs/ARCHITECTURE.md`

## Context

P6.5 requires regenerable caches to stay separate from originals, project data,
extracted content and installed OCR language packs; categories and sizes must
be visible; only selected categories may be cleared; and previews/OCR working
files must recover after clearing. At this point the only persisted disk cache
inside app-private `cacheDir` is Tesseract staged traineddata (`ocr-tessdata`);
there is no disk thumbnail/preview cache yet (P3.2 page rasters are in-memory
only). Cache clearing therefore must be narrowly scoped, safe to run while OCR
recognition is active, and honest about partial failures and unavailable
preview-cache guarantees.

## Decision

1. **Keep a Compose-free cache contract.** `domain.cache` defines
   `CacheCategory` (`OCR_WORKING_FILES`, `OTHER_TEMPORARY_FILES`),
   `CacheCategoryUsage`, `CacheUsage`, typed measure/clear results and the
   `CacheManager` interface. Filesystem paths and Android types never cross into
   UI state.

2. **Scope deletion strictly to app `cacheDir`.** `data.cache.FileCacheManager`
   measures and clears only `cacheDir`. `OCR_WORKING_FILES` maps to
   `cacheDir/ocr-tessdata`; `OTHER_TEMPORARY_FILES` maps to all other children
   of `cacheDir`. Measurement and deletion run on an IO dispatcher with
   cooperative cancellation, skip symbolic links when measuring and remove them
   without following when clearing, and saturate size accounting. Clearing is
   per selected category; it re-measures before and after, reports freed bytes,
   treats a category as cleared only when no measurable files remain, and
   reports unreadable or residual entries as failed instead of claiming
   success. Durable `filesDir` roots, Room data, app settings and installed OCR
   packs are never referenced.

3. **Serialize OCR recognition against OCR cache deletion.** A process-wide
   fair `ReentrantReadWriteLock` (`OcrWorkingCacheGate`) lets Tesseract
   recognition hold a read lock while staging and using traineddata copies;
   clearing `OCR_WORKING_FILES` takes the write lock. Cache deletion cannot
   remove staged files from underneath active recognition, and the next
   recognition restages verified data from durable installed packs. The OCR
   runtime uses the same `ocr-tessdata` directory constant as the cache manager
   so the two cannot drift apart.

4. **Expose a nested content-only Cache Management screen.**
   `SettingsRoute.CacheManagement` is saved/restored as
   `SETTINGS_CACHE_MANAGEMENT` and listed in the Settings `Data` group.
   `CacheManagementViewModel` limits measurement/clear operations to one at a
   time, allows selection only for non-empty categories, keeps failed
   categories selected for retry, clears only selected categories, re-measures
   after clearing, and exposes loading/error/retry, partial-failure, complete
   notice and confirmation-dialog states. `CacheManagementScreen` uses Material
   3 components, an `AlertDialog` for the short destructive confirmation,
   polite live-region status cards, localized EN/Myanmar copy and an explicit
   safety card. Zero sizes use a localized zero-size string because Android's
   `Formatter` placeholder output is unsuitable in host screenshot renders.
   Overview copy states the honest limits rather than promising disk preview
   caches that do not exist.

## Verification

- Focused host-JVM tests passed (66 total, 0 failed, 0 skipped):
  `FileCacheManagerTest` (5), `CacheManagementViewModelTest` (11),
  `StudioNavigationStateTest` (22), `StringResourceParityTest` (2),
  `TesseractPackLayoutTest` (7), `LocalPrintedOcrRecognizerTest` (14) and
  `ExtractionJobHandlerTest` (5).
- Added compiled-but-unexecuted `CacheManagementScreenTest` (6 tests) and
  updated compiled `SettingsOverviewScreenTest` and
  `StudioNavigationShellTest`; no device/emulator was attached.
- Screenshot suite passed with 90 previews: 3 Cache Management previews and 1
  navigation Cache Management preview were added; the navigation Settings
  overview reference was regenerated for the new cache row.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug`
  passed (0 errors; 21 warnings and 2 hints elsewhere, none in P6.5-changed
  files).

## Limitations

- No device/emulator is attached: real cache directories, storage pressure,
  OCR/cache concurrency, Compose interactions, TalkBack and process-death
  restore were not executed on-device.
- No disk thumbnail/preview cache exists yet; clearing cannot be verified
  against one. In-memory page rasters are unaffected until the process ends.
- `OTHER_TEMPORARY_FILES` is reported as one aggregate category rather than
  enumerating individual framework/third-party cache children.
- Files held open or deleted concurrently by another component can produce a
  partial failure; the UI keeps failed categories selected for explicit retry.
- There is no automatic/scheduled cache cleanup, quota or size-based eviction,
  and no export/share cache management.
