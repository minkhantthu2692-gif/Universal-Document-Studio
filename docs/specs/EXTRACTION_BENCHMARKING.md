# Extraction Benchmarking Specification

## Purpose
Benchmark extraction engines and preprocessing on documented, representative data before claiming support. Accuracy claims must be reproducible and scoped to the tested corpus, device and configuration.

## Corpus
Include:
- clean digital PDFs/DOCX/PPTX and scanned PDFs
- low/high resolution, blur, motion blur, noise and compression
- low light, shadows, glare, faded/low-contrast text
- rotated, perspective, curved/book-bound and partial captures
- multi-column, irregular, borderless-table and merged-cell layouts
- printed English, printed Myanmar, mixed Burmese/English and other supported scripts
- handwriting, mixed handwriting/print, numbers, symbols and equations
- charts, diagrams, stamps and annotations
- malformed, truncated and unsupported files

Do not commit private documents. Use synthetic degradations, licensed samples or explicitly consented data. Store expected structural summaries and provenance.

## Metrics
- Text: character error rate (CER), word error rate (WER), exact match where meaningful.
- Layout: region detection precision/recall/IoU and reading-order accuracy.
- Tables: cell detection, structure similarity and cell text accuracy; report merged/borderless cases separately.
- Math: expression exact/normalized match and symbol accuracy.
- Handwriting: CER/WER by style and script.
- Confidence calibration: whether reported confidence correlates with correctness.
- Performance: latency, peak memory, model size, startup cost and cancellation latency.
- Robustness: failure rate and unsupported-element rate.

## Myanmar-specific requirements
- Report stacked characters, combining marks, ZWSP and mixed-script results separately.
- Test multiple handwriting styles and low-resolution scans.
- Compare against a documented baseline; do not assume parity with printed English.
- Do not claim support until the benchmark meets an agreed threshold and limitations are disclosed.

## Devices and configuration
- Record device class, Android version, CPU/ABI, RAM, engine version, model/pack version, preprocessing variant and settings.
- Test at least one low/mid-range device profile where available.
- Separate cold-start, warm-start and batch performance.
- Distinguish on-device, downloadable-model and optional AI-assisted modes.

## Reporting
- Publish a benchmark report with corpus description, metrics, configuration, date and known limitations.
- Keep raw results and scripts reproducible.
- Update benchmarks when engines, models or preprocessing change.
- Never present benchmark results as universal accuracy guarantees.

## Implementation status (P0.15)
The corpus and harness design is complete in `docs/spikes/EXTRACTION_BENCHMARK_DESIGN.md` and
ADR-0017: a manifest-driven set of tracks, a single host/device runner contract, per-area metrics,
confidence calibration, robustness and device performance, a `proposed`/`ratified` threshold
lifecycle, and a required report format. No unified harness or golden corpus exists yet;
implementation is P2.16. The existing spike harnesses under `tools/ocr_bench`,
`tools/preprocess_spike`, `tools/layout_spike` and `tools/handwriting_spike` remain the only
executable benchmarks and are imported, not replaced, by P2.16.

P2.12 does not add a recognition benchmark or engine. The 5 equation crops and LaTeX values in
the P0.12 synthetic corpus are reused only to test the unsupported-only contract, source
immutability and typed outcomes. No exact-match, symbol, confidence, Android timing or memory
claim is made; those require a measured recognizer and the P2.16 harness.

P2.13 reuses P0.13 provenance and score metadata only; it does not rerun or expand the benchmark.
The evidence remains limited to 20 in-domain IAM English lines and one BHSD Burmese sentence
across 20 writers. IAM images/transcriptions are excluded from redistribution; BHSD images and
transcriptions are local-only although the dataset is CC BY 4.0. No mixed print/handwriting corpus,
Myanmar handwriting-model result, Android/device metric, confidence calibration, real-document
accuracy or production engine is available. The P2.13 tests assert unsupported behavior and source
preservation, not recognition accuracy; P2.16 remains responsible for the unified harness.
