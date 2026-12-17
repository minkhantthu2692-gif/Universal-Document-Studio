# ADR-0046: Vector shapes and diagrams in-memory model (P3.7)

- **Date**: 2026-12-17
- **Related**: ADR-0041, ADR-0042, ADR-0043, ADR-0044, ADR-0045

## Context

Document IR v2 already models visual content with `SHAPE`, `CONNECTOR` and `GROUP` elements (`ShapePayload`, `ConnectorPayload`, `GroupPayload`) plus element bounds. Phase 3 needs an editor primitive for those objects that mirrors the P3.3-P3.6 pattern: an immutable in-memory model mapped to Document IR with typed failures, exact unedited round trips and bounded undo/redo. The unified document workspace and contextual toolbar are still future UI.5/UI.6 work, and ADR-0044 forbids adding a content type as a primary destination. There is no path-data parser or vector renderer in the app.

## Decision

1. **`domain.editor` owns the editable shape/diagram model.** `EditableShape` carries kind, nullable bounds, path-data text, nullable fill/stroke ARGB, nullable stroke width, normalized rotation (`0.0..<360.0`), layer order (`zIndex`), the retained source payload and source bounds. `EditableConnector` carries endpoints, kind and stroke, and validates non-null endpoints against the caller's known element ids. `EditableGroup` carries child ids and the `expanded` flag and refuses empty lists, blanks, duplicates, self references and unknown children. `EditableDiagram` provides immutable snapshot helpers, `DiagramEditorHistory` provides bounded undo/redo/reset, and `diagramPreview` computes normalized canvas geometry without Compose.

2. **`DocumentIrShapeEditor` maps only `SHAPE`, `CONNECTOR` and `GROUP` elements with payloads.** Unsupported types, missing payloads, element-kind or id mismatches and invalid source values (non-finite or negative geometry/stroke, invalid ARGB, blank ids, self references, duplicate group children) return typed `ShapeMappingFailure` values. Unedited values, extensions, source mappings, confidence and raw source rotation round-trip exactly; only user-changed fields are rewritten, clearing a changed optional field writes `null`, and null versus empty values are preserved. Path data is stored as text and is never parsed, validated or invented.

3. **The P3.7 screen is an unwired reusable route.** `ui.editor.ShapeEditorRoute/Screen` shows a labelled in-memory sample diagram (two shapes, a connector, a group) on a Material 3 canvas drawn from the current model, with object selection, shape and connector property controls, group `expanded` toggle, typed errors, undo/redo, load sample/clear, English/Myanmar resources and test tags. Selection feedback uses a dashed frame plus a text label, not colour alone. Adding a top-level navigation entry would violate ADR-0044; UI.5/UI.6 will host the route in the unified workspace.

4. **No new dependency, renderer or parser is adopted.** The preview draws rectangles, ellipses, lines and straight/elbow/curved/dashed connectors directly with Compose Canvas primitives. `PATH`/`OTHER`/`UNKNOWN` shapes are drawn as labelled dashed placeholder boxes and path data is edited only for `PATH` shapes as plain text. No SVG/path parser, gesture engine or vector-rendering library is added.

5. **Persistence, document loading and gesture manipulation remain out of scope.** Edits stay in memory until P3.9 command-based undo/redo and autosave exist. Drag/resize gestures, object insertion/deletion, multi-object selection and group/ungroup UI are not implemented because the workspace selection model is UI.5/UI.6 work.

## Consequences

- The app gains a host-JVM-tested shape/connector/group editing model, Document IR mapping, normalized preview geometry and three unreferenced host screenshot previews without changing navigation, IR schema, Room schema or dependencies.
- Group and connector edits are validated against explicit element inventories; nothing is silently retargeted or invented.
- Real gesture manipulation, insertion/deletion, multi-select, group-editing UI, connector endpoint pickers, path-data rendering and persistence remain future work. No on-device rendering, TalkBack, IME or touch-target verification was performed because no device/emulator was attached.
