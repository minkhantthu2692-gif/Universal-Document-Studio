# Confidence and Uncertainty Specification

## Purpose
Make extraction uncertainty visible and actionable. Confidence is evidence, not decoration and not a promise of correctness.

## Content provenance
Every content element must record how it was obtained:
- `DETECTED`: directly present in source structure or geometry
- `RECOGNIZED`: produced by an OCR/handwriting/table/math engine
- `RECONSTRUCTED`: inferred layout or structure from analysis
- `INFERRED`: derived by a heuristic or model without direct evidence
- `UNCERTAIN`: read or classified but not trusted
- `MISSING`: known to be absent or unreadable
- `USER_CORRECTED`: changed or confirmed by the user
- `USER_AUTHORED`: newly created by the user

## Confidence model
- Store engine-reported confidence when available, with its scale documented.
- Store confidence per element and, where useful, per field (text, structure, classification).
- Do not fabricate a numeric confidence when the engine does not provide one; use an explicit unknown state.
- Aggregate confidence carefully; an average must not hide a critical low-confidence field.
- Keep confidence tied to engine ID, version, model/pack version and preprocessing variant.

## Missing versus uncertain
- `MISSING` means content is absent, clipped or unreadable.
- `UNCERTAIN` means a candidate exists but needs review.
- Never fill missing words, table values, equations, labels or visual details with invented content.
- A placeholder may preserve layout but must be clearly marked and excluded from silent export as factual content.

## UI representation
- Highlight low-confidence and missing regions in review views.
- Allow filtering by provenance and confidence.
- Explain uncertainty in plain language; avoid false precision.
- Provide original/processed comparison and source coordinates.
- Do not make color the only indicator of confidence.

## Review and export
- Human review can confirm, correct or mark content as intentionally missing.
- User corrections update provenance to `USER_CORRECTED` and are auditable.
- Export must report uncertain, inferred, preserved-only and missing elements.
- Never claim perfect extraction fidelity.

## Testing
- Unit-test provenance transitions, confidence aggregation and missing/uncertain distinctions.
- Verify that low-confidence content is surfaced and cannot be silently treated as verified.
- Test serialization and migration of provenance/confidence fields.

## Implementation status (P0.14 spike)
P0.14 defined a spike-only, serializable confidence/provenance model under
`app/src/main/java/com/universaldocumentstudio/app/spike/review/` and a debug-only Material 3 review
screen (`ui.spike.review`, hosted by `spike.review.ConfidenceReviewSpikeActivity`). The model
implements all provenance states, explicit `Confidence.Unknown` versus a scale-tagged reported value
(`PROBABILITY_0_1`, `PERCENT_0_100`, `LOGIT_UNBOUNDED`), per-element plus optional per-field
confidence, engine/model/pack/preprocessing provenance, and the `MISSING` versus `UNCERTAIN`
distinction. Aggregation uses the worst critical value and propagates unknown/non-comparable values,
so a strong field cannot hide a critical low-confidence field. `ReviewField` rejects a non-empty
value for missing content.

This was a prototype at P0.14. P2.14 now implements the production model in Document IR v2 (see
below), replacing the old score-based `domain.ir.Confidence`. Confidence is not calibrated;
the P0.8 and P0.13 findings that engine confidence is uncalibrated remain explicit, and the spike
treats every reported score as evidence only. No real engine is integrated, no private document is
used, and the sample data is synthetic. Versioned IR provenance/confidence, migration, calibration,
persistence and the full review surface belong to P2.14/P2.15 (see ADR-0016 and
`docs/spikes/CONFIDENCE_CORRECTION_UX.md`).

## Implementation status (P2.6)
The production printed-OCR contract now carries explicit confidence: `OcrConfidence.Unknown` plus a
scale-tagged `Reported` value, with `percentOrUnknown` mapping Tesseract's `PERCENT_0_100` score and
treating out-of-range or non-finite values as unknown. Words/blocks keep confidence per element, and
the page records engine, version, pack id/version label and preprocessing provenance. This is not
calibration and is not merged into Document IR yet; low-confidence review, persistence and the
review UI remain P2.14/P2.15.

## Implementation status (P2.7)
P2.7 added `domain.ocr.OcrTextQuality`/`OcrTextDisposition`, a pure classifier that separates
`RECOGNIZED`, `LOW_CONFIDENCE`, `UNREADABLE` (blank text) and `UNKNOWN_CONFIDENCE` (text but no score)
without inventing a value. Its default 60% threshold is an explicitly uncalibrated product review
policy that callers can override; a probability-scale score is converted before comparison, and
`lowConfidenceWords`/`isUnreadable` expose the result for a future review surface. Pages now also
record companion pack provenance for mixed Burmese/English recognition. This is still not
calibration and not merged into Document IR; the review UI, persistence and threshold validation on
real Burmese output remain P2.14/P2.15 and require an on-device benchmark.

## Implementation status (P2.8)
P2.8 adds layout/table confidence groundwork: `domain.layout.LayoutConfidence` distinguishes explicit `Unknown` from scale-tagged `Reported` (`PROBABILITY_0_1`, `PERCENT_0_100`) with invalid values mapped to `Unknown` by `percentOrUnknown`. The projection layout and table engines always report `Unknown`, because projection has no calibrated probability. Table cells carry explicit `TableCellSpan.Unknown` rather than a default 1x1 span, and results list typed unsupported capabilities (uncalibrated confidence, merged spans, cell text, region classification). Merged evidence is not rounded up to a verified structure; a review surface must show these gaps, and no result is yet merged into Document IR or the review UI (P2.14/P2.15).

