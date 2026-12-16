# ADR-0041: Production rich text editor boundary (P3.3)

- Status: Accepted
- Date: 2026-12-16
- Related: ADR-0011, ADR-0039, ADR-0040

## Context

P0.9 proved a Compose-native, app-owned rich-text model with Myanmar cluster awareness, but kept it
under spike packages and in-memory state. P3.3 requires a production editor boundary that can map
Document IR text payloads without adding format dependencies or modifying source files.

## Decision

1. **Promote the rich-text model into `domain.editor`.** It remains Compose-free and contains text,
   bold/italic spans, cluster snapping, text replacement and bounded undo/redo history.
2. **Keep IME ownership in Compose.** The UI uses `TextFieldValue` and preserves `selection` and
   `composition`; styles are projected through `AnnotatedString` on recomposition. No WebView or
   native `EditText` interop is added.
3. **Snap only programmatic formatting ranges.** Myanmar cluster boundaries are owned by
   `MyanmarText`; IME-driven caret and composition offsets remain under the platform text field.
4. **Map text payloads without mutating source IR.** `DocumentIrTextEditor` maps plain text and
   bold/italic run styles into editor state and rebuilds `TextPayload` runs from the edited value.
   Raw text and payload role metadata remain attached. Source geometry, original bytes and other
   payload types are never inferred or changed.
5. **Keep persistence and command undo outside P3.3.** The editor state is intentionally in-memory.
   P3.9 will own transaction boundaries, typing coalescing and autosave; P3.3 does not claim
   document persistence or on-device IME verification.
6. **Add no dependency.** Compose and Material 3 continue to provide the native field and controls;
   no rich-text library or IR schema change is introduced.

## Consequences

- The production app now exposes an Editor destination and can edit mixed Myanmar/English sample text.
- Cluster-safe formatting and IR text mapping are host-testable and independent of Android UI.
- Text editing is not yet connected to imported documents, source-page coordinates or persistence.
- Myanmar IME composition, backspace/caret behaviour and TalkBack remain device-lab verification work.
- P3.9 may replace the snapshot history with command transactions and autosave without changing the
  IR text mapping boundary.
