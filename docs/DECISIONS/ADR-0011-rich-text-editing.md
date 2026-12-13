# ADR-0011: Compose native rich text editing with an app-owned text model (P0.9)

- Status: Accepted (editing approach); Android IME behaviour remains to be validated
- Date: 2026-12-13
- Context: P0.9 rich text editing and Unicode/IME feasibility spike, `docs/spikes/RICH_TEXT_EDITING.md`

## Context

The rich text editor (P3.3) must edit Myanmar, English and mixed content with inline styles, cluster
correct selection, cursor and IME behaviour, undo/redo and accessible controls. The app is Compose-only,
local-first and minSdk 26. Myanmar medials, vowel signs and stacked consonants are separate UTF-16 code
units, so the platform's code-unit offsets do not correspond to what the user sees as one character.
No device was available for P0.9, so IME, caret and performance behaviour could not be measured.

Host-JVM measurement showed that `java.text.BreakIterator` does not segment all Myanmar clusters
correctly (it split a vowel sign and a virama stack), so platform segmentation cannot be trusted
without an on-device check.

## Decision

1. **Use native Compose text editing; no WebView or `EditText` interop for P3.3.**
   - The spike uses Material 3 components with the `TextFieldValue`/`AnnotatedString` text field
     overload, because visible spans require it.
   - Keep `TextFieldValue.selection` and `composition` untouched for the IME; project styles from the
     app model into an `AnnotatedString` on recomposition.
   - Do not set a restrictive `KeyboardType`; use `KeyboardType.Text` so Myanmar IMEs remain available.
2. **Own the Unicode layer.** Rich text state belongs to an app-owned, Compose-free model, and Myanmar
   extended grapheme clusters are computed by app rules (base letter + medials/marks, U+1039 joins the
   stacked consonant, ZWSP is separate, ZWNJ attaches without joining, ZWJ joins). Do not depend on
   `BreakIterator` for editing decisions unless a device check shows it is correct and stable.
3. **Snap programmatic ranges to clusters.** Styling, paste, find/replace and other programmatic edits
   widen ranges to whole clusters before touching text or spans. The IME still owns caret movement.
4. **Normalize once at ingestion, not during editing.** NFC changes Myanmar offsets (U+1025 U+102E
   composes to U+1026). Normalizing mid-edit would move the caret and invalidate spans; the
   normalization step and its form must be recorded with the source.
5. **Keep styles as spans over stable text offsets in the app model.** Bold/italic for the spike; P3.3
   should extend the model to named styles, paragraph styles and IR mapping rather than adding Compose
   types to the domain.
6. **Add no dependency in P0.9.** Compose, Material 3 and platform text APIs cover the prototype.
7. **Validate on-device before P3.3.** At least two Myanmar Unicode IMEs must demonstrate composing a
   stacked consonant, deleting a mark sequence, caret/arrow movement, mixed-script selection and
   TalkBack output. If Compose cannot preserve composition or delete clusters correctly, re-evaluate
   native `EditText` interop; a WebView editor is the last resort because of accessibility and
   input-method regressions.

## Consequences

- The editor keeps Material 3 semantics, accessibility and the existing design system, with no new
  dependency or APK growth.
- The app carries its own cluster segmenter and text model, which must be maintained and tested as
  Unicode behaviour evolves. It also gives deterministic, testable editing rules independent of the
  platform.
- `TextFieldValue` is the value-based API; it exposes UTF-16 offsets and offers no cluster-aware
  caret, so cluster correctness for caret movement and backspace remains an IME/platform risk to
  verify.
- Undo/redo stays a spike snapshot stack until P3.9 replaces it with a command model that coalesces
  typing and integrates autosave.
- No Android latency, memory, composition or IME claim is made from P0.9.
