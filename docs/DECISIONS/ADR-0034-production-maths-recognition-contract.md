# ADR-0034: Production mathematical-expression recognition boundary

- Status: Accepted
- Date: 2026-12-16

## Context

P0.12 committed a seven-sample layout/table/equation corpus and a host-JVM equation-region prior.
It measured only crop routing: 4/5 synthetic display-equation crops were located, 0/2 text
negatives were false positives, and no symbol or LaTeX recognition was performed. The P0.12
report explicitly rejected claiming maths support and recorded pix2tex/LaTeX-OCR as
desk-researched but unmeasured on Android.

P2.12 requires a production contract and coordinator while keeping recognition optional and
honest. It must reuse the equation crops and LaTeX ground truth without turning ground truth into
recognizer output, and it must preserve source mappings and immutable source bytes.

## Decision

1. Add a Compose-free `domain.math` boundary:
   `MathRect`, `MathEngineId`, `MathConfidence`, `MathSourceMapping`,
   `MathExpressionStatus`, `MathExpressionResult`, unsupported features/reasons,
   `MathRecognitionLimits`, engine/coordinator interfaces and typed outcomes.
2. Add `LocalMathRecognizer` as the bounded local coordinator. It validates source file state,
   byte size, dimensions, pixel count and crop bounds, hashes the source with SHA-256, dispatches
   the engine off the main thread with cooperative cancellation, and rejects over-cap expression
   results instead of truncating them.
3. Add `UnsupportedMathRecognitionEngine` as the P2.12 implementation boundary. It always returns
   typed `Unsupported(RECOGNIZER_NOT_IMPLEMENTED)` and lists all maths recognition capabilities
   as unsupported. It never returns LaTeX, symbols or invented expressions.
4. Use `MathExpressionStatus` (`DETECTED`, `RECOGNIZED`, `INFERRED`, `UNCERTAIN`,
   `UNREADABLE`, `UNSUPPORTED`) so future engines can distinguish location from recognition.
   LaTeX is allowed only for `RECOGNIZED`. `MathConfidence.Unknown` is the only confidence value
   used today; reported confidence is reserved for a future calibrated engine.
5. Add `AndroidBitmapMathImageDecoder` for bounds-only Android probing and a replaceable
   `MathImageDecoder` interface. P2.12 does not decode equation pixels into a result, preserve
   crop bytes or run a real recognizer.
6. No dependency, Room schema, AI/cloud/network call, OCR change, layout/table code change, UI,
   editor/export path or model download is added.

## Alternatives rejected

- Reuse P0.12 LaTeX ground truth as recognition output: that would fabricate recognition and
  violate source/recognition separation.
- Use a projection heuristic to derive symbols or strings: P0.12 measured no symbol/structure
  recognition and such output would be unsupported/invented.
- Adopt pix2tex or another model now: Android fit, license/weight terms, conversion, model size,
  memory, latency, cancellation and real-formula accuracy are unmeasured.
- Send crops to a cloud maths API: this conflicts with local-first behavior and scope consent.

## Consequences

- The app has a replaceable maths-recognition contract and a correct unsupported implementation,
  but it does not recognize equations or emit LaTeX.
- P0.12 crops and metadata remain immutable fixtures; host tests hash the source images and reuse
  the committed LaTeX only as ground-truth metadata, never as recognized output.
- All result confidence remains uncalibrated/Unknown. Real recognizer benchmarking and device
  measurement remain prerequisites for P2.13+ or a future P2.12 engine replacement.
- No APK, native-library, dependency or schema change is expected.

## Verification

- Host-JVM model/coordinator/corpus tests cover mapping, confidence/status bounds, malformed,
  missing, directory, empty, oversized, undecodable and outside-crop inputs, output caps,
  cancellation, all 5 equation crops and source SHA-256 immutability.
