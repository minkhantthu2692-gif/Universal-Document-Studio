# ADR-0016: Confidence, uncertainty and human-correction prototype (P0.14)

- Status: Accepted
- Date: 2026-12-14

## Context

P0.14 must show how uncertain extraction is surfaced, reviewed and corrected, and define a
confidence/provenance model, without inventing confidence scores, adding production editing UI or
assuming any engine's confidence is calibrated. P0.8 measured Tesseract confidence as uncalibrated;
P0.13 measured the printed `mya` confidence (mean 28%) as uncalibrated too. `docs/specs/CONFIDENCE_UNCERTAINTY.md`
and `docs/specs/HUMAN_CORRECTION.md` require provenance states, per-element and per-field
confidence, an explicit unknown state, a missing-versus-uncertain distinction, aggregation that
cannot hide a critical low-confidence field, auditable corrections and never filling missing content.

Document IR v1 (`domain.ir`) already has `Confidence(score: Double, source)` and a `SourceMapping`,
but `score` is a required number, so it cannot express "engine reported no confidence" without a
fake `0.0`. Changing it would alter v1 semantics, which requires versioning, migration and
round-trip tests and is out of scope for a Phase 0 prototype.

## Decision

1. **Build a spike-only, serializable model under `spike.review` and leave Document IR v1
   unchanged.** The model is pure Kotlin (no Android/Compose imports) so it runs on the host JVM.
   It is explicitly a prototype, not the production IR.
2. **Represent confidence as a sealed value.** `Confidence.Unknown` is an explicit state;
   `Confidence.Reported(value, scale)` carries `PROBABILITY_0_1`, `PERCENT_0_100` or
   `LOGIT_UNBOUNDED` and range-checks the value. Non-comparable scales normalize to `null` rather
   than an invented number.
3. **Keep element-level confidence and optional per-field confidence separate**, with engine,
   model, pack and preprocessing provenance on the item. Missing provenance fields stay `null`.
4. **Aggregate by worst case, not average.** The summary uses the minimum critical reported value and
   becomes `Unknown` if any critical value is unknown or non-comparable. The mean is informational
   only and never substitutes for the worst critical value. This prevents a strong field from hiding
   a broken critical field.
5. **Distinguish `MISSING` from `UNCERTAIN` and enforce it.** Missing fields must have an empty
   current value, so invented text cannot be attached to missing content. Uncertain content keeps a
   reviewable candidate.
6. **Require explicit decisions.** `CONFIRMED`/`CORRECTED` are the only verified states;
   `INTENTIONALLY_MISSING` is a reviewed decision that is still reported. Unreviewed uncertain,
   inferred, reconstructed or missing content always requires attention, so it cannot be silently
   treated as verified.
7. **Keep corrections auditable.** Each action appends a before/after provenance and value record
   with a logical sequence number. Wall-clock timestamps are deferred to P2.15 to keep screenshots
   deterministic.
8. **Keep the prototype isolated and synthetic.** The screen is host-tested and debug-only, uses
   clearly labelled synthetic sample data and placeholders for original/processed comparison, and is
   not wired into `MainActivity` or the release build.
9. **Add no dependency.** Compose, Material 3, Kotlin serialization and JUnit cover the spike.
10. **Defer production work to P2.14/P2.15.** They must define versioned IR provenance/confidence,
    migrate v1 data, calibrate confidence on real corpora, add real timestamps, persistence,
    undo/redo and region/table/reading-order correction.

## Consequences

- The UX and model can be reviewed and tested now without destabilizing Document IR v1 or implying
  any engine is integrated.
- Production code cannot reuse the spike model as-is: P2.14 must version and migrate the real IR
  types and calibrate confidence before thresholds are trusted.
- The explicit-unknown and worst-case rules set the expectations for the future model and prevent a
  "0 means unknown" or "mean hides a failure" regression.
- Missing content is preserved as an explicit state instead of being filled, matching ADR-0003.
- No APK-size or shipped-behavior change results from P0.14.

## Verification

- `:app:testDebugUnitTest` passed: 178 tests, 0 failures (159 baseline + 19 new review tests).
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug` passed; lint reports 0
  errors and 8 pre-existing warnings.
- `:app:testDebugScreenshotTestDefaultTestSuite` passed 13 previews; five review references are
  committed.
- No Android device or emulator was attached; no on-device rendering, accessibility, latency or
  memory claim is made. Confidence calibration remains unmeasured.