## Implementation status (P2.10)
P2.10 preserves explicit `LayoutConfidence.Unknown` for every classified layout region and line. The replaceable `LayoutRegionClassifier` returns only a structural `LayoutRegionKind` (`HEADING`, `FOOTER`, `COLUMN`, `TABLE`, `EQUATION` priors) and has no probability output; the table/equation/margin decisions are geometry priors, not calibrated detections, and `CALIBRATED_CONFIDENCE` remains an explicit unsupported feature alongside text-block/figure/header-footer semantics, skew/rotation and vertical text. No result is merged into Document IR or the review UI, and no confidence calibration is claimed (P2.14/P2.15; ADR-0032).

## Implementation status (P2.11)
P2.11 introduces `TableCellSpan.Inferred` and `TableCellSlot.coveredBy` while preserving explicit uncertainty. An inferred span records geometry-derived structure, not verified merged-cell semantics; covered slots keep `TableCellSpan.Unknown` and point at an anchor, and every table result still carries `LayoutConfidence.Unknown`. Ambiguous empty slots are left unresolved and `MERGED_OR_SPLIT_CELL_SPANS` remains listed; `CALIBRATED_STRUCTURE_CONFIDENCE`, cell text, header semantics and complex/ruled/nested recognition remain unsupported. Empty cells and merges are indistinguishable from ink alone, so consumers must not treat `Inferred` as confidence or truth, and no result is merged into Document IR or the review UI (P2.14/P2.15; ADR-0033).

P2.12 adds `MathConfidence.Unknown` and scale-tagged reported-confidence groundwork to the
maths contract. The unsupported engine emits no result confidence or score. Expression status
separates recognized, uncertain, unreadable, detected and unsupported content, and only
`RECOGNIZED` may carry LaTeX. P0.12 ground truth is never mapped to a recognition result.

P2.13 adds a separate handwriting confidence type: engine-reported probability/percent values are
range-validated and `Unknown` remains explicit. A text result with a reported score is marked
`RECOGNIZED` or `LOW_CONFIDENCE` by the engine; text without a score is
`UNKNOWN_CONFIDENCE`; unreadable and unsupported states carry no text. The unsupported-only
production engine emits no lines or confidence. No handwriting score is calibrated, and P0.13's
desktop scores are corpus measurements rather than confidence evidence. This contract is not yet
merged into Document IR or consumed by a review UI (ADR-0035).

## Implementation status (P2.14)
Document IR v2 now implements this specification in production. The score-only
`Confidence(score, source)` was replaced by a sealed model: `Confidence.Unknown` is explicit absence
(never `0.0`), and `Confidence.Reported(value, scale, source)` always records its scale
(`PROBABILITY_0_1`, `PERCENT_0_100` or `LOGIT_UNBOUNDED`) and validates finite/range constraints.
`normalizedProbability` is `null` for unbounded logits, so they cannot be silently compared with
probabilities.

Elements now carry `provenance` (`UNKNOWN`, `DETECTED`, `RECOGNIZED`, `RECONSTRUCTED`, `INFERRED`,
`UNCERTAIN`, `MISSING`, `USER_CORRECTED`, `USER_AUTHORED`), optional `engine` provenance
(engine/model/pack/preprocessing/extraction method) and optional `fieldConfidences` with a critical
flag. Documents carry `uncertaintyRegions` with id, provenance, confidence, optional source mapping,
optional element link and note, so a low-confidence region can be surfaced without changing the
element itself.

`DocumentIrMigrations.v1ToV2` is registered by default. A valid legacy `0.0..1.0` score becomes
`Reported(score, PROBABILITY_0_1, source)`; missing, string, non-finite or out-of-range values become
`Unknown`; absent confidence stays absent. The migration never clamps or fabricates evidence. The
validator rejects duplicate/blank field ids, `MISSING` content that carries text, duplicate region
ids, regions that reference unknown elements and negative region bounds.

`ConfidenceAggregator` is conservative: it considers critical fields first (or all fields when no
field is critical, or the element score when no fields exist), reports the worst comparable value,
propagates `Unknown` whenever any evidence is unknown or non-comparable, and keeps the mean
informational only. `ConfidencePolicy.lowConfidenceThreshold` defaults to `0.60` and remains an
explicitly uncalibrated product review policy, not accuracy. Native DOCX/PPTX producers preserve
their existing `1.0` native value as `Reported(1.0, PROBABILITY_0_1, NATIVE)`; no engine was
recalibrated.

## Implementation status (P2.15)
P2.15 consumes this model in a standalone Material 3 review/correction surface. `DocumentIrReviewer`
maps elements and linked/standalone uncertainty regions into review items carrying provenance,
confidence (explicit `Unknown` versus reported), per-field critical flags and plain-language status;
the UI shows confidence text alongside labels/icons (not color alone), filters by state, and keeps
`Unknown` distinct from low confidence. Confirm/correction/missing/role/order/export-exclusion decisions
are recorded as auditable before/after events and applied to a Document IR copy; corrected
items become `USER_CORRECTED`, intentionally missing items become `MISSING`, and other items keep
their original provenance rather than being treated as verified. This is not a calibration claim. Review sessions persist immediately to app-private JSON via atomic replace, with
save-failure retry in the ViewModel. The 0.60 threshold remains an uncalibrated policy; the screen is
not yet navigable/export-wired, has no source/processed rendering or real engine re-recognition, and
real-document calibration, process-death recovery and on-device verification remain future work
(ADR-0036, ADR-0037).
