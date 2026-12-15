# Table and Figure Extraction Specification

## Tables
Support:
- bordered and borderless tables
- merged and split cells
- row/column headers
- nested or multi-level headers where feasible
- irregular column widths and spacing
- tables mixed with text and images

Table model:
- grid dimensions and cell spans
- cell text with raw/normalized values and confidence
- header designation
- source region and cell bounding boxes
- structure confidence and alternatives
- preserved source image for unreadable or structurally uncertain tables

Rules:
- Never invent missing cell values.
- Distinguish empty cells, unreadable cells and missing cells.
- Allow human correction of structure and text.
- Do not promise perfect table reconstruction for complex or degraded sources.

## Figures, charts and diagrams
- Preserve the original figure asset separately from derived previews.
- Classify figure/chart/diagram where confidence permits.
- Extract chart data only where supported and verifiable; otherwise keep the chart as an image/vector reference.
- Do not fabricate labels, series, axes or data points.
- Mark incomplete or partial figures.
- Provide editable data models for supported charts; preserve unsupported parts.

## Math and equations
- Detect equation regions separately from text.
- Preserve the source crop and recognized representation (for example LaTeX/MathML) where available.
- Mark ambiguous symbols and let the user correct them.
- Do not silently convert equations into plain text or invent missing terms.

## Export and preservation
- Export supported tables as structured data where the target format allows.
- Preserve unsupported structures or source images to avoid data loss.
- Report converted, approximated, preserved-only and lost elements in the export fidelity report.

## Testing
- Include borderless, merged-cell, multi-page, low-resolution and mixed Myanmar/English tables.
- Include charts with legends, axes and partial capture.
- Measure structure accuracy, text accuracy, runtime and memory.

## Implementation status (P0.12)
P0.12 adds a pure-Kotlin, host-JVM whitespace-projection table baseline under `com.universaldocumentstudio.app.spike.layout`. Given a caller-supplied table box it recovers the outer grid and separator positions: a 4x5 borderless table is exact (column/row separator recall 1.0/1.0) and a 3x4 merged sample keeps its grid, but **0/2 merged-cell spans are recovered** (`mergedCellsDetected` is always false). Ruled tables, nested tables, cell text and region detection are not handled. An equation **region prior** routes display-equation crops (4/5 crops, 1.0 precision, 0 false positives on text) but does **not** recognise any maths. No figure/chart analysis exists. No production table/figure UI, model or dependency was added; integration is P2.11-P2.12. See `docs/spikes/LAYOUT_TABLE_MATH_FEASIBILITY.md` and `docs/DECISIONS/ADR-0013-layout-table-math-feasibility.md`.

## Implementation status (P2.8)
P2.8 adds production, Compose-free table-structure contracts in `com.universaldocumentstudio.app.domain.layout` and a projection adapter in `data.layout`. `ProjectionTableStructureEngine` takes a caller-supplied `LayoutRect` and recovers a whitespace-projection grid (rows, columns, separator positions, grid-slot bounds plus a `hasInk` observation) on a bounded decoded image. It never claims merged or split cells: every slot carries explicit `TableCellSpan.Unknown`, and warnings list `MERGED_OR_SPLIT_CELL_SPANS`, `CELL_TEXT_RECOGNITION`, `NESTED_TABLES`, `HEADER_DESIGNATION` and `CALIBRATED_STRUCTURE_CONFIDENCE`. Tables with near-full-width/height ruling strokes return typed `Unsupported(RULED_OR_BORDERED_TABLE_UNSUPPORTED)` instead of a guessed grid; empty/invalid/oversized/undecodable inputs return typed failures. Host-JVM tests reuse the committed P0.12 borderless (4x5 exact grid) and merged (3x4 grid, 12 slots, 2 without ink, spans unknown) samples, plus a synthetic ruled-table unsupported case, source immutability, output caps and cancellation. Span-aware recognition, cell text/OCR, header/nested-table semantics and real-world accuracy remain P2.11/P2.15; no figure/chart analysis was added and no on-device measurement was made (ADR-0030).

## Implementation status (P2.10)
P2.10 adds a layout-level table-region prior to `ProjectionLayoutAnalysisEngine` v2: when at least two body columns contain at least two lines each, at least four lines are present overall, all lines cluster into at least two rows that each span at least two columns, and the median inter-row gap is at least `1.5 * median line height`, the engine emits one `TABLE` region spanning the union of those lines. This is only region detection, not grid or cell recognition; ruled/bordered tables, merged/split cell spans, cell text, headers, nested tables and real-world accuracy remain unsupported or unmeasured (P2.11/P2.15), figures/charts remain unsupported, every region confidence is explicit `Unknown`, and no external model or dependency was adopted. Host-JVM tests verify the committed P0.12 borderless/merged/equation samples and source immutability; the opt-in device-gated test compiled but was not executed because no device/emulator was attached (ADR-0032).
