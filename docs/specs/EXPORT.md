# Export Specification

## Exporters
- PDF: paginated rendering, embedded/available fonts, images, links where supported.
- DOCX: paragraphs, styles, tables, images, sections, headers/footers where supported.
- PPTX: slides, text, shapes, images, tables and supported charts.
- HTML/Markdown: semantic text structure.
- SVG: supported vector elements.
- CSV/XLSX: table and chart source data.
- PNG: selected page/figure/chart.

## Export validation
Before completion, report:
- exported element counts
- unsupported or preserved-only objects
- font substitutions
- layout approximations
- missing relationships/assets
- output file verification

Never claim perfect fidelity. Preserve source parts where possible and make conversion loss visible.

## Implementation status (P0.9)
P4.1 PDF export, P4.2 DOCX export, P4.3 PPTX export and P4.4 HTML/Markdown export are implemented behind Compose-free exporter boundaries.
PDF export is native PDF 1.4 output with bounded pagination, base-14 text, PNG/JPEG-compatible pixel images supplied by callers, structural validation and typed loss reports.
DOCX export writes bounded native OOXML packages using platform ZIP/XML APIs, with paragraphs, inline runs/styles, hyperlinks, tables and PNG images. Unsupported shapes, charts, equations and annotations are retained only in the honest export report.
PPTX export writes bounded native PresentationML packages using platform ZIP/XML APIs: slides (fixed pages and flow sections), text boxes with paragraphs/runs/lists/hyperlinks, basic shapes, images, tables and bar/line/pie/area charts, plus a structural package validator and typed loss reporting. Unsupported shapes (non-rect/ellipse/line paths), chart kinds, equations, annotations and grouping flattening are reported rather than silently lost. Theme/font fidelity remains approximate: text uses explicit PresentationML sizes/colors with default theme fonts; there is no embedded font or theme application.
HTML export writes a complete UTF-8 document with semantic headings/paragraphs/lists/tables/figures, escaped text and attributes, safe http/https/mailto/fragment hyperlinks, and PNG data URIs. Markdown export writes headings, paragraphs, lists, pipe tables, fenced code and PNG data-URI images with escaped text and safe links. Both report unsupported elements, unsafe hyperlinks, missing/over-limit images, dropped visual styling, fixed-layout flattening and Markdown table approximations; no HTML/Markdown library dependency was added.
P4.5 adds the Compose-free cross-format fidelity report in `domain.export`: `ExportFidelityReporter.build(document, report)` / `ExportReport.fidelityReport(document)` classifies every source element as `CONVERTED`, `APPROXIMATED`, `PRESERVED_ONLY` or `LOST`, preserves export notices (including document-level and unknown-element-ID notices), summarizes source/exported/status/notice counts by element type and produces verified/lossless state. `ExportFidelityTextFormatter` renders a deterministic ID/type/status/notice summary without document text. The report is domain-only and not yet wired to any UI/export flow; it uses notice and exported-count data reported by each engine and adds no dependency or new format.
SVG/CSV/XLSX/PNG export remain bounded future work.
