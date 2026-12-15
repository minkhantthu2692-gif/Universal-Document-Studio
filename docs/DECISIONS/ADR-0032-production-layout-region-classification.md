# ADR-0032: Production layout region classification and reading order (P2.10)

- Status: Accepted
- Date: 2026-12-15

## Context

P0.12 measured a pure-Kotlin projection baseline and committed a reproducible 7-sample synthetic
layout/table/equation corpus (`tools/layout_spike/corpus/`). P2.8 introduced the production
`domain.layout`/`data.layout` contracts and projection layout/table engines, but the layout engine
emitted only `COLUMN` regions and left region roles and non-column reading order unclassified.
`AGENTS.md`, `docs/specs/LAYOUT_ANALYSIS.md`, `docs/specs/TABLE_FIGURE_EXTRACTION.md` and
`docs/specs/CONFIDENCE_UNCERTAINTY.md` require replaceable Compose-free contracts, bounded input
and output, off-main-thread cooperative cancellation, immutable sources, explicit unsupported
capabilities and typed outcomes without inventing regions, text, confidence or calibrated scores.

Span-aware table structure, cell OCR, maths recognition, handwritten/printed OCR changes, Document
IR integration, editing, export, AI/cloud, downloads, UI, dependencies and Room schema changes are
out of scope. Later extraction/review tasks and real-device benchmarking remain later work.

## Decisions

1. **Compose-free composition contracts behind replaceable interfaces.** `domain.layout` adds
   `LayoutRegionZone` (`TOP_MARGIN`, `BODY`, `BOTTOM_MARGIN`), validated
   `LayoutRegionCandidate` (tight bounds, non-empty observed line boxes, zone, non-negative body
   column index), `LayoutRegionClassification`, `LayoutRegionClassifier` and
   `LayoutReadingOrderResolver`. Both interfaces expose stable engine ids/versions and receive only
   geometry already observed on the page. `ProjectionLayoutAnalysisEngine` accepts a classifier and
   reading-order resolver through constructor injection, defaulting to the projection adapters.
2. **Page zones and margin candidates.** The engine derives a top margin (`0..round(H * 0.09)`) and
   bottom margin (`round(H * 0.90)..H`). Horizontal ink bands with a 6 px gap and 4 px minimum
   height are tightened into line boxes. A non-empty top-margin group becomes one `TOP_MARGIN`
   candidate and a non-empty bottom-margin group one `BOTTOM_MARGIN` candidate. The default
   classifier labels these `HEADING` and `FOOTER` respectively. Running header/footer repetition
   and semantic heading/figure/text-block disambiguation are not inferred;
   `HEADER_FOOTER_CLASSIFICATION`, `TEXT_BLOCK_CLASSIFICATION` and `FIGURE_REGION_DETECTION` remain
   explicitly unsupported.
3. **Body columns, blocks and merged equations.** The body band is projected vertically with an
   empty threshold of `max(1, ceil(0.002 * max))`, a 24 px minimum gutter and 8 px minimum column
   width. Each column is projected horizontally (2 px gap, 4 px minimum height) and tightened. A
   column is split into blocks only at a gap larger than `max(40 px, 2.5 * median(line gaps))`.
   Consecutive blocks that both satisfy the equation prior in one column are merged into one
   candidate before IDs and lines are finalized.
4. **Geometry-justified region classification.** The default `ProjectionRegionClassifier`
   (`projection-region-classifier` v1) maps margins to `HEADING`/`FOOTER`. A body candidate becomes
   `EQUATION` only under the structural prior already measured in P0.12: width at most 0.55 of page
   width, block centre within 0.10 of page width from page centre, at most 8 lines, and at least
   0.6 of lines centred within 0.25 of block width. Other body candidates remain `COLUMN`. This is
   a layout prior, not maths recognition. The unsupported set now drops `HEADING_CLASSIFICATION`,
   `TABLE_REGION_DETECTION` and `EQUATION_REGION_DETECTION`, while retaining text-block, figure,
   header/footer semantics, skew/rotation, vertical text and calibrated confidence.
