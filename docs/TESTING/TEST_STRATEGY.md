# Test Strategy

## Unit
IR serialization/migrations, parser normalization, style mapping, geometry conversion, editor commands, provider routing, usage estimation, cache policy, backup manifest validation.

## Integration
File intake → parser → IR → repository; IR → renderer; IR → exporter; AI request preview → provider adapter using mocked transport; backup → validation → staged restore.

## UI
Theme switching and preview, shape/motion preferences, English/Myanmar localization, navigation, contextual toolbars, loading/error/empty states, SAF flows, API key masking, model search/filter/recently-used.

## Golden corpus
Maintain representative PDF/DOCX/PPTX/images including Myanmar Unicode, mixed script, tables, charts, equations, grouped shapes, headers/footers, multiple columns and malformed files. Store expected structural summaries and visual snapshots; do not commit private user documents.

## Performance
Measure parse time, peak memory, page render time, cache behavior, cancellation latency, large-image handling and export time on representative low/mid-range Android devices.
