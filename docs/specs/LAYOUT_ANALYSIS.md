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

## Implementation status (P0.9)
No layout engine is implemented as of P0.9. The DOCX and PPTX spikes only map format-native structure (paragraph styles, slide geometry, table cells) and report unsupported layout concepts; there is no region detection, reading-order inference or column analysis. Feasibility is P0.12; integration is P2.10–P2.12.