5. **Whitespace-grid table-region prior.** Before body blocks are split, the engine checks for a
   whitespace-grid table: at least two body columns, at least two lines in every column, at least
   four lines total, and all lines cluster into at least two rows using a centre tolerance of
   `max(2 px, round(0.5 * median line height))`. Every row must contain lines from at least two
   columns, and the median inter-row gap must be at least `1.5 * median line height`. When the
   prior holds, all body lines form one `TABLE` region spanning the union of their bounds. Ruled,
   bordered, merged-cell, nested and cell-text recognition remain `ProjectionTableStructureEngine`
   and P2.11 work; no grid, span, cell text or figure is invented.
6. **Explicit reading-order resolver and stable final numbering.** The default
   `ProjectionReadingOrderResolver` (`projection-reading-order` v1) orders regions by zone rank
   (`TOP_MARGIN` 0, `BODY` 1, `BOTTOM_MARGIN` 2), then body `columnIndex`, then top, left and input
   index. Single-flow columns use column index 0 and therefore read top-to-bottom. The resolver
   must return a permutation of the input indices; any other result becomes a typed
   `Failure(UNKNOWN)` with bounded detail rather than a partial or guessed order. Final region ids
   and reading orders are reassigned from 0 in resolved order; lines are sorted top/left/right/
   bottom within each region and renumbered from 0. Overlap diagnostics are computed on final
   regions. Every region still carries explicit `LayoutConfidence.Unknown`.
7. **Provisional thresholds, no dependency or schema change.** New classification/table/equation
   thresholds live in validated `ProjectionLayoutThresholds` defaults, calibrated only on the
   synthetic committed corpus. `ProjectionLayoutAnalysisEngine` is engine version `"2"`. No new
   library, dependency, native artifact, Room schema or UI is introduced; existing input/output
   caps, source immutability, off-main-thread execution and cooperative cancellation are preserved.

## Consequences

- Callers get layout regions with explicit `HEADING`, `COLUMN`, `TABLE`, `EQUATION` or `FOOTER`
  roles and deterministic reading order through replaceable Compose-free interfaces, while still
  receiving explicit `Unknown` confidence and typed unsupported capabilities.
- The region prior is intentionally conservative and synthetic-corpus calibrated. Clean horizontal
  pages with simple margins, columns, whitespace-grid tables and centred display equations are
  covered. Figures, text blocks, running headers/running footer semantics, ruled/merged/nested
  tables, cell text, maths recognition, skew, perspective, vertical text, overlapping/irregular
  layouts, Burmese/mixed-script layout and calibrated confidence remain unsupported or unmeasured.
- The P0.12 spike remains separately testable and production code does not depend on `spike.*`.
  Host tests reuse the committed corpus through the test-only JVM `ImageIO` decoder; the opt-in
  device-gated test compiles but was not executed because no device/emulator was attached.

## Verification

- `:app:testDebugUnitTest`: 448 tests passed, 0 failures, 0 errors across 56 suites (442 baseline
  + 6 new: 4 composition/candidate/threshold/classifier/resolver tests and 2
  injected-classifier/reading-order and invalid-permutation engine tests; the engine corpus test was
  rewritten for classification/order/IoU). The 7 P0.12 samples produce exact expected region
  kinds/order and ground-truth IoU >= 0.9 in increasing detected reading order, zero diagnostics,
  source SHA-256 immutability, `Unknown` confidence and updated unsupported features.
- `:app:testDebugScreenshotTestDefaultTestSuite`: 18 previews passed, 0 failures; no visual change
  and no reference was modified.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` and
  `:app:lintDebug` passed; lint reports 0 errors and the same 8 existing warnings.
- Release APK: 40,068,133 B (38.21 MiB), unchanged from P2.9; `releaseRuntimeClasspath` remains
  144 modules; `merged_native_libs/release` remains 24 `.so` files; no dependency or Room schema
  changed.
- `AndroidLayoutAnalysisInstrumentedTest` compiled in `assembleDebugAndroidTest`; it remains
  opt-in (`-e layoutFixture <path>`) and was not executed because no device/emulator was attached.
