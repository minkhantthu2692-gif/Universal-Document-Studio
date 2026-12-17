# ADR-0045: Equation editor in-memory model (P3.6)

- **Date**: 2026-12-17
- **Related**: ADR-0041, ADR-0042, ADR-0043, ADR-0044

## Context

P3.3-P3.5 established Compose-free `domain.editor` primitives that stay in memory until P3.9 owns command transactions, typing coalescing and autosave. P3.6 needs an equation editor that mirrors that pattern without inventing formula behavior: an immutable editable model mapped to Document IR `EQUATION` payloads, typed failures, bounded undo/redo and an honest Material 3 surface. The workspace currently has no formula renderer or validated LaTeX/MathML parser, and ADR-0044 forbids adding a content type as a primary destination.

## Decision

1. **`domain.editor` owns the editable equation model.** `EditableEquation(latex, mathMl, plainText, sourceEquation)` normalizes absent payload representations to empty editor fields while retaining the source payload. It exposes `isEdited`, `isEmpty` and copy-on-change helpers for each representation. `EquationEditorHistory` provides a bounded, in-memory snapshot history with record, undo, redo and reset.

2. **`DocumentIrEquationEditor` maps only `EQUATION` elements with a payload.** Unsupported types and missing payloads return typed `EquationMappingFailure` values. Mapping retains the source payload so unedited fields round-trip exactly, including source crop reference, confidence, extensions, source mappings and element metadata. Only representation fields changed by the user are rewritten; clearing an edited field writes `null`, and unchanged `null` versus empty source values are preserved. Mapping never parses, validates or invents LaTeX, MathML or plain text.

3. **The P3.6 screen is an unwired reusable route, not a navigation destination.** `ui.editor.EquationEditorRoute`/`EquationEditorScreen` provide a labelled in-memory sample with LaTeX, MathML, plain-text transcription, synthetic source crop provenance, field editing, undo/redo, load-sample and clear actions, English/Myanmar resources and test tags. The preview shows plain text or source and states explicitly that no formula renderer is connected. Adding an `EQUATION` top-level navigation entry would violate ADR-0044's destination rules; UI.5/UI.6 will host the route inside the unified document workspace and contextual toolbar.

4. **No formula-rendering or parsing dependency is adopted in P3.6.** The desk review did not identify a verified compatible, offline, appropriately licensed renderer to adopt safely within this task. A future renderer requires its own compatibility, license, security, APK-size and on-device evidence and a dedicated dependency decision. P3.6 also does not add a symbol palette or syntax validation because no parser/renderer exists to support those controls honestly.

5. **Persistence, recognition and document loading remain out of scope.** Equation edits are in memory until P3.9 command-based undo/redo and autosave infrastructure and document persistence exist. P2.12 remains an unsupported-only maths recognition boundary and no recognized formula is claimed.

## Consequences

- The app gains a host-JVM-tested equation editing model, Document IR mapping and two unreferenced host screenshot previews without changing current navigation, the IR schema, Room schema or dependencies.
- LaTeX, MathML and plain text are treated as independent user-editable representations; no representation is derived from another and no unsupported formula formatting is displayed.
- Equation rendering, symbol/structural editing, validation, persistence, document workspace hosting and contextual-toolbar integration remain future work. No on-device rendering, IME, TalkBack or formula-layout verification was performed because no device/emulator was attached.
