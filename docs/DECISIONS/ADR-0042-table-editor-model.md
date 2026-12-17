# ADR-0042: Table editor in-memory model (P3.4)

- **Date**: 2026-12-16
- **Related**: ADR-0041, ADR-0039

## Context

The P3.3 rich text editor established Compose-free domain primitives (`domain.editor`) that remain in-memory until P3.9 owns command transactions, typing coalescing, and autosave. P3.4 requires a table editing model that mirrors the rich-text pattern: a Compose-free, Document IR–mapped model that supports cell text, span remapping, header flags, bounded undo/redo, and safe structural edits without fabricating content.

## Decision

1. **`domain.editor` now provides an editable table model** (`EditableTable`, `EditableTableCell`, `EditableTableRow`) that maps from/back to Document IR `TablePayload` through `DocumentIrTableEditor`. The model is immutable except through explicit edit methods; every operation returns a `TableEditResult` typed success or failure.

2. **No persistence or command-transaction infrastructure is added in P3.4.** The `TableEditorHistory` class mirrors `EditorHistory` and is intentionally bounded in-memory; P3.9 will replace it with command transactions and autosave.

3. **Edits refuse to fabricate cells, spans, headers, or missing content.** Operations that would cut a vertical/horizontal span, overlap another cell, or remove the last row/column return typed `TableEditFailure` instead of guessing a new structure.

4. **Mapping never invents metadata.** `sourceCell` stays null when the user creates a new cell; original source metadata is preserved when editing an existing source cell. Confidence and source mapping are carried through unchanged unless the user explicitly edits cell text.

5. **Table region confidence is always explicit.** Structure inspections (`TableCellSlot`, `TableGridSlot`) keep `TableCellSpan.Unknown` for uncovered slots; coverage diagnostics are reported in warnings rather than silently assumed.

## Consequences

- The production app now exposes a `StudioDestination.TABLE` navigation entry and a Compose-free table editor surface with bold/italic, header, span, and insert/remove actions.
- In-memory undo/redo works bounded to a limit; P3.9 will later promote this to command transactions without changing the model boundary.
- Table text and style edits are host-testable independent of Android UI; one set of JVM tests (13) covers the core model.
- No dependency, IR schema, or persistence change is introduced. The decision is recorded solely in this ADR and reflected in STATUS/CHANGELOG.
