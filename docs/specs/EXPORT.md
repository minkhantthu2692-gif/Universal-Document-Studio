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
No exporter exists yet. Document IR v1 and the format spikes are the only inputs available; PDF/DOCX/PPTX/HTML/Markdown export and the fidelity report belong to Phase 4.
