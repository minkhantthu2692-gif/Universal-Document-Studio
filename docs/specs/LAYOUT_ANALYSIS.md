# Layout Analysis Specification

## Purpose
Recover document structure and reading order before editing or reconstruction, including irregular real-world layouts.

## Region families
- text blocks, paragraphs, headings, lists, captions
- headers, footers, page numbers, footnotes
- tables and table cells
- images, figures, charts and diagrams
- mathematical expressions and formulas
- handwritten regions
- stamps, signatures and annotations
- separators, borders and background objects

## Required outputs
For each region:
- stable region ID and parent/child relationships
- bounding box in original and processed coordinates
- source page
- structural role and content type
- reading-order index
- confidence and alternatives where supported
- analyzer engine ID/version and preprocessing variant

## Reading order
- Support single-column, multi-column, mixed and irregular layouts.
- Preserve reading order explicitly; do not rely only on top-to-bottom geometry.
- Allow human correction of reading order and region grouping.
- Flag ambiguous or overlapping regions instead of silently reordering content.

## Tables, figures and math
- Detect table boundaries even without visible borders.
- Preserve merged cells, split cells, headers and nested structures where possible.
- Distinguish figures/charts from decorative images.
- Mark equation regions and route them to math recognition where available.
- Keep unknown or unsupported regions preserved as immutable references when feasible.

## Handling imperfect documents
- Do not require perfectly aligned frames or complete borders.
- Detect non-document background regions and exclude them from content, without deleting source data.
- Handle partial pages, overlapping objects and inconsistent alignment.
- Report layout uncertainty and missing regions.

## Human review integration
- Provide region overlay, reclassification, boundary adjustment and reading-order correction.
- Low-confidence regions must be visible and filterable.
- Corrections are recorded as user overrides with provenance.

## Testing
- Benchmark region detection and reading order on synthetic and sampled degraded documents.
- Include borderless tables, multi-column Burmese/English, mixed handwriting and equations.
- Measure runtime and memory on target devices.

## Implementation status (P0.12)
P0.12 adds a pure-Kotlin, host-JVM projection baseline under `com.universaldocumentstudio.app.spike.layout`: Otsu binarization, body-band column detection, per-column line recovery and column-major reading order, plus a reproducible 7-sample synthetic corpus (`tools/layout_spike/corpus/`). On clean horizontal samples it recovers 1/2/3 columns with region F1 1.0, mean IoU 0.9988-1.0 and reading-order accuracy 1.0. It does **not** type headings, figures, footers or equations as regions, does not handle skew, overlap, vertical text or full-width gutter bridging, and emits no confidence. No production layout UI, model or dependency was added. Real-world and Burmese layout, on-device runtime and memory remain unmeasured; integration is P2.10. See `docs/spikes/LAYOUT_TABLE_MATH_FEASIBILITY.md` and `docs/DECISIONS/ADR-0013-layout-table-math-feasibility.md`.

## Implementation status (P2.8)
P2.8 introduces the first production, Compose-free layout contract in `com.universaldocumentstudio.app.domain.layout` and its projection adapter in `data.layout`. `ProjectionLayoutAnalysisEngine` emits only `COLUMN` regions with stable ids, tight line bounds, explicit zero-based reading order (left-to-right columns, top-to-bottom lines), `OVERLAPPING_REGIONS` diagnostics and an explicit `LayoutUnsupportedFeature` set covering headings, text blocks, tables/figures/equations, headers/footers, skew/rotation, vertical text and calibrated confidence. Every region carries `LayoutConfidence.Unknown`; no score is fabricated. Region classification beyond columns and reading-order correction for irregular/overlapping layouts remain P2.10/P2.15. Input is bounded (64 MiB, 12,000 px, 8,000,000 px, 2,000 regions, 20,000 lines), analysis runs off the main thread with cooperative cancellation, output over caps is rejected and the source image is never modified. Host-JVM tests reuse the committed P0.12 1/2/3-column corpus; the opt-in device-gated test compiled but was not executed on hardware. No UI, model or dependency was added (ADR-0030).

## Implementation status (P2.10)
P2.10 extends the production, Compose-free layout path behind replaceable `LayoutRegionClassifier` and `LayoutReadingOrderResolver` contracts over validated `LayoutRegionCandidate` geometry/zone/column data. `ProjectionLayoutAnalysisEngine` v2 emits top-margin `HEADING`, bottom-margin `FOOTER`, body `COLUMN` blocks, whitespace-grid `TABLE` and centred `EQUATION` structural-prior regions with deterministic zero-based ids and reading order; consecutive equation-prior blocks in one column are merged, final lines are sorted within regions, overlap diagnostics are emitted and an invalid resolver permutation becomes a typed failure. Default `ProjectionRegionClassifier` (`projection-region-classifier` v1) and `ProjectionReadingOrderResolver` (`projection-reading-order` v1) use validated provisional thresholds calibrated only on the committed P0.12 corpus. Text blocks, figures, running header/footer semantics and heading/header disambiguation, maths/text recognition, skew/rotation, vertical/overlapping/irregular layout, ruled/merged/nested tables, merged spans, cell text, Burmese/mixed-script layout and calibrated confidence remain unsupported or unmeasured; every region still carries `LayoutConfidence.Unknown`. Input/output caps, source immutability, off-main-thread cooperative cancellation and the typed unsupported-feature set are preserved. Host-JVM tests cover all 7 corpus samples, composition contracts, injected classifier/resolver, invalid permutations, caps, cancellation and source immutability; the opt-in device-gated test compiled but was not executed because no device/emulator was attached. No UI, model or dependency was added (ADR-0032).

## Implementation status (P2.11)
P2.11 keeps the P2.10 region priors and adds simple table-structure recovery behind the existing `TableStructureEngine` contract. The table engine now emits `TableCellSpan.Inferred` anchors plus explicit `TableCellSlot.coveredBy` links for empty slots that have exactly one adjacent inked anchor; merged bounds are reported on the anchor and ambiguous slots remain unresolved with `MERGED_OR_SPLIT_CELL_SPANS` in the warnings. This reduces (but does not remove) the P2.10 table limitation: grid/region detection and simple axis-aligned spans are available, while ruled/bordered, nested, split-cell, header-semantic and complex/irregular tables, cell text, real-world degraded or mixed-script tables and calibrated confidence remain unsupported/unmeasured. Layout-region output is unchanged, all region/slot confidence remains `Unknown`, sources are immutable and no UI/model/dependency was added (ADR-0033).

## Implementation status (P2.12)
P2.12 adds no layout-region recognition change. It adds a separate
`domain.math`/`data.math` contract and unsupported-only engine for equation crops. `EQUATION`
layout regions and P0.12 crops remain locations only; the current engine does not recognise
symbols or produce LaTeX. All maths confidence remains `Unknown`, source crops stay immutable,
source mappings retain page/region/crop/SHA-256 provenance and future recognition engines must
be replaceable and benchmarked before claims (ADR-0034).
