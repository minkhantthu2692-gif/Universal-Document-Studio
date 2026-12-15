# ADR-0035: Benchmark-gated handwriting recognition boundary (P2.13)

- Status: Accepted
- Date: 2026-12-16

## Context

P2.13 must use the P0.13 evidence to decide whether a handwriting engine can be integrated without
claiming unsupported capability. P0.13 measured TrOCR small handwritten q8 at 24.9% mean CER on 20
in-domain IAM English lines; it beat the printed Tesseract control on only 12/20 lines. The printed
Tesseract `mya` control scored 70.9% mean CER on one BHSD Burmese sentence from 20 writers. Mixed
print/handwriting was not measured, no Android device benchmark ran, and no Android-ready,
appropriately licensed Myanmar handwriting engine was identified. The strongest surveyed Burmese
line model is CC BY-NC-SA 4.0 and PyTorch-based, so it is not eligible for the product runtime.

## Decision

1. Add a Compose-free `domain.handwriting` contract for crop geometry, source page/region and
   SHA-256 provenance, script/style capabilities, output confidence/alternatives and typed
   success/unsupported/failure outcomes.
2. Add `LocalHandwritingRecognizer` as a bounded coordinator. It validates local file size,
   dimensions, pixel count and crop bounds; hashes the source with SHA-256; dispatches through an
   injected IO dispatcher; propagates cooperative cancellation; enforces line/text/alternative
   limits; and replaces engine-returned source mapping and engine identity with coordinator
   provenance.
3. Add a platform bounds-only bitmap decoder and `UnsupportedHandwritingRecognitionEngine`.
   Because P0.13 did not qualify an engine, the production engine declares no supported scripts or
   styles and returns `Unsupported(RECOGNIZER_NOT_IMPLEMENTED)`. It never returns text,
   alternatives, confidence, or P0.13 ground truth.
4. Keep confidence evidence honest: `Unknown` is explicit when no engine score exists.
   `RECOGNIZED` and `LOW_CONFIDENCE` require a real reported score; `UNKNOWN_CONFIDENCE` carries
   text without a score; `UNREADABLE` and `UNSUPPORTED` carry no text. No confidence calibration
   or supported script/style is claimed.
5. Keep source files caller-owned and immutable by coordinator behavior and engine contract.
   Preserve the source crop/page/region mapping and full-source SHA-256; no derived crop overwrites
   the original.
6. No recognizer/model/dependency, download path, network/AI call, UI, printed-OCR consumer,
   layout/table/math change or Room schema change is added.

## Alternatives rejected

- Reuse printed Tesseract or P2.7 Myanmar printed OCR: P0.13's 70.9% BHSD CER is poor and printed
  OCR is not a handwriting recognizer.
- Adopt TrOCR: its 24.9% IAM result is in-domain, only 12/20 lines beat the printed control, it is
  English-only, desktop-only, and carries roughly 60.7 MB of ONNX weights plus tokenizer.
- Adopt the surveyed Burmese CRNN: PyTorch runtime fit is unverified and CC BY-NC-SA 4.0 is
  non-commercial; its reported 21.75% BHSD validation CER was not reproduced.
- Use fixture transcripts, language heuristics or OCR output as recognized handwriting: this would
  invent recognition unsupported by measurements.
- Use cloud recognition: this conflicts with local-first behavior and would require explicit
  content-scope consent beyond this task.

## Consequences

- The app has an extensible contract and honest unsupported behavior, but currently recognizes no
  handwriting script or style. There is no handwriting UI or downstream consumer.
- P0.13 is limited to 20 in-domain IAM English lines and a single BHSD sentence across 20 writers.
  Mixed print/handwriting, full writer-disjoint BHSD test evaluation, model confidence calibration
  and Android/device accuracy, latency, memory and thermal behavior remain unmeasured.
- IAM images/transcriptions are not committed or redistributed. BHSD image/transcription files are
  local-only; committed provenance and scores follow the recorded dataset terms.
- Future recognizers must pass licensing, script-specific benchmark and Android resource gates
  before their capabilities are advertised. Human review remains mandatory for uncertain output.

## Verification

- Host-JVM tests cover model validation, source checksum/mapping, unsupported corpus behavior,
  engine passthrough/failure, malformed and bounded inputs, output caps, off-main execution and
  cancellation.
- Focused P2.13 tests passed: 13 tests across 3 suites, with 0 failures, errors or skips. The
  screenshot suite passed 18/18; debug, Android-test, release and lint tasks passed (0 lint errors,
  8 existing warnings). The full JVM suite did not complete because two attempts stalled in the
  existing blocking cancellation test `LocalLayoutAnalyzerTest.cancellationPropagatesAndStopsBlockingEngine`.
- Release APK is 40,117,285 B (38.26 MiB); release runtime resolves 144 modules and 24 native
  `.so` files. No dependency/version or Room schema changed.
- `AndroidHandwritingRecognitionInstrumentedTest` compiles and skips safely without an opt-in
  `handwritingFixture`; no device/emulator execution or Android accuracy/performance claim is made.
