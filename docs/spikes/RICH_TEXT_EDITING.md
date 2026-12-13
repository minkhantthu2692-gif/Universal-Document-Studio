# Rich Text Editing and Unicode/IME Feasibility (P0.9)

- Date: 2026-12-13
- Scope: spike only. No production editor, no persistence, no new dependency, no app navigation entry.
- Related: `docs/DECISIONS/ADR-0011-rich-text-editing.md`, `docs/specs/DESIGN_SYSTEM.md`, `docs/ARCHITECTURE.md`.

## Question

Can Compose text editing carry Myanmar Unicode and mixed Burmese/English content without splitting
clusters or losing editable runs, and what must P3.3 build before the rich text editor is safe?

## What was built

Spike-only code, all outside the release navigation:

- `app/src/main/java/com/universaldocumentstudio/app/spike/text/MyanmarText.kt`: Myanmar-aware
  extended grapheme segmentation, cluster-boundary snapping, script classification/runs, zero-width
  counting and NFC/NFD helpers. Compose-free.
- `app/src/main/java/com/universaldocumentstudio/app/spike/text/RichTextDocument.kt`: plain-text
  document with non-overlapping bold/italic spans, material style toggling on whole clusters,
  diff-based text replacement that preserves unchanged spans, and a bounded snapshot undo/redo stack.
- `app/src/main/java/com/universaldocumentstudio/app/ui/spike/richtext/RichTextSpikeScreen.kt`:
  Material 3 Compose screen with an `OutlinedTextField` (keyboard type `Text`, autocorrect on),
  Bold/Italic `FilterChip`s, Undo/Redo, sample/clear actions and live text measurements (code units,
  code points, clusters, zero-width count, script runs, snapped selection).
- `app/src/debug/java/com/universaldocumentstudio/app/spike/text/RichTextSpikeActivity.kt` plus
  `app/src/debug/AndroidManifest.xml`: debug-only host so the screen can be driven manually on a
  device. The release manifest and `MainActivity` are unchanged.
- `app/src/androidTest/java/com/universaldocumentstudio/app/spike/text/RichTextSpikeProbeTest.kt`:
  Compose UI probe for cluster counting, cluster-snapped bold and undo/redo state.

No dependency was added. Everything uses the pinned Compose BOM, Material 3 and the JDK/Android
platform text APIs.

## Measured results (host JVM, no device)

`:app:testDebugUnitTest` passes with 123 tests, 0 failures; 32 are new P0.9 tests.

Measured facts that shape the design:

1. **UTF-16 offsets are not clusters.** မြန်မာ is 6 code units and 3 clusters. A selection like
   1–3 lands inside two clusters; [MyanmarText.snapSelection] widens it to 0–4 before styling, and the
   toggle then produces one span instead of splitting a base letter from its medial.
2. **Virama stacking works with explicit rules.** က္က (U+1000 U+1039 U+1000) segments as one
   cluster because U+1039 joins the following consonant. U+103A (asat) correctly does not join.
3. **Zero-width characters behave distinctly.** ZWSP (U+200B) is its own cluster and must stay
   independently deletable; ZWNJ (U+200C) attaches to the previous cluster but does not join the next;
   ZWJ (U+200D) joins, so an emoji family sequence is one cluster. A single flag pair also segments as
   one cluster.
4. **Host `BreakIterator` is not a Myanmar cluster authority.** Comparing our segmenter with
   `BreakIterator.getCharacterInstance()` on the Gradle JVM (Android Studio JBR 25) for the same
   samples:

   | Sample | P0.9 segmenter | JDK `BreakIterator` |
   |---|---|---|
   | မြန်မာ | 0-2, 2-4, 4-6 | 0, 2, 4, 5, 6 |
   | က္က | 0-3 | 0, 2, 3 |
   | က ZWSP က | 0-1, 1-2, 2-3 | 0, 1, 2, 3 |
   | က ZWNJ က | 0-2, 2-3 | 0, 2, 3 |
   | emoji ZWJ family | 0-8 | 0, 8 |
   | regional-indicator flag | 0-4 | 0, 4 |
   | `e` + combining acute | 0-2 | 0, 2 |

   The JVM iterator splits a Myanmar vowel sign and a virama stack that are visually indivisible.
   Android's `java.text.BreakIterator` is ICU-backed in libcore and may differ, so the app must own its
   segmentation rules instead of inheriting platform behaviour, and the Android result still needs a
   device measurement.
