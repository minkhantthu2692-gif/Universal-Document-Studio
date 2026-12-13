# Universal Document IR — v1 Draft

## Required top-level fields
- schemaVersion
- documentId
- title
- sourceInfo
- documentSettings
- sections[]
- pages[]
- assets[]
- metadata
- revisionInfo

## Element common fields
- id
- type
- parentId
- order
- layoutMode: flow / fixed
- bounds (optional)
- styleRef / inlineStyle
- sourceMapping
- confidence
- editability: native / reconstructed / preserved / raster-fallback
- extensions (unknown format data)

## Element families
- text: paragraph, heading, textRun, list, hyperlink
- structure: section, page, header, footer, footnote
- visual: image, figure, shape, connector, group
- data: table, chart, chartSeries
- math: equation with LaTeX/MathML/source asset
- annotation: comment, highlight, note

## Preservation rules
- Preserve unknown OOXML parts and relationships where feasible.
- Keep original source coordinates and units.
- Do not discard unrecognized style properties.
- Store source page and bounding boxes for PDF/OCR elements.
- Keep raw OCR text alongside normalized text.
- Keep original asset bytes separately from previews/derived assets.
- Version schema and provide explicit migrations.
