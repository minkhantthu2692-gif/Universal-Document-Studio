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