5. **Normalization changes offsets.** NFC composes U+1025 U+102E into U+1026, so a string shrinks from
   two code units to one. Spans or selection offsets captured before normalization become wrong.
6. **Rich text needs the value-based text field.** Producing visible spans requires the
   `BasicTextField`/`OutlinedTextField` overload that accepts an `AnnotatedString` inside
   `TextFieldValue`. The spike therefore keeps `TextFieldValue.selection` (UTF-16) and projects styles
   from its own document model on every recomposition.

## Not measured (explicit limitations)

- No Android device or emulator was attached (`adb devices` empty; the previous wireless endpoint
  timed out). The instrumented probe compiled but was **not executed**.
- Therefore there is no measurement of: real Myanmar IME composition, cursor/backspace behaviour,
  key repeat, selection handles, autocorrect/suggestions, hardware-keyboard navigation, TalkBack
  output, typing latency, recomposition cost or memory.
- The visual rendering of the spike screen (Myanmar font fallback, mark positioning, line height) was
  not inspected on a device or in a screenshot test. Host screenshot rendering may not have Myanmar
  font coverage, so no reference image was committed.
- The JVM `BreakIterator` comparison above is host JDK data, not Android ICU data.
- The `replaceText` span remapping is a diff for the spike; it does not model IME composition
  replacement (a composing region that is rewritten on every keystroke) or style inheritance for
  inserted text.

## Risks for P3.3

1. **Mid-cluster offsets from IMEs and paste.** Our snapping protects programmatic edits, but the
   caret and selection still move on UTF-16 boundaries. Backspace over a Myanmar cluster may leave or
   delete detached marks. This must be reproduced on-device per IME before claiming support.
2. **Composition region churn.** Myanmar IMEs build a cluster incrementally; `TextFieldValue.composition`
   and our diff-based document replacement must not duplicate or drop spans during composition.
3. **Style toggling semantics.** The spike implements "all styled → remove, otherwise set" and
   material toggling per cluster. Real editors need a command model with consistent behaviour for
   partial selections, nested styles and paragraph styles.
4. **Undo grouping.** One snapshot per change does not coalesce typing bursts. P3.9 must implement
   transaction/command boundaries, autosave interaction and redo invalidation rules.
5. **Accessibility.** `FilterChip` state and text labels are exposed, but screen-reader announcement of
   styling and selection in a Burmese document is untested.
6. **Normalization policy.** Normalizing on every edit would shift the caret and spans; normalize once
   at ingestion and keep editing offsets stable, recording the normalization step.

## Recommendation

Adopt native Compose text editing with an app-owned rich text model and an explicit Myanmar cluster
segmenter (ADR-0011). Before P3.3 is scheduled, add a device-lab check with at least two Myanmar
Unicode IMEs (for example a system keyboard and one third-party keyboard) covering: composing a
stacked consonant, deleting a medials/marks sequence with backspace, moving the caret with arrow keys,
selecting across Burmese/English boundaries, and TalkBack reading. If Compose cannot hold composition
or cluster deletion, evaluate a native `EditText` interop shim before considering a WebView editor,
which would regress accessibility and input-method behaviour.

## Verification run

- `:app:testDebugUnitTest` — 123 tests, 0 failures (32 new).
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` — passed.
- `:app:lintDebug` — 0 errors, 8 pre-existing warnings.
- `:app:testDebugScreenshotTestDefaultTestSuite` — not rerun; no existing preview changed and no new
  reference image was added.
- Instrumented `RichTextSpikeProbeTest` — compiled, not executed (no device).
