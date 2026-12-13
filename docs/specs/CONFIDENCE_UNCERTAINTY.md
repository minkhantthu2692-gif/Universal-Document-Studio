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

## Implementation status (P0.9)
No confidence model is implemented as of P0.9. The P0.8 benchmark recorded Tesseract confidence and found it uncalibrated, so engine confidence must stay one signal among several rather than a user-facing score. Definition belongs to P0.14 and P2.14.
