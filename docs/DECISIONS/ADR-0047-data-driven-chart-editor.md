# ADR-0047: Data-driven chart editor in-memory model (P3.8)

- **Date**: 2026-12-17
- **Related**: ADR-0030, ADR-0041, ADR-0042, ADR-0044, ADR-0046

## Context

Document IR v2 already models chart content with `CHART` elements and `ChartPayload` (`kind`, nullable `title`, `categories`, `series` with nullable values, units, optional source asset id and extensions). Phase 3 needs an editor primitive for chart data that mirrors the P3.3-P3.7 pattern: an immutable in-memory model mapped to Document IR with typed failures, exact unedited round trips and bounded undo/redo. ADR-0044 forbids adding a content type as a top-level destination and requires chart data editing to use a dedicated panel or screen, not a cramped sheet. The IR does not model legends, per-slice or series colours, data labels or formatting, and the app has no chart-rendering library.

## Decision

1. **`domain.editor` owns the editable chart model.** `EditableChart` carries kind, title text, categories and a list of `EditableChartSeries` (name, `List<Double?>` values, unit text and retained source series). Empty text represents a null title or unit for editing; mapping restores source null versus empty forms. Missing (`null`) values stay missing and are never turned into zero. `EditableChart` validates indices and finite numbers on every edit, adds and removes categories across all series, adds new series with explicit missing values, and reports `ChartEditFailure` values instead of mutating state. `ChartEditorHistory` provides bounded undo/redo/reset, and `chartPreview` computes normalized value fractions, baseline, missing cells and pie shares without Compose.

2. **`DocumentIrChartEditor` maps only `CHART` elements with payloads.** Unsupported types, missing payloads, blank ids, element kind or id mismatches and non-finite source values return typed `ChartMappingFailure` values. Unedited kind, title, categories, series values, units, source asset ids, extensions, confidence and element metadata round-trip exactly. Only user-changed fields are rewritten, clearing an edited title or unit writes `null`, unchanged null versus empty is retained, and new series have no source asset or extensions. Mapping never invents labels, legends, colours, categories or values.

3. **The P3.8 screen is an unwired reusable route with a dedicated data editor.** `ui.editor.ChartEditorRoute/Screen` shows a labelled in-memory sample chart (bar chart, two series, four categories, one missing value), a model-drawn Canvas preview for bar, line, pie, scatter and area kinds, chart kind chips, title, category and series editors, cell value fields, typed errors, undo/redo, load sample/clear, English/Myanmar resources, selection of editable kinds only and test tags. `OTHER` and `UNKNOWN` kinds show a note and are not drawn. Adding a top-level navigation entry would violate ADR-0044; UI.5/UI.6 will host the route in the unified workspace.

4. **No chart-rendering dependency, parser or spreadsheet import is adopted.** The preview draws bars, lines, area fills, points and pie slices directly with Compose Canvas primitives from the pure-domain `chartPreview` fractions. Series colours use the existing small content palette. No x/y labels inside the canvas, data labels, legend formatting or source styling are claimed because the IR does not model them.

5. **Persistence, document loading and command infrastructure remain out of scope.** Chart edits stay in memory until P3.9 command-based undo/redo and autosave exist. The model is synchronous pure Kotlin, so there is no async or cancellation surface to test in this task.

## Consequences

- The app gains a host-JVM-tested chart editing model, Document IR mapping, normalized preview data and three unreferenced host screenshot previews without changing navigation, IR schema, Room schema or dependencies.
- Legend, per-series colours, data labels, chart formatting, chart image fidelity, spreadsheet/CSV data import and on-device rendering remain future work. No device/emulator was attached, so on-device rendering, TalkBack, IME input or touch-target behavior was not verified.
