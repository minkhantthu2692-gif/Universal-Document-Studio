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
P4.1 PDF export and P4.2 DOCX export are implemented behind Compose-free exporter boundaries.
PDF export is native PDF 1.4 output with bounded pagination, base-14 text, PNG/JPEG-compatible pixel images supplied by callers, structural validation and typed loss reports.
DOCX export writes bounded native OOXML packages using platform ZIP/XML APIs, with paragraphs, inline runs/styles, hyperlinks, tables and PNG images. Unsupported shapes, charts, equations and annotations are retained only in the honest export report.
PPTX/HTML/Markdown/SVG/CSV/XLSX/PNG export and the cross-format P4.5 fidelity report remain bounded Phase 4 work.
