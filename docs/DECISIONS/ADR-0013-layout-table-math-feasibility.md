# ADR-0013: Layout, table and math engine feasibility (P0.12)

- Status: Accepted
- Date: 2026-12-13

## Context

P0.12 had to establish a measured baseline for document layout analysis, reading order, borderless
table structure and equation-region routing, and to decide whether any Android-compatible engine
should be adopted now. The work is recorded in
`docs/spikes/LAYOUT_TABLE_MATH_FEASIBILITY.md`. The governing constraints are
`docs/specs/LAYOUT_ANALYSIS.md` and `docs/specs/TABLE_FIGURE_EXTRACTION.md`: preserve reading order
explicitly, detect tables without borders, preserve merged cells where possible, mark equation
regions, never invent missing values, report uncertainty, and measure runtime and memory on target
devices before claiming support.

## Decision

1. **A pure-Kotlin projection baseline is accepted as the interim detector shape, not as a
   product claim.** Otsu binarization, body-band column detection and per-column horizontal
   projections recover clean column-major reading order; whitespace projections recover a
   borderless grid; a centred/few-line prior routes display-equation crops. It has no dependency
   and no native code, so it costs no APK size.
2. **Measured accuracy is recorded honestly.** On the synthetic corpus, multi-column region F1 is
   1.0 with mean IoU 0.9988-1.0 and reading-order accuracy 1.0; a 4x5 borderless table is exact
   (column/row separator recall 1.0/1.0); merged-cell span recall is 0/2; the equation prior
   reaches 4/5 crops with 0 false positives on 2 text blocks. These are single-font, horizontal,
   clean samples, not a real-world benchmark.
3. **Region detection stays separate from table-structure recovery.** The table detector requires
   a caller-supplied table box. P2.8/P2.11 must find the box with a model or interactive selection;
   this separation keeps layout and structure errors measurable independently.
4. **Merged-cell spans are not solved and must not be claimed.** Projection recovers the outer grid
   on the synthetic merged sample only because the merged text does not bridge a gutter. P2.11
   must add an explicit span model (model-based cell detection or human correction) and mark
   unrecovered spans instead of guessing.
5. **No layout, table or maths library or model is adopted.** Tesseract 5 (Tesseract4Android,
   Apache-2.0), PaddleOCR PP-Structure/PP-DocLayout (Apache-2.0), DocLayout-YOLO (license to
   verify), Table Transformer (MIT), pix2tex (MIT) and cloud maths OCR were desk-reviewed only.
   Cloud maths OCR is rejected for the initial release because it sends document content
   off-device without a scope preview, against the local-first rule. Model size, memory, latency,
   Android conversion cost and real-data accuracy are unmeasured, so adoption is deferred to
   P2.10/P2.11/P2.12 with an on-device benchmark.
6. **Maths is routing only.** The equation detector decides whether a crop looks like a display
   equation; it does not recognise symbols. Until P2.12 benchmarks a real recogniser, the product
   must preserve the equation crop and route it through human correction rather than display a
   fabricated formula.
7. **No confidence is emitted.** Projection has no calibrated probability. The baseline returns
   geometry and reasons only; calibrated confidence arrives with a benchmarked engine in
   P2.10/P2.14.
8. **Thresholds are provisional and scripts are not assumed.** The body band, gutter width,
   equation line limit and centring fraction are calibrated on one synthetic corpus. Burmese,
   Arabic-script, vertical, skewed and low-resolution layouts have not been measured.

## Consequences

- The app gains a measurable, explainable layout/table/equation baseline with no new dependency,
  no native library and no model download.
- The baseline is good enough to drive an interactive review overlay (P2.15) on clean pages, but it
  must be hidden behind an experimental gate until recalibrated on real captures.
- Merged cells, ruled tables, maths recognition, region typing (headings/figures/footers) and
  confidence remain open; P2.10, P2.11, P2.12 and P2.14 own them.
- The first on-device layout/maths benchmark must measure model size per ABI, peak PSS, latency,
  cancellation and thermal behavior; the desk research here is not a substitute.
- No APK-size or shipped-behavior change results from P0.12.

## Verification

- 7-sample synthetic corpus + `metadata.json` committed under `tools/layout_spike/corpus/`;
  generator `tools/layout_spike/generate_corpus.py` is deterministic (headless Chrome + Noto Sans
  Myanmar).
- Host-JVM `LayoutSpikeTest` and `LayoutCorpusBenchmarkTest` pass; metrics written to
  `app/build/layout-spike/metrics.csv`.
- Measured: region F1 1.0 and reading-order accuracy 1.0 on 1/2/3-column samples; 4x5 borderless
  table exact; 3x4 merged grid exact but 0/2 span recall; equation prior 4/5 crops, 1.0 precision,
  0.8 recall, 0 false positives on text.
- No Android device or emulator was attached; no on-device runtime, memory or rendering claim is
  made. No dependency, manifest or production UI changed. No private documents or keys were used
  or committed.
