# Human-in-the-Loop Correction Specification

## Purpose
Users must be able to review and correct extraction before final reconstruction. Recognition is assistive; the user remains in control of uncertain content.

## Review workflow
1. Show extraction summary: pages, regions, detected content and uncertainty counts.
2. Present low-confidence, inferred, missing and unsupported items first.
3. Let the user inspect the original source and processed variant side by side.
4. Allow text, region, structure, reading-order and classification correction.
5. Confirm or explicitly accept remaining uncertainty.
6. Reconstruct and export only from reviewed/confirmed state, with unresolved items reported.

## Correction capabilities
- OCR text correction with raw/normalized comparison.
- Region selection, split/merge and reclassification (text, handwriting, table, figure, equation, annotation).
- Reading-order adjustment.
- Layout boundary and crop adjustment without modifying the original asset.
- Table structure correction: headers, spans, merged/split cells, row/column operations.
- Handwriting review with alternatives and confidence.
- Equation symbol correction.
- Marking content as intentionally missing or exclude-from-export.
- Add user notes/annotations separate from source content.

## Original/processed comparison
- Always keep access to the immutable original.
- Provide a toggle or synchronized comparison between original and processed variants.
- Show the preprocessing variant used for the current recognition result.
- Do not present processed output as the source.

## Audit and persistence
- Record correction type, before/after values, timestamp and element ID.
- Keep user corrections separate from engine output so they can be re-run or reverted.
- Autosave review state transactionally and recover after process death.
- Undo/redo applies to review commands without destroying source data.

## Accessibility and localization
- All review controls have semantic labels, accessible touch targets and keyboard/focus support.
- Do not rely on color alone for confidence or selection.
- Support English and Myanmar UI; keep content text independent from UI language.
- Respect reduced-motion settings for overlays and transitions.

## Performance
- Virtualize large documents and regions.
- Load overlays and previews lazily; bound bitmap caches.
- Run re-recognition and reanalysis off the main thread with cancellation.

## Implementation status (P2.15)
P2.15 implements the first production review/correction workflow for Document IR.
`domain.review.DocumentIrReviewer` maps section content (paragraphs/headings, tables and cells, equations,
images with alt text, charts and annotations) and linked or standalone `UncertaintyRegion`s into an immutable
`ReviewSession`; `domain.review.ReviewSession` records auditable before/after events and supports confirm,
text/table-cell/LaTeX/alt-text/title/annotation correction, marking content as intentionally missing, reclassifying
text roles only (`PARAGRAPH`, `HEADING`, `HEADER`, `FOOTER`, `FOOTNOTE`), moving items within their container,
export exclusion, filtering and exact undo/redo. `DocumentIrReviewer.apply` writes decisions onto a copy and never
mutates the source; unresolved, excluded and corrected items are reported in the result.

Persistence uses the `ReviewSessionRepository` contract with `FileReviewSessionRepository` storing app-private
JSON via temp-file sync and atomic replace, safe session ids, an 8 MiB bound and typed corrupt/oversize/IO errors.
`ui.review.ReviewViewModel` owns immutable UI state and cancellation-safe immediate autosave with visible save
failure and retry; `ui.review.ReviewScreen` is a Material 3 screen with English/Myanmar strings and no-color-only
status indicators. Only host-JVM tests and screenshot previews verify this work: the screen is not yet wired into
navigation, has no source-page or processed-variant renderer, and lacks split/merge/box/table-structure editing,
real engine re-recognition, TalkBack/IME/on-device verification and process-death recovery (ADR-0037).

## Implementation status (P0.14 spike)
P0.14 added a debug-only, spike-only review prototype (`ui.spike.review` plus
`spike.review.ConfidenceReviewSpikeActivity`) over the synthetic review model. It demonstrates the
core review flow: summary counts, low-confidence/inferred/missing items ordered first, plain-language
uncertainty, provenance filtering, original/processed comparison placeholders, confirm, text
correction and mark-as-missing actions, and an auditable before/after correction history. Missing
content is shown as missing rather than filled, and an item is verified only after an explicit
confirm or correction.

This is a UX prototype, not a production correction surface. It does not render documents, integrate
OCR/handwriting, persist review state, add real timestamps, or support region/table/reading-order
correction, undo/redo or recovery after process death. Those, plus versioned IR provenance and
calibration, belong to P2.14/P2.15 (see ADR-0016 and `docs/spikes/CONFIDENCE_CORRECTION_UX.md`).

## Implementation status (P2.14)
Document IR v2 now provides the production data needed by a review surface: explicit
`Confidence.Unknown` versus scale-tagged `Confidence.Reported`, element `provenance`, optional
engine/model/pack/preprocessing provenance, per-field `ConfidenceField` values with a critical flag,
and document-level `UncertaintyRegion`s linked to source mapping and optionally to an element. The
conservative `ConfidenceAggregator` flags unknown/non-comparable/low-confidence evidence without
claiming calibration, and the validator rejects `MISSING` content that carries text.

This is model groundwork, not the review workflow. P2.15 later added the review/correction session, atomic
file-backed autosave and Material 3 review surface listed above, but still without navigation/export wiring,
source rendering, split/merge/box/table-structure editing or real engine re-recognition. The 0.60 review threshold
is an uncalibrated policy, and no on-device review behavior or real-document migration has been verified
(ADR-0036, ADR-0037).

P2.13 provides only a handwriting boundary; no recognizer or review UI consumes it. The current
engine emits typed unsupported output, while future text results must distinguish recognized,
low-confidence, unknown-confidence, unreadable and unsupported content and preserve source crop
mapping. P0.13 does not qualify text for display as recognized content, and its ground truth must
not appear as a suggested correction. Human review, correction persistence and confidence
calibration remain future work (P2.14/P2.15).

## UI placement and UI.9 status
Review is a nested route under Documents (`DocumentsRoute.Review(documentId)`), not a primary
destination and not a bottom-sheet workflow. UI.9 wires `ui.review.ReviewRoute` from the extraction
result summary: `ExtractionReviewSessionSource` creates a review session from the stored Document
IR when no saved session exists and resolves the immutable original intake file; `ReviewViewModel`
keeps saved-session priority, source preview state and existing cancellation-safe atomic autosave.
`ReviewScreen` shows a Source/Processed preview section (P3.2 `VirtualizedPageViewer` for PDF
originals; honest unavailable/non-PDF/no-processed-variant notes otherwise), a visible
low-confidence-first ordering note, and keeps inline field corrections, reading-order moves,
filters, history and plain-language uncalibrated confidence wording.

Not yet implemented or verified: review decisions are not applied back to stored Document IR or
export, no processed image variant is stored by the extraction pipeline, the extracted document is
not loaded into the sample editor workspace, and on-device rendering/TalkBack/IME/process-death
behavior is unverified. See `docs/specs/MOBILE_NAVIGATION.md`,
`docs/specs/DOCUMENT_EDITOR_UX.md` and `docs/specs/UI_REDESIGN_PLAN.md` (ADR-0044).
