# ADR-0030: Production layout and table-structure contracts with projection engines (P2.8)

- Status: Accepted
- Date: 2026-12-15

## Context

P0.12 measured a pure-Kotlin projection baseline in `spike.layout` and committed a synthetic
layout/table/equation corpus (`tools/layout_spike/corpus/`). It recovered clean column reading
order and borderless table grids, recovered no merged-cell spans and emitted no confidence.
P2.8 is the first production boundary for layout/table detection and review groundwork:
`AGENTS.md`, `docs/specs/LAYOUT_ANALYSIS.md`, `docs/specs/TABLE_FIGURE_EXTRACTION.md` and
`docs/specs/CONFIDENCE_UNCERTAINTY.md` require replaceable Compose-free contracts, bounded input,
off-main-thread cooperative cancellation, immutable source images, explicit uncertainty and no
invented cells, rows, reading order or confidence.

Handwriting, OCR changes, editing, export, AI/cloud, downloads, UI, dependencies and Room schema
changes are out of scope. P2.9 (quality/preprocessing), P2.10 (full layout/region classification),
P2.11 (span-aware table structure), P2.12 (maths), P2.14/P2.15 (confidence/review UI) remain later
tasks.

## Decisions

1. **Compose-free domain contracts, concrete data adapters.** `domain.layout` defines
   `LayoutRect`, `LayoutEngineId`, `LayoutRegionKind`, explicit `LayoutConfidence`
   (`Unknown`/scale-tagged `Reported`), `LayoutRegion`, `LayoutLine`, `LayoutDiagnostic`,
   `LayoutUnsupportedFeature`, `LayoutPage`, `LayoutAnalysisLimits`,
   `LayoutAnalysisEngine`/`LayoutAnalyzer`, and the table equivalents
   (`TableCellSpan`, `TableCellSlot`, `TableStructure`, `TableStructureEngine`/
   `TableStructureAnalyzer`, `TableUnsupportedFeature`). `data.layout` holds the binary/decoder
   boundary and the concrete engines. No Android, Compose or document-view type crosses the
   domain boundary, and the engines can be replaced later (for example by an ONNX/TFLite model)
   without changing callers.
2. **Reuse the P0.12 baseline as a production projection engine, not a new model.** 
   `ProjectionLayoutAnalysisEngine` performs Otsu binarization, body-band gutter column detection,
   per-column tight line recovery and left-to-right column-major reading order with explicit
   zero-based reading-order indices. Only `LayoutRegionKind.COLUMN` regions are emitted; all
   other region kinds exist in the model as groundwork but are reported in
   `unsupportedFeatures` and never guessed. Provisional thresholds live in one typed data class
   and are documented as calibrated only on the synthetic corpus.
3. **Do not fabricate confidence or structure.** Every result carries
   `LayoutConfidence.Unknown`; the projection engine has no calibrated probability. Table cells
   are grid slots with explicit `TableCellSpan.Unknown` (never a default 1x1 span), a `hasInk`
   observation, and explicit warnings for unrecovered merged/split spans, unrecognized cell text,
   nested tables, header designation and uncalibrated confidence. Text is not recognized and
   cells/rows are not inferred outside the caller-supplied region.
4. **Ruled/bordered tables return a typed `Unsupported` outcome.** Near-full-width ink rows or
   near-full-height ink columns indicate ruling strokes that the whitespace-projection engine
   cannot model, so `ProjectionTableStructureEngine` returns
   `TableUnsupportedReason.RULED_OR_BORDERED_TABLE_UNSUPPORTED` instead of a wrong grid. Empty
   regions, invalid regions, decode failures and oversized images return typed
   `TableFailureReason` values.
5. **Bounded image decoding and output caps.** `LayoutAnalysisLimits` bounds image bytes (64 MiB),
   dimension (12,000 px), pixel count (8,000,000), regions (2,000), lines (20,000) and table cells
   (10,000). `LayoutImageDecoder` separates dimension probing from luma decoding;
   `AndroidBitmapLayoutImageDecoder` probes with `inJustDecodeBounds`, rejects oversized images
   before allocating a bitmap, extracts luma row by row into a one-byte-per-pixel buffer and
   recycles the bitmap. Oversized or over-cap results are rejected with `OUTPUT_TOO_LARGE` or
   `IMAGE_TOO_LARGE` rather than silently downscaled or truncated. The source image is only read.
6. **Off-main-thread execution and cooperative cancellation.** `LocalLayoutAnalyzer` and
   `LocalTableStructureAnalyzer` validate the local image file, dispatch the blocking engine to an
   injectable IO dispatcher, propagate cancellation through a watcher flag checked by the engine
   between phases/rows, and enforce output caps. Cancellation is rethrown, never returned as an
   empty success.
7. **Groundwork for review, without UI.** Regions and lines carry stable IDs, bounds, explicit
   reading order and typed diagnostics (`OVERLAPPING_REGIONS` is checked and reported instead of
   silently reordered). Table cells carry bounds and unknown spans so a later review surface can
   correct them. No review UI, string or persistence change is added in P2.8.
8. **No dependency, schema or native change.** Only platform APIs (`android.graphics.BitmapFactory`
   plus Kotlin standard library/coroutines) are used. Room schema version 1, the 144-module
   runtime classpath and the 24 shipped native `.so` files are unchanged.

## Consequences

- Callers can run production layout/table analysis on a local image through replaceable,
  Compose-free contracts with typed unsupported/failure outcomes and bounded memory.
- Results are honest about their limits: no confidence number, no region classification other
  than columns, no merged-cell spans, no cell text and no ruled-table support. A review layer
  must show these gaps rather than present them as verified structure.
- The P0.12 spike remains separately testable and is not modified; production code does not
  depend on `spike.*` packages. Host tests exercise the production engines through a test-only
  JVM `ImageIO` decoder on the committed corpus.
- Real-world, Burmese, skewed, vertical, multi-font, nested, merged and ruled documents still
  require measurement and better engines in P2.10/P2.11; no Android performance, memory or
  accuracy claim is made without a device benchmark.

## Verification

- `:app:testDebugUnitTest`: 414 tests passed, 0 failures, 0 errors across 51 suites (388 baseline
  + 26 new: 9 model/geometry/validation, 5 layout coordinator, 4 table coordinator, 4 layout
  engine corpus/limits/cancellation, 4 table engine corpus/unsupported/limits). Corpus tests
  check 1/2/3-column ground-truth region IoU >= 0.9 with column-major reading order, exact 4x5
  borderless grid dimensions/separators with `Unknown` spans and hasInk observations, the merged
  sample's 3x4 grid with 12 grid slots (2 without ink) and `Unknown` spans, ruled-table
  `Unsupported`, source SHA-256 immutability and output caps.
- `:app:testDebugScreenshotTestDefaultTestSuite`: 18 previews passed, 0 failures; no visual
  change and no reference was modified.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` and
  `:app:lintDebug` passed; lint reports 0 errors and the 8 existing warnings.
- Release APK: 40,018,981 B (38.16 MiB), +32,768 B from P2.7 (39,986,213 B);
  `releaseRuntimeClasspath` remains 144 modules; `merged_native_libs/release` remains 24 `.so`.
- The opt-in device-gated `AndroidLayoutAnalysisInstrumentedTest` compiles; it requires
  `-e layoutFixture <path>` and skips safely without it. `adb devices -l` showed no device, so it
  was not executed and no on-device decode/layout timing or memory result is claimed.
