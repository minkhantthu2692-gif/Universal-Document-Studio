# Confidence, Uncertainty and Human-Correction UX Spike (P0.14)

## Purpose
Prototype how low-confidence, unreadable, inferred and missing extracted content is surfaced,
reviewed and corrected, and define a confidence/provenance model grounded in the existing
specifications. This is a design spike: it does not add production editing, OCR/handwriting
integration, rendering, export or navigation wiring.

## What was built
- A spike-only, Compose-free, serializable model in
  `app/src/main/java/com/universaldocumentstudio/app/spike/review/`:
  `Confidence.kt`, `Provenance.kt`, `ReviewSession.kt`, `ReviewJson.kt` and `ReviewSampleData.kt`.
- A debug-only Material 3 screen in
  `app/src/main/java/com/universaldocumentstudio/app/ui/spike/review/ConfidenceReviewSpikeScreen.kt`
  hosted by `spike.review.ConfidenceReviewSpikeActivity` (debug source set + debug manifest only).
  It is not reachable from `MainActivity` or the release build.
- English and Myanmar strings for every new label, action and empty state.

## Model definition
- **Provenance** (`ProvenanceState`): `DETECTED`, `RECOGNIZED`, `RECONSTRUCTED`, `INFERRED`,
  `UNCERTAIN`, `MISSING`, `USER_CORRECTED`, `USER_AUTHORED`, matching
  `docs/specs/CONFIDENCE_UNCERTAINTY.md`.
- **Confidence** is a sealed value: `Confidence.Unknown` for an explicit "engine reported no score",
  or `Confidence.Reported(value, scale)` where the scale is `PROBABILITY_0_1`, `PERCENT_0_100` or
  `LOGIT_UNBOUNDED`. Reported values are range-checked in `init`. There is no "0 means unknown"
  path, so absence can never be confused with a low score.
- **Per-element and optional per-field confidence.** `ReviewItem.elementConfidence` is the element
  score; each `ReviewField.confidence` is optional and, when present, takes precedence.
- **Engine provenance** (`EngineProvenance`): engine id/version, model id/version, pack id/version,
  preprocessing variant and extraction method. Every field is optional so unknown provenance stays
  explicit rather than guessed.
- **Missing versus uncertain.** `MISSING` means no candidate exists and its `currentValue` must be
  empty (enforced in `ReviewField.init`). `UNCERTAIN` means a candidate exists but is not trusted.
  Missing content is never filled with invented text.
- **Aggregation rule.** `ConfidenceAggregator` summarizes the critical fields (or all fields when
  none is critical). The aggregate is the **worst-case minimum**, never the mean, and it becomes
  `Unknown` if any critical value is unknown or reported on a non-comparable (logit) scale. The mean
  is exposed only for information and is `null` whenever an unknown/non-comparable value exists.
  This is the rule that prevents a strong field from hiding a broken critical field.
- **Correction status.** `UNREVIEWED`, `CONFIRMED`, `CORRECTED`, `INTENTIONALLY_MISSING`. An item is
  treated as verified only after an explicit `CONFIRMED` or `CORRECTED` action, so uncertain content
  cannot be silently treated as factual.
- **Audit.** Every action appends a `CorrectionEvent` with before/after provenance and before/after
  value plus a logical sequence number. Wall-clock timestamps are intentionally deferred to
  P2.15 so screenshot output stays deterministic.

## What is measured
- Host JVM unit tests: `:app:testDebugUnitTest` passes **178 tests, 0 failures** (159 baseline + 19
  new review tests). The new tests cover provenance transitions, missing/uncertain distinction,
  explicit-unknown behaviour, scale normalization, worst-case aggregation, review ordering, filter
  selection, export-readiness gating and JSON round-trip.
- Build and lint: `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug` pass;
  lint reports 0 errors and 8 pre-existing warnings.
- Host-side screenshots: `:app:testDebugScreenshotTestDefaultTestSuite` passes 13 deterministic
  previews (4 design + 4 intake + 5 review); the five review references are committed. The review
  previews show initial state, the needs-review filter, post-decision state, a history-focused
  state and a 1.3x large-text state.
- Test-time reasoning only: no numeric confidence value is derived from a real engine; all sample
  numbers are synthetic and clearly labelled.

## What is desk-researched (not measured)
- Grounding in `docs/specs/CONFIDENCE_UNCERTAINTY.md` and `docs/specs/HUMAN_CORRECTION.md`, ADR-0003
  and ADR-0010/ADR-0014.
- The P0.8 finding that Tesseract confidence is uncalibrated and the P0.13 finding that the printed
  `mya` model's confidence (mean 28%) is also uncalibrated. This spike therefore treats every
  reported score as evidence only and never as a correctness probability.
- Review-workflow ordering, original/processed comparison, provenance filtering and correction
  actions follow the written specifications; no user study was run.

## What is unmeasured
- No Android device or emulator was used. The debug activity and screenshot previews are host-side
  only; no on-device rendering, TalkBack, IME, latency or memory claim is made.
- No real OCR, handwriting, layout, table or math engine is connected, and no real document is
  parsed or rendered. The "original/processed" panels are labelled placeholders.
- Confidence calibration is not measured. Production (P2.14) must calibrate on real corpora before
  any threshold is trusted.
- No Myanmar-content screenshot is committed: host Myanmar font coverage is unverified, consistent
  with the P0.9 decision. The UI is localized and content strings can be Myanmar at runtime.
- Instrumented Compose tests were not executed; the known MIUI `Permission Denied Activity`
  restriction still blocks the Compose test host on the available device.
- No persistence, schema versioning or migration is implemented. The serialized model is exercised
  by round-trip tests only; production storage is P2.15.

## Synthetic sample data
`ReviewSampleData` invents six items: a detected title, a low-confidence recognized paragraph, an
inferred table cell with per-field confidence, an uncertain handwriting line, a missing equation and
a recognized footer with a raw logit score. All engine identifiers are prefixed `synthetic-`, and
the screen states that values are illustrative and not calibrated. No private document is used.

## Limitations and next steps
- This is a UX and model prototype, not a production review surface. P2.14 must define the real
  provenance/confidence types inside Document IR (with versioning and migration) and calibration;
  P2.15 must add persistence, real timestamps, undo/redo, region/table/reading-order correction and
  review state recovery.
- The spike deliberately keeps Document IR v1 unchanged: `domain.ir.Confidence.score` is still a
  required number, so an explicit unknown cannot be represented there yet.
- No dependency was added.
