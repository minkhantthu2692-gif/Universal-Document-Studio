# ADR-0043: Figure/image editor in-memory model (P3.5)

- **Date**: 2026-12-17
- **Related**: ADR-0042, ADR-0041, ADR-0039

## Context

P3.3 and P3.4 established Compose-free `domain.editor` primitives that remain in memory until P3.9 owns command transactions, typing coalescing and autosave. P3.5 needs a bounded figure/image editor that mirrors the same pattern: an immutable model mapped to Document IR `ImagePayload`/`FigurePayload`, typed failures, guarded edits and bounded undo/redo, without changing the IR schema or introducing persistence or image decoding.

## Decision

1. **`domain.editor` now provides an editable figure/image model** (`EditableImage`, `EditableImageKind`, `DocumentIrImageEditor`) mapping to/from Document IR `IMAGE` and `FIGURE` elements. Images expose `altText`, `title`, `fit`, `rotationDegrees` and `assetId`; figures expose `altText`, `caption`, `rotationDegrees` and `assetId`. Wrong-kind edits return typed `ImageEditFailure.WRONG_KIND`.

2. **No persistence, command transactions, image decoding or IR schema change is added in P3.5.** `ImageEditorHistory` mirrors `EditorHistory`/`TableEditorHistory` and is intentionally bounded in memory; P3.9 replaces it with command transactions and autosave. The UI preview is an explicit placeholder over the asset reference and never decodes or alters original bytes.

3. **Edits never fabricate metadata.** The source payload is retained; unedited fields round-trip exactly, including source bounds, extensions, source mappings and confidence. Only fields the user actually changed are rewritten. Empty alt text clears to `null`; unchanged source `null` versus empty stays as found. Rotation is normalized into `[0, 360)` for editing while an unchanged out-of-range source rotation is preserved on write-back; non-finite rotations return `INVALID_ROTATION`.

4. **Asset reassignment is validated against the caller's document inventory.** `withAsset` refuses blank and unknown ids with typed failures instead of pointing at a missing asset. The screen shows asset metadata without loading bytes and marks metadata unavailable for assets outside the supplied inventory.

5. **Figure/image edits only touch the dedicated payload.** Element id, type, order, bounds, style, source mapping, confidence, provenance, engine, field confidences, editability and element extensions are preserved unchanged.

## Consequences

- The production app exposes a `StudioDestination.IMAGE` navigation entry and a Material 3 figure/image surface with alt text, title/caption, fit chips, rotation slider/buttons, asset chooser, undo/redo and typed error display.
- Figure/image edits are host-JVM testable independent of Android UI; 11 focused tests cover mapping, round trips, failures, metadata preservation, normalization, asset validation and history.
- No dependency, IR schema, Room schema or persistence change is introduced. The decision is recorded in this ADR and reflected in STATUS/CHANGELOG.
- Limitations: the preview does not decode the image, crop/resize/page-bounds editing is not modeled yet, document loading/persistence and P3.9 command transactions remain later work.
