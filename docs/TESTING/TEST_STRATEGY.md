# Test Strategy

## Unit
IR serialization/migrations, parser normalization, style mapping, geometry conversion, editor commands, provider routing, usage estimation, cache policy, backup manifest validation.

## Integration
File intake → parser → IR → repository; IR → renderer; IR → exporter; AI request preview → provider adapter using mocked transport; backup → validation → staged restore.

## UI
Theme switching and preview, shape/motion preferences, English/Myanmar localization, navigation, contextual toolbars, loading/error/empty states, SAF flows, API key masking, model search/filter/recently-used.

Rich text testing separates a Compose-free Unicode/span model with JVM tests from a debug-only Compose probe for input, chips, history and measurements; Myanmar IME and caret behaviour must be verified on a device.

Host-side Compose preview screenshots cover deterministic light, dark, expressive-shape and large-text renders. Instrumented Compose tests cover selection state, reset behavior and control availability; they require an emulator or device. JVM tests enforce design-token ordering and color-role contrast.

Navigation uses immutable JVM-tested state (`StudioNavigationState`), host screenshot previews for the compact bottom bar and wide rail, and an instrumented shell test for destination switching; the instrumented test requires an emulator or device that allows the Compose test host activity.

## Golden corpus
Maintain representative PDF/DOCX/PPTX/images including Myanmar Unicode, mixed script, tables, charts, equations, grouped shapes, headers/footers, multiple columns and malformed files. Store expected structural summaries and visual snapshots; do not commit private user documents.

## Performance
Measure parse time, peak memory, page render time, cache behavior, cancellation latency, large-image handling and export time on representative low/mid-range Android devices.
