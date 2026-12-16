# ADR-0036: Versioned confidence, uncertainty and low-confidence regions (P2.14)

- Status: Accepted
- Date: 2026-12-16

## Context

Document IR v1 stored `confidence` as `Confidence(score: Double, source: ConfidenceSource)`. That
shape cannot represent an explicit "no score", the scale of an engine value, per-field confidence, or
per-field engine/model/preprocessing provenance. Treating a missing score as `0.0` would confuse
absence with a reported low value, and a single `score` invites false precision.

P0.14 prototyped a richer confidence/provenance model in `spike.review`, and P2.6–P2.13 added
engine-local confidence types (`OcrConfidence`, `LayoutConfidence`, `MathConfidence`, handwriting
confidence), but none of those types were merged into the production IR. P2.14 must merge the model
without fabricating confidence, without claiming calibration, and without breaking existing v1
documents.

## Decision

1. Bump `IR_SCHEMA_VERSION` from 1 to 2 and register a v1 → v2 `SchemaMigration`.
2. Replace the production `Confidence` value with a sealed model:
   - `Confidence.Unknown` is the explicit absence of a score; it is never `0.0`.
   - `Confidence.Reported(value, scale, source)` records the scale
     (`PROBABILITY_0_1`, `PERCENT_0_100`, `LOGIT_UNBOUNDED`) and validates finite/range
     constraints in its initializer.
   - `normalizedProbability` converts probability/percent values but returns `null` for
     `LOGIT_UNBOUNDED`, because an unbounded score cannot be compared with a probability.
3. Add the production provenance and review types to `domain.ir`:
   - `ProvenanceState`: `UNKNOWN`, `DETECTED`, `RECOGNIZED`, `RECONSTRUCTED`, `INFERRED`,
     `UNCERTAIN`, `MISSING`, `USER_CORRECTED`, `USER_AUTHORED`.
   - `EngineProvenance`: optional engine/model/pack/preprocessing/method fields.
   - `ConfidenceField`: per-field confidence, critical flag and optional provenance/engine.
   - `UncertaintyRegion`: id, provenance, confidence, source mapping, optional element link and note.
4. Extend `DocumentElement` with `provenance`, `engine` and `fieldConfidences`; extend `DocumentIr`
   with `uncertaintyRegions`. Existing elements default to `ProvenanceState.UNKNOWN` and no fields.
5. Migrate v1 documents on the raw JSON before typed decoding:
   - A legacy finite score in `0.0..1.0` becomes
     `Reported(score, PROBABILITY_0_1, source)` and keeps a recognized legacy source.
   - A missing, string, non-finite or out-of-range score becomes `Unknown`. The migration never
     clamps, guesses or fabricates a value.
   - A document/element without a confidence property stays without one; the migration does not
     add confidence that was not present.
6. Add `ConfidenceAggregator` with a conservative policy:
   - Critical fields are considered when any are critical; otherwise all fields are considered.
   - The summary is the worst-case (minimum) comparable value, never the mean.
   - Any unknown or non-comparable value makes the worst case `Unknown` and flags review.
   - `meanReportedNormalized` is informational and is `null` when an unknown/non-comparable value
     is present.
   - The default `0.60` threshold is an explicitly uncalibrated product review policy, not
     calibrated accuracy.
7. Extend `DocumentIrValidator` to reject duplicate/blank field ids, MISSING content that carries
   text, duplicate uncertainty-region ids, regions that reference unknown elements, and negative
   region bounds.
8. Convert the native DOCX/PPTX producers' existing `1.0` native confidence into
   `Reported(1.0, PROBABILITY_0_1, NATIVE)` instead of changing their behavior. No engine emits a
   new calibrated score in this task.

## Alternatives rejected

- Keep v1 and add optional fields without a version bump: older decoders would silently misread a
  new confidence shape, and the migration contract requires a version step for unsafe changes.
- Treat a missing score as `0.0` or a string score as parsed text: this invents evidence and
  confuses absence with low confidence.
- Clamp out-of-range legacy values: this fabricates a value the producer did not report.
- Aggregate by mean only: a strong non-critical field could hide a critical low-confidence field.
- Present the `0.60` review threshold as calibrated accuracy: no calibration benchmark exists.
- Reuse the P0.14 spike classes directly as production IR: they live in a debug-oriented package and
  were not designed for schema migration or the existing validation surface.
- Recalibrate/rewrite the native DOCX/PPTX confidence: the task is the IR model, not a producer
  behavior change, and the existing 1.0 value is preserved as reported evidence.

## Consequences

- The production IR now carries explicit unknown/scale-tagged confidence, per-field evidence,
  provenance and low-confidence regions. Existing v1 JSON is upgraded through a tested migration.
- Newer decoders can read v1 and v2; older decoders correctly reject v2 instead of misreading it.
- Current producers remain conservative: most extraction paths either omit confidence or emit the
  pre-existing native `1.0`; the model does not make those values calibrated.
- No review/correction UI, persistence of review state, calibration benchmark or threshold
  validation is added. Those remain P2.15 and require real benchmark evidence.
- No dependency, Room schema or native library changes; the release APK grows only by app code.

## Verification

- Added 14 `ConfidenceModelTest` cases for explicit unknown vs reported zero, scale validation,
  round-trip serialization, per-field/engine provenance, conservative aggregation, v1 migration
  (numeric, nested cell, invalid, absent) and no-fabrication behavior.
- Extended `DocumentIrValidatorTest` for field-confidence duplicates, MISSING-with-text, and
  uncertainty-region element references; `DocumentIrVersioningTest` now proves version `0` has no
  registered migration.
- All host-JVM suites except the known-flaky `LocalLayoutAnalyzerTest` passed: 485 tests across 62
  suites, 0 failures, 0 errors, 0 skipped. The screenshot suite passed all 18 previews; debug,
  Android-test, release and lint tasks passed (0 lint errors, 8 existing warnings).
- The full `:app:testDebugUnitTest` suite still stalls in the pre-existing
  `LocalLayoutAnalyzerTest.cancellationPropagatesAndStopsBlockingEngine`; no full-suite pass is
  claimed and no unrelated layout code was changed.
- Release APK is 40,133,669 B (38.27 MiB), +16,384 B from P2.13; `releaseRuntimeClasspath` remains
  144 modules and `merged_native_libs/release` remains 24 `.so` files. No dependency/version or Room
  schema change.
