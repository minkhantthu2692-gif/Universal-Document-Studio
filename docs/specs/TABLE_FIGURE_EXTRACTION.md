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

## Implementation status (P0.9)
No table or figure recognition is implemented as of P0.9. The DOCX spike preserves `gridSpan`/`vMerge` flags, the PPTX spike maps native table cells and chart series/values, and both report unsupported objects; there is no borderless/merged-cell detection, figure analysis or chart-data reconstruction from images. Feasibility is P0.12; integration is P2.11–P2.12.
